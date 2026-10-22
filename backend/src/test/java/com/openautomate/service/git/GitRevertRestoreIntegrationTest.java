package com.openautomate.service.git;

import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.exception.GitOperationException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.revwalk.RevTree;

class GitRevertRestoreIntegrationTest {

    private GitRepositoryService gitRepositoryService;
    private ProjectChangeService projectChangeService;

    @BeforeEach
    void setUp() {
        gitRepositoryService = new GitRepositoryService();
        projectChangeService = new ProjectChangeService(gitRepositoryService);
        gitRepositoryService.setProjectChangeService(projectChangeService);
    }

    @Test
    @DisplayName("Revert commit: creates a forward inverse commit, preserving historical timeline")
    void testRevertCommitSuccess(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-revert");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RevertTest");

        // 1. Commit adding a button
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/button.yaml", "Add button object", null, () -> {
            writeFile(projectPath.resolve("objects/button.yaml"), "name: Button");
            return null;
        });

        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        String commitToRevertSha = history.get(0).getCommitSha();
        assertThat(Files.exists(projectPath.resolve("objects/button.yaml"))).isTrue();

        // 2. Revert the commit
        GitCommitSummaryResponse revertRes = gitRepositoryService.revertCommit(projectPath, commitToRevertSha, null);
        assertThat(revertRes).isNotNull();
        assertThat(revertRes.getShortMessage()).contains("Revert");

        // 3. Verify file was reverted (deleted) from working tree
        assertThat(Files.exists(projectPath.resolve("objects/button.yaml"))).isFalse();

        // 4. Verify history is preserved (old commit still exists, new revert commit added)
        List<GitCommitSummaryResponse> updatedHistory = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(updatedHistory).hasSize(3); // Initial + Add button + Revert
        assertThat(updatedHistory.get(0).getCommitSha()).isEqualTo(revertRes.getCommitSha());
        assertThat(updatedHistory.get(1).getCommitSha()).isEqualTo(commitToRevertSha);
    }

    @Test
    @DisplayName("Revert commit: reverting a middle commit in history succeeds and creates new forward commit")
    void testRevertMiddleCommitSuccess(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-revert-middle");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RevertMiddleTest");

        // Commit 1: add btn1
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/btn1.yaml", "Add btn1", null, () -> {
            writeFile(projectPath.resolve("objects/btn1.yaml"), "name: btn1");
            return null;
        });

        // Commit 2 (middle): add btn2
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/btn2.yaml", "Add btn2 (middle)", null, () -> {
            writeFile(projectPath.resolve("objects/btn2.yaml"), "name: btn2");
            return null;
        });
        String middleCommitSha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        // Commit 3: add btn3
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/btn3.yaml", "Add btn3", null, () -> {
            writeFile(projectPath.resolve("objects/btn3.yaml"), "name: btn3");
            return null;
        });

        // Revert middle commit
        GitCommitSummaryResponse revertRes = gitRepositoryService.revertCommit(projectPath, middleCommitSha, null);
        assertThat(revertRes).isNotNull();

        // Verify btn2 is deleted, while btn1 and btn3 remain
        assertThat(Files.exists(projectPath.resolve("objects/btn2.yaml"))).isFalse();
        assertThat(Files.exists(projectPath.resolve("objects/btn1.yaml"))).isTrue();
        assertThat(Files.exists(projectPath.resolve("objects/btn3.yaml"))).isTrue();
    }

    @Test
    @DisplayName("Revert commit: reverting a non-HEAD commit whose file was modified later fails with clear conflict")
    void testRevertMiddleCommitConflictWithLaterModifications(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-revert-middle-conflict");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RevertMiddleConflictTest");

        // Commit 1: Add original test case
        gitRepositoryService.executeGuardedMutation(projectPath, "tests/tc1.yaml", "Create test case: TestCase-1", null, () -> {
            writeFile(projectPath.resolve("tests/tc1.yaml"), "name: TestCase-1\nsteps: []");
            return null;
        });

        // Commit 2 (middle): Duplicate test case to tc2.yaml
        gitRepositoryService.executeGuardedMutation(projectPath, "tests/tc2.yaml", "Duplicate test case: Copy of TestCase-1", null, () -> {
            writeFile(projectPath.resolve("tests/tc2.yaml"), "name: Copy of TestCase-1\nsteps: []");
            return null;
        });
        String duplicateCommitSha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        // Commit 3: Later commit updates tc2.yaml (e.g. rename to TestCase-2 and add steps)
        gitRepositoryService.executeGuardedMutation(projectPath, "tests/tc2.yaml", "Update test case: TestCase-2", null, () -> {
            writeFile(projectPath.resolve("tests/tc2.yaml"), "name: TestCase-2\nsteps:\n  - action: CLICK");
            return null;
        });

        // Commit 4: Add another unrelated suite
        gitRepositoryService.executeGuardedMutation(projectPath, "suites/suite1.yaml", "Create test suite: Suite-1", null, () -> {
            writeFile(projectPath.resolve("suites/suite1.yaml"), "name: Suite-1");
            return null;
        });

        // Reverting Commit 2 attempts to delete tc2.yaml, conflicting with Commit 3's modification
        assertThatThrownBy(() -> gitRepositoryService.revertCommit(projectPath, duplicateCommitSha, null))
                .isInstanceOf(com.openautomate.exception.GitConflictException.class)
                .hasMessageContaining("Revert resulted in merge conflicts")
                .hasMessageContaining("tests/tc2.yaml");

        // Repository state remains SAFE and usable
        try (org.eclipse.jgit.api.Git git = org.eclipse.jgit.api.Git.open(projectPath.toFile())) {
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.SAFE);
            assertThat(git.status().call().getConflicting()).isEmpty();
        }

        // tc2.yaml content matches Commit 3's state
        assertThat(Files.readString(projectPath.resolve("tests/tc2.yaml"))).contains("name: TestCase-2");

        // Subsequent operations succeed
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/subsequent.yaml", "Subsequent commit", null, () -> {
            writeFile(projectPath.resolve("objects/subsequent.yaml"), "name: subsequent");
            return null;
        });
        assertThat(Files.exists(projectPath.resolve("objects/subsequent.yaml"))).isTrue();
    }

    @Test
    @DisplayName("Revert commit: rejected if working tree is dirty")
    void testRevertBlockedWhenDirty(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-revert-dirty");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RevertDirtyTest");

        gitRepositoryService.executeGuardedMutation(projectPath, "objects/btn.yaml", "Add btn", null, () -> {
            writeFile(projectPath.resolve("objects/btn.yaml"), "name: btn");
            return null;
        });
        String commitSha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        // Dirtying working tree
        writeFile(projectPath.resolve("objects/dirty.yaml"), "dirty: content");

        assertThatThrownBy(() -> gitRepositoryService.revertCommit(projectPath, commitSha, null))
                .isInstanceOf(com.openautomate.exception.GitConflictException.class)
                .hasMessageContaining("working tree contains uncommitted changes");
    }

    @Test
    @DisplayName("Revert conflict: cleanly aborts and resets working tree to HEAD, preserving untracked files and returning to usable state")
    void testRevertConflictCleansUpWorkTreeAndPreservesUntrackedFiles(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-revert-conflict");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RevertConflictTest");

        // Commit 1: base file
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/file.yaml", "Commit 1", null, () -> {
            writeFile(projectPath.resolve("objects/file.yaml"), "line 1\nline 2\nline 3");
            return null;
        });

        // Commit 2: change line 2
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/file.yaml", "Commit 2", null, () -> {
            writeFile(projectPath.resolve("objects/file.yaml"), "line 1\nmodified line 2\nline 3");
            return null;
        });
        String commit2Sha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        // Commit 3: completely change line 2 to something else
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/file.yaml", "Commit 3", null, () -> {
            writeFile(projectPath.resolve("objects/file.yaml"), "completely different\nline 3");
            return null;
        });

        // Add untracked runtime artifact (in ignored directory reports/)
        Path runtimeReport = projectPath.resolve("reports/test-report.html");
        writeFile(runtimeReport, "<html>execution report</html>");

        // Use custom subclass to simulate external process writing an untracked file DURING revert
        Path externalUntracked = projectPath.resolve("external-process-file.txt");
        GitRepositoryService revertTestService = new GitRepositoryService() {
            @Override
            protected List<String> abortRevertSafely(Git git, Repository repo, RevCommit headCommit, java.util.Set<String> affectedPaths, Path pPath) {
                // Simulate an external background thread or process dropping an untracked file right before abort
                writeFile(externalUntracked, "external process data");
                return super.abortRevertSafely(git, repo, headCommit, affectedPaths, pPath);
            }
        };

        // Reverting commit 2 now conflicts with commit 3
        assertThatThrownBy(() -> revertTestService.revertCommit(projectPath, commit2Sha, null))
                .isInstanceOf(com.openautomate.exception.GitConflictException.class)
                .hasMessageContaining("Revert resulted in merge conflicts");

        // Verify repository working tree and operation state
        try (org.eclipse.jgit.api.Git git = org.eclipse.jgit.api.Git.open(projectPath.toFile())) {
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.SAFE);
            assertThat(git.status().call().getConflicting()).isEmpty();
        }

        // Verify definitions restored to HEAD state
        assertThat(Files.readString(projectPath.resolve("objects/file.yaml"))).isEqualTo("completely different\nline 3");

        // Verify untracked runtime artifact and external file were preserved and NOT deleted
        assertThat(Files.exists(runtimeReport)).isTrue();
        assertThat(Files.readString(runtimeReport)).isEqualTo("<html>execution report</html>");
        assertThat(Files.exists(externalUntracked)).isTrue();
        assertThat(Files.readString(externalUntracked)).isEqualTo("external process data");

        // Verify repository is completely usable for new operations
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/subsequent.yaml", "Subsequent commit after conflict", null, () -> {
            writeFile(projectPath.resolve("objects/subsequent.yaml"), "name: subsequent");
            return null;
        });
        assertThat(Files.exists(projectPath.resolve("objects/subsequent.yaml"))).isTrue();
    }

    @Test
    @DisplayName("Restore failure: cleanly restores modified definitions to pre-operation state, preserves untracked files, and leaves repo usable")
    void testRestoreFailure_RestoresPreOperationDefinitionsAndPreservesUntrackedFiles(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-restore-failure");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RestoreFailureTest");

        // Revision 1: obj1 and obj2 in historical state
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Commit 1: obj1 v1", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "version: 1");
            return null;
        });
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj2-fail-trigger.yaml", "Commit 2: obj2 v1", null, () -> {
            writeFile(projectPath.resolve("objects/obj2-fail-trigger.yaml"), "version: 1-fail-trigger");
            return null;
        });
        String targetRevisionSha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        // Revision 2 (HEAD): obj1 and obj2 mutated to v2
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Commit 3: obj1 v2", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "version: 2-mutated");
            return null;
        });
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj2-fail-trigger.yaml", "Commit 4: obj2 v2", null, () -> {
            writeFile(projectPath.resolve("objects/obj2-fail-trigger.yaml"), "version: 2-mutated-fail-trigger");
            return null;
        });

        // Add untracked runtime artifact and external file
        Path runtimeReport = projectPath.resolve("reports/live-execution.html");
        writeFile(runtimeReport, "<html>live execution</html>");
        Path runtimeArtifact = projectPath.resolve("artifacts/snapshot.json");
        writeFile(runtimeArtifact, "{\"run\": 42}");

        // Subclass GitRepositoryService to simulate failure AFTER obj1.yaml has been restored and staged
        GitRepositoryService failingService = new GitRepositoryService() {
            @Override
            protected void checkoutPathFromTree(Repository repo, RevTree tree, String relativePath, Path projectRoot) throws Exception {
                super.checkoutPathFromTree(repo, tree, relativePath, projectRoot);
                if (relativePath.contains("fail-trigger")) {
                    throw new IOException("Simulated disk I/O failure while restoring " + relativePath);
                }
            }
        };

        // Attempt restore to Revision 1 -> fails during obj2-fail-trigger.yaml after obj1.yaml was already modified on disk and staged
        assertThatThrownBy(() -> failingService.restoreToRevision(projectPath, targetRevisionSha, null))
                .isInstanceOf(GitOperationException.class)
                .hasMessageContaining("Failed to restore revision");

        // Verify definitions on disk were restored to their pre-operation HEAD state
        assertThat(Files.readString(projectPath.resolve("objects/obj1.yaml"))).isEqualTo("version: 2-mutated");
        assertThat(Files.readString(projectPath.resolve("objects/obj2-fail-trigger.yaml"))).isEqualTo("version: 2-mutated-fail-trigger");

        // Verify untracked runtime artifacts and reports remain completely unchanged
        assertThat(Files.exists(runtimeReport)).isTrue();
        assertThat(Files.readString(runtimeReport)).isEqualTo("<html>live execution</html>");
        assertThat(Files.exists(runtimeArtifact)).isTrue();
        assertThat(Files.readString(runtimeArtifact)).isEqualTo("{\"run\": 42}");

        // Verify repository state and index are clean and SAFE
        try (org.eclipse.jgit.api.Git git = org.eclipse.jgit.api.Git.open(projectPath.toFile())) {
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.SAFE);
            org.eclipse.jgit.api.Status status = git.status().call();
            assertThat(status.getConflicting()).isEmpty();
            assertThat(status.getAdded()).isEmpty();
            assertThat(status.getChanged()).isEmpty();
            assertThat(status.getModified()).isEmpty();
            assertThat(status.getRemoved()).isEmpty();
        }

        // Verify repository is usable for new operations
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Subsequent update after restore failure", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "version: 3-recovered");
            return null;
        });
        assertThat(Files.readString(projectPath.resolve("objects/obj1.yaml"))).isEqualTo("version: 3-recovered");
    }

    @Test
    @DisplayName("Restore to historical revision: creates forward recovery commit, restoring project definitions")
    void testRestoreToRevisionSuccess(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-restore");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RestoreTest");

        // Revision 1: Obj1 created
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Commit 1: obj1", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "version: 1");
            return null;
        });
        String targetRevisionSha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        // Revision 2: Obj2 created, Obj1 modified
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Commit 2: obj1 v2", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "version: 2");
            return null;
        });
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj2.yaml", "Commit 3: obj2", null, () -> {
            writeFile(projectPath.resolve("objects/obj2.yaml"), "version: new");
            return null;
        });

        assertThat(Files.readString(projectPath.resolve("objects/obj1.yaml"))).contains("version: 2");
        assertThat(Files.exists(projectPath.resolve("objects/obj2.yaml"))).isTrue();

        // Add untracked runtime file (e.g. in reports/ or artifacts/) that must NOT be deleted
        Path reportFile = projectPath.resolve("reports/test-report.html");
        writeFile(reportFile, "<html>report</html>");

        // Restore project definitions to Revision 1
        GitCommitSummaryResponse recoveryCommit = gitRepositoryService.restoreToRevision(
                projectPath, targetRevisionSha, "Custom restore commit message");

        assertThat(recoveryCommit).isNotNull();
        assertThat(recoveryCommit.getShortMessage()).isEqualTo("Custom restore commit message");

        // Verify definitions restored to Revision 1 state:
        // Obj1 is version 1 again
        assertThat(Files.readString(projectPath.resolve("objects/obj1.yaml"))).contains("version: 1");
        // Obj2 does NOT exist in Revision 1
        assertThat(Files.exists(projectPath.resolve("objects/obj2.yaml"))).isFalse();

        // Untracked report file is preserved!
        assertThat(Files.exists(reportFile)).isTrue();

        // History is preserved forward
        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(history.get(0).getCommitSha()).isEqualTo(recoveryCommit.getCommitSha());
        assertThat(history.stream().anyMatch(c -> c.getCommitSha().equals(targetRevisionSha))).isTrue();
    }

    @Test
    @DisplayName("Restore is blocked when working tree has uncommitted modifications")
    void testRestoreBlockedWhenDirty(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-restore-dirty");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RestoreDirtyTest");

        gitRepositoryService.executeGuardedMutation(projectPath, "objects/o.yaml", "Initial obj", null, () -> {
            writeFile(projectPath.resolve("objects/o.yaml"), "v: 1");
            return null;
        });
        String targetSha = gitRepositoryService.getCommitHistory(projectPath, 10).get(0).getCommitSha();

        gitRepositoryService.executeGuardedMutation(projectPath, "objects/o.yaml", "Updated obj", null, () -> {
            writeFile(projectPath.resolve("objects/o.yaml"), "v: 2");
            return null;
        });

        // Uncommitted modification in working tree
        writeFile(projectPath.resolve("objects/uncommitted.yaml"), "uncommitted");

        assertThatThrownBy(() -> gitRepositoryService.restoreToRevision(projectPath, targetSha, null))
                .isInstanceOf(com.openautomate.exception.GitConflictException.class)
                .hasMessageContaining("working tree has uncommitted modifications");
    }

    @Test
    @DisplayName("Restore to current HEAD revision fails safely as no-op")
    void testRestoreToCurrentHeadFailsSafely(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-head-restore");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "HeadRestoreTest");

        String headSha = gitRepositoryService.getCurrentRevision(projectPath);

        assertThatThrownBy(() -> gitRepositoryService.restoreToRevision(projectPath, headSha, null))
                .isInstanceOf(com.openautomate.exception.GitConflictException.class)
                .hasMessageContaining("already at revision");
    }

    private void writeFile(Path path, String content) {
        try {
            if (path.getParent() != null && !Files.exists(path.getParent())) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}

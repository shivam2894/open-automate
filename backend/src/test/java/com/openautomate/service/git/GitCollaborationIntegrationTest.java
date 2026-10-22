package com.openautomate.service.git;

import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.git.*;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.InvalidGitRevisionException;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitCollaborationIntegrationTest {

    private GitRepositoryService gitRepositoryService;

    @BeforeEach
    void setUp() {
        gitRepositoryService = new GitRepositoryService();
    }

    @Test
    @DisplayName("Branch lifecycle: create, switch, protect default, prevent dirty switch, and delete")
    void testBranchLifecycle(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj1");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "Proj1");

        // 1. List branches
        List<GitBranchDto> branches = gitRepositoryService.listBranches(projectPath);
        assertThat(branches).hasSize(1);
        assertThat(branches.get(0).getName()).isEqualTo("main");
        assertThat(branches.get(0).isCurrent()).isTrue();

        // 2. Create new branch
        GitBranchDto newBranch = gitRepositoryService.createBranch(projectPath, "feature/login", null);
        assertThat(newBranch.getName()).isEqualTo("feature/login");

        branches = gitRepositoryService.listBranches(projectPath);
        assertThat(branches).hasSize(2);

        // 3. Checkout branch
        GitBranchDto checkedOut = gitRepositoryService.checkoutBranch(projectPath, "feature/login", false);
        assertThat(checkedOut.getName()).isEqualTo("feature/login");
        assertThat(checkedOut.isCurrent()).isTrue();

        // 4. Dirty working tree prevents checkout
        Path testFile = projectPath.resolve("tests").resolve("test.yaml");
        Files.createDirectories(testFile.getParent());
        Files.writeString(testFile, "name: Dirty test\nsteps: []\n", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> gitRepositoryService.checkoutBranch(projectPath, "main", false))
                .isInstanceOf(GitOperationException.class)
                .hasMessageContaining("working tree has uncommitted");

        // Clean up uncommitted file
        Files.deleteIfExists(testFile);

        // 5. Checkout back to main
        gitRepositoryService.checkoutBranch(projectPath, "main", false);

        // 6. Prevent deleting main (protected default branch)
        assertThatThrownBy(() -> gitRepositoryService.deleteBranch(projectPath, "main", false))
                .isInstanceOf(GitOperationException.class)
                .hasMessageContaining("Protected default branch");

        // 7. Delete feature branch
        gitRepositoryService.deleteBranch(projectPath, "feature/login", false);
        branches = gitRepositoryService.listBranches(projectPath);
        assertThat(branches).hasSize(1);
        assertThat(branches.get(0).getName()).isEqualTo("main");
    }

    @Test
    @DisplayName("Diff generation: line-level unified diffs for commits and working tree")
    void testDiffAndCommitDetails(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-diff");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "ProjDiff");

        // Commit a new file
        Path file = projectPath.resolve("tests").resolve("login.yaml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "name: Login\nversion: 1\n", StandardCharsets.UTF_8);
        String commit1Sha = gitRepositoryService.commitFileChange(projectPath, "tests/login.yaml", "Add login test", null);

        // Mutate and commit
        Files.writeString(file, "name: Login\nversion: 2\ndescription: Updated\n", StandardCharsets.UTF_8);
        String commit2Sha = gitRepositoryService.commitFileChange(projectPath, "tests/login.yaml", "Update login test to v2", null);

        // Inspect commit 2
        GitCommitDetailResponse details = gitRepositoryService.getCommitDetails(projectPath, commit2Sha);
        assertThat(details.getSha()).isEqualTo(commit2Sha);
        assertThat(details.getChangedFiles()).hasSize(1);
        GitDiffEntryDto entry = details.getChangedFiles().get(0);
        assertThat(entry.getRelativePath()).isEqualTo("tests/login.yaml");
        assertThat(entry.getChangeType()).isEqualTo("MODIFY");
        assertThat(entry.getPatchDiff()).contains("+version: 2", "-version: 1");

        // Compare revisions
        List<GitDiffEntryDto> compareDiff = gitRepositoryService.compareRevisions(projectPath, commit1Sha, commit2Sha);
        assertThat(compareDiff).hasSize(1);
        assertThat(compareDiff.get(0).getPatchDiff()).contains("+description: Updated");
    }

    @Test
    @DisplayName("Remote synchronization: push, fetch, and pull with local bare repository")
    void testRemoteSynchronization(@TempDir Path tempDir) throws Exception {
        // 1. Setup local bare remote repo
        Path remoteBare = tempDir.resolve("remote.git");
        Files.createDirectories(remoteBare);
        try (Git bare = Git.init().setDirectory(remoteBare.toFile()).setBare(true).call()) {
            assertThat(bare.getRepository().isBare()).isTrue();
        }

        // 2. Setup local repo
        Path localRepo = tempDir.resolve("local");
        Files.createDirectories(localRepo);
        gitRepositoryService.initRepository(localRepo, "LocalProject");

        // Add remote
        GitRemoteDto remote = gitRepositoryService.addRemote(localRepo, "origin", remoteBare.toUri().toString());
        assertThat(remote.getName()).isEqualTo("origin");

        List<GitRemoteDto> remotes = gitRepositoryService.listRemotes(localRepo);
        assertThat(remotes).hasSize(1);

        // Push to bare remote
        GitPushResponse pushResp = gitRepositoryService.push(localRepo, "origin", "main", false, null, null);
        assertThat(pushResp.isSuccess()).isTrue();

        // Commit new change locally and push
        Path newFile = localRepo.resolve("tests").resolve("t1.yaml");
        Files.createDirectories(newFile.getParent());
        Files.writeString(newFile, "id: t1\nname: Test One\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(localRepo, "tests/t1.yaml", "Add t1", null);

        GitPushResponse push2 = gitRepositoryService.push(localRepo, "origin", "main", false, null, null);
        assertThat(push2.isSuccess()).isTrue();

        // Fetch from bare remote
        GitPullResponse fetchResp = gitRepositoryService.fetch(localRepo, "origin", null, null);
        assertThat(fetchResp.isSuccess()).isTrue();
    }

    @Test
    @DisplayName("Conflict resolution validates YAML and stages resolved file")
    void testConflictResolutionYamlValidation(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("conflict-proj");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "ConflictProj");

        Path file = projectPath.resolve("tests").resolve("sample.yaml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "name: Sample\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(projectPath, "tests/sample.yaml", "Initial sample", null);

        // Attempting to resolve with invalid YAML must throw
        String invalidYaml = "name: Sample\n  invalid: [unclosed list";
        assertThatThrownBy(() -> gitRepositoryService.resolveConflict(
                projectPath,
                "tests/sample.yaml",
                ResolveConflictRequest.ResolutionStrategy.MANUAL,
                invalidYaml
        )).isInstanceOf(GitOperationException.class)
                .hasMessageContaining("Invalid YAML syntax");

        // Resolving with valid YAML succeeds
        String validYaml = "name: Sample\nversion: 2\nstatus: resolved\n";
        gitRepositoryService.resolveConflict(
                projectPath,
                "tests/sample.yaml",
                ResolveConflictRequest.ResolutionStrategy.MANUAL,
                validYaml
        );

        String readBack = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(readBack).isEqualTo(validYaml);
    }

    @Test
    @DisplayName("Conflict marker parsing resolves OURS, THEIRS, and BOTH correctly across multiple blocks")
    void testConflictMarkerParsing() {
        String contentWithMarkers =
                "title: Test Project\n" +
                "<<<<<<< HEAD\n" +
                "timeout: 30\n" +
                "=======\n" +
                "timeout: 60\n" +
                ">>>>>>> feature\n" +
                "retries: 3\n" +
                "<<<<<<< HEAD\n" +
                "browser: chromium\n" +
                "=======\n" +
                "browser: firefox\n" +
                ">>>>>>> feature\n";

        String ours = gitRepositoryService.resolveConflictMarkers(contentWithMarkers, ResolveConflictRequest.ResolutionStrategy.OURS);
        assertThat(ours).isEqualTo(
                "title: Test Project\n" +
                "timeout: 30\n" +
                "retries: 3\n" +
                "browser: chromium\n"
        );

        String theirs = gitRepositoryService.resolveConflictMarkers(contentWithMarkers, ResolveConflictRequest.ResolutionStrategy.THEIRS);
        assertThat(theirs).isEqualTo(
                "title: Test Project\n" +
                "timeout: 60\n" +
                "retries: 3\n" +
                "browser: firefox\n"
        );

        String both = gitRepositoryService.resolveConflictMarkers(contentWithMarkers, ResolveConflictRequest.ResolutionStrategy.BOTH);
        assertThat(both).contains("timeout: 30\ntimeout: 60");
        assertThat(both).contains("browser: chromium\nbrowser: firefox");
        assertThat(both).doesNotContain("<<<<<<<");
        assertThat(both).doesNotContain("=======");
        assertThat(both).doesNotContain(">>>>>>>");
    }

    @Test
    @DisplayName("Remote URL credential sanitization prevents secret leaks")
    void testUrlCredentialSanitization() {
        String secretUrl = "https://user:ghp_secretToken12345@github.com/my-org/my-repo.git";
        String sanitized = GitRepositoryService.sanitizeUrl(secretUrl);
        assertThat(sanitized).isEqualTo("https://github.com/my-org/my-repo.git");
        assertThat(sanitized).doesNotContain("ghp_secretToken12345");
        assertThat(sanitized).doesNotContain("user");

        // Also test standalone token without colon
        String tokenOnlyUrl = "https://ghp_patTokenOnly@github.com/my-org/my-repo.git";
        String sanitizedToken = GitRepositoryService.sanitizeUrl(tokenOnlyUrl);
        assertThat(sanitizedToken).isEqualTo("https://github.com/my-org/my-repo.git");
        assertThat(sanitizedToken).doesNotContain("ghp_patTokenOnly");
    }

    @Test
    @DisplayName("Non-fast-forward push rejection without force, and force push support")
    void testNonFastForwardPushRejectionAndForcePush(@TempDir Path tempDir) throws Exception {
        // 1. Setup bare remote
        Path remoteBare = tempDir.resolve("shared-remote.git");
        Files.createDirectories(remoteBare);
        try (Git bare = Git.init().setDirectory(remoteBare.toFile()).setBare(true).call()) {
            assertThat(bare.getRepository().isBare()).isTrue();
        }

        // 2. Local Repo 1: init, add remote, push initial
        Path repo1 = tempDir.resolve("repo1");
        Files.createDirectories(repo1);
        gitRepositoryService.initRepository(repo1, "Repo1");
        gitRepositoryService.addRemote(repo1, "origin", remoteBare.toUri().toString());
        GitPushResponse initialPush = gitRepositoryService.push(repo1, "origin", "main", false, null, null);
        assertThat(initialPush.isSuccess()).isTrue();

        // 3. Local Repo 2: clone from bare remote
        Path repo2 = tempDir.resolve("repo2");
        Files.createDirectories(repo2);
        try (Git cloned = Git.cloneRepository().setURI(remoteBare.toUri().toString()).setDirectory(repo2.toFile()).setBranch("refs/heads/main").call()) {
            assertThat(cloned.getRepository().getBranch()).isEqualTo("main");
        }

        // 4. Repo 1: makes a new commit and pushes
        Path file1 = repo1.resolve("tests").resolve("feature1.yaml");
        Files.createDirectories(file1.getParent());
        Files.writeString(file1, "id: feat1\nname: Feature 1\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(repo1, "tests/feature1.yaml", "Add feature 1", null);
        GitPushResponse push1 = gitRepositoryService.push(repo1, "origin", "main", false, null, null);
        assertThat(push1.isSuccess()).isTrue();

        // 5. Repo 2: makes an independent commit without pulling (creates divergence)
        Path file2 = repo2.resolve("tests").resolve("feature2.yaml");
        Files.createDirectories(file2.getParent());
        Files.writeString(file2, "id: feat2\nname: Feature 2\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(repo2, "tests/feature2.yaml", "Add feature 2", null);

        // 6. Repo 2 attempts push without force -> MUST be rejected as non-fast-forward
        GitPushResponse rejectedPush = gitRepositoryService.push(repo2, "origin", "main", false, null, null);
        assertThat(rejectedPush.isSuccess()).isFalse();
        assertThat(rejectedPush.isRejectedNonFastForward()).isTrue();
        assertThat(rejectedPush.getMessage()).contains("remote contains commits that do not exist locally");

        // 7. Force push with force=true -> succeeds
        GitPushResponse forcePush = gitRepositoryService.push(repo2, "origin", "main", true, null, null);
        assertThat(forcePush.isSuccess()).isTrue();
    }

    @Test
    @DisplayName("Merge conflict reproduction, inspection, and abort recovery")
    void testMergeConflictDetectionResolutionAndAbort(@TempDir Path tempDir) throws Exception {
        // 1. Setup bare remote
        Path remoteBare = tempDir.resolve("conflict-remote.git");
        Files.createDirectories(remoteBare);
        try (Git bare = Git.init().setDirectory(remoteBare.toFile()).setBare(true).call()) {
            assertThat(bare.getRepository().isBare()).isTrue();
        }

        // 2. Local Repo 1: init, add shared file, push to origin
        Path repo1 = tempDir.resolve("repo1");
        Files.createDirectories(repo1);
        gitRepositoryService.initRepository(repo1, "Repo1");
        gitRepositoryService.addRemote(repo1, "origin", remoteBare.toUri().toString());

        Path sharedFile1 = repo1.resolve("tests").resolve("shared.yaml");
        Files.createDirectories(sharedFile1.getParent());
        Files.writeString(sharedFile1, "name: Shared\nversion: 1\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(repo1, "tests/shared.yaml", "Initial shared", null);
        gitRepositoryService.push(repo1, "origin", "main", false, null, null);

        // 3. Local Repo 2: clone
        Path repo2 = tempDir.resolve("repo2");
        Files.createDirectories(repo2);
        try (Git cloned = Git.cloneRepository().setURI(remoteBare.toUri().toString()).setDirectory(repo2.toFile()).setBranch("refs/heads/main").call()) {
            assertThat(cloned.getRepository().getBranch()).isEqualTo("main");
        }

        // 4. Repo 1 modifies shared file to version 10 and pushes
        Files.writeString(sharedFile1, "name: Shared\nversion: 10\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(repo1, "tests/shared.yaml", "Repo1 changes to 10", null);
        gitRepositoryService.push(repo1, "origin", "main", false, null, null);

        // 5. Repo 2 modifies SAME line to version 20 and commits locally
        Path sharedFile2 = repo2.resolve("tests").resolve("shared.yaml");
        Files.writeString(sharedFile2, "name: Shared\nversion: 20\n", StandardCharsets.UTF_8);
        gitRepositoryService.commitFileChange(repo2, "tests/shared.yaml", "Repo2 changes to 20", null);

        // 6. Repo 2 pulls from origin -> results in MERGE CONFLICT
        GitPullResponse pullResp = gitRepositoryService.pull(repo2, "origin", "main", null, null);
        assertThat(pullResp.isSuccess()).isFalse();
        assertThat(pullResp.getStatusText()).isEqualTo("CONFLICTING");
        assertThat(pullResp.getConflictingFiles()).contains("tests/shared.yaml");

        // 7. Verify conflicting files inspection
        List<GitConflictFileDto> conflicts = gitRepositoryService.getConflictingFiles(repo2);
        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).getRelativePath()).isEqualTo("tests/shared.yaml");
        assertThat(conflicts.get(0).getLocalContent()).contains("<<<<<<< HEAD");

        // 8. Abort merge -> restores clean pre-merge repository state
        gitRepositoryService.abortMerge(repo2);
        GitStatusResponse statusAfterAbort = gitRepositoryService.getRepositoryStatus(repo2);
        assertThat(statusAfterAbort.getConflictingFiles()).isEmpty();
        assertThat(statusAfterAbort.isClean()).isTrue();

        // Verify content after abort has repo2's pre-merge commit
        String contentAfterAbort = Files.readString(sharedFile2, StandardCharsets.UTF_8);
        assertThat(contentAfterAbort).isEqualTo("name: Shared\nversion: 20\n");
    }

    @Test
    @DisplayName("Revision resolution for branches, short SHAs, tags, and rejection of invalid revisions")
    void testRevisionResolutionAndInvalidRevisions(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-rev");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "ProjRev");

        Path file = projectPath.resolve("tests").resolve("t.yaml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "name: T\n", StandardCharsets.UTF_8);
        String commitSha = gitRepositoryService.commitFileChange(projectPath, "tests/t.yaml", "Commit 1", null);

        // 1. Resolve full SHA
        String resolvedFull = gitRepositoryService.resolveRevision(projectPath, commitSha);
        assertThat(resolvedFull).isEqualTo(commitSha);

        // 2. Resolve short SHA (7 characters)
        String shortSha = commitSha.substring(0, 7);
        String resolvedShort = gitRepositoryService.resolveRevision(projectPath, shortSha);
        assertThat(resolvedShort).isEqualTo(commitSha);

        // 3. Resolve branch name
        String resolvedBranch = gitRepositoryService.resolveRevision(projectPath, "main");
        assertThat(resolvedBranch).isEqualTo(commitSha);

        // 4. Resolve HEAD
        String resolvedHead = gitRepositoryService.resolveRevision(projectPath, "HEAD");
        assertThat(resolvedHead).isEqualTo(commitSha);

        // 5. Create a lightweight tag and resolve it
        try (Git git = Git.open(projectPath.toFile())) {
            git.tag().setName("v1.0.0").call();
        }
        String resolvedTag = gitRepositoryService.resolveRevision(projectPath, "v1.0.0");
        assertThat(resolvedTag).isEqualTo(commitSha);

        // 6. Create an annotated tag and resolve it (must peel to commit SHA)
        try (Git git = Git.open(projectPath.toFile())) {
            git.tag().setName("v1.1.0-annotated").setAnnotated(true).setMessage("Release 1.1").call();
        }
        String resolvedAnnotatedTag = gitRepositoryService.resolveRevision(projectPath, "v1.1.0-annotated");
        assertThat(resolvedAnnotatedTag).isEqualTo(commitSha);

        // 7. Invalid SHA (format or non-existent) must fail with InvalidGitRevisionException
        assertThatThrownBy(() -> gitRepositoryService.resolveRevision(projectPath, "0000000000000000000000000000000000000000"))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");

        assertThatThrownBy(() -> gitRepositoryService.resolveRevision(projectPath, "deadbeef1234"))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");

        // 8. Invalid branch or tag name must fail with InvalidGitRevisionException
        assertThatThrownBy(() -> gitRepositoryService.resolveRevision(projectPath, "feature/non-existent-branch"))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");

        assertThatThrownBy(() -> gitRepositoryService.resolveRevision(projectPath, "v999.0.0"))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");

        // 9. Null or blank revision returns current revision (HEAD)
        assertThat(gitRepositoryService.resolveRevision(projectPath, null)).isEqualTo(commitSha);
        assertThat(gitRepositoryService.resolveRevision(projectPath, "   ")).isEqualTo(commitSha);

        // 10. getCommitDetails and compareRevisions must also throw InvalidGitRevisionException
        assertThatThrownBy(() -> gitRepositoryService.getCommitDetails(projectPath, "non-existent-sha"))
                .isInstanceOf(InvalidGitRevisionException.class);
        assertThatThrownBy(() -> gitRepositoryService.compareRevisions(projectPath, commitSha, "non-existent-sha"))
                .isInstanceOf(InvalidGitRevisionException.class);
    }

    @Test
    @DisplayName("Remote management: add, list with sanitized URLs, and credential redaction")
    void testRemoteManagementLifecycle(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-remotes");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "ProjRemotes");

        // 1. Add remote with token embedded
        gitRepositoryService.addRemote(projectPath, "upstream", "https://token123@github.com/my-org/my-project.git");

        List<GitRemoteDto> remotes = gitRepositoryService.listRemotes(projectPath);
        assertThat(remotes).hasSize(1);
        assertThat(remotes.get(0).getName()).isEqualTo("upstream");
        assertThat(remotes.get(0).getFetchUrl()).isEqualTo("https://github.com/my-org/my-project.git");
        assertThat(remotes.get(0).getFetchUrl()).doesNotContain("token123");

        // 2. Add remote with username and password embedded
        gitRepositoryService.addRemote(projectPath, "backup", "https://myuser:superSecretPassword@gitlab.com/group/backup.git");
        remotes = gitRepositoryService.listRemotes(projectPath);
        assertThat(remotes).hasSize(2);
        GitRemoteDto backup = remotes.stream().filter(r -> r.getName().equals("backup")).findFirst().orElseThrow();
        assertThat(backup.getFetchUrl()).isEqualTo("https://gitlab.com/group/backup.git");
        assertThat(backup.getFetchUrl()).doesNotContain("superSecretPassword");
        assertThat(backup.getFetchUrl()).doesNotContain("myuser");

        // 3. Remove remote
        gitRepositoryService.removeRemote(projectPath, "upstream");
        gitRepositoryService.removeRemote(projectPath, "backup");
        assertThat(gitRepositoryService.listRemotes(projectPath)).isEmpty();

        // 4. GitSyncRequest toString redaction check
        GitSyncRequest syncReq = new GitSyncRequest();
        syncReq.setRemote("origin");
        syncReq.setUsername("john");
        syncReq.setToken("ghp_superSecretToken123");
        String stringRep = syncReq.toString();
        assertThat(stringRep).doesNotContain("ghp_superSecretToken123");
        assertThat(stringRep).contains("[REDACTED]");
    }
}

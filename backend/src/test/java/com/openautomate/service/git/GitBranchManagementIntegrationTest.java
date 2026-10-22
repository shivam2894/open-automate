package com.openautomate.service.git;

import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.git.GitBranchDto;
import com.openautomate.dto.git.GitPushResponse;
import com.openautomate.exception.GitConflictException;
import com.openautomate.exception.GitOperationException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.BranchTrackingStatus;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class GitBranchManagementIntegrationTest {

    @Autowired
    private GitRepositoryService gitRepositoryService;

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Switching to an existing local branch updates HEAD and current branch status")
    void testSwitchToExistingLocalBranch() {
        Path projectPath = tempDir.resolve("proj-switch-local-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "proj", "main");

        // Create feature branch
        GitBranchDto created = gitRepositoryService.createBranch(projectPath, "feature/checkout-flow", null);
        assertThat(created.getName()).isEqualTo("feature/checkout-flow");

        // Switch to feature branch
        GitBranchDto switched = gitRepositoryService.checkoutBranch(projectPath, "feature/checkout-flow", false);
        assertThat(switched.getName()).isEqualTo("feature/checkout-flow");
        assertThat(switched.isCurrent()).isTrue();

        // Verify status reflects switched branch
        GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
        assertThat(status.getBranch()).isEqualTo("feature/checkout-flow");

        // Switch back to main
        GitBranchDto switchedBack = gitRepositoryService.checkoutBranch(projectPath, "main", false);
        assertThat(switchedBack.getName()).isEqualTo("main");
        assertThat(switchedBack.isCurrent()).isTrue();

        GitStatusResponse statusBack = gitRepositoryService.getRepositoryStatus(projectPath);
        assertThat(statusBack.getBranch()).isEqualTo("main");
    }

    @Test
    @DisplayName("Creating and switching to a local tracking branch from origin/main when no local main exists")
    void testCreateAndCheckoutTrackingBranchFromOriginMain() throws Exception {
        // 1. Bare remote repository
        Path bareRemote = tempDir.resolve("bare-remote-" + UUID.randomUUID() + ".git");
        try (Git git = Git.init().setBare(true).setDirectory(bareRemote.toFile()).call()) {
            assertThat(git.getRepository().isBare()).isTrue();
        }

        // 2. Seed remote with 'main' branch
        Path seedDir = tempDir.resolve("seed-" + UUID.randomUUID());
        gitRepositoryService.initRepository(seedDir, "seed", "main");
        Files.writeString(seedDir.resolve("seed.txt"), "remote commit content\n");
        try (Git git = Git.open(seedDir.toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Initial remote commit on main").setAuthor("Dev", "dev@local").call();
        }
        gitRepositoryService.addRemote(seedDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.push(seedDir, "origin", "main", false, null, null);

        // 3. Create consumer local repository with branch 'dev' (no local 'main' branch exists)
        Path localDir = tempDir.resolve("consumer-" + UUID.randomUUID());
        gitRepositoryService.initRepository(localDir, "consumer", "dev");
        gitRepositoryService.addRemote(localDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.fetch(localDir, "origin", null, null);

        // Verify origin/main exists in remote tracking branches, but local main does NOT exist
        List<GitBranchDto> branchesBefore = gitRepositoryService.listBranches(localDir);
        assertThat(branchesBefore).anyMatch(b -> b.isRemote() && b.getName().equals("origin/main"));
        assertThat(branchesBefore).noneMatch(b -> !b.isRemote() && b.getName().equals("main"));

        // 4. Checkout origin/main - should automatically create local tracking branch 'main'
        GitBranchDto checkedOut = gitRepositoryService.checkoutBranch(localDir, "origin/main", false);

        assertThat(checkedOut.getName()).isEqualTo("main");
        assertThat(checkedOut.isCurrent()).isTrue();
        assertThat(checkedOut.getUpstreamBranch()).isEqualTo("origin/main");

        // Verify status and JGit repository configuration
        GitStatusResponse status = gitRepositoryService.getRepositoryStatus(localDir);
        assertThat(status.getBranch()).isEqualTo("main");
        assertThat(status.getUpstreamBranch()).isEqualTo("origin/main");

        try (Git git = Git.open(localDir.toFile())) {
            Repository repo = git.getRepository();
            BranchTrackingStatus tracking = BranchTrackingStatus.of(repo, "main");
            assertThat(tracking).isNotNull();
            assertThat(tracking.getRemoteTrackingBranch()).isEqualTo("refs/remotes/origin/main");
        }
    }

    @Test
    @DisplayName("Creating and switching to a local tracking branch from origin/master when no local master exists")
    void testCreateAndCheckoutTrackingBranchFromOriginMaster() throws Exception {
        // 1. Bare remote repository
        Path bareRemote = tempDir.resolve("bare-remote-master-" + UUID.randomUUID() + ".git");
        try (Git git = Git.init().setBare(true).setDirectory(bareRemote.toFile()).call()) {
            assertThat(git.getRepository().isBare()).isTrue();
        }

        // 2. Seed remote with 'master' branch
        Path seedDir = tempDir.resolve("seed-master-" + UUID.randomUUID());
        gitRepositoryService.initRepository(seedDir, "seed", "master");
        Files.writeString(seedDir.resolve("master.txt"), "master commit content\n");
        try (Git git = Git.open(seedDir.toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Initial remote commit on master").setAuthor("Dev", "dev@local").call();
        }
        gitRepositoryService.addRemote(seedDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.push(seedDir, "origin", "master", false, null, null);

        // 3. Consumer repo on 'main'
        Path localDir = tempDir.resolve("consumer-master-" + UUID.randomUUID());
        gitRepositoryService.initRepository(localDir, "consumer", "main");
        gitRepositoryService.addRemote(localDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.fetch(localDir, "origin", null, null);

        // 4. Checkout origin/master - should create local 'master' and configure tracking to origin/master
        GitBranchDto checkedOut = gitRepositoryService.checkoutBranch(localDir, "origin/master", false);

        assertThat(checkedOut.getName()).isEqualTo("master");
        assertThat(checkedOut.isCurrent()).isTrue();
        assertThat(checkedOut.getUpstreamBranch()).isEqualTo("origin/master");

        GitStatusResponse status = gitRepositoryService.getRepositoryStatus(localDir);
        assertThat(status.getBranch()).isEqualTo("master");
        assertThat(status.getUpstreamBranch()).isEqualTo("origin/master");
    }

    @Test
    @DisplayName("Switching to remote-tracking branch when corresponding local branch already exists switches and updates upstream")
    void testSwitchToRemoteTrackingWhenLocalAlreadyExists() throws Exception {
        // 1. Bare remote
        Path bareRemote = tempDir.resolve("bare-remote-" + UUID.randomUUID() + ".git");
        try (Git git = Git.init().setBare(true).setDirectory(bareRemote.toFile()).call()) {
            assertThat(git.getRepository().isBare()).isTrue();
        }

        // 2. Seed remote with 'feature-x'
        Path seedDir = tempDir.resolve("seed-" + UUID.randomUUID());
        gitRepositoryService.initRepository(seedDir, "seed", "main");
        gitRepositoryService.createBranch(seedDir, "feature-x", null);
        gitRepositoryService.checkoutBranch(seedDir, "feature-x", false);
        Files.writeString(seedDir.resolve("fx.txt"), "feature x\n");
        try (Git git = Git.open(seedDir.toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage("feat x").setAuthor("Dev", "dev@local").call();
        }
        gitRepositoryService.addRemote(seedDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.push(seedDir, "origin", "feature-x", false, null, null);

        // 3. Local consumer already has local 'feature-x' branch
        Path localDir = tempDir.resolve("consumer-" + UUID.randomUUID());
        gitRepositoryService.initRepository(localDir, "consumer", "main");
        gitRepositoryService.createBranch(localDir, "feature-x", null);
        gitRepositoryService.addRemote(localDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.fetch(localDir, "origin", null, null);

        // Checkout origin/feature-x
        GitBranchDto checkedOut = gitRepositoryService.checkoutBranch(localDir, "origin/feature-x", false);
        assertThat(checkedOut.getName()).isEqualTo("feature-x");
        assertThat(checkedOut.isCurrent()).isTrue();
        assertThat(checkedOut.getUpstreamBranch()).isEqualTo("origin/feature-x");
    }

    @Test
    @DisplayName("Missing or deleted remote-tracking references fail with descriptive error rather than NullPointerException")
    void testMissingRemoteReferenceFailsWithDescriptiveError() {
        Path projectPath = tempDir.resolve("proj-missing-ref-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "proj", "main");

        assertThatThrownBy(() -> gitRepositoryService.checkoutBranch(projectPath, "origin/non-existent-branch", false))
                .isInstanceOf(GitOperationException.class)
                .hasMessageContaining("does not exist in repository");

        assertThatThrownBy(() -> gitRepositoryService.checkoutBranch(projectPath, "random-ghost-branch", false))
                .isInstanceOf(GitOperationException.class)
                .hasMessageContaining("does not exist in repository");
    }

    @Test
    @DisplayName("Local branch naming collisions reject duplicate branch creation with GitConflictException")
    void testLocalBranchNamingCollisionProtection() {
        Path projectPath = tempDir.resolve("proj-collision-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "proj", "main");

        // 1. Creating local branch 'main' with startPoint when 'main' already exists
        assertThatThrownBy(() -> gitRepositoryService.checkoutBranch(projectPath, "main", true, "HEAD"))
                .isInstanceOf(GitConflictException.class)
                .hasMessage("A local branch named 'main' already exists.")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(projectPath.toString()));

        // 2. Direct branch creation collision
        assertThatThrownBy(() -> gitRepositoryService.createBranch(projectPath, "main", null))
                .isInstanceOf(GitConflictException.class)
                .hasMessage("A local branch named 'main' already exists.")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(projectPath.toString()));
    }

    @Test
    @DisplayName("Dirty working-tree protection prevents switching branches and never discards uncommitted modifications")
    void testDirtyWorkingTreeProtection() throws Exception {
        Path projectPath = tempDir.resolve("proj-dirty-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "proj", "main");

        // Seed a committed file on main
        Files.writeString(projectPath.resolve("tracked-file.txt"), "initial tracked content\n");
        try (Git git = Git.open(projectPath.toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Initial commit on main").call();
        }

        gitRepositoryService.createBranch(projectPath, "feature/clean", null);

        // Introduce both modified tracked file and new untracked file
        Files.writeString(projectPath.resolve("tracked-file.txt"), "uncommitted modified content\n");
        Files.writeString(projectPath.resolve("dirty-file.txt"), "uncommitted new content\n");

        // Attempting to switch must be rejected with GitConflictException
        assertThatThrownBy(() -> gitRepositoryService.checkoutBranch(projectPath, "feature/clean", false))
                .isInstanceOf(GitConflictException.class)
                .hasMessage("Cannot switch branches: working tree has uncommitted changes. Please commit or discard them before switching.")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(projectPath.toString()));

        // Verify uncommitted modifications in all files remain completely untouched
        assertThat(Files.readString(projectPath.resolve("tracked-file.txt"))).isEqualTo("uncommitted modified content\n");
        assertThat(Files.readString(projectPath.resolve("dirty-file.txt"))).isEqualTo("uncommitted new content\n");

        // Verify current branch remains main
        GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
        assertThat(status.getBranch()).isEqualTo("main");
        assertThat(status.isClean()).isFalse();
    }

    @Test
    @DisplayName("Branch listing excludes remote HEAD pointers and sets accurate isCurrent flags")
    void testBranchListExcludesRemoteHeadAndSetsCurrent() throws Exception {
        Path bareRemote = tempDir.resolve("bare-remote-head-" + UUID.randomUUID() + ".git");
        try (Git git = Git.init().setBare(true).setDirectory(bareRemote.toFile()).call()) {
            assertThat(git.getRepository().isBare()).isTrue();
        }

        Path localDir = tempDir.resolve("local-repo-" + UUID.randomUUID());
        gitRepositoryService.initRepository(localDir, "local", "main");
        gitRepositoryService.addRemote(localDir, "origin", bareRemote.toUri().toString());
        gitRepositoryService.push(localDir, "origin", "main", false, null, null);

        List<GitBranchDto> branches = gitRepositoryService.listBranches(localDir);

        // No branch ending in /HEAD
        assertThat(branches).noneMatch(b -> b.getName().endsWith("/HEAD"));

        // Only one local branch is marked isCurrent
        List<GitBranchDto> currentBranches = branches.stream().filter(GitBranchDto::isCurrent).toList();
        assertThat(currentBranches).hasSize(1);
        assertThat(currentBranches.get(0).getName()).isEqualTo("main");
    }

    @Test
    @DisplayName("Branch deletion safeguards prevent deleting protected branches or the currently checked-out branch")
    void testBranchDeletionSafeguards() {
        Path projectPath = tempDir.resolve("proj-delete-safeguards-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "proj", "main");
        gitRepositoryService.createBranch(projectPath, "feature/temp", null);

        // Cannot delete 'main'
        assertThatThrownBy(() -> gitRepositoryService.deleteBranch(projectPath, "main", true))
                .isInstanceOf(GitConflictException.class)
                .hasMessageContaining("Protected default branch 'main' cannot be deleted")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(projectPath.toString()));

        // Cannot delete 'master'
        assertThatThrownBy(() -> gitRepositoryService.deleteBranch(projectPath, "master", true))
                .isInstanceOf(GitConflictException.class)
                .hasMessageContaining("Protected default branch 'master' cannot be deleted")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(projectPath.toString()));

        // Switch to feature/temp
        gitRepositoryService.checkoutBranch(projectPath, "feature/temp", false);

        // Cannot delete currently checked-out branch
        assertThatThrownBy(() -> gitRepositoryService.deleteBranch(projectPath, "feature/temp", true))
                .isInstanceOf(GitConflictException.class)
                .hasMessageContaining("Cannot delete the currently checked-out branch 'feature/temp'")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(projectPath.toString()));

        // Switch back to main and delete un-checked-out feature branch
        gitRepositoryService.checkoutBranch(projectPath, "main", false);
        gitRepositoryService.deleteBranch(projectPath, "feature/temp", true);
        List<GitBranchDto> branches = gitRepositoryService.listBranches(projectPath);
        assertThat(branches).noneMatch(b -> b.getName().equals("feature/temp"));
    }
}

package com.openautomate.service;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.*;
import com.openautomate.dto.git.GitPushResponse;
import com.openautomate.dto.git.SaveGitCredentialsRequest;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectGitCredentialService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.FileSystemUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ProjectLifecycleSafeDeletionAndImportTest {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectImportService projectImportService;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private ProjectFilesystemService filesystemService;

    @Autowired
    private GitRepositoryService gitRepositoryService;

    @Autowired
    private ProjectGitCredentialService credentialService;

    @Autowired
    private OpenAutomateProperties properties;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @TempDir
    Path tempDir;

    private String originalDefaultWorkspace;
    private List<String> originalAllowedWorkspaces;
    private Path isolatedWorkspace;
    private com.openautomate.repository.entity.UserEntity ownerUser;

    @BeforeEach
    void setUp() throws Exception {
        registryService.clear();
        userRepository.deleteAll();

        ownerUser = new com.openautomate.repository.entity.UserEntity("owner@lifecycle.test", "hash", "Lifecycle Owner");
        ownerUser = userRepository.saveAndFlush(ownerUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        ownerUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        originalDefaultWorkspace = properties.getDefaultWorkspace();
        originalAllowedWorkspaces = properties.getAllowedWorkspaces();

        isolatedWorkspace = tempDir.resolve("workspace");
        Files.createDirectories(isolatedWorkspace);

        properties.setDefaultWorkspace(isolatedWorkspace.toString());
        properties.setAllowedWorkspaces(List.of(isolatedWorkspace.toString(), tempDir.toString()));
    }

    @AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        properties.setDefaultWorkspace(originalDefaultWorkspace);
        properties.setAllowedWorkspaces(originalAllowedWorkspaces);
        registryService.clear();
    }

    // ==========================================
    // Deletion Tests (1 - 14)
    // ==========================================

    @Test
    @DisplayName("1. Remove from OpenAutomate preserves all filesystem files and Git state")
    void test1_removeFromOpenAutomate_preservesFilesAndGit() throws Exception {
        CreateProjectRequest req = new CreateProjectRequest("ProjectKeepFiles", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Create an extra test file and uncommitted change
        Files.writeString(projectPath.resolve("custom_test.txt"), "Important Content");

        // Option A: Remove from OpenAutomate (deleteFromDisk = false)
        DeleteProjectRequest deleteReq = new DeleteProjectRequest(false);
        projectService.deleteProject(created.getId(), deleteReq);

        // Verify unregistration from database
        assertThat(registryService.findById(created.getId())).isEmpty();
        assertThat(projectService.listProjects()).isEmpty();

        // Verify filesystem and Git state are completely intact
        assertThat(Files.exists(projectPath)).isTrue();
        assertThat(Files.exists(projectPath.resolve(".git"))).isTrue();
        assertThat(Files.exists(projectPath.resolve("automate.yaml"))).isTrue();
        assertThat(Files.exists(projectPath.resolve("custom_test.txt"))).isTrue();
        assertThat(Files.readString(projectPath.resolve("custom_test.txt"))).isEqualTo("Important Content");
    }

    @Test
    @DisplayName("2. Delete Project from Disk removes directory and unregisters clean pushed repo")
    void test2_deleteFromDisk_cleanPushedRepo_succeeds() throws Exception {
        // Create a bare remote
        Path bareRemote = tempDir.resolve("remote2.git");
        Git.init().setBare(true).setDirectory(bareRemote.toFile()).call().close();

        CreateProjectRequest req = new CreateProjectRequest("CleanPushedProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Configure remote and push initial commit
        try (Git git = Git.open(projectPath.toFile())) {
            git.remoteAdd().setName("origin").setUri(new URIish(bareRemote.toUri().toString())).call();
            git.push().setRemote("origin").setRefSpecs(new org.eclipse.jgit.transport.RefSpec("refs/heads/main:refs/heads/main")).call();
            // Set upstream tracking
            org.eclipse.jgit.lib.StoredConfig config = git.getRepository().getConfig();
            config.setString("branch", "main", "remote", "origin");
            config.setString("branch", "main", "merge", "refs/heads/main");
            config.save();
        }

        ProjectDeletionCheckResponse check = projectService.checkDeletion(created.getId());
        assertThat(check.isGitRepo()).isTrue();
        assertThat(check.isHasUncommittedChanges()).isFalse();
        assertThat(check.isHasUnpushedCommits()).isFalse();
        assertThat(check.getPushStatus()).isEqualTo("PUSHED");

        // Delete from disk
        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        projectService.deleteProject(created.getId(), delReq);

        assertThat(Files.exists(projectPath)).isFalse();
        assertThat(registryService.findById(created.getId())).isEmpty();
    }

    @Test
    @DisplayName("3. Uncommitted changes trigger warning and block disk deletion without explicit confirmation")
    void test3_uncommittedChanges_blockedWithoutConfirmation() throws Exception {
        CreateProjectRequest req = new CreateProjectRequest("DirtyProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Create uncommitted file
        Files.writeString(projectPath.resolve("untracked.txt"), "Local unstaged work");

        ProjectDeletionCheckResponse check = projectService.checkDeletion(created.getId());
        assertThat(check.isHasUncommittedChanges()).isTrue();
        assertThat(check.getUncommittedFiles()).contains("untracked.txt");

        // Try deleting from disk without confirmDeleteUncommitted
        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setConfirmDeleteUncommitted(false);
        delReq.setConfirmDeleteUnpushed(true); // even if unpushed confirmed

        assertThatThrownBy(() -> projectService.deleteProject(created.getId(), delReq))
                .isInstanceOf(ProjectValidationException.class)
                .hasMessageContaining("uncommitted changes");

        // Project and files must remain untouched
        assertThat(Files.exists(projectPath)).isTrue();
        assertThat(registryService.findById(created.getId())).isPresent();

        // Now confirm uncommitted loss
        delReq.setConfirmDeleteUncommitted(true);
        projectService.deleteProject(created.getId(), delReq);

        assertThat(Files.exists(projectPath)).isFalse();
        assertThat(registryService.findById(created.getId())).isEmpty();
    }

    @Test
    @DisplayName("4. Local commits ahead of upstream trigger push-or-delete-without-push requirement")
    void test4_unpushedCommits_blockedWithoutExplicitAction() throws Exception {
        Path bareRemote = tempDir.resolve("remote4.git");
        Git.init().setBare(true).setDirectory(bareRemote.toFile()).call().close();

        CreateProjectRequest req = new CreateProjectRequest("UnpushedProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Set remote, push initial, then add a new local commit
        try (Git git = Git.open(projectPath.toFile())) {
            git.remoteAdd().setName("origin").setUri(new URIish(bareRemote.toUri().toString())).call();
            git.push().setRemote("origin").call();
            org.eclipse.jgit.lib.StoredConfig config = git.getRepository().getConfig();
            config.setString("branch", "main", "remote", "origin");
            config.setString("branch", "main", "merge", "refs/heads/main");
            config.save();

            // New commit
            Files.writeString(projectPath.resolve("new_feature.txt"), "code");
            git.add().addFilepattern("new_feature.txt").call();
            git.commit().setMessage("Local commit ahead").setAuthor("Dev", "dev@local").call();
        }

        ProjectDeletionCheckResponse check = projectService.checkDeletion(created.getId());
        assertThat(check.isHasUnpushedCommits()).isTrue();
        assertThat(check.getUnpushedCommitCount()).isEqualTo(1);
        assertThat(check.getPushStatus()).isEqualTo("UNPUSHED");
        assertThat(check.getUnpushedCommitSummary()).isNotEmpty();

        // Try deleting without pushBeforeDelete or confirmDeleteUnpushed
        DeleteProjectRequest reqNoChoice = new DeleteProjectRequest(true);
        assertThatThrownBy(() -> projectService.deleteProject(created.getId(), reqNoChoice))
                .isInstanceOf(ProjectValidationException.class)
                .hasMessageContaining("unpushed commits");

        // Directory and registry remain preserved
        assertThat(Files.exists(projectPath)).isTrue();
        assertThat(registryService.findById(created.getId())).isPresent();
    }

    @Test
    @DisplayName("5. Push Changes and Delete pushes local commits before deleting directory")
    void test5_pushChangesAndDelete_pushesAndDeletes() throws Exception {
        Path bareRemote = tempDir.resolve("remote5.git");
        Git.init().setBare(true).setDirectory(bareRemote.toFile()).call().close();

        CreateProjectRequest req = new CreateProjectRequest("PushAndDeleteProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        String localCommitSha;
        try (Git git = Git.open(projectPath.toFile())) {
            git.remoteAdd().setName("origin").setUri(new URIish(bareRemote.toUri().toString())).call();
            git.push().setRemote("origin").call();
            org.eclipse.jgit.lib.StoredConfig config = git.getRepository().getConfig();
            config.setString("branch", "main", "remote", "origin");
            config.setString("branch", "main", "merge", "refs/heads/main");
            config.save();

            Files.writeString(projectPath.resolve("feature.txt"), "push before delete");
            git.add().addFilepattern("feature.txt").call();
            localCommitSha = git.commit().setMessage("Pre-delete commit").setAuthor("Dev", "dev@local").call().getName();
        }

        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setPushBeforeDelete(true);

        projectService.deleteProject(created.getId(), delReq);

        // Verify local directory deleted & unregisters
        assertThat(Files.exists(projectPath)).isFalse();
        assertThat(registryService.findById(created.getId())).isEmpty();

        // Verify remote bare repository now contains the pushed commit!
        try (Git remoteGit = Git.open(bareRemote.toFile())) {
            ObjectId remoteHead = remoteGit.getRepository().resolve("refs/heads/main");
            assertThat(remoteHead).isNotNull();
            assertThat(remoteHead.getName()).isEqualTo(localCommitSha);
        }
    }

    @Test
    @DisplayName("6. Failed push prevents deletion and preserves project and registry")
    void test6_failedPush_abortsDeletionAndPreservesProject() throws Exception {
        CreateProjectRequest req = new CreateProjectRequest("PushFailProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Configure a non-existent or invalid remote
        try (Git git = Git.open(projectPath.toFile())) {
            git.remoteAdd().setName("origin").setUri(new URIish("https://invalid.example.com/nonexistent/repo.git")).call();
            org.eclipse.jgit.lib.StoredConfig config = git.getRepository().getConfig();
            config.setString("branch", "main", "remote", "origin");
            config.setString("branch", "main", "merge", "refs/heads/main");
            config.save();

            Files.writeString(projectPath.resolve("work.txt"), "data");
            git.add().addFilepattern("work.txt").call();
            git.commit().setMessage("Commit to fail push").setAuthor("Dev", "dev@local").call();
        }

        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setPushBeforeDelete(true);

        assertThatThrownBy(() -> projectService.deleteProject(created.getId(), delReq))
                .isInstanceOf(GitOperationException.class)
                .hasMessageContaining("Push failed");

        // Files and registration must be completely preserved!
        assertThat(Files.exists(projectPath)).isTrue();
        assertThat(registryService.findById(created.getId())).isPresent();
    }

    @Test
    @DisplayName("7. Safe handling of repository with no remote or unreachable remote")
    void test7_noRemoteOrUpstream_handledSafely() throws Exception {
        CreateProjectRequest req = new CreateProjectRequest("NoRemoteProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);

        ProjectDeletionCheckResponse check = projectService.checkDeletion(created.getId());
        assertThat(check.getPushStatus()).isEqualTo("NO_REMOTE");
        assertThat(check.isCanPush()).isFalse();

        // Calling disk delete without confirmDeleteUnpushed is blocked
        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setConfirmDeleteUnpushed(false);

        assertThatThrownBy(() -> projectService.deleteProject(created.getId(), delReq))
                .isInstanceOf(ProjectValidationException.class)
                .hasMessageContaining("reliably verified");

        // With confirmation, succeeds
        delReq.setConfirmDeleteUnpushed(true);
        projectService.deleteProject(created.getId(), delReq);
        assertThat(registryService.findById(created.getId())).isEmpty();
    }

    @Test
    @DisplayName("8. Delete Without Pushing deletes directory without pushing local commits")
    void test8_deleteWithoutPushing_neverPushes() throws Exception {
        Path bareRemote = tempDir.resolve("remote8.git");
        Git.init().setBare(true).setDirectory(bareRemote.toFile()).call().close();

        CreateProjectRequest req = new CreateProjectRequest("DeleteWithoutPushProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        String initialSha;
        try (Git git = Git.open(projectPath.toFile())) {
            git.remoteAdd().setName("origin").setUri(new URIish(bareRemote.toUri().toString())).call();
            git.push().setRemote("origin").call();
            org.eclipse.jgit.lib.StoredConfig config = git.getRepository().getConfig();
            config.setString("branch", "main", "remote", "origin");
            config.setString("branch", "main", "merge", "refs/heads/main");
            config.save();
            initialSha = git.getRepository().resolve(Constants.HEAD).getName();

            // Commit that will NOT be pushed
            Files.writeString(projectPath.resolve("unpushed.txt"), "lost commit");
            git.add().addFilepattern("unpushed.txt").call();
            git.commit().setMessage("Should never reach remote").setAuthor("Dev", "dev@local").call();
        }

        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setPushBeforeDelete(false);
        delReq.setConfirmDeleteUnpushed(true);

        projectService.deleteProject(created.getId(), delReq);

        assertThat(Files.exists(projectPath)).isFalse();
        assertThat(registryService.findById(created.getId())).isEmpty();

        // Remote must still have ONLY initialSha, not the unpushed commit
        try (Git remoteGit = Git.open(bareRemote.toFile())) {
            ObjectId remoteHead = remoteGit.getRepository().resolve("refs/heads/main");
            assertThat(remoteHead.getName()).isEqualTo(initialSha);
        }
    }

    @Test
    @DisplayName("9. Cancel leaves project, registry, and filesystem unchanged")
    void test9_cancel_leavesEverythingUnchanged() {
        CreateProjectRequest req = new CreateProjectRequest("CancelTestProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Client performs checkDeletion but takes no deletion action
        ProjectDeletionCheckResponse check = projectService.checkDeletion(created.getId());
        assertThat(check).isNotNull();

        // Project remains registered and on disk
        assertThat(Files.exists(projectPath)).isTrue();
        assertThat(registryService.findById(created.getId())).isPresent();
    }

    @Test
    @DisplayName("10. Non-Git projects can be deleted with confirmation")
    void test10_nonGitProject_canBeDeleted() throws Exception {
        Path nonGitDir = isolatedWorkspace.resolve("NonGitSuite");
        Files.createDirectories(nonGitDir);
        Files.writeString(nonGitDir.resolve("automate.yaml"), "version: '1.0'\nname: NonGitSuite\nprojectType: WEB\n");

        RegisterExistingProjectRequest regReq = new RegisterExistingProjectRequest(nonGitDir.toString(), "NonGitSuite", "non git test");
        ProjectSummaryResponse registered = projectImportService.registerExistingProject(regReq);

        ProjectDeletionCheckResponse check = projectService.checkDeletion(registered.getId());
        assertThat(check.isGitRepo()).isFalse();
        assertThat(check.getPushStatus()).isEqualTo("NOT_GIT");

        // Disk delete succeeds
        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        projectService.deleteProject(registered.getId(), delReq);

        assertThat(Files.exists(nonGitDir)).isFalse();
        assertThat(registryService.findById(registered.getId())).isEmpty();
    }

    @Test
    @DisplayName("11. Ignored runtime artifacts are deleted only on disk deletion and never auto-committed")
    void test11_ignoredRuntimeArtifacts_deletedOnDiskDeletionNeverCommitted() throws Exception {
        CreateProjectRequest req = new CreateProjectRequest("ArtifactProject", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);
        Path projectPath = Path.of(created.getPath());

        // Create ignored runtime artifact
        Path reportsDir = projectPath.resolve("reports");
        Files.createDirectories(reportsDir);
        Path ignoredLog = reportsDir.resolve("execution.log");
        Files.writeString(ignoredLog, "Log line 1");

        // Git status should show clean since reports/ is in .gitignore
        ProjectDeletionCheckResponse check = projectService.checkDeletion(created.getId());
        assertThat(check.isHasUncommittedChanges()).isFalse();

        // Verify git log has only initial commit, ignored file was not committed
        try (Git git = Git.open(projectPath.toFile())) {
            int commitCount = 0;
            for (var c : git.log().call()) commitCount++;
            assertThat(commitCount).isEqualTo(1);
        }

        // Delete from disk deletes the ignored artifact with directory
        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setConfirmDeleteUnpushed(true);
        projectService.deleteProject(created.getId(), delReq);
        assertThat(Files.exists(projectPath)).isFalse();
    }

    @Test
    @DisplayName("12. External centralized artifacts are not deleted when project is deleted")
    void test12_externalCentralizedArtifacts_notDeleted() throws Exception {
        Path externalArtifactsDir = tempDir.resolve("centralized_artifacts");
        Files.createDirectories(externalArtifactsDir);
        Path otherProjectFile = externalArtifactsDir.resolve("other_proj_artifact.png");
        Files.writeString(otherProjectFile, "PNG DATA");

        CreateProjectRequest req = new CreateProjectRequest("ProjA", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);

        // Delete ProjA
        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        delReq.setConfirmDeleteUnpushed(true);
        projectService.deleteProject(created.getId(), delReq);

        // External centralized artifacts root and files are untouched
        assertThat(Files.exists(externalArtifactsDir)).isTrue();
        assertThat(Files.exists(otherProjectFile)).isTrue();
    }

    @Test
    @DisplayName("13. Invalid paths, home directory, and path traversal escapes are rejected")
    void test13_invalidPathsAndEscapes_rejected() {
        // System root
        assertThatThrownBy(() -> filesystemService.validateProjectDirectoryForDeletion(Path.of("/")))
                .isInstanceOf(SecurityException.class);

        // User home
        Path home = Path.of(System.getProperty("user.home"));
        assertThatThrownBy(() -> filesystemService.validateProjectDirectoryForDeletion(home))
                .isInstanceOf(SecurityException.class);

        // Workspace root itself
        assertThatThrownBy(() -> filesystemService.validateProjectDirectoryForDeletion(isolatedWorkspace))
                .isInstanceOf(SecurityException.class);

        // Path outside workspace
        Path outside = tempDir.resolve("unauthorized_dir");
        assertThatThrownBy(() -> filesystemService.validateProjectDirectoryForDeletion(outside))
                .isInstanceOf(ProjectValidationException.class);
    }

    @Test
    @DisplayName("14. Filesystem deletion failure does not falsely unregister from database")
    void test14_filesystemDeletionFailure_leavesRegistryIntact() {
        CreateProjectRequest req = new CreateProjectRequest("FailDeleteProj", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(req);

        // Point to a non-existent directory on disk to simulate failure
        Project project = registryService.findById(created.getId()).get();
        FileSystemUtils.deleteRecursively(Path.of(project.getPath()).toFile());

        DeleteProjectRequest delReq = new DeleteProjectRequest(true);
        assertThatThrownBy(() -> projectService.deleteProject(created.getId(), delReq))
                .isInstanceOf(ProjectValidationException.class);

        // Registry entry remains intact
        assertThat(registryService.findById(created.getId())).isPresent();
    }

    // ==========================================
    // Import Tests (15 - 20)
    // ==========================================

    @Test
    @DisplayName("15. Local and remote HEAD with same SHA produces accurate MATCH status")
    void test15_importHeadComparison_match() throws Exception {
        Path bareRemote = tempDir.resolve("remote15.git");
        Git.init().setBare(true).setDirectory(bareRemote.toFile()).call().close();

        // Clone into local path
        Path localDir = isolatedWorkspace.resolve("LocalMatch");
        try (Git git = Git.init().setDirectory(localDir.toFile()).setInitialBranch("main").call()) {
            Files.writeString(localDir.resolve("README.md"), "# Test");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Initial").setAuthor("Dev", "dev@local").call();
            git.remoteAdd().setName("origin").setUri(new URIish(bareRemote.toUri().toString())).call();
            git.push().setRemote("origin").call();
        }

        GitHeadComparisonResult result = gitRepositoryService.compareRemoteAndLocalHead(
                localDir,
                bareRemote.toUri().toString(),
                "main",
                null,
                null
        );

        assertThat(result.getStatus()).isEqualTo("MATCH");
        assertThat(result.getLocalHeadSha()).isEqualTo(result.getRemoteHeadSha());
    }

    @Test
    @DisplayName("16. Local and remote HEAD with different SHAs produces DIFFER warning")
    void test16_importHeadComparison_differ() throws Exception {
        Path bareRemote = tempDir.resolve("remote16.git");
        Git.init().setBare(true).setDirectory(bareRemote.toFile()).call().close();

        Path localDir = isolatedWorkspace.resolve("LocalDiffer");
        try (Git git = Git.init().setDirectory(localDir.toFile()).setInitialBranch("main").call()) {
            Files.writeString(localDir.resolve("README.md"), "# Test");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Commit 1").setAuthor("Dev", "dev@local").call();
            git.remoteAdd().setName("origin").setUri(new URIish(bareRemote.toUri().toString())).call();
            git.push().setRemote("origin").call();

            // Local adds another commit without pushing
            Files.writeString(localDir.resolve("local_extra.txt"), "Extra");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Commit 2").setAuthor("Dev", "dev@local").call();
        }

        GitHeadComparisonResult result = gitRepositoryService.compareRemoteAndLocalHead(
                localDir,
                bareRemote.toUri().toString(),
                "main",
                null,
                null
        );

        assertThat(result.getStatus()).isEqualTo("DIFFER");
        assertThat(result.getLocalHeadSha()).isNotEqualTo(result.getRemoteHeadSha());
        assertThat(result.getMessage()).contains("different commits");
    }

    @Test
    @DisplayName("17. Missing or unreachable remote produces REMOTE_UNAVAILABLE without claiming match")
    void test17_importHeadComparison_remoteUnavailable() throws Exception {
        Path localDir = isolatedWorkspace.resolve("LocalRepo17");
        try (Git git = Git.init().setDirectory(localDir.toFile()).call()) {
            Files.writeString(localDir.resolve("file.txt"), "data");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Init").setAuthor("Dev", "dev@local").call();
        }

        GitHeadComparisonResult result = gitRepositoryService.compareRemoteAndLocalHead(
                localDir,
                "https://invalid.unreachable.example.com/notfound.git",
                "main",
                null,
                null
        );

        assertThat(result.getStatus()).isEqualTo("REMOTE_UNAVAILABLE");
        assertThat(result.getRemoteHeadSha()).isNull();
    }

    @Test
    @DisplayName("18. Reusing an existing project directory does not modify files, HEAD, or uncommitted changes")
    void test18_reuseExistingProject_preservesState() throws Exception {
        Path existingDir = isolatedWorkspace.resolve("ExistingLocal");
        String commitSha;
        try (Git git = Git.init().setDirectory(existingDir.toFile()).setInitialBranch("main").call()) {
            Files.writeString(existingDir.resolve("automate.yaml"), "version: '1.0'\nname: ExistingLocal\nprojectType: WEB\n");
            Files.writeString(existingDir.resolve("custom_code.txt"), "Untouched code");
            git.add().addFilepattern(".").call();
            commitSha = git.commit().setMessage("Seed").setAuthor("Dev", "dev@local").call().getName();

            // Add uncommitted change
            Files.writeString(existingDir.resolve("uncommitted.txt"), "Must be preserved");
        }

        GitImportRequest req = new GitImportRequest(
                "ExistingLocal",
                null,
                "https://example.com/repo.git",
                "main",
                null,
                null,
                false,
                true // reuseExisting
        );

        ProjectSummaryResponse imported = projectImportService.importFromGit(req);
        assertThat(imported).isNotNull();
        assertThat(imported.getName()).isEqualTo("ExistingLocal");

        // Verify working tree untouched
        assertThat(Files.readString(existingDir.resolve("custom_code.txt"))).isEqualTo("Untouched code");
        assertThat(Files.readString(existingDir.resolve("uncommitted.txt"))).isEqualTo("Must be preserved");

        // Verify HEAD commit unchanged
        try (Git git = Git.open(existingDir.toFile())) {
            assertThat(git.getRepository().resolve(Constants.HEAD).getName()).isEqualTo(commitSha);
        }
    }

    @Test
    @DisplayName("19. Normal Git and ZIP imports reject occupied destinations without deleting pre-existing files")
    void test19_occupiedDestination_rejectedWithoutDeleting() throws Exception {
        Path occupiedDir = isolatedWorkspace.resolve("OccupiedDir");
        Files.createDirectories(occupiedDir);
        Files.writeString(occupiedDir.resolve("user_precious_data.txt"), "DO NOT DELETE ME");

        // Git import without reuseExisting
        GitImportRequest gitReq = new GitImportRequest(
                "OccupiedDir",
                null,
                "https://example.com/repo.git",
                "main",
                null,
                null,
                false,
                false
        );

        assertThatThrownBy(() -> projectImportService.importFromGit(gitReq))
                .isInstanceOf(ProjectConflictException.class);

        // Pre-existing directory and file MUST still exist!
        assertThat(Files.exists(occupiedDir)).isTrue();
        assertThat(Files.exists(occupiedDir.resolve("user_precious_data.txt"))).isTrue();

        // ZIP import
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            ZipEntry entry = new ZipEntry("tests/test.yaml");
            zos.putNextEntry(entry);
            zos.write("name: test".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        MockMultipartFile zipFile = new MockMultipartFile("file", "test.zip", "application/zip", baos.toByteArray());

        assertThatThrownBy(() -> projectImportService.importFromZip(zipFile, "OccupiedDir", null))
                .isInstanceOf(ProjectConflictException.class);

        assertThat(Files.exists(occupiedDir)).isTrue();
        assertThat(Files.exists(occupiedDir.resolve("user_precious_data.txt"))).isTrue();
    }

    @Test
    @DisplayName("20. Existing-project registration preserves repository and avoids duplicate registration")
    void test20_existingProjectRegistration_validatesAndAvoidsDuplicate() throws Exception {
        Path existingDir = isolatedWorkspace.resolve("RegisterMe");
        Files.createDirectories(existingDir);
        Files.writeString(existingDir.resolve("automate.yaml"), "version: '1.0'\nname: RegisterMe\nprojectType: WEB\n");

        RegisterExistingProjectRequest req = new RegisterExistingProjectRequest(existingDir.toString(), "RegisterMe", "desc");
        ProjectSummaryResponse registered = projectImportService.registerExistingProject(req);

        assertThat(registered).isNotNull();
        assertThat(registered.getName()).isEqualTo("RegisterMe");
        assertThat(registryService.findById(registered.getId())).isPresent();

        // Duplicate registration must fail with conflict
        assertThatThrownBy(() -> projectImportService.registerExistingProject(req))
                .isInstanceOf(ProjectConflictException.class);
    }
}

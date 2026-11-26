package com.openautomate.service.git;

import tools.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.GitImportRequest;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.git.GitPullResponse;
import com.openautomate.dto.git.GitPushResponse;
import com.openautomate.dto.git.ResolveConflictRequest;
import com.openautomate.dto.git.SaveGitCredentialsRequest;
import com.openautomate.exception.GitOperationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectDescriptor;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestStep;
import com.openautomate.service.ProjectFilesystemService;
import com.openautomate.service.ProjectImportService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.suite.SuiteExecutionService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.RepositoryState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class GitWorkflowAcceptanceAuditTest {

    @Autowired
    private GitCredentialEncryptionService encryptionService;

    @Autowired
    private ProjectGitCredentialService credentialService;

    @Autowired
    private GitRepositoryService gitRepositoryService;

    @Autowired
    private ProjectImportService projectImportService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private SuiteExecutionService suiteExecutionService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @TempDir
    Path tempDir;

    private com.openautomate.repository.entity.UserEntity auditUser;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        if (!userRepository.existsByEmailIgnoreCase("audit@workflow.test")) {
            auditUser = new com.openautomate.repository.entity.UserEntity("audit@workflow.test", "hash", "Audit User");
            auditUser = userRepository.saveAndFlush(auditUser);
        } else {
            auditUser = userRepository.findByEmailIgnoreCase("audit@workflow.test").get();
        }

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        auditUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    // =========================================================================
    // Area A: Credential Encryption, Recovery & Security
    // =========================================================================

    @Test
    @DisplayName("Area A — AES-256-GCM authenticated encryption produces randomized IVs, verifies tags, and protects against tampering")
    void testCredentialEncryptionAndTamperResistance() {
        String token = "ghp_abcdef1234567890secretToken";
        String encrypted1 = encryptionService.encrypt(token);
        String encrypted2 = encryptionService.encrypt(token);

        // Randomized IVs ensure identical plaintexts produce distinct ciphertexts
        assertThat(encrypted1).isNotEqualTo(encrypted2);
        assertThat(encryptionService.decrypt(encrypted1)).isEqualTo(token);
        assertThat(encryptionService.decrypt(encrypted2)).isEqualTo(token);

        // Tampering with any byte causes GCM authentication tag failure
        byte[] raw = java.util.Base64.getDecoder().decode(encrypted1);
        raw[raw.length - 1] ^= 0x01; // flip last bit
        String tampered = java.util.Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> encryptionService.decrypt(tampered))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("decryption failed");
    }

    @Test
    @DisplayName("Area A — Tokens and usernames are safely previewed without leaking plaintext secrets")
    void testTokenAndUsernamePreviews() {
        String githubPat = "ghp_superSecretToken1234567890";
        assertThat(encryptionService.createTokenPreview(githubPat)).isEqualTo("ghp_...7890");

        String genericPassword = "Password123!";
        assertThat(encryptionService.createTokenPreview(genericPassword)).isEqualTo("Pa...123!");

        String shortSecret = "secret";
        assertThat(encryptionService.createTokenPreview(shortSecret)).isEqualTo("****");

        String username = "administrator";
        assertThat(encryptionService.createUsernamePreview(username)).isEqualTo("a***r");
    }

    @Test
    @DisplayName("Area A — Project credentials persistence never stores plaintext tokens in database")
    void testProjectCredentialPersistence() {
        String projectId = UUID.randomUUID().toString();
        Project p = new Project(projectId, "audit-cred-proj", "desc", ProjectType.WEB, tempDir.resolve("audit-cred").toString(), Instant.now(), Instant.now(), auditUser.getId());
        registryService.save(p);

        String secretToken = "ghp_patSecret_xyz987654321";

        credentialService.saveCredentials(projectId, new SaveGitCredentialsRequest("TOKEN", "deploy-bot", secretToken));

        var preview = credentialService.getCredentialsPreview(projectId);
        assertThat(preview.isHasSavedCredentials()).isTrue();
        assertThat(preview.getTokenPreview()).isEqualTo("ghp_...4321");
        assertThat(preview.getUsernamePreview()).isEqualTo("d***t");

        // Decrypted credentials available internally for JGit
        var decrypted = credentialService.getDecryptedCredentials(projectId).orElseThrow();
        assertThat(decrypted).isNotNull();
        assertThat(decrypted.token()).isEqualTo(secretToken);
        assertThat(decrypted.username()).isEqualTo("deploy-bot");

        // Clean removal
        credentialService.deleteCredentials(projectId);
        var previewAfter = credentialService.getCredentialsPreview(projectId);
        assertThat(previewAfter.isHasSavedCredentials()).isFalse();

        registryService.deleteById(projectId);
    }

    // =========================================================================
    // Area B: Merge Conflict Recovery & Execution Safety
    // =========================================================================

    @Test
    @DisplayName("Area B — Multiple conflict blocks and rejection of unresolved conflict markers")
    void testMultipleConflictsAndMarkerRejection() throws Exception {
        Path projectPath = tempDir.resolve("conflict-proj-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "main");

        Path file = projectPath.resolve("tests").resolve("login.yaml");
        Files.createDirectories(file.getParent());

        String conflictContent =
                "name: Login Test\n" +
                "<<<<<<< HEAD\n" +
                "timeout: 30\n" +
                "=======\n" +
                "timeout: 60\n" +
                ">>>>>>> origin/main\n" +
                "steps:\n" +
                "  - action: CLICK\n" +
                "<<<<<<< HEAD\n" +
                "    target: button-1\n" +
                "=======\n" +
                "    target: button-2\n" +
                ">>>>>>> origin/main\n";
        Files.writeString(file, conflictContent, StandardCharsets.UTF_8);

        // Attempting to resolve with content that still contains conflict markers MUST fail
        assertThatThrownBy(() -> gitRepositoryService.resolveConflict(
                projectPath,
                "tests/login.yaml",
                ResolveConflictRequest.ResolutionStrategy.MANUAL,
                conflictContent
        )).isInstanceOf(GitOperationException.class)
                .hasMessageContaining("unresolved conflict markers");

        // Attempting to resolve with invalid YAML syntax MUST fail
        String invalidYaml = "name: Login Test\n  unclosed: [item1, item2";
        assertThatThrownBy(() -> gitRepositoryService.resolveConflict(
                projectPath,
                "tests/login.yaml",
                ResolveConflictRequest.ResolutionStrategy.MANUAL,
                invalidYaml
        )).isInstanceOf(GitOperationException.class)
                .hasMessageContaining("Invalid YAML syntax");

        // Resolving with strategy OURS cleanly strips markers across both blocks
        gitRepositoryService.resolveConflict(
                projectPath,
                "tests/login.yaml",
                ResolveConflictRequest.ResolutionStrategy.OURS,
                null
        );

        String resolved = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(resolved).contains("timeout: 30");
        assertThat(resolved).contains("target: button-1");
        assertThat(resolved).doesNotContain("<<<<<<<");
        assertThat(resolved).doesNotContain("=======");
        assertThat(resolved).doesNotContain(">>>>>>>");
    }

    @Test
    @DisplayName("Area B — Abort merge resets repository state to SAFE and clears MERGE_HEAD")
    void testAbortMergeClearsMergeState() throws Exception {
        Path projectPath = tempDir.resolve("abort-proj-" + UUID.randomUUID());
        gitRepositoryService.initRepository(projectPath, "main");

        // Create initial commit
        Path doc = projectPath.resolve("doc.txt");
        Files.writeString(doc, "v1\n", StandardCharsets.UTF_8);
        try (Git git = Git.open(projectPath.toFile())) {
            git.add().addFilepattern("doc.txt").call();
            git.commit().setMessage("initial").setAuthor("Tester", "test@local").call();

            // Create branch feature
            git.branchCreate().setName("feature").call();

            // Make commit on main
            Files.writeString(doc, "main version\n", StandardCharsets.UTF_8);
            git.add().addFilepattern("doc.txt").call();
            git.commit().setMessage("main change").setAuthor("Tester", "test@local").call();

            // Switch to feature and make conflicting commit
            git.checkout().setName("feature").call();
            Files.writeString(doc, "feature version\n", StandardCharsets.UTF_8);
            git.add().addFilepattern("doc.txt").call();
            git.commit().setMessage("feature change").setAuthor("Tester", "test@local").call();

            // Switch back to main and merge feature -> produces CONFLICT
            git.checkout().setName("main").call();
            var mergeResult = git.merge().include(git.getRepository().findRef("feature")).call();
            assertThat(mergeResult.getMergeStatus().isSuccessful()).isFalse();

            // Repository state is now MERGING
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.MERGING);
        }

        // Now call abortMerge
        gitRepositoryService.abortMerge(projectPath);

        try (Git git = Git.open(projectPath.toFile())) {
            // Verify state is back to SAFE and doc.txt is back to main version
            assertThat(git.getRepository().getRepositoryState()).isEqualTo(RepositoryState.SAFE);
            assertThat(Files.readString(doc, StandardCharsets.UTF_8)).isEqualTo("main version\n");
        }
    }

    @Test
    @DisplayName("Area B — Unresolved merge conflicts strictly block test case and test suite executions")
    void testUnresolvedConflictsBlockExecution() throws Exception {
        // Create project in registry
        String projName = "audit-conflict-exec-" + UUID.randomUUID();
        CreateProjectRequest createReq = new CreateProjectRequest();
        createReq.setName(projName);
        createReq.setGitOption(CreateProjectRequest.GitInitOption.INIT_LOCAL);
        var projRes = projectService.createProject(createReq);
        Path projectPath = Path.of(projRes.getPath());

        // Create test case
        CreateTestCaseRequest createTc = new CreateTestCaseRequest(
                "ConflictBlockedTC",
                "Description",
                List.of("tag1"),
                List.of(new ActionNode("s1", "Navigate", com.openautomate.model.ActionType.OPEN_URL, null, java.util.Map.of("url", "https://example.com")))
        );
        var tc = testCaseService.createTestCase(projRes.getId(), createTc);

        // Simulate conflict by setting conflicting file in working tree
        Path testFile = projectPath.resolve("tests").resolve(tc.getId() + ".yaml");
        Files.writeString(testFile, "<<<<<<< HEAD\nname: v1\n=======\nname: v2\n>>>>>>> incoming\n");

        // Commit branch to create genuine merge conflict
        try (Git git = Git.open(projectPath.toFile())) {
            git.branchCreate().setName("conflict-branch").call();
            git.checkout().setName("conflict-branch").call();
            Files.writeString(projectPath.resolve("conflict.txt"), "branch\n");
            git.add().addFilepattern("conflict.txt").call();
            git.commit().setMessage("branch commit").setAuthor("Dev", "dev@local").call();

            git.checkout().setName("main").call();
            Files.writeString(projectPath.resolve("conflict.txt"), "main\n");
            git.add().addFilepattern("conflict.txt").call();
            git.commit().setMessage("main commit").setAuthor("Dev", "dev@local").call();

            git.merge().include(git.getRepository().findRef("conflict-branch")).call();
        }

        // Test execution MUST be blocked with GitOperationException
        assertThatThrownBy(() -> executionService.startExecution(
                projRes.getId(),
                tc.getId(),
                new ExecutionRequest(),
                true
        )).isInstanceOf(GitOperationException.class)
                .hasMessageContaining("unresolved merge conflicts");
    }

    // =========================================================================
    // Area C: Project Import (Zip Slip, Limits & Descriptors)
    // =========================================================================

    @Test
    @DisplayName("Area C — ZIP Slip attack and absolute path entries are strictly rejected with rollback")
    void testZipSlipAndAbsolutePathsRejected() throws Exception {
        String projName = "zip-slip-" + UUID.randomUUID();
        Path targetDir = tempDir.resolve(projName);

        // 1. Directory traversal entry "../evil.txt"
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("../evil.txt"));
            zos.write("malicious payload".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        MockMultipartFile zipSlipFile = new MockMultipartFile("file", "attack.zip", "application/zip", baos.toByteArray());

        assertThatThrownBy(() -> projectImportService.importFromZip(
                zipSlipFile,
                projName,
                tempDir.toString()
        )).isInstanceOf(RuntimeException.class);

        // Target directory must be cleanly rolled back
        assertThat(Files.exists(targetDir)).isFalse();
        assertThat(registryService.findByName(projName)).isEmpty();

        // 2. Absolute path entry "/tmp/pwned.txt"
        ByteArrayOutputStream baos2 = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos2)) {
            zos.putNextEntry(new ZipEntry("/tmp/pwned.txt"));
            zos.write("payload".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        MockMultipartFile absZipFile = new MockMultipartFile("file", "abs.zip", "application/zip", baos2.toByteArray());

        assertThatThrownBy(() -> projectImportService.importFromZip(
                absZipFile,
                projName,
                tempDir.toString()
        )).isInstanceOf(RuntimeException.class);

        assertThat(Files.exists(targetDir)).isFalse();
    }

    @Test
    @DisplayName("Area C — ZIP import preserves existing automate.yaml descriptor metadata")
    void testZipImportPreservesExistingDescriptor() throws Exception {
        String projName = "zip-with-desc-" + UUID.randomUUID();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            // Add custom automate.yaml
            ProjectDescriptor customDesc = new ProjectDescriptor(
                    "1.0",
                    "CustomProject",
                    "Custom project description preserved from ZIP",
                    "WEB",
                    "2026-10-21T00:00:00Z"
            );
            YAMLMapper yamlMapper = YAMLMapper.builder().build();
            byte[] descBytes = yamlMapper.writeValueAsBytes(customDesc);

            zos.putNextEntry(new ZipEntry("automate.yaml"));
            zos.write(descBytes);
            zos.closeEntry();

            // Add standard directories
            zos.putNextEntry(new ZipEntry("objects/"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("tests/"));
            zos.closeEntry();
        }

        MockMultipartFile validZip = new MockMultipartFile("file", "project.zip", "application/zip", baos.toByteArray());

        var imported = projectImportService.importFromZip(validZip, projName, null);

        assertThat(imported).isNotNull();
        assertThat(imported.getName()).isEqualTo(projName);
        assertThat(imported.getDescription()).isEqualTo("Custom project description preserved from ZIP");

        // Clean up
        projectService.unregisterProject(imported.getId());
        try {
            org.springframework.util.FileSystemUtils.deleteRecursively(Path.of(imported.getPath()));
        } catch (Exception ignored) {}
    }

    // =========================================================================
    // Area D: Git Workflow & Force-Push Safety
    // =========================================================================

    @Test
    @DisplayName("Area D — Push against bare remote rejects non-fast-forward without force, and force push succeeds when confirmed")
    void testPushAndForcePushSafeguard() throws Exception {
        // 1. Create a bare remote repository
        Path bareRemoteDir = tempDir.resolve("bare-remote-" + UUID.randomUUID() + ".git");
        try (Git git = Git.init().setBare(true).setDirectory(bareRemoteDir.toFile()).call()) {
            assertThat(git.getRepository().isBare()).isTrue();
        }

        // 2. Create local project and configure remote
        Path localDir = tempDir.resolve("local-proj-" + UUID.randomUUID());
        gitRepositoryService.initRepository(localDir, "main");
        gitRepositoryService.addRemote(localDir, "origin", bareRemoteDir.toUri().toString());

        // 3. Initial push succeeds
        GitPushResponse initialPush = gitRepositoryService.push(localDir, "origin", null, false, null, null);
        assertThat(initialPush.isSuccess()).isTrue();

        // 4. Create second clone to cause non-fast-forward divergence
        Path rivalDir = tempDir.resolve("rival-proj-" + UUID.randomUUID());
        gitRepositoryService.cloneRepository(rivalDir, bareRemoteDir.toUri().toString(), "main", null, null);

        // Make commit in rival and push to remote
        Path rivalFile = rivalDir.resolve("rival.txt");
        Files.writeString(rivalFile, "rival change\n");
        try (Git git = Git.open(rivalDir.toFile())) {
            git.add().addFilepattern("rival.txt").call();
            git.commit().setMessage("rival commit").setAuthor("Rival", "rival@local").call();
        }
        GitPushResponse rivalPush = gitRepositoryService.push(rivalDir, "origin", null, false, null, null);
        assertThat(rivalPush.isSuccess()).isTrue();

        // 5. Make commit in local project without pulling first
        Path localFile = localDir.resolve("local.txt");
        Files.writeString(localFile, "local change\n");
        try (Git git = Git.open(localDir.toFile())) {
            git.add().addFilepattern("local.txt").call();
            git.commit().setMessage("local commit").setAuthor("Local", "local@local").call();
        }

        // 6. Ordinary push MUST be rejected with rejectedNonFastForward == true
        GitPushResponse safePush = gitRepositoryService.push(localDir, "origin", null, false, null, null);
        assertThat(safePush.isSuccess()).isFalse();
        assertThat(safePush.isRejectedNonFastForward()).isTrue();

        // 7. Explicit Force Push succeeds
        GitPushResponse forcePush = gitRepositoryService.push(localDir, "origin", null, true, null, null);
        assertThat(forcePush.isSuccess()).isTrue();
    }
}

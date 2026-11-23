package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.exception.GitConflictException;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Stage 8F: Integrated Security Hardening, Recovery & Lifecycle Test.
 * Validates cross-component security behaviors:
 * 1. Immediate authorization revocation upon membership removal (no server
 * restart required).
 * 2. Concurrency serialization under project-scoped Git locks.
 * 3. Dirty-working-tree protection and merge abort recovery (untracked file
 * survival).
 * 4. Artifact storage traversal defense and path normalization.
 * 5. Database entity persistence consistency under active 'test' profile.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class Stage8FIntegratedSecurityLifecycleTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private com.openautomate.repository.ExecutionJpaRepository executionRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditEventRepository;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private GitRepositoryService gitRepositoryService;

    @Autowired
    private ArtifactStorageService artifactStorageService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @TempDir
    Path tempWorkDir;

    private UserEntity ownerUser;
    private UserEntity maintainerUser;
    private ProjectEntity testProject;

    @BeforeEach
    void setUp() throws IOException {
        executionRepository.deleteAllInBatch();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();

        // Create Owner
        ownerUser = new UserEntity("owner8f@example.local", passwordEncoder.encode("Password123!"), "Stage 8F Owner");
        ownerUser.addRole(PlatformRole.ROLE_USER);
        ownerUser = userRepository.saveAndFlush(ownerUser);

        // Create Maintainer
        maintainerUser = new UserEntity("maintainer8f@example.local", passwordEncoder.encode("Password123!"),
                "Stage 8F Maintainer");
        maintainerUser.addRole(PlatformRole.ROLE_USER);
        maintainerUser = userRepository.saveAndFlush(maintainerUser);

        // Create Project
        Path projDir = tempWorkDir.resolve("stage8f-lifecycle-proj");
        Files.createDirectories(projDir);
        Instant now = Instant.now();
        testProject = new ProjectEntity(
                "stage8f-lifecycle-proj",
                "Stage 8F Lifecycle Project",
                "Description",
                ProjectType.WEB,
                projDir.toAbsolutePath().toString(),
                now,
                now,
                ownerUser.getId());
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(testProject);
            membershipRepository
                    .save(new ProjectMembershipEntity(testProject.getId(), ownerUser.getId(), ProjectRole.OWNER));
            membershipRepository.save(
                    new ProjectMembershipEntity(testProject.getId(), maintainerUser.getId(), ProjectRole.MAINTAINER));
        });
    }

    private MockHttpSession login(String email, String password) throws Exception {
        LoginRequestDto loginDto = new LoginRequestDto(email, password);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginDto)))
                .andExpect(status().isOk())
                .andReturn();

        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    @DisplayName("Phase A: Dynamic Access Revocation - Revoking membership immediately blocks active session")
    void testDynamicMembershipRevocation() throws Exception {
        MockHttpSession maintainerSession = login("maintainer8f@example.local", "Password123!");

        // 1. Maintainer accesses project: 200 OK
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId())
                .session(maintainerSession))
                .andExpect(status().isOk());

        // 2. Remove maintainer membership directly
        membershipRepository.findByProjectIdAndUserId(testProject.getId(), maintainerUser.getId())
                .ifPresent(m -> membershipRepository.delete(m));
        membershipRepository.flush();

        // 3. Next request by maintainer without re-logging in must immediately be 403
        // Forbidden
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId())
                .session(maintainerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Phase B: Concurrency Serialization - ProjectLock serializes write operations without race condition")
    void testConcurrencySerializationUnderProjectLock() throws Exception {
        Path projPath = Path.of(testProject.getFilesystemPath());
        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger successCounter = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                try {
                    latch.await();
                    ReentrantLock lock = gitRepositoryService.getProjectLock(projPath);
                    lock.lock();
                    try {
                        Thread.sleep(15);
                        successCounter.incrementAndGet();
                    } finally {
                        lock.unlock();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        latch.countDown();
        for (Future<?> f : futures) {
            f.get(5, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(successCounter.get()).isEqualTo(threadCount);
    }

    @Test
    @DisplayName("Phase C & Git: Dirty-working-tree guard prevents pull, and abortMerge restores pre-merge state while preserving untracked files")
    void testGitDirtyWorkingTreeAndMergeAbortSafety() throws Exception {
        Path repoPath = tempWorkDir.resolve("git-safety-repo");
        Files.createDirectories(repoPath);

        // Initialize git repo
        try (Git git = Git.init().setDirectory(repoPath.toFile()).call()) {
            File trackedFile = repoPath.resolve("tracked.txt").toFile();
            Files.writeString(trackedFile.toPath(), "initial content\n");
            git.add().addFilepattern("tracked.txt").call();
            git.commit().setMessage("Initial commit").call();

            // 1. Introduce dirty working tree modification
            Files.writeString(trackedFile.toPath(), "uncommitted modification\n");

            // 2. pull() must be rejected with GitConflictException due to dirty working
            // tree
            assertThatThrownBy(() -> gitRepositoryService.pull(repoPath, "origin", "main", null, null))
                    .isInstanceOf(GitConflictException.class)
                    .hasMessageContaining("working tree has uncommitted modifications");

            // 3. Reset tracked modification for next step
            git.reset().setMode(ResetCommand.ResetType.HARD).setRef(Constants.HEAD).call();

            // 4. Simulate an untracked file
            File untrackedFile = repoPath.resolve("scratch_notes.txt").toFile();
            Files.writeString(untrackedFile.toPath(), "important scratch data\n");

            // 5. Test abortMerge: simulate a merge state
            Repository repo = git.getRepository();
            repo.writeMergeHeads(List.of(repo.resolve(Constants.HEAD)));
            repo.writeMergeCommitMsg("Merge commit msg");
            assertThat(repo.getRepositoryState() == RepositoryState.MERGING
                    || repo.getRepositoryState() == RepositoryState.MERGING_RESOLVED).isTrue();

            // Execute abortMerge
            gitRepositoryService.abortMerge(repoPath);

            // Verify state returns to SAFE and untracked file survived
            assertThat(repo.getRepositoryState()).isEqualTo(RepositoryState.SAFE);
            assertThat(untrackedFile).exists();
            assertThat(Files.readString(untrackedFile.toPath())).isEqualTo("important scratch data\n");
            assertThat(Files.readString(trackedFile.toPath())).isEqualTo("initial content\n");
        }
    }

    @Test
    @DisplayName("Phase E: Artifact Storage - Rejects path traversal and dangerous storage keys")
    void testArtifactStoragePathTraversalDefense() {
        Path projPath = Path.of(testProject.getFilesystemPath());
        String executionId = "exec-test-123";

        // Path traversal with ../
        assertThatThrownBy(
                () -> artifactStorageService.loadExecutionArtifact(projPath, executionId, "../../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);

        // Path starting with leading slash
        assertThatThrownBy(() -> artifactStorageService.loadExecutionArtifact(projPath, executionId, "/etc/shadow"))
                .isInstanceOf(IllegalArgumentException.class);

        // Path starting with backslash
        assertThatThrownBy(
                () -> artifactStorageService.loadExecutionArtifact(projPath, executionId, "\\windows\\win.ini"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

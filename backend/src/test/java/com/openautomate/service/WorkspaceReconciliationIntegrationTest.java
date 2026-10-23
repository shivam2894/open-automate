package com.openautomate.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.model.ProjectType;
import com.openautomate.model.WorkspaceCreationLease;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.WorkspaceReconciliationService.OrphanedDirectoryInfo;
import com.openautomate.service.WorkspaceReconciliationService.QuarantineResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileSystemUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class WorkspaceReconciliationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WorkspaceReconciliationService reconciliationService;

    @Autowired
    private ProjectFilesystemService filesystemService;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private Path workspaceRoot;
    private UserEntity adminUser;
    private UserEntity regularUser;

    @BeforeEach
    void setUp() throws Exception {
        auditRepository.deleteAll();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();

        workspaceRoot = filesystemService.getDefaultWorkspacePath();
        if (!Files.exists(workspaceRoot)) {
            Files.createDirectories(workspaceRoot);
        }

        // Clean out any pre-existing test directories in workspaceRoot
        cleanWorkspaceRoot();

        // Create Admin user
        adminUser = new UserEntity("admin@recon-test.local", passwordEncoder.encode("AdminPass123!"), "Admin Recon");
        adminUser.addRole(PlatformRole.ROLE_ADMIN);
        adminUser.addRole(PlatformRole.ROLE_USER);
        adminUser.setStatus(UserStatus.ACTIVE);
        adminUser = userRepository.saveAndFlush(adminUser);

        // Create Regular user
        regularUser = new UserEntity("user@recon-test.local", passwordEncoder.encode("UserPass123!"), "User Recon");
        regularUser.addRole(PlatformRole.ROLE_USER);
        regularUser.setStatus(UserStatus.ACTIVE);
        regularUser = userRepository.saveAndFlush(regularUser);
    }

    @AfterEach
    void tearDown() {
        cleanWorkspaceRoot();
    }

    private void cleanWorkspaceRoot() {
        try {
            if (Files.exists(workspaceRoot)) {
                try (var stream = Files.list(workspaceRoot)) {
                    for (Path p : stream.toList()) {
                        FileSystemUtils.deleteRecursively(p);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private MockHttpSession loginAs(String email, String password) throws Exception {
        LoginRequestDto req = new LoginRequestDto(email, password);
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) res.getRequest().getSession();
    }

    @Test
    @DisplayName("RECON-01: In-flight project creation with active lease is immune and skipped by scan and quarantine")
    void testRecon01_activeLeaseSkippedByScanAndQuarantine() throws IOException {
        String dirName = "active-lease-dir";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);

        // Active lease valid for 5 minutes
        WorkspaceCreationLease lease = new WorkspaceCreationLease(
                UUID.randomUUID(),
                dirName,
                adminUser.getId(),
                Instant.now(),
                Instant.now().plus(5, ChronoUnit.MINUTES),
                WorkspaceCreationLease.STATUS_INITIALIZING
        );
        objectMapper.writeValue(candidate.resolve(WorkspaceCreationLease.LEASE_FILENAME).toFile(), lease);

        // 1. Scan must skip active lease
        List<OrphanedDirectoryInfo> orphans = reconciliationService.scanOrphanedDirectories();
        assertThat(orphans.stream().anyMatch(o -> o.dirName().equals(dirName))).isFalse();

        // 2. Quarantine attempt must abort with ABORTED_ACTIVE_LEASE
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        assertThat(result.status()).isEqualTo("ABORTED_ACTIVE_LEASE");
        assertThat(Files.exists(candidate)).isTrue();
    }

    @Test
    @DisplayName("RECON-02: Expired creation lease is classified and quarantined atomically with audit event")
    void testRecon02_expiredLeaseQuarantined() throws IOException {
        String dirName = "expired-lease-dir";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);

        // Expired lease (expired 10 minutes ago)
        WorkspaceCreationLease lease = new WorkspaceCreationLease(
                UUID.randomUUID(),
                dirName,
                adminUser.getId(),
                Instant.now().minus(15, ChronoUnit.MINUTES),
                Instant.now().minus(10, ChronoUnit.MINUTES),
                WorkspaceCreationLease.STATUS_INITIALIZING
        );
        objectMapper.writeValue(candidate.resolve(WorkspaceCreationLease.LEASE_FILENAME).toFile(), lease);

        // 1. Scan must detect expired lease orphan
        List<OrphanedDirectoryInfo> orphans = reconciliationService.scanOrphanedDirectories();
        assertThat(orphans).hasSize(1);
        OrphanedDirectoryInfo orphan = orphans.get(0);
        assertThat(orphan.dirName()).isEqualTo(dirName);
        assertThat(orphan.hasLease()).isTrue();
        assertThat(orphan.leaseExpired()).isTrue();
        assertThat(orphan.classification()).isEqualTo("ORPHAN_TEMPLATE_ONLY");

        // 2. Quarantine moves to .quarantine
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        assertThat(result.status()).isEqualTo("QUARANTINED");
        assertThat(Files.exists(candidate)).isFalse();

        Path quarantinedPath = Path.of(result.quarantinedPath());
        assertThat(Files.exists(quarantinedPath)).isTrue();
        assertThat(quarantinedPath.getParent().getFileName().toString()).isEqualTo(".quarantine");

        // 3. Security audit event recorded
        assertThat(auditRepository.findAll().stream()
                .anyMatch(a -> "ORPHANED_WORKSPACE_QUARANTINED".equals(a.getEventType()))).isTrue();
    }

    @Test
    @DisplayName("RECON-03: Committed project immunity protects project from quarantine even if dangling lease remains")
    void testRecon03_committedProjectImmunity() throws IOException {
        String dirName = "committed-proj";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);

        // Place dangling lease inside committed project folder
        WorkspaceCreationLease danglingLease = new WorkspaceCreationLease(
                UUID.randomUUID(),
                dirName,
                adminUser.getId(),
                Instant.now().minus(10, ChronoUnit.MINUTES),
                Instant.now().minus(5, ChronoUnit.MINUTES),
                WorkspaceCreationLease.STATUS_INITIALIZING
        );
        Path leaseFile = candidate.resolve(WorkspaceCreationLease.LEASE_FILENAME);
        objectMapper.writeValue(leaseFile.toFile(), danglingLease);

        // Commit project in database
        String realPath = candidate.toRealPath().toString();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            ProjectEntity p = new ProjectEntity(
                    dirName,
                    "Committed Proj",
                    "Desc",
                    ProjectType.WEB,
                    realPath,
                    Instant.now(),
                    Instant.now(),
                    adminUser.getId()
            );
            projectRepository.save(p);
            membershipRepository.save(new ProjectMembershipEntity(p.getId(), adminUser.getId(), ProjectRole.OWNER));
        });

        // 1. Scan skips committed project and cleans dangling lease
        List<OrphanedDirectoryInfo> orphans = reconciliationService.scanOrphanedDirectories();
        assertThat(orphans.stream().anyMatch(o -> o.dirName().equals(dirName))).isFalse();
        assertThat(Files.exists(leaseFile)).isFalse();

        // 2. Quarantine attempt aborts with ABORTED_COMMITTED
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        assertThat(result.status()).isEqualTo("ABORTED_COMMITTED");
        assertThat(Files.exists(candidate)).isTrue();
    }

    @Test
    @DisplayName("RECON-04: Path traversal and symbolic link attempts are strictly rejected")
    void testRecon04_pathTraversalAndSymlinkRejection() throws IOException {
        // 1. Path traversal directory names throw IllegalArgumentException
        assertThatThrownBy(() -> reconciliationService.quarantineOrphanedDirectory("../escape"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> reconciliationService.quarantineOrphanedDirectory("escape/nested"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> reconciliationService.quarantineOrphanedDirectory("..\\escape"))
                .isInstanceOf(IllegalArgumentException.class);

        // 2. Symbolic links throw SecurityException
        Path realDir = Files.createTempDirectory("oa-symlink-target-");
        realDir.toFile().deleteOnExit();

        Path symlink = workspaceRoot.resolve("symlink-orphan");
        try {
            Files.createSymbolicLink(symlink, realDir);
            assertThatThrownBy(() -> reconciliationService.quarantineOrphanedDirectory("symlink-orphan"))
                    .isInstanceOf(SecurityException.class);
        } finally {
            Files.deleteIfExists(symlink);
        }
    }

    @Test
    @DisplayName("RECON-05: Purge permanently deletes quarantined directory")
    void testRecon05_purgeQuarantinedDirectory() throws IOException {
        String dirName = "purge-test-orphan";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);

        // Quarantine it
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        assertThat(result.status()).isEqualTo("QUARANTINED");

        Path quarantinedPath = Path.of(result.quarantinedPath());
        String quarantineId = quarantinedPath.getFileName().toString();
        assertThat(Files.exists(quarantinedPath)).isTrue();

        // Purge it
        reconciliationService.purgeQuarantinedDirectory(quarantineId);
        assertThat(Files.exists(quarantinedPath)).isFalse();
    }

    @Test
    @DisplayName("RECON-06: Admin maintenance endpoints enforce ROLE_ADMIN authorization")
    void testRecon06_adminMaintenanceEndpointsSecurity() throws Exception {
        // Regular user without ROLE_ADMIN is forbidden (403)
        MockHttpSession userSession = loginAs("user@recon-test.local", "UserPass123!");
        mockMvc.perform(get("/api/v1/admin/maintenance/orphaned-directories").session(userSession))
                .andExpect(status().isForbidden());

        // Admin user with ROLE_ADMIN is authorized (200)
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");
        mockMvc.perform(get("/api/v1/admin/maintenance/orphaned-directories").session(adminSession))
                .andExpect(status().isOk());
    }
}

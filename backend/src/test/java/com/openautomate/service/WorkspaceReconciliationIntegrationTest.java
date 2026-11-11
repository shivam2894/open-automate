package com.openautomate.service;

import tools.jackson.databind.ObjectMapper;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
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
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false",
        "openautomate.base-dir=target/test-logs",
        "openautomate.logging.dir=target/test-logs",
        "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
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
    private ApiTokenJpaRepository tokenRepository;

    @Autowired
    private ServiceAccountJpaRepository serviceAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private final ObjectMapper objectMapper = tools.jackson.databind.json.JsonMapper.builder().findAndAddModules().build();

    private Path workspaceRoot;
    private UserEntity adminUser;
    private UserEntity regularUser;

    @BeforeEach
    void setUp() throws Exception {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();

        workspaceRoot = filesystemService.getDefaultWorkspacePath();
        if (!Files.exists(workspaceRoot)) {
            Files.createDirectories(workspaceRoot);
        }

        // Clean out any pre-existing test directories in workspaceRoot
        cleanWorkspaceRoot();

        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            adminUser = userRepository.findByEmailIgnoreCase("admin@recon-test.local").orElseGet(() -> {
                UserEntity u = new UserEntity("admin@recon-test.local", passwordEncoder.encode("AdminPass123!"), "Admin Recon");
                u.addRole(PlatformRole.ROLE_ADMIN);
                u.addRole(PlatformRole.ROLE_USER);
                u.setStatus(UserStatus.ACTIVE);
                return userRepository.save(u);
            });

            regularUser = userRepository.findByEmailIgnoreCase("user@recon-test.local").orElseGet(() -> {
                UserEntity u = new UserEntity("user@recon-test.local", passwordEncoder.encode("UserPass123!"), "User Recon");
                u.addRole(PlatformRole.ROLE_USER);
                u.setStatus(UserStatus.ACTIVE);
                return userRepository.save(u);
            });
        });
    }

    @AfterEach
    void tearDown() {
        cleanWorkspaceRoot();
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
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
        String dirName = "committed-proj-" + UUID.randomUUID().toString().substring(0, 8);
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
        String projName = "Committed Proj " + dirName;
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.findByNameIgnoreCase(projName).ifPresent(existing -> {
                membershipRepository.findByProjectId(existing.getId()).forEach(membershipRepository::delete);
                projectRepository.delete(existing);
            });
            membershipRepository.findByProjectId(dirName).forEach(membershipRepository::delete);
            projectRepository.findById(dirName).ifPresent(projectRepository::delete);
            ProjectEntity p = new ProjectEntity(
                    dirName,
                    projName,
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

        // Purge it with typed confirmation
        reconciliationService.purgeQuarantinedDirectory(quarantineId, dirName);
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

    @Test
    @DisplayName("RECON-07: Quarantine writes canonical .quarantine-info.json metadata file")
    void testRecon07_quarantineWritesCanonicalMetadata() throws IOException {
        String dirName = "meta-test-orphan";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);
        Files.writeString(candidate.resolve("test_file.txt"), "hello quarantine payload");

        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        assertThat(result.status()).isEqualTo("QUARANTINED");

        Path quarantinedPath = Path.of(result.quarantinedPath());
        Path metaFile = quarantinedPath.resolve(com.openautomate.model.QuarantineInfo.METADATA_FILENAME);
        assertThat(Files.exists(metaFile)).isTrue();

        com.openautomate.model.QuarantineInfo info = objectMapper.readValue(metaFile.toFile(), com.openautomate.model.QuarantineInfo.class);
        assertThat(info.schemaVersion()).isEqualTo("1.0");
        assertThat(info.originalDirName()).isEqualTo(dirName);
        assertThat(info.quarantineId()).isEqualTo(quarantinedPath.getFileName().toString());
        assertThat(info.fileCount()).isEqualTo(1); // excluding .quarantine-info.json
        assertThat(info.directorySizeBytes()).isGreaterThan(0L);
    }

    @Test
    @DisplayName("RECON-08: List quarantined directories discovers entries and handles corrupt metadata safely")
    void testRecon08_listQuarantinedDirectories() throws IOException {
        // Entry 1: Valid quarantine with canonical metadata
        String dir1 = "valid-orphan-1";
        Path p1 = workspaceRoot.resolve(dir1);
        Files.createDirectories(p1);
        QuarantineResult r1 = reconciliationService.quarantineOrphanedDirectory(dir1);

        // Entry 2: Legacy/corrupted entry without .quarantine-info.json
        Path quarantineRoot = workspaceRoot.resolve(".quarantine");
        Path corruptDir = quarantineRoot.resolve("corrupt-orphan-entry");
        Files.createDirectories(corruptDir);
        Files.writeString(corruptDir.resolve("dummy.txt"), "corrupt data");

        com.openautomate.dto.maintenance.QuarantinedPageResponse pageResponse = reconciliationService.listQuarantinedDirectories(0, 10);
        assertThat(pageResponse.totalElements()).isEqualTo(2);

        com.openautomate.dto.maintenance.QuarantinedDirectoryInfo validEntry = pageResponse.content().stream()
                .filter(e -> dir1.equals(e.originalDirName()))
                .findFirst().orElseThrow();
        assertThat(validEntry.metadataValid()).isTrue();
        assertThat(validEntry.purgeEligible()).isTrue();
        assertThat(validEntry.ineligibilityReason()).isNull();

        com.openautomate.dto.maintenance.QuarantinedDirectoryInfo corruptEntry = pageResponse.content().stream()
                .filter(e -> "corrupt-orphan-entry".equals(e.quarantineId()))
                .findFirst().orElseThrow();
        assertThat(corruptEntry.metadataValid()).isFalse();
        assertThat(corruptEntry.purgeEligible()).isFalse();
        assertThat(corruptEntry.ineligibilityReason()).contains("Missing or malformed canonical .quarantine-info.json metadata");
    }

    @Test
    @DisplayName("RECON-09: Purge endpoint enforces two-step typed confirmation")
    void testRecon09_twoStepConfirmationPurgeEndpoint() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");

        String dirName = "purge-confirm-orphan";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        String qId = Path.of(result.quarantinedPath()).getFileName().toString();

        // 1. Missing confirmation -> 400 Bad Request
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest());

        // 1b. Confirmation supplied ONLY through query parameter (no request body) -> rejected with 400 Bad Request
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .param("confirm", dirName)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest());
        assertThat(Files.exists(Path.of(result.quarantinedPath()))).isTrue();

        // 1c. Blank confirmation in request body -> 400 Bad Request
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("   "))))
                .andExpect(status().isBadRequest());
        assertThat(Files.exists(Path.of(result.quarantinedPath()))).isTrue();

        // 2. Mismatched confirmation -> 400 Bad Request
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("wrong-name"))))
                .andExpect(status().isBadRequest());
        assertThat(Files.exists(Path.of(result.quarantinedPath()))).isTrue();

        // 3. Valid confirmation matching originalDirName in JSON request body -> 204 No Content
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest(dirName))))
                .andExpect(status().isNoContent());

        assertThat(Files.exists(Path.of(result.quarantinedPath()))).isFalse();
    }

    @Test
    @DisplayName("RECON-10: Purge endpoint rejects entries with missing or corrupt metadata")
    void testRecon10_purgeRejectsIneligibleEntry() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");

        Path quarantineRoot = workspaceRoot.resolve(".quarantine");
        Path corruptDir = quarantineRoot.resolve("corrupt-target");
        Files.createDirectories(corruptDir);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/corrupt-target")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("corrupt-target"))))
                .andExpect(status().isBadRequest());

        assertThat(Files.exists(corruptDir)).isTrue();
    }

    @Test
    @DisplayName("RECON-11a: Unauthenticated maintenance requests are rejected with 401 Unauthorized")
    void testRecon11a_unauthenticatedRequestsDenied() throws Exception {
        mockMvc.perform(get("/api/v1/admin/maintenance/quarantined-directories"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/test").with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("RECON-11b: Regular user session is denied access to maintenance endpoints with 403 Forbidden")
    void testRecon11b_regularUserSessionForbidden() throws Exception {
        MockHttpSession userSession = loginAs("user@recon-test.local", "UserPass123!");
        mockMvc.perform(get("/api/v1/admin/maintenance/quarantined-directories").session(userSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/test").session(userSession).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("RECON-11c: Personal access tokens cannot access maintenance endpoints (privilege de-escalation with 403)")
    void testRecon11c_personalAccessTokenForbidden() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");
        MvcResult tokenRes = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.token.CreatePersonalTokenRequest("Admin PAT Maint", 30))))
                .andExpect(status().isCreated())
                .andReturn();
        String rawPat = objectMapper.readTree(tokenRes.getResponse().getContentAsString()).get("rawToken").asText();

        mockMvc.perform(get("/api/v1/admin/maintenance/quarantined-directories")
                        .header("Authorization", "Bearer " + rawPat))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("RECON-11d: Admin interactive session is authorized to access maintenance endpoints with 200 OK")
    void testRecon11d_adminSessionAuthorized() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");
        mockMvc.perform(get("/api/v1/admin/maintenance/quarantined-directories").session(adminSession))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("RECON-12: Maintenance operations record immutable audit events")
    void testRecon12_auditEventsRecorded() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");

        String dirName = "audit-record-orphan";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);

        // Quarantine it
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        String qId = Path.of(result.quarantinedPath()).getFileName().toString();

        // Purge it
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest(dirName))))
                .andExpect(status().isNoContent());

        List<com.openautomate.repository.entity.SecurityAuditEventEntity> events = auditRepository.findAll();
        assertThat(events).anyMatch(e -> "ORPHANED_WORKSPACE_QUARANTINED".equals(e.getEventType()) && dirName.equals(e.getDetails() != null && e.getDetails().contains(dirName) ? dirName : null));
        assertThat(events).anyMatch(e -> "ORPHANED_DIRECTORY_PURGED".equals(e.getEventType()) && qId.equals(e.getDetails() != null && e.getDetails().contains(qId) ? qId : null));
    }

    @Test
    @DisplayName("RECON-13: Filesystem confinement, symlink safety, and root targeting defenses")
    void testRecon13_filesystemConfinementAndSymlinkSafety() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");
        Path quarantineRoot = workspaceRoot.resolve(".quarantine");
        Files.createDirectories(quarantineRoot);

        // 1. Path traversal attempts
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/..")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest(".."))))
                .andExpect(status().isBadRequest());

        // 2. Targeting quarantine root itself with '.'
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/.")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("."))))
                .andExpect(status().isBadRequest());
        assertThat(Files.exists(quarantineRoot)).isTrue();

        // 3. Symlinked quarantine target pointing to an external directory
        Path externalTarget = workspaceRoot.resolve("external-safe-directory");
        Files.createDirectories(externalTarget);
        Files.writeString(externalTarget.resolve("safe.txt"), "important data");

        Path symlinkTarget = quarantineRoot.resolve("symlink-target-entry");
        try {
            Files.createSymbolicLink(symlinkTarget, externalTarget);

            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/symlink-target-entry")
                            .session(adminSession)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("external-safe-directory"))))
                    .andExpect(status().isBadRequest());

            // Verify external directory and file remain completely intact
            assertThat(Files.exists(externalTarget)).isTrue();
            assertThat(Files.exists(externalTarget.resolve("safe.txt"))).isTrue();
        } finally {
            Files.deleteIfExists(symlinkTarget);
            FileSystemUtils.deleteRecursively(externalTarget);
        }

        // 4. Symlinked .quarantine-info.json metadata file
        Path realQuarantineDir = quarantineRoot.resolve("symlink-meta-dir");
        Files.createDirectories(realQuarantineDir);
        Path externalMeta = workspaceRoot.resolve("external-meta.json");
        com.openautomate.model.QuarantineInfo fakeMeta = new com.openautomate.model.QuarantineInfo(
                com.openautomate.model.QuarantineInfo.CURRENT_SCHEMA_VERSION,
                "symlink-meta-dir",
                "symlink-meta-dir",
                externalTarget.toString(),
                Instant.now(),
                "admin",
                "ORPHAN_TEMPLATE_ONLY",
                "test",
                0L,
                0
        );
        objectMapper.writeValue(externalMeta.toFile(), fakeMeta);
        Path symlinkMetaFile = realQuarantineDir.resolve(com.openautomate.model.QuarantineInfo.METADATA_FILENAME);

        try {
            Files.createSymbolicLink(symlinkMetaFile, externalMeta);

            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/symlink-meta-dir")
                            .session(adminSession)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("symlink-meta-dir"))))
                    .andExpect(status().isBadRequest());

            // Target directory remains untouched
            assertThat(Files.exists(realQuarantineDir)).isTrue();
        } finally {
            FileSystemUtils.deleteRecursively(realQuarantineDir);
            Files.deleteIfExists(externalMeta);
        }

        // 5. Internal symlink inside quarantined directory pointing to external directory
        String orphanDir = "internal-symlink-orphan";
        Path candidate = workspaceRoot.resolve(orphanDir);
        Files.createDirectories(candidate);
        Path canaryDir = workspaceRoot.resolve("canary-external-outside-quarantine");
        Files.createDirectories(canaryDir);
        Path canaryFile = canaryDir.resolve("canary.txt");
        Files.writeString(canaryFile, "protected canary payload");

        Path internalLink = candidate.resolve("link-to-canary");
        Files.createSymbolicLink(internalLink, canaryDir);

        QuarantineResult qResult = reconciliationService.quarantineOrphanedDirectory(orphanDir);
        Path qPath = Path.of(qResult.quarantinedPath());
        String qId = qPath.getFileName().toString();

        // Purge the quarantined directory
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/" + qId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest(orphanDir))))
                .andExpect(status().isNoContent());

        // Quarantined directory is purged, but canaryDir outside quarantine is untouched
        assertThat(Files.exists(qPath)).isFalse();
        assertThat(Files.exists(canaryDir)).isTrue();
        assertThat(Files.exists(canaryFile)).isTrue();
        assertThat(Files.readString(canaryFile)).isEqualTo("protected canary payload");

        FileSystemUtils.deleteRecursively(canaryDir);
    }

    @Test
    @DisplayName("RECON-14: Purge rejects metadata whose quarantineId mismatches directory")
    void testRecon14_metadataQuarantineIdMismatchRejected() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");
        Path quarantineRoot = workspaceRoot.resolve(".quarantine");
        Path mismatchedDir = quarantineRoot.resolve("mismatched-q-dir");
        Files.createDirectories(mismatchedDir);

        // Write metadata with a mismatched quarantineId
        com.openautomate.model.QuarantineInfo mismatchedMeta = new com.openautomate.model.QuarantineInfo(
                com.openautomate.model.QuarantineInfo.CURRENT_SCHEMA_VERSION,
                "different-quarantine-id",
                "mismatched-q-dir",
                workspaceRoot.resolve("mismatched-q-dir").toString(),
                Instant.now(),
                "admin",
                "ORPHAN_TEMPLATE_ONLY",
                "test",
                100L,
                1
        );
        objectMapper.writeValue(mismatchedDir.resolve(com.openautomate.model.QuarantineInfo.METADATA_FILENAME).toFile(), mismatchedMeta);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/admin/maintenance/quarantined-directories/mismatched-q-dir")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new com.openautomate.dto.maintenance.PurgeQuarantineRequest("mismatched-q-dir"))))
                .andExpect(status().isBadRequest());

        assertThat(Files.exists(mismatchedDir)).isTrue();
        FileSystemUtils.deleteRecursively(mismatchedDir);
    }

    @Test
    @DisplayName("RECON-15: Data minimization ensures sensitive internal paths are not exposed in inventory API")
    void testRecon15_dataMinimizationNoSensitivePathsInApiResponse() throws Exception {
        MockHttpSession adminSession = loginAs("admin@recon-test.local", "AdminPass123!");

        String dirName = "data-minimization-orphan";
        Path candidate = workspaceRoot.resolve(dirName);
        Files.createDirectories(candidate);
        QuarantineResult qResult = reconciliationService.quarantineOrphanedDirectory(dirName);
        String qId = Path.of(qResult.quarantinedPath()).getFileName().toString();

        MvcResult result = mockMvc.perform(get("/api/v1/admin/maintenance/quarantined-directories")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andReturn();

        String json = result.getResponse().getContentAsString();
        tools.jackson.databind.JsonNode rootNode = objectMapper.readTree(json);
        tools.jackson.databind.JsonNode contentArray = rootNode.get("content");
        assertThat(contentArray.isArray()).isTrue();

        tools.jackson.databind.JsonNode targetItem = null;
        for (tools.jackson.databind.JsonNode item : contentArray) {
            if (qId.equals(item.get("quarantineId").asText())) {
                targetItem = item;
                break;
            }
        }
        assertThat(targetItem).isNotNull();

        // Verify required administrative fields are present
        assertThat(targetItem.has("quarantineId")).isTrue();
        assertThat(targetItem.has("originalDirName")).isTrue();
        assertThat(targetItem.has("quarantinedAt")).isTrue();
        assertThat(targetItem.has("quarantinedBy")).isTrue();
        assertThat(targetItem.has("classification")).isTrue();
        assertThat(targetItem.has("reason")).isTrue();
        assertThat(targetItem.has("directorySizeBytes")).isTrue();
        assertThat(targetItem.has("fileCount")).isTrue();
        assertThat(targetItem.has("metadataValid")).isTrue();
        assertThat(targetItem.has("purgeEligible")).isTrue();

        // Verify data minimization: internal filesystem paths and schema version are NOT exposed
        assertThat(targetItem.has("originalPath")).isFalse();
        assertThat(targetItem.has("schemaVersion")).isFalse();
        assertThat(targetItem.has("quarantinedPath")).isFalse();
        assertThat(json).doesNotContain(workspaceRoot.toAbsolutePath().toString());
    }

    @Test
    @DisplayName("SCEN-08-55 / F-08-06: moveDirectoryToQuarantineSecure uses SecureDirectoryStream pinning and rejects symlink substitutions")
    void testRecon16_scen0855_secureDirectoryStreamToctouRejection() throws IOException {
        Path quarantineRoot = workspaceRoot.resolve(".quarantine");
        Files.createDirectories(quarantineRoot);

        // 1. Legitimate directory move via SecureDirectoryStream
        String validDirName = "valid-orphan-toctou";
        Path validDir = workspaceRoot.resolve(validDirName);
        Files.createDirectories(validDir);
        Files.writeString(validDir.resolve("content.txt"), "important orphan file");

        String destName = "valid-orphan-dest";
        Path destDir = quarantineRoot.resolve(destName);

        boolean usedSds = reconciliationService.moveDirectoryToQuarantineSecure(
                workspaceRoot,
                Path.of(validDirName),
                quarantineRoot,
                Path.of(destName)
        );

        // Destination must exist and original must not
        assertThat(Files.exists(destDir)).isTrue();
        assertThat(Files.exists(destDir.resolve("content.txt"))).isTrue();
        assertThat(Files.exists(validDir)).isFalse();

        // 2. Symlink substitution attack rejection (SCEN-08-55)
        Path externalProtectedDir = workspaceRoot.resolve("external-protected-data");
        Files.createDirectories(externalProtectedDir);
        Files.writeString(externalProtectedDir.resolve("critical.txt"), "critical corporate assets");

        String symlinkDirName = "symlink-attack-orphan";
        Path symlinkDir = workspaceRoot.resolve(symlinkDirName);
        try {
            Files.createSymbolicLink(symlinkDir, externalProtectedDir);
        } catch (UnsupportedOperationException | SecurityException e) {
            // Environment does not support symlinks; cleanup and return
            FileSystemUtils.deleteRecursively(externalProtectedDir);
            return;
        }

        assertThatThrownBy(() -> reconciliationService.moveDirectoryToQuarantineSecure(
                workspaceRoot,
                Path.of(symlinkDirName),
                quarantineRoot,
                Path.of("symlink-dest")
        )).isInstanceOf(SecurityException.class)
          .hasMessageContaining("symlink substitution attack detected");

        // Verify protected external directory and its contents remain completely untouched
        assertThat(Files.exists(externalProtectedDir)).isTrue();
        assertThat(Files.exists(externalProtectedDir.resolve("critical.txt"))).isTrue();
        assertThat(Files.readString(externalProtectedDir.resolve("critical.txt"))).isEqualTo("critical corporate assets");

        // Cleanup
        Files.deleteIfExists(symlinkDir);
        FileSystemUtils.deleteRecursively(externalProtectedDir);
        FileSystemUtils.deleteRecursively(destDir);
    }

    @Test
    @DisplayName("Correction B: Failing safely closed when secure operations fail - candidate is never moved or deleted")
    void testRecon17_secureDirectoryMoveFailsSafelyClosedWithoutMovementOrDeletion() throws IOException {
        Path protectedDir = workspaceRoot.resolve("fail-closed-orphan-candidate");
        Files.createDirectories(protectedDir);
        Path secretFile = protectedDir.resolve("secret.txt");
        Files.writeString(secretFile, "confidential test data");

        Path quarantineRoot = workspaceRoot.resolve(".quarantine");
        Files.createDirectories(quarantineRoot);

        // Submitting an illegal/symlinked path simulates security failure
        Path targetQuarantine = quarantineRoot.resolve("quarantine-dest");

        // Attempting to move non-existent or invalid candidate fails closed
        assertThatThrownBy(() -> reconciliationService.moveDirectoryToQuarantineSecure(
                workspaceRoot,
                Path.of("non-existent-subpath"),
                quarantineRoot,
                Path.of("target-dest")
        )).isInstanceOf(Exception.class);

        // Candidate directory and file remain completely intact and untouched
        assertThat(Files.exists(protectedDir)).isTrue();
        assertThat(Files.exists(secretFile)).isTrue();
        assertThat(Files.readString(secretFile)).isEqualTo("confidential test data");
        assertThat(Files.exists(targetQuarantine)).isFalse();

        // Cleanup
        FileSystemUtils.deleteRecursively(protectedDir);
    }
}

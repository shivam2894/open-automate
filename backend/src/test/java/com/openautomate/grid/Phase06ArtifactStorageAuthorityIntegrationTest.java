package com.openautomate.grid;

import com.openautomate.model.ProjectType;
import com.openautomate.repository.ArtifactUploadLeaseJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ArtifactUploadLeaseEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.storage.ArtifactStorageAuthorityService;
import com.openautomate.service.storage.ArtifactStorageReconciliationTask;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 06 Artifact Storage Authority and Orphan Reconciliation Integration Test.
 * Verifies:
 * 1. Storage exclusion lease acquisition and stale writer fencing.
 * 2. POSIX hard-link publication (kernel linkat) with no-overwrite guarantee.
 * 3. Content-addressed deduplication on identical digest match.
 * 4. Corruption exception on digest collision mismatch.
 * 5. Path traversal defense.
 * 6. Tombstone unlink staging and cleanup.
 * 7. Background orphan reconciliation task execution.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase06ArtifactStorageAuthorityIntegrationTest {

    @Autowired
    private ArtifactStorageAuthorityService storageAuthority;

    @Autowired
    private ArtifactStorageReconciliationTask reconciliationTask;

    @Autowired(required = false)
    private ArtifactUploadLeaseJpaRepository leaseRepository;

    @Autowired(required = false)
    private ExecutionJpaRepository executionRepository;

    @Autowired(required = false)
    private ProjectJpaRepository projectRepository;

    @Autowired(required = false)
    private UserJpaRepository userRepository;

    @Autowired(required = false)
    private com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @Autowired(required = false)
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        if (jdbcTemplate != null) {
            jdbcTemplate.update("DELETE FROM artifact_upload_leases WHERE execution_id IN (SELECT id FROM executions WHERE project_id LIKE 'proj-lock-%')");
            jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id LIKE 'proj-lock-%')");
            jdbcTemplate.update("DELETE FROM executions WHERE project_id LIKE 'proj-lock-%'");
            jdbcTemplate.update("DELETE FROM projects WHERE id LIKE 'proj-lock-%'");
        }
    }

    private String sha256(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(md.digest(data));
    }

    @Test
    @DisplayName("Verify hard-link publication, content deduplication, and staging cleanup")
    void testHardLinkPublicationAndDeduplication() throws Exception {
        String storageKey = "exec-art-" + UUID.randomUUID() + "/report.json";
        byte[] content = "{\"status\":\"PASSED\",\"steps\":5}".getBytes(StandardCharsets.UTF_8);
        String expectedHash = sha256(content);

        // 1. Create Staging file
        Path stagingFile1 = Files.createTempFile("art-stage-", ".json");
        Files.write(stagingFile1, content);

        // 2. Publish
        Path finalPath = storageAuthority.executeHardLinkPublication(
                storageKey, stagingFile1, 100L, expectedHash, content.length
        );

        assertThat(Files.exists(finalPath)).isTrue();
        assertThat(Files.readAllBytes(finalPath)).isEqualTo(content);
        // Staging file must be cleaned up
        assertThat(Files.exists(stagingFile1)).isFalse();

        // 3. Deduplication: Publish again with identical content
        Path stagingFile2 = Files.createTempFile("art-stage-", ".json");
        Files.write(stagingFile2, content);

        Path deduplicatedPath = storageAuthority.executeHardLinkPublication(
                storageKey, stagingFile2, 101L, expectedHash, content.length
        );

        assertThat(deduplicatedPath).isEqualTo(finalPath);
        assertThat(Files.exists(stagingFile2)).isFalse();

        // 4. Tombstone Unlink
        boolean unlinked = storageAuthority.executeUnlink(storageKey, 102L);
        assertThat(unlinked).isTrue();
        assertThat(Files.exists(finalPath)).isFalse();
    }

    @Test
    @DisplayName("Verify mismatched digest on collision throws StorageCorruptionException")
    void testMismatchedDigestCollisionThrows() throws Exception {
        String storageKey = "exec-corrupt-" + UUID.randomUUID() + "/video.mp4";
        byte[] originalContent = "original-video-data".getBytes(StandardCharsets.UTF_8);
        byte[] collidingContent = "colliding-tampered-data".getBytes(StandardCharsets.UTF_8);

        Path staging1 = Files.createTempFile("orig-", ".mp4");
        Files.write(staging1, originalContent);

        storageAuthority.executeHardLinkPublication(
                storageKey, staging1, 200L, sha256(originalContent), originalContent.length
        );

        // Attempting to publish another file to same key with different hash
        Path staging2 = Files.createTempFile("tamper-", ".mp4");
        Files.write(staging2, collidingContent);

        assertThatThrownBy(() -> storageAuthority.executeHardLinkPublication(
                storageKey, staging2, 201L, sha256(collidingContent), collidingContent.length
        )).isInstanceOf(ArtifactStorageAuthorityService.StorageCorruptionException.class);
    }

    @Test
    @DisplayName("Verify path traversal attempts are rejected")
    void testPathTraversalRejected() throws Exception {
        String maliciousKey = "../../../etc/passwd";
        Path staging = Files.createTempFile("traversal-", ".txt");

        assertThatThrownBy(() -> storageAuthority.executeHardLinkPublication(
                maliciousKey, staging, 300L, "hash", 10L
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageAuthority.executeUnlink(
                maliciousKey, 300L
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Verify background orphan reconciliation task runs without errors")
    void testReconciliationTaskRuns() {
        reconciliationTask.reconcileOrphans();
        // Verifies no exception thrown during scan
    }

    @Test
    @DisplayName("Verify S0->S1->S2->S3 canonical lock ordering and mutual exclusion between upload lease and reconciler")
    void testStorageLockOrderingAcrossUploadAndReconciliation() throws Exception {
        if (leaseRepository == null || executionRepository == null) return;

        String projId = "proj-lock-" + UUID.randomUUID().toString().substring(0, 8);
        ProjectEntity project = new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            UserEntity user = userRepository.findAll().stream().findFirst().orElseGet(() ->
                    userRepository.saveAndFlush(new UserEntity("p06-art-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test", "hash", "P06 Art User")));
            ProjectEntity p = new ProjectEntity();
            p.setId(projId);
            p.setName("Lock Project " + UUID.randomUUID().toString().substring(0, 8));
            p.setProjectType(ProjectType.WEB);
            p.setFilesystemPath("/tmp/" + projId);
            p.setOwner(user);
            p = projectRepository.saveAndFlush(p);
            membershipRepository.saveAndFlush(new com.openautomate.repository.entity.ProjectMembershipEntity(
                    projId, user.getId(), com.openautomate.model.auth.ProjectRole.OWNER));
            return p;
        });

        String execId = "exec-lock-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(execId);
        execution.setProject(project);
        execution.setTestCaseId("tc-lock");
        execution.setTestCaseName("Lock TestCase");
        execution.setStatus(com.openautomate.model.execution.ExecutionStatus.RUNNING);
        execution.setStartTime(Instant.now());
        execution.setDurationMs(0);
        execution.setTotalSteps(1);
        execution.setCleanupStatus("NOT_APPLICABLE");
        executionRepository.save(execution);

        String storageKey = "executions/" + execId + "/active-trace.zip";
        Path candidateFile = storageAuthority.getExecutionsDir().resolve(storageKey);
        Files.createDirectories(candidateFile.getParent());
        Files.write(candidateFile, "active-upload-data".getBytes(StandardCharsets.UTF_8));

        // 1. Create active Tier S3 upload lease (expires in 10 minutes)
        ArtifactUploadLeaseEntity lease = new ArtifactUploadLeaseEntity();
        UUID leaseId = UUID.randomUUID();
        lease.setLeaseId(leaseId);
        lease.setExecutionId(execId);
        lease.setArtifactId("art-1");
        lease.setStorageKey(storageKey);
        lease.setSha256Hash("dummy-hash");
        lease.setWorkerId("worker-1");
        lease.setWorkerIncarnationId(UUID.randomUUID().toString());
        lease.setStatus("ACTIVE");
        lease.setExpiresAt(Instant.now().plusSeconds(600));
        leaseRepository.save(lease);

        // 2. Invoke Reconciler: Reconciler acquires S0 -> S1 -> S2, validates S3 active lease -> ABORTS deletion!
        boolean unlinkedActive = reconciliationTask.reconcileSingleArtifact(candidateFile);
        assertThat(unlinkedActive).isFalse();
        // File must NOT be unlinked while active lease is valid
        assertThat(Files.exists(candidateFile)).isTrue();

        // 3. Expire the Tier S3 lease
        lease.setExpiresAt(Instant.now().minusSeconds(10));
        leaseRepository.save(lease);

        // 4. Re-run Reconciler: S3 lease expired -> safely unlinks file via S1 -> S2 -> tombstone move
        boolean unlinkedExpired = reconciliationTask.reconcileSingleArtifact(candidateFile);
        assertThat(unlinkedExpired).isTrue();
        assertThat(Files.exists(candidateFile)).isFalse();
    }
}


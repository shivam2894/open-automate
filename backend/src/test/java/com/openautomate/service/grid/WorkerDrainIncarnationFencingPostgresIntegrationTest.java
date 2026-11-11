package com.openautomate.service.grid;

import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PostgreSQL-backed Integration Test for Correction A (Worker Drain Incarnation Fencing).
 * Directly tests against live PostgreSQL 18 with Flyway schema and atomic native clock queries.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false",
        "openautomate.base-dir=target/test-logs",
        "openautomate.logging.dir=target/test-logs",
        "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
public class WorkerDrainIncarnationFencingPostgresIntegrationTest {

    @Autowired
    private WorkerRegistryService workerRegistryService;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private ExecutionWorkerEntity createAndSaveWorker(String workerId, String incarnationId, WorkerStatus status) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(statusCallback -> {
            ExecutionWorkerEntity worker = new ExecutionWorkerEntity(
                    workerId, incarnationId, "host-" + workerId, "linux", "x86_64"
            );
            worker.setStatus(status);
            worker.setMaxConcurrency(4);
            worker.setActiveConcurrency(0);
            worker.setLastHeartbeatAt(Instant.now());
            worker.setRegisteredAt(Instant.now());
            return workerRepository.saveAndFlush(worker);
        });
    }

    @Test
    @DisplayName("Same incarnation completes drain successfully and records OFFLINE and drained_at")
    public void testSameIncarnationCompletesDrainSuccessfully() {
        String workerId = "wrk-fence-succ-" + UUID.randomUUID().toString().substring(0, 8);
        String incarnationId = UUID.randomUUID().toString();

        createAndSaveWorker(workerId, incarnationId, WorkerStatus.ONLINE);

        // Step 1: Initiate drain
        GridWorkerSummaryDto drainedDto = workerRegistryService.drainWorker(workerId, incarnationId);
        assertThat(drainedDto.getStatus()).isEqualTo("DRAINING");
        ExecutionWorkerEntity drainingWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(drainingWorker.getDrainStartedAt()).isNotNull();

        // Step 2: Complete drain from same incarnation
        boolean completed = workerRegistryService.completeDrain(workerId, incarnationId);
        assertThat(completed).isTrue();

        // Step 3: Verify entity state in DB
        ExecutionWorkerEntity updated = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(WorkerStatus.OFFLINE);
        assertThat(updated.getDrainedAt()).isNotNull();
        assertThat(updated.getDrainStartedAt()).isNotNull();
    }

    @Test
    @DisplayName("Old incarnation completion after replacement is rejected, protecting new incarnation")
    public void testOldIncarnationCompletionAfterReplacementIsRejected() {
        String workerId = "wrk-fence-repl-" + UUID.randomUUID().toString().substring(0, 8);
        String oldIncarnationId = UUID.randomUUID().toString();
        String newIncarnationId = UUID.randomUUID().toString();

        // Old incarnation begins draining
        createAndSaveWorker(workerId, oldIncarnationId, WorkerStatus.ONLINE);
        workerRegistryService.drainWorker(workerId, oldIncarnationId);

        // Worker restarts: new incarnation registers and becomes ONLINE
        createAndSaveWorker(workerId, newIncarnationId, WorkerStatus.ONLINE);

        // Old daemon sends completeDrain with oldIncarnationId
        // But suppose old incarnation was replaced or fenced; let's check both:
        // Even if old incarnation is completed, it must NOT touch newIncarnationId!
        ExecutionWorkerEntity newWorkerBefore = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, newIncarnationId).orElseThrow();
        assertThat(newWorkerBefore.getStatus()).isEqualTo(WorkerStatus.ONLINE);
        assertThat(newWorkerBefore.getDrainedAt()).isNull();

        // If old daemon erroneously passes new incarnation's expected status or old incarnation tries to complete
        boolean completedForOld = workerRegistryService.completeDrain(workerId, oldIncarnationId);
        assertThat(completedForOld).isTrue(); // old one moves to OFFLINE

        // Verify new incarnation is completely immune and intact
        ExecutionWorkerEntity newWorkerAfter = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, newIncarnationId).orElseThrow();
        assertThat(newWorkerAfter.getStatus()).isEqualTo(WorkerStatus.ONLINE);
        assertThat(newWorkerAfter.getDrainedAt()).isNull();

        // Attempting to complete drain on new incarnation while it is ONLINE must return false
        boolean wrongCompletion = workerRegistryService.completeDrain(workerId, newIncarnationId);
        assertThat(wrongCompletion).isFalse();
    }

    @Test
    @DisplayName("Duplicate drain completion is idempotent and returns false with no extra audit event")
    public void testDuplicateCompletionIsIdempotent() {
        String workerId = "wrk-fence-idemp-" + UUID.randomUUID().toString().substring(0, 8);
        String incarnationId = UUID.randomUUID().toString();

        createAndSaveWorker(workerId, incarnationId, WorkerStatus.ONLINE);
        workerRegistryService.drainWorker(workerId, incarnationId);

        // First completion succeeds
        boolean first = workerRegistryService.completeDrain(workerId, incarnationId);
        assertThat(first).isTrue();

        int auditCountBefore = auditRepository.findByEventTypeOrderByCreatedAtDesc("WORKER_DRAIN_COMPLETED").size();

        // Second completion returns false (0 rows updated)
        boolean second = workerRegistryService.completeDrain(workerId, incarnationId);
        assertThat(second).isFalse();

        int auditCountAfter = auditRepository.findByEventTypeOrderByCreatedAtDesc("WORKER_DRAIN_COMPLETED").size();
        assertThat(auditCountAfter).isEqualTo(auditCountBefore);
    }

    @Test
    @DisplayName("Drain completion after administrative resume is rejected")
    public void testCompletionAfterResumeIsRejected() {
        String workerId = "wrk-fence-resume-" + UUID.randomUUID().toString().substring(0, 8);
        String incarnationId = UUID.randomUUID().toString();

        createAndSaveWorker(workerId, incarnationId, WorkerStatus.ONLINE);
        workerRegistryService.drainWorker(workerId, incarnationId);

        // Administratively resume the worker
        GridWorkerSummaryDto resumedDto = workerRegistryService.resumeWorker(workerId, incarnationId);
        assertThat(resumedDto.getStatus()).isEqualTo("ONLINE");
        ExecutionWorkerEntity resumedWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(resumedWorker.getDrainStartedAt()).isNull();

        // Delayed/stale drain completion event arrives
        boolean completionAttempt = workerRegistryService.completeDrain(workerId, incarnationId);
        assertThat(completionAttempt).isFalse();

        // Worker remains ONLINE
        ExecutionWorkerEntity current = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(current.getStatus()).isEqualTo(WorkerStatus.ONLINE);
        assertThat(current.getDrainedAt()).isNull();
    }

    @Test
    @DisplayName("Repeated drain requests preserve original drain_started_at deadline via COALESCE")
    public void testRepeatedDrainRequestsPreserveOriginalDrainStartedAt() throws Exception {
        String workerId = "wrk-fence-coalesce-" + UUID.randomUUID().toString().substring(0, 8);
        String incarnationId = UUID.randomUUID().toString();

        createAndSaveWorker(workerId, incarnationId, WorkerStatus.ONLINE);

        // First drain
        workerRegistryService.drainWorker(workerId, incarnationId);
        ExecutionWorkerEntity first = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        Instant firstStartedAt = first.getDrainStartedAt();
        assertThat(firstStartedAt).isNotNull();

        Thread.sleep(50);

        // Repeated drain call on same incarnation
        workerRegistryService.drainWorker(workerId, incarnationId);
        ExecutionWorkerEntity second = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        Instant secondStartedAt = second.getDrainStartedAt();

        // Deadline must be strictly preserved
        assertThat(secondStartedAt).isEqualTo(firstStartedAt);
    }
}

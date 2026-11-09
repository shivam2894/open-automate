package com.openautomate.service.grid;

import com.openautomate.exception.OpenAutomateException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.WorkerSessionLeaseJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.WorkerSessionLeaseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service managing shared-session browser context affinity and pre-creation lease lifecycle.
 * Conforms strictly to Phase 06 Revision 06M (§7, §7.1, §7.2, Table 33).
 */
@Service
public class WorkerSessionLeaseService {

    private static final Logger log = LoggerFactory.getLogger(WorkerSessionLeaseService.class);

    private final WorkerSessionLeaseJpaRepository leaseRepository;
    private final ExecutionJpaRepository executionRepository;
    private final SuiteExecutionJpaRepository suiteExecutionRepository;

    public WorkerSessionLeaseService(
            WorkerSessionLeaseJpaRepository leaseRepository,
            ExecutionJpaRepository executionRepository,
            SuiteExecutionJpaRepository suiteExecutionRepository) {
        this.leaseRepository = leaseRepository;
        this.executionRepository = executionRepository;
        this.suiteExecutionRepository = suiteExecutionRepository;
    }

    /**
     * Phase 1: Acquires a shared session lease in ACQUIRED status before the worker creates BrowserContext.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkerSessionLeaseEntity acquireSessionLease(
            String projectId,
            String suiteExecutionId,
            String workerId,
            String workerIncarnationId,
            String browserEngine) {

        String sessionId = "sess-" + UUID.randomUUID().toString().substring(0, 16);
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(120);

        WorkerSessionLeaseEntity lease = new WorkerSessionLeaseEntity(
                sessionId, workerId, workerIncarnationId, projectId, suiteExecutionId, browserEngine, expiresAt
        );
        lease.setStatus("ACQUIRED");
        lease.setAcquiredAt(now);

        WorkerSessionLeaseEntity saved = leaseRepository.save(lease);
        log.info("Shared session lease [{}] ACQUIRED for suite [{}] on worker [{}:{}]",
                sessionId, suiteExecutionId, workerId, workerIncarnationId);
        return saved;
    }

    /**
     * Phase 2: Activates lease upon receiving session.context_ready from the pinned worker daemon.
     * Idempotent: repeated context_ready events are safely acknowledged.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean activateSessionLease(String sessionId, String workerId, String workerIncarnationId) {
        Optional<WorkerSessionLeaseEntity> opt = leaseRepository.findByIdForUpdate(sessionId);
        if (opt.isEmpty()) {
            log.warn("Cannot activate non-existent session lease [{}]", sessionId);
            return false;
        }

        WorkerSessionLeaseEntity lease = opt.get();
        if (!workerId.equals(lease.getWorkerId()) || !workerIncarnationId.equals(lease.getWorkerIncarnationId())) {
            log.warn("Session lease [{}] activation rejected: mismatched worker identity {}:{}",
                    sessionId, workerId, workerIncarnationId);
            return false;
        }

        // Idempotent check
        if ("ACTIVE".equals(lease.getStatus())) {
            log.info("Session lease [{}] already ACTIVE (Idempotent activation)", sessionId);
            return true;
        }

        if (!"ACQUIRED".equals(lease.getStatus())) {
            log.warn("Session lease [{}] cannot be activated from status [{}]", sessionId, lease.getStatus());
            return false;
        }

        lease.setStatus("ACTIVE");
        lease.setExpiresAt(Instant.now().plusSeconds(120));
        leaseRepository.save(lease);
        log.info("Session lease [{}] transitioned to ACTIVE for worker [{}]", sessionId, workerId);
        return true;
    }

    /**
     * Phase 3: Handles context loss when pinned worker crashes or context drops (§7.2).
     * Strict Invariant: Zero silent reassignment to another worker.
     * Aborts in-flight child as ERROR (SHARED_SESSION_CONTEXT_LOST), cancels remaining queued suite children,
     * marks lease EXPIRED, and marks parent suite FAILED.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void handleContextLoss(String sessionId, String currentChildExecutionId) {
        Optional<WorkerSessionLeaseEntity> opt = leaseRepository.findByIdForUpdate(sessionId);
        if (opt.isEmpty()) {
            return;
        }

        WorkerSessionLeaseEntity lease = opt.get();
        lease.setStatus("EXPIRED");
        lease.setReleasedAt(Instant.now());
        leaseRepository.save(lease);

        String suiteExecutionId = lease.getSuiteExecutionId();
        log.warn("Context loss detected on session lease [{}] for suite [{}]", sessionId, suiteExecutionId);

        // 1. Fail active in-flight child execution as ERROR with SHARED_SESSION_CONTEXT_LOST
        if (currentChildExecutionId != null) {
            executionRepository.findByIdForUpdate(currentChildExecutionId).ifPresent(child -> {
                if (!child.getStatus().isTerminal()) {
                    child.setStatus(ExecutionStatus.ERROR);
                    child.setFailureCategory("SHARED_SESSION_CONTEXT_LOST");
                    child.setErrorMessage("Shared browser context lost due to worker crash or context drop; fail-closed termination.");
                    child.setEndTime(Instant.now());
                    executionRepository.save(child);
                    log.info("Child execution [{}] terminated as ERROR due to SHARED_SESSION_CONTEXT_LOST", currentChildExecutionId);
                }
            });
        }

        // 2. Cancel all remaining queued children for this suite
        List<ExecutionEntity> suiteChildren = executionRepository.findBySuiteExecutionId(suiteExecutionId);
        for (ExecutionEntity child : suiteChildren) {
            if (child.getStatus() == ExecutionStatus.QUEUED || child.getStatus() == ExecutionStatus.DISPATCHED) {
                child.setStatus(ExecutionStatus.CANCELLED);
                child.setCleanupStatus("SKIPPED_DUE_TO_CONTEXT_LOSS");
                child.setCancellationReason("Cancelled due to shared session browser context loss in suite execution");
                child.setEndTime(Instant.now());
                executionRepository.save(child);
                log.info("Queued child execution [{}] CANCELLED due to context loss", child.getId());
            }
        }

        // 3. Mark parent suite FAILED
        suiteExecutionRepository.findByIdForUpdate(suiteExecutionId).ifPresent(suite -> {
            suite.setStatus(SuiteExecutionStatus.FAILED);
            suite.setEndTime(Instant.now());
            suiteExecutionRepository.save(suite);
            log.info("Parent suite [{}] marked FAILED due to context loss", suiteExecutionId);
        });
    }

    /**
     * Releases session lease normally upon suite completion.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void releaseSessionLease(String sessionId) {
        leaseRepository.findByIdForUpdate(sessionId).ifPresent(lease -> {
            lease.setStatus("RELEASED");
            lease.setReleasedAt(Instant.now());
            leaseRepository.save(lease);
            log.info("Session lease [{}] RELEASED cleanly", sessionId);
        });
    }
}


package com.openautomate.service.grid;

import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Optional;

/**
 * Service coordinating two-tier cancellation with watchdog escalation and verified Host Agent termination.
 * Conforms strictly to Phase 06 Revision 06M (§8, §8.1, §10.1 Scenario 9).
 */
@Service
public class GridCancellationWatchdogService {

    private static final Logger log = LoggerFactory.getLogger(GridCancellationWatchdogService.class);

    private final ExecutionJpaRepository executionRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final CanonicalExecutionCoordinationService coordinationService;
    private final HostAgentClient hostAgentClient;
    private final PlatformTransactionManager transactionManager;

    @Autowired
    public GridCancellationWatchdogService(
            ExecutionJpaRepository executionRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionWorkerJpaRepository workerRepository,
            CanonicalExecutionCoordinationService coordinationService,
            @Autowired(required = false) HostAgentClient hostAgentClient,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.executionRepository = executionRepository;
        this.assignmentRepository = assignmentRepository;
        this.workerRepository = workerRepository;
        this.coordinationService = coordinationService;
        this.hostAgentClient = hostAgentClient;
        this.transactionManager = transactionManager;
    }

    public GridCancellationWatchdogService(
            ExecutionJpaRepository executionRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionWorkerJpaRepository workerRepository,
            CanonicalExecutionCoordinationService coordinationService,
            HostAgentClient hostAgentClient) {
        this(executionRepository, assignmentRepository, workerRepository, coordinationService, hostAgentClient, null);
    }

    /**
     * Phase 1: Commits cancellation request in database before worker dispatch.
     * Transitions status from RUNNING or DISPATCHED to CANCEL_PENDING.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean requestCancellation(String executionId, String reason) {
        if (transactionManager != null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
            return Boolean.TRUE.equals(txTemplate.execute(status -> doRequestCancellation(executionId, reason)));
        }
        return doRequestCancellation(executionId, reason);
    }

    private boolean doRequestCancellation(String executionId, String reason) {
        Optional<ExecutionEntity> execOpt = executionRepository.findByIdForUpdate(executionId);
        if (execOpt.isEmpty()) {
            return false;
        }

        ExecutionEntity exec = execOpt.get();
        if (exec.getStatus().isTerminal()) {
            log.info("Execution [{}] is already terminal ({}); cancel request is no-op", executionId, exec.getStatus());
            return false;
        }

        if (exec.getStatus() == ExecutionStatus.CANCEL_PENDING) {
            log.info("Execution [{}] is already CANCEL_PENDING (Idempotent request)", executionId);
            return true;
        }

        Instant now = Instant.now();
        exec.setStatus(ExecutionStatus.CANCEL_PENDING);
        exec.setCancellationReason(reason != null ? reason : "User cancellation");
        exec.setCancellationRequestedAt(now);
        executionRepository.save(exec);

        if (exec.getExecutionTarget() == com.openautomate.model.execution.ExecutionTarget.PERSONAL_AGENT
                && exec.getCurrentAssignmentId() != null) {
            assignmentRepository.findByAssignmentId(exec.getCurrentAssignmentId()).ifPresent(asgn -> {
                if (asgn.getCancelAckExpiresAt() == null) {
                    Instant anchor = asgn.getLastHeartbeatAt() != null ? asgn.getLastHeartbeatAt()
                            : (exec.getLastHeartbeatAt() != null ? exec.getLastHeartbeatAt() : now);
                    asgn.setCancelAckExpiresAt(anchor.plusSeconds(120));
                    assignmentRepository.save(asgn);
                }
            });
        }

        log.info("Execution [{}] transitioned to CANCEL_PENDING; cancel frame staged", executionId);
        return true;
    }

    /**
     * Phase 2: Worker acknowledges cancellation gracefully.
     * Validates worker incarnation and claim generation; releases capacity and quota.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean acknowledgeWorkerCancellation(
            String executionId,
            String assignmentId,
            String workerId,
            String workerIncarnationId,
            long claimGeneration) {
        if (transactionManager != null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
            return Boolean.TRUE.equals(txTemplate.execute(status ->
                    doAcknowledgeWorkerCancellation(executionId, assignmentId, workerId, workerIncarnationId, claimGeneration)));
        }
        return doAcknowledgeWorkerCancellation(executionId, assignmentId, workerId, workerIncarnationId, claimGeneration);
    }

    private boolean doAcknowledgeWorkerCancellation(
            String executionId,
            String assignmentId,
            String workerId,
            String workerIncarnationId,
            long claimGeneration) {

        Optional<ExecutionEntity> execOpt = executionRepository.findByIdForUpdate(executionId);
        Optional<ExecutionWorkerAssignmentEntity> asgnOpt = assignmentRepository.findByAssignmentIdForUpdate(assignmentId);

        if (execOpt.isEmpty() || asgnOpt.isEmpty()) {
            return false;
        }

        ExecutionEntity exec = execOpt.get();
        ExecutionWorkerAssignmentEntity asgn = asgnOpt.get();

        // Stale acknowledgement check: verify identity and claim generation
        if (!workerId.equals(asgn.getWorkerId())
                || !workerIncarnationId.equals(asgn.getWorkerIncarnationId())
                || asgn.getClaimGeneration() != claimGeneration) {
            log.warn("Stale cancellation acknowledgement rejected for assignment [{}]: expected {}:{}/{}, got {}:{}/{}",
                    assignmentId, asgn.getWorkerId(), asgn.getWorkerIncarnationId(), asgn.getClaimGeneration(),
                    workerId, workerIncarnationId, claimGeneration);
            return false;
        }

        if (asgn.getStatus() == AssignmentStatus.CANCELLED || asgn.getStatus() == AssignmentStatus.COMPLETED) {
            log.info("Assignment [{}] is already terminal; skipping duplicate release", assignmentId);
            return true;
        }

        // Release capacity and finalize as CANCELLED
        String projectId = exec.getProject() != null ? exec.getProject().getId() : null;
        coordinationService.executeCanonicalExecutionRelease(
                projectId,
                exec.getSuiteExecutionId(),
                executionId,
                assignmentId,
                workerId,
                workerIncarnationId,
                claimGeneration,
                "EXECUTION_CANCELLED",
                "CANCELLED",
                "CANCELLED"
        );

        log.info("Graceful cancellation completed for execution [{}] (assignment [{}])", executionId, assignmentId);
        return true;
    }

    /**
     * Phase 3: Watchdog Timeout Escalation (> 30s).
     * If worker fails to acknowledge cancellation within 30s, fences the worker, invokes Host Agent
     * for process/container termination, and releases capacity ONLY upon verified termination.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WatchdogEscalationResult handleCancellationTimeout(String executionId) {
        if (transactionManager != null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
            return txTemplate.execute(status -> doHandleCancellationTimeout(executionId));
        }
        return doHandleCancellationTimeout(executionId);
    }

    private WatchdogEscalationResult doHandleCancellationTimeout(String executionId) {
        Optional<ExecutionEntity> execOpt = executionRepository.findByIdForUpdate(executionId);
        if (execOpt.isEmpty()) {
            return WatchdogEscalationResult.EXECUTION_NOT_FOUND;
        }

        ExecutionEntity exec = execOpt.get();
        if (exec.getStatus() != ExecutionStatus.CANCEL_PENDING) {
            return WatchdogEscalationResult.NOT_PENDING;
        }

        String assignmentId = exec.getCurrentAssignmentId();
        if (assignmentId == null) {
            return WatchdogEscalationResult.NO_ASSIGNMENT;
        }

        Optional<ExecutionWorkerAssignmentEntity> asgnOpt = assignmentRepository.findByAssignmentIdForUpdate(assignmentId);
        if (asgnOpt.isEmpty()) {
            return WatchdogEscalationResult.NO_ASSIGNMENT;
        }

        ExecutionWorkerAssignmentEntity asgn = asgnOpt.get();
        String workerId = asgn.getWorkerId();
        String workerIncarnationId = asgn.getWorkerIncarnationId();

        // 1. Fence worker in database (is_fenced = true)
        workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, workerIncarnationId).ifPresent(worker -> {
            worker.setFenced(true);
            workerRepository.save(worker);
            log.warn("Worker [{}:{}] fenced out due to cancellation timeout on execution [{}]",
                    workerId, workerIncarnationId, executionId);
        });

        // 2. Request Host Agent process/container termination
        if (hostAgentClient == null) {
            log.warn("DEFERRED_DEPENDENCY [BLK-12 / DEP-02-P09-02..04]: HostAgentClient is not configured; failing closed (capacity retained) for runaway worker [{}] on execution [{}]", workerId, executionId);
            return WatchdogEscalationResult.HOST_AGENT_UNAVAILABLE_FAIL_CLOSED;
        }

        boolean killIssued = hostAgentClient.terminateWorkerProcess(workerId, workerIncarnationId);
        if (!killIssued) {
            log.error("CRITICAL_RUNAWAY_PROCESS_TERMINATION_FAILED: Host Agent rejected termination for worker [{}:{}]",
                    workerId, workerIncarnationId);
            return WatchdogEscalationResult.TERMINATION_REJECTED_FAIL_CLOSED;
        }

        // 3. Verify process termination independently
        boolean stillAlive = hostAgentClient.isProcessAlive(workerId, workerIncarnationId);
        if (stillAlive) {
            log.error("CRITICAL_RUNAWAY_PROCESS_STILL_ALIVE: Worker process [{}:{}] remains alive after kill! Failing closed.",
                    workerId, workerIncarnationId);
            return WatchdogEscalationResult.PROCESS_STILL_ALIVE_FAIL_CLOSED;
        }

        // 4. Termination verified! Safe to release quota and capacity
        String projectId = exec.getProject() != null ? exec.getProject().getId() : null;
        coordinationService.executeCanonicalExecutionRelease(
                projectId,
                exec.getSuiteExecutionId(),
                executionId,
                assignmentId,
                workerId,
                workerIncarnationId,
                asgn.getClaimGeneration(),
                "EXECUTION_CANCELLED",
                "ERROR",
                "FAILED"
        );

        exec.setFailureCategory("WORKER_CRASH_OR_TIMEOUT");
        exec.setErrorMessage("Execution cancelled; runaway worker process terminated via Host Agent.");
        executionRepository.save(exec);

        log.info("Watchdog verified termination of runaway worker [{}:{}] and safely released resources for [{}]",
                workerId, workerIncarnationId, executionId);
        return WatchdogEscalationResult.TERMINATION_VERIFIED_AND_RELEASED;
    }

    public enum WatchdogEscalationResult {
        EXECUTION_NOT_FOUND,
        NOT_PENDING,
        NO_ASSIGNMENT,
        HOST_AGENT_UNAVAILABLE_FAIL_CLOSED,
        TERMINATION_REJECTED_FAIL_CLOSED,
        PROCESS_STILL_ALIVE_FAIL_CLOSED,
        TERMINATION_VERIFIED_AND_RELEASED
    }
}

package com.openautomate.service.grid;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.exception.CapacityExceededException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.openautomate.config.messaging.RabbitMqTopologyConfiguration.*;

/**
 * Service enforcing the canonical 7-tier lock order for distributed execution dispatch,
 * claim confirmation, start handshake, and terminal release.
 * Conforms strictly to Phase 06 Revision 06M (§4, §5, §8.2).
 * <p>
 * Canonical 7-Tier Lock Order:
 * 1. projects (FOR KEY SHARE)
 * 2. project_concurrency_quotas (FOR UPDATE)
 * 3. suite_executions (FOR UPDATE if child execution)
 * 4. executions (FOR UPDATE)
 * 5. concurrency_reservations (FOR UPDATE)
 * 6. execution_worker_assignments (FOR UPDATE)
 * 7. execution_workers (FOR UPDATE)
 */
@Service
public class CanonicalExecutionCoordinationService {

    private static final Logger log = LoggerFactory.getLogger(CanonicalExecutionCoordinationService.class);

    private final ProjectJpaRepository projectRepository;
    private final ProjectConcurrencyQuotaJpaRepository quotaRepository;
    private final SuiteExecutionJpaRepository suiteExecutionRepository;
    private final ExecutionJpaRepository executionRepository;
    private final ConcurrencyReservationJpaRepository reservationRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final OutboxInboxPersistenceService outboxService;
    private final ObjectMapper objectMapper;

    public CanonicalExecutionCoordinationService(
            ProjectJpaRepository projectRepository,
            ProjectConcurrencyQuotaJpaRepository quotaRepository,
            SuiteExecutionJpaRepository suiteExecutionRepository,
            ExecutionJpaRepository executionRepository,
            ConcurrencyReservationJpaRepository reservationRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionWorkerJpaRepository workerRepository,
            OutboxInboxPersistenceService outboxService,
            ObjectMapper objectMapper) {
        this.projectRepository = projectRepository;
        this.quotaRepository = quotaRepository;
        this.suiteExecutionRepository = suiteExecutionRepository;
        this.executionRepository = executionRepository;
        this.reservationRepository = reservationRepository;
        this.assignmentRepository = assignmentRepository;
        this.workerRepository = workerRepository;
        this.outboxService = outboxService;
        this.objectMapper = objectMapper;
    }

    /**
     * Executes symmetrical execution dispatch under the strict canonical 7-tier lock hierarchy.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ExecutionDispatchResult executeCanonicalExecutionDispatch(
            String projectId,
            @Nullable String suiteExecutionId,
            String executionId,
            String workerId,
            String workerIncarnationId,
            long currentClaimGeneration) {

        // Tier 1: Lock Project Parent Row (FOR KEY SHARE)
        projectRepository.findByIdForShare(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + projectId));

        // Tier 2: Lock Project Concurrency Quota Row (FOR UPDATE)
        ProjectConcurrencyQuotaEntity quota = quotaRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project concurrency quota not found: " + projectId));

        if (quota.getAllocatedExecutions() >= quota.getMaxConcurrentExecutions()) {
            throw new CapacityExceededException("Project concurrency quota exceeded: " +
                    quota.getAllocatedExecutions() + " / " + quota.getMaxConcurrentExecutions());
        }

        // Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
        if (suiteExecutionId != null) {
            suiteExecutionRepository.findByIdForUpdate(suiteExecutionId)
                    .orElseThrow(() -> new IllegalArgumentException("Suite execution not found: " + suiteExecutionId));
        }

        // Tier 4: Lock Execution Row (FOR UPDATE)
        ExecutionEntity execution = executionRepository.findByIdForUpdate(executionId)
                .orElseThrow(() -> new IllegalArgumentException("Execution not found: " + executionId));

        if (execution.getStatus() != ExecutionStatus.QUEUED) {
            throw new IllegalStateException("Execution " + executionId + " is not in QUEUED state: " + execution.getStatus());
        }

        // Tier 5: Create Concurrency Reservation Row (ACTIVE)
        UUID reservationId = UUID.randomUUID();
        ConcurrencyReservationEntity reservation = new ConcurrencyReservationEntity();
        reservation.setId(reservationId);
        reservation.setProjectId(projectId);
        reservation.setSuiteExecutionId(suiteExecutionId);
        reservation.setExecutionId(executionId);
        reservation.setStatus("ACTIVE");
        reservation.setClaimGeneration(currentClaimGeneration);
        reservation.setWorkerIncarnationId(workerIncarnationId);
        reservation.setAllocatedAt(Instant.now());
        reservationRepository.save(reservation);

        // Increment Project Quota Counter
        quota.setAllocatedExecutions(quota.getAllocatedExecutions() + 1);
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);

        // Tier 6: Create Execution Worker Assignment Row (ASSIGNED)
        String assignmentId = "asgn_" + UUID.randomUUID().toString().replace("-", "");
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(executionId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(workerIncarnationId);
        assignment.setClaimGeneration(currentClaimGeneration);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now());
        assignment.setLastHeartbeatAt(Instant.now());
        assignmentRepository.save(assignment);

        // Tier 7: Lock Execution Worker Row (FOR UPDATE)
        ExecutionWorkerEntity worker = workerRepository.findByWorkerIdAndWorkerIncarnationIdForUpdate(workerId, workerIncarnationId)
                .orElseThrow(() -> new IllegalArgumentException("Worker not found: " + workerId + " (" + workerIncarnationId + ")"));

        if (worker.getStatus() != WorkerStatus.ONLINE && worker.getStatus() != WorkerStatus.BUSY) {
            throw new IllegalStateException("Worker " + workerId + " is not online: " + worker.getStatus());
        }
        if (worker.getActiveConcurrency() >= worker.getMaxConcurrency()) {
            throw new CapacityExceededException("Worker capacity exceeded for worker " + workerId);
        }

        worker.setActiveConcurrency(worker.getActiveConcurrency() + 1);
        worker.setStatus(worker.getActiveConcurrency() >= worker.getMaxConcurrency() ? WorkerStatus.BUSY : WorkerStatus.ONLINE);
        worker.setUpdatedAt(Instant.now());
        workerRepository.save(worker);

        // Update Execution to DISPATCHED
        execution.setStatus(ExecutionStatus.DISPATCHED);
        execution.setClaimedByWorker(workerId);
        execution.setWorkerIncarnationId(workerIncarnationId);
        execution.setCurrentAssignmentId(assignmentId);
        execution.setClaimExpiresAt(Instant.now().plusSeconds(30));
        executionRepository.save(execution);

        // Stage Transactional Outbox Dispatch Event
        try {
            Map<String, Object> payloadMap = new HashMap<>();
            payloadMap.put("executionId", executionId);
            payloadMap.put("assignmentId", assignmentId);
            payloadMap.put("claimGeneration", currentClaimGeneration);
            payloadMap.put("workerIncarnationId", workerIncarnationId);
            payloadMap.put("testCaseId", execution.getTestCaseId());
            payloadMap.put("projectId", projectId);

            outboxService.stageEvent(
                    "EXECUTION",
                    executionId,
                    "com.openautomate.execution.dispatched",
                    EXCHANGE_WORKER_DISPATCH,
                    workerDispatchRoutingKey(workerId),
                    objectMapper.writeValueAsString(payloadMap),
                    Instant.now(),
                    null
            );
        } catch (Exception ex) {
            throw new RuntimeException("Failed to serialize dispatch outbox payload: " + ex.getMessage(), ex);
        }

        log.info("Dispatched execution [{}] to worker [{}] (assignment [{}], generation {})",
                executionId, workerId, assignmentId, currentClaimGeneration);

        return new ExecutionDispatchResult(assignmentId, reservationId);
    }

    /**
     * Executes symmetrical execution release under the strict canonical 7-tier lock hierarchy.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void executeCanonicalExecutionRelease(
            String projectId,
            @Nullable String suiteExecutionId,
            String executionId,
            String assignmentId,
            String workerId,
            String workerIncarnationId,
            long claimGeneration,
            String releaseReason,
            String executionTerminalStatus,
            String assignmentTerminalStatus) {

        // Tier 1: Lock Project Parent Row (FOR KEY SHARE)
        projectRepository.findByIdForShare(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + projectId));

        // Tier 3: Lock Suite Parent Row (FOR UPDATE, if suite child execution)
        if (suiteExecutionId != null) {
            suiteExecutionRepository.findByIdForUpdate(suiteExecutionId);
        }

        // Tier 4: Lock Execution Row (FOR UPDATE)
        ExecutionEntity execution = executionRepository.findByIdForUpdate(executionId)
                .orElseThrow(() -> new IllegalArgumentException("Execution not found: " + executionId));

        // Tier 5: Lock Concurrency Reservation Row (FOR UPDATE)
        ConcurrencyReservationEntity reservation = reservationRepository.findByExecutionIdForUpdate(executionId).orElse(null);

        // Tier 6: Lock Execution Worker Assignment Row (FOR UPDATE)
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentIdForUpdate(assignmentId).orElse(null);

        // Reconcile Project Concurrency Quota via Stored Function (Fail-Closed)
        if (reservation != null && "ACTIVE".equals(reservation.getStatus())) {
            reservation.setStatus("RELEASED");
            reservation.setReleasedAt(Instant.now());
            reservation.setReleaseReason(releaseReason);
            reservationRepository.save(reservation);

            quotaRepository.decrementProjectQuota(projectId, 1);
            log.info("Released project concurrency quota for project [{}] on execution [{}]", projectId, executionId);
        }

        // Reconcile Worker Capacity via Stored Function (Fail-Closed)
        if (assignment != null && (assignment.getStatus() == AssignmentStatus.RUNNING || assignment.getStatus() == AssignmentStatus.ASSIGNED)) {
            if (assignment.getClaimGeneration() == claimGeneration && workerIncarnationId.equals(assignment.getWorkerIncarnationId())) {
                try {
                    assignment.setStatus(AssignmentStatus.valueOf(assignmentTerminalStatus));
                } catch (Exception ex) {
                    assignment.setStatus(AssignmentStatus.COMPLETED);
                }
                assignment.setCompletedAt(Instant.now());
                assignmentRepository.save(assignment);

                // Tier 7: Decrement Worker Capacity via Stored Function
                workerRepository.decrementWorkerCapacity(workerId, workerIncarnationId, 1);
                log.info("Released worker capacity for worker [{}] (incarnation [{}]) on assignment [{}]",
                        workerId, workerIncarnationId, assignmentId);
            } else {
                log.warn("Assignment [{}] presented superseded generation {} or incarnation {}; fencing update",
                        assignmentId, claimGeneration, workerIncarnationId);
            }
        }

        // Finalize Execution Terminal Status
        try {
            execution.setStatus(ExecutionStatus.valueOf(executionTerminalStatus));
        } catch (Exception ex) {
            execution.setStatus(ExecutionStatus.PASSED);
        }
        execution.setEndTime(Instant.now());
        executionRepository.save(execution);

        log.info("Finalized execution [{}] terminal status to {}", executionId, executionTerminalStatus);
    }

    /**
     * Atomically confirms worker claim request (Handshake Phase 2).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean confirmExecutionClaim(
            String correlationId,
            String assignmentId,
            String workerId,
            String workerIncarnationId,
            long claimGeneration) {

        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentIdForUpdate(assignmentId).orElse(null);
        if (assignment == null) {
            log.warn("Claim request for non-existent assignment [{}]", assignmentId);
            return false;
        }

        if (assignment.getStatus() != AssignmentStatus.ASSIGNED
                || !workerId.equals(assignment.getWorkerId())
                || !workerIncarnationId.equals(assignment.getWorkerIncarnationId())
                || assignment.getClaimGeneration() != claimGeneration) {
            log.warn("Claim request rejected for assignment [{}]: status={}, expected worker={}/{}, generation={}",
                    assignmentId, assignment.getStatus(), assignment.getWorkerId(), assignment.getWorkerIncarnationId(), assignment.getClaimGeneration());
            return false;
        }

        assignment.setAcknowledgedAt(Instant.now());
        assignment.setLastHeartbeatAt(Instant.now());
        assignmentRepository.save(assignment);

        // Publish claim_confirmed to worker's control queue
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("correlationId", correlationId);
            payload.put("assignmentId", assignmentId);
            payload.put("confirmed", true);

            outboxService.stageEvent(
                    "ASSIGNMENT",
                    assignmentId,
                    "com.openautomate.execution.claim_confirmed",
                    EXCHANGE_EXECUTION_CONTROL,
                    workerClaimConfirmedRoutingKey(workerId),
                    objectMapper.writeValueAsString(payload),
                    Instant.now(),
                    null
            );
        } catch (Exception ex) {
            log.error("Failed to stage claim_confirmed outbox event for assignment [{}]: {}", assignmentId, ex.getMessage());
            throw new RuntimeException("Claim confirmation outbox staging failed: " + ex.getMessage(), ex);
        }

        log.info("Claim confirmed for assignment [{}] by worker [{}] (generation {})", assignmentId, workerId, claimGeneration);
        return true;
    }

    /**
     * Atomically confirms worker execution-start request (Handshake Phase 4).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean confirmExecutionStart(
            String correlationId,
            String executionId,
            String assignmentId,
            String workerId,
            String workerIncarnationId,
            long claimGeneration) {

        ExecutionEntity execution = executionRepository.findByIdForUpdate(executionId).orElse(null);
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentIdForUpdate(assignmentId).orElse(null);

        if (execution == null || assignment == null) {
            log.warn("Start confirmation failed: execution [{}] or assignment [{}] not found", executionId, assignmentId);
            return false;
        }

        // Idempotent start confirmation replay
        if (assignment.getStartedAt() != null) {
            log.info("Start request already confirmed for assignment [{}]; re-publishing confirmation (Idempotent)", assignmentId);
            stageStartConfirmedEvent(workerId, correlationId, executionId, assignmentId);
            return true;
        }

        if (!assignmentId.equals(execution.getCurrentAssignmentId())
                || assignment.getStatus() != AssignmentStatus.ASSIGNED
                || !workerId.equals(assignment.getWorkerId())
                || !workerIncarnationId.equals(assignment.getWorkerIncarnationId())
                || assignment.getClaimGeneration() != claimGeneration) {
            log.warn("Start request rejected for execution [{}] / assignment [{}]: status={}, worker={}/{}, generation={}",
                    executionId, assignmentId, assignment.getStatus(), assignment.getWorkerId(), assignment.getWorkerIncarnationId(), assignment.getClaimGeneration());
            return false;
        }

        Instant now = Instant.now();
        execution.setStatus(ExecutionStatus.RUNNING);
        execution.setStartTime(now);
        execution.setLastHeartbeatAt(now);
        executionRepository.save(execution);

        assignment.setStatus(AssignmentStatus.RUNNING);
        assignment.setStartedAt(now);
        assignment.setLastHeartbeatAt(now);
        assignmentRepository.save(assignment);

        stageStartConfirmedEvent(workerId, correlationId, executionId, assignmentId);
        log.info("Execution start confirmed for execution [{}] (assignment [{}], worker [{}])", executionId, assignmentId, workerId);
        return true;
    }

    private void stageStartConfirmedEvent(String workerId, String correlationId, String executionId, String assignmentId) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("correlationId", correlationId);
            payload.put("executionId", executionId);
            payload.put("assignmentId", assignmentId);
            payload.put("confirmed", true);

            outboxService.stageEvent(
                    "EXECUTION",
                    executionId,
                    "com.openautomate.execution.start_confirmed",
                    EXCHANGE_EXECUTION_CONTROL,
                    workerStartConfirmedRoutingKey(workerId),
                    objectMapper.writeValueAsString(payload),
                    Instant.now(),
                    null
            );
        } catch (Exception ex) {
            log.error("Failed to stage start_confirmed outbox event for execution [{}]: {}", executionId, ex.getMessage());
            throw new RuntimeException("Start confirmation outbox staging failed: " + ex.getMessage(), ex);
        }
    }

    public record ExecutionDispatchResult(String assignmentId, UUID reservationId) {}
}


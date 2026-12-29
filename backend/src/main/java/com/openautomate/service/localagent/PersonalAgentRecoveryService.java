package com.openautomate.service.localagent;

import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ExecutionTarget;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Isolated 120-second disconnect recovery sweeper for PERSONAL_AGENT executions.
 * Preserves SHARED_GRID's 30-second recovery policy untouched.
 *
 * Recovery semantics (Revision 2.6 §9.4):
 * - recoveryDeadline = lastSuccessfulHeartbeatAt + 120s (90s lease + 30s grace)
 * - Pre-start (DISPATCHED, startedAt == null) past deadline -> CANCELLED + FENCED (no auto-retry)
 * - Post-start (RUNNING / WAITING_FOR_USER / CANCEL_PENDING) past deadline -> ERROR + failure_category = 'WORKER_CRASH_OR_TIMEOUT' (no auto-retry)
 */
@Service
public class PersonalAgentRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(PersonalAgentRecoveryService.class);
    public static final long RECOVERY_WINDOW_SECONDS = 120L;
    public static final String FAILURE_CATEGORY_WORKER_CRASH_OR_TIMEOUT = "WORKER_CRASH_OR_TIMEOUT";

    private static final List<ExecutionStatus> RECOVERABLE_STATUSES = List.of(
            ExecutionStatus.DISPATCHED,
            ExecutionStatus.RUNNING,
            ExecutionStatus.WAITING_FOR_USER,
            ExecutionStatus.CANCEL_PENDING
    );

    private final ExecutionJpaRepository executionRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionDispatchQueueJpaRepository queueRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final Clock clock;

    @Value("${openautomate.local-agent.recovery-window-seconds:120}")
    private long recoveryWindowSeconds = RECOVERY_WINDOW_SECONDS;

    @Autowired
    public PersonalAgentRecoveryService(
            ExecutionJpaRepository executionRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionDispatchQueueJpaRepository queueRepository,
            ExecutionWorkerJpaRepository workerRepository,
            @Autowired(required = false) Clock clock) {
        this.executionRepository = executionRepository;
        this.assignmentRepository = assignmentRepository;
        this.queueRepository = queueRepository;
        this.workerRepository = workerRepository;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Scheduled(fixedDelayString = "${openautomate.local-agent.recovery-sweep-interval-ms:15000}")
    @Transactional
    public int sweepExpiredPersonalAgentExecutions() {
        Instant now = clock.instant();
        List<ExecutionEntity> candidates = executionRepository.findActivePersonalAgentExecutions(RECOVERABLE_STATUSES);
        int recovered = 0;

        for (ExecutionEntity candidate : candidates) {
            if (recoverSingleIfExpired(candidate.getId(), now)) {
                recovered++;
            }
        }
        return recovered;
    }

    @Transactional
    public boolean recoverSingleIfExpired(String executionId, Instant now) {
        ExecutionEntity execution = executionRepository.findByIdForUpdate(executionId).orElse(null);
        if (execution == null
                || execution.getExecutionTarget() != ExecutionTarget.PERSONAL_AGENT
                || execution.getStatus().isTerminal()
                || !RECOVERABLE_STATUSES.contains(execution.getStatus())) {
            return false;
        }

        ExecutionWorkerAssignmentEntity assignment = execution.getCurrentAssignmentId() != null
                ? assignmentRepository.findByAssignmentIdForUpdate(execution.getCurrentAssignmentId()).orElse(null)
                : null;

        Instant deadline = computeRecoveryDeadline(execution, assignment);
        if (deadline == null || now.isBefore(deadline)) {
            return false;
        }

        boolean isPreStart = execution.getStatus() == ExecutionStatus.DISPATCHED
                && (assignment == null || assignment.getStartedAt() == null);

        if (isPreStart) {
            execution.setStatus(ExecutionStatus.CANCELLED);
            execution.setCleanupStatus("PRE_START_TIMEOUT");
            execution.setEndTime(now);
            execution.setDurationMs(0L);
            execution.setErrorMessage("Personal Agent disconnected before starting execution (120s recovery deadline exceeded)");
        } else {
            execution.setStatus(ExecutionStatus.ERROR);
            execution.setFailureCategory(FAILURE_CATEGORY_WORKER_CRASH_OR_TIMEOUT);
            execution.setCleanupStatus("OUTCOME_UNKNOWN");
            execution.setEndTime(now);
            execution.setDurationMs(execution.getStartTime() != null
                    ? Math.max(0L, Duration.between(execution.getStartTime(), now).toMillis())
                    : 0L);
            execution.setErrorMessage("Personal Agent disconnected or missed recovery deadline (" + recoveryWindowSeconds + "s)");
        }

        execution.setClaimGeneration(execution.getClaimGeneration() + 1);
        execution.setClaimExpiresAt(null);
        executionRepository.save(execution);

        if (assignment != null) {
            assignment.setStatus(AssignmentStatus.FENCED);
            assignment.setCompletedAt(now);
            assignment.setUploadTokenRevoked(true);
            assignment.setErrorSummary(execution.getErrorMessage());
            assignmentRepository.save(assignment);

            workerRepository.findByWorkerIdAndWorkerIncarnationId(
                    assignment.getWorkerId(), assignment.getWorkerIncarnationId()).ifPresent(w -> {
                w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
                if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
                    w.setStatus(WorkerStatus.ONLINE);
                }
                workerRepository.save(w);
            });
        }

        queueRepository.findByExecutionId(execution.getId()).ifPresent(q -> {
            q.setStatus(isPreStart ? DispatchQueueStatus.CANCELLED : DispatchQueueStatus.DEAD_LETTER);
            queueRepository.save(q);
        });

        log.warn("Recovered PERSONAL_AGENT execution [{}] (preStart={}) -> {} (deadline={})",
                execution.getId(), isPreStart, execution.getStatus(), deadline);
        return true;
    }

    public Instant computeRecoveryDeadline(ExecutionEntity execution, ExecutionWorkerAssignmentEntity assignment) {
        if (execution.getStatus() == ExecutionStatus.CANCEL_PENDING
                && assignment != null
                && assignment.getCancelAckExpiresAt() != null) {
            return assignment.getCancelAckExpiresAt();
        }
        Instant lastHeartbeat = null;
        if (assignment != null && assignment.getLastHeartbeatAt() != null) {
            lastHeartbeat = assignment.getLastHeartbeatAt();
        } else if (execution.getLastHeartbeatAt() != null) {
            lastHeartbeat = execution.getLastHeartbeatAt();
        } else if (assignment != null && assignment.getAssignedAt() != null) {
            lastHeartbeat = assignment.getAssignedAt();
        }
        return lastHeartbeat != null ? lastHeartbeat.plusSeconds(recoveryWindowSeconds) : null;
    }
}

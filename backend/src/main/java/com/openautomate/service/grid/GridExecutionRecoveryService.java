package com.openautomate.service.grid;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.exception.DatabaseClockUnavailableException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.WorkerCapabilityJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.cluster.ClusterSchedulerLeaderService;
import com.openautomate.service.storage.ArtifactStorageService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Service responsible for:
 * 1. Distributed Grid Execution Lease Recovery: Periodically detecting
 * abandoned or expired worker leases,
 * advancing claim generation to fence stale workers, applying exponential retry
 * backoff, or dead-lettering.
 * 2. Worker Liveness Monitoring: Marking stale workers OFFLINE and pruning
 * expired terminated workers.
 * 3. Incomplete / Abandoned Artifact Sweeper: Safely cleaning up temporary
 * upload artifacts (.tmp-*) left by crashed workers.
 * 4. Cluster-Safe Execution: Coordinating recovery runs through the elected
 * scheduler leader node and row-level locks.
 */
@Service
public class GridExecutionRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(GridExecutionRecoveryService.class);

    private final ExecutionJpaRepository executionRepository;
    private final ExecutionDispatchQueueJpaRepository queueRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final WorkerCapabilityJpaRepository capabilityRepository;
    private final ArtifactStorageService storageService;
    private final OpenAutomateProperties properties;
    private final PlatformTransactionManager transactionManager;
    private final ClusterSchedulerLeaderService leaderService;
    private final SecurityAuditService auditService;
    private final MeterRegistry meterRegistry;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Lazy
    @Autowired(required = false)
    private GridExecutionRecoveryService self;

    // Micrometer Metrics
    private Counter sweepsCounter;
    private Counter expiredDetectedCounter;
    private Counter requeuedCounter;
    private Counter deadLetteredCounter;
    private Counter fencedCounter;
    private Counter workersOfflineCounter;
    private Counter tempArtifactsCleanedCounter;
    private Timer sweepDurationTimer;

    @Autowired
    public GridExecutionRecoveryService(ExecutionJpaRepository executionRepository,
            ExecutionDispatchQueueJpaRepository queueRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionWorkerJpaRepository workerRepository,
            WorkerCapabilityJpaRepository capabilityRepository,
            ArtifactStorageService storageService,
            OpenAutomateProperties properties,
            @Autowired(required = false) PlatformTransactionManager transactionManager,
            @Autowired(required = false) ClusterSchedulerLeaderService leaderService,
            @Autowired(required = false) SecurityAuditService auditService,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.executionRepository = executionRepository;
        this.queueRepository = queueRepository;
        this.assignmentRepository = assignmentRepository;
        this.workerRepository = workerRepository;
        this.capabilityRepository = capabilityRepository;
        this.storageService = storageService;
        this.properties = properties;
        this.transactionManager = transactionManager;
        this.leaderService = leaderService;
        this.auditService = auditService;
        this.meterRegistry = meterRegistry;

        initializeMetrics();
    }

    public GridExecutionRecoveryService(ExecutionJpaRepository executionRepository,
            ExecutionDispatchQueueJpaRepository queueRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionWorkerJpaRepository workerRepository,
            WorkerCapabilityJpaRepository capabilityRepository,
            ArtifactStorageService storageService,
            OpenAutomateProperties properties,
            ClusterSchedulerLeaderService leaderService,
            SecurityAuditService auditService,
            MeterRegistry meterRegistry) {
        this(executionRepository, queueRepository, assignmentRepository, workerRepository,
                capabilityRepository, storageService, properties, null, leaderService, auditService, meterRegistry);
    }

    private void initializeMetrics() {
        if (meterRegistry != null) {
            sweepsCounter = Counter.builder("openautomate.grid.recovery.sweeps")
                    .description("Total number of grid recovery sweeps executed")
                    .register(meterRegistry);
            expiredDetectedCounter = Counter.builder("openautomate.grid.recovery.expired_detected")
                    .description("Total number of expired grid execution leases detected")
                    .register(meterRegistry);
            requeuedCounter = Counter.builder("openautomate.grid.recovery.requeued")
                    .description("Total number of grid executions requeued for retry")
                    .register(meterRegistry);
            deadLetteredCounter = Counter.builder("openautomate.grid.recovery.dead_lettered")
                    .description("Total number of grid executions transitioned to dead-letter")
                    .register(meterRegistry);
            fencedCounter = Counter.builder("openautomate.grid.recovery.fenced")
                    .description("Total number of stale grid workers fenced")
                    .register(meterRegistry);
            workersOfflineCounter = Counter.builder("openautomate.grid.recovery.workers_offline")
                    .description("Total number of workers marked offline due to missed heartbeats")
                    .register(meterRegistry);
            tempArtifactsCleanedCounter = Counter.builder("openautomate.grid.recovery.temp_artifacts_cleaned")
                    .description("Total number of abandoned temporary upload files cleaned")
                    .register(meterRegistry);
            sweepDurationTimer = Timer.builder("openautomate.grid.recovery.sweep_duration")
                    .description("Execution duration of grid recovery sweep")
                    .register(meterRegistry);
        }
    }

    /**
     * Checks whether the current Control Plane node is authorized to execute
     * cluster-wide maintenance tasks.
     * Standalone single nodes or nodes where leader election is disabled always
     * return true.
     */
    public boolean isLeaderNode() {
        if (leaderService == null) {
            return true;
        }
        if (properties.getCluster() != null && !properties.getCluster().isLeaderElectionEnabled()) {
            return true;
        }
        return leaderService.isLeader();
    }

    /**
     * Scheduled wrapper gating expired grid lease recovery behind startup readiness.
     */
    @Scheduled(scheduler = "recoveryTaskScheduler", fixedDelayString = "${openautomate.grid.recovery-interval-ms:10000}", initialDelayString = "${openautomate.grid.recovery-initial-delay-ms:5000}")
    public int scheduledRecoverExpiredGridAssignments() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        return recoverExpiredGridAssignments();
    }

    /**
     * Periodic background scanner identifying expired execution leases and
     * abandoned grid assignments.
     * Enforces bounded batch processing and executes each assignment recovery in an
     * isolated transaction.
     *
     * @return number of expired assignments successfully recovered
     */
    public int recoverExpiredGridAssignments() {
        if (!isLeaderNode()) {
            log.info(
                    "Skipping grid execution recovery sweep: current node is not the scheduler leader (leaderService={}, clusterLeaderElectionEnabled={})",
                    leaderService != null ? leaderService.isLeader() : "null",
                    properties.getCluster() != null ? properties.getCluster().isLeaderElectionEnabled() : "null");
            return 0;
        }

        OpenAutomateProperties.GridProperties gridProps = properties.getGrid();
        if (gridProps == null || !gridProps.isEnabled()) {
            log.info("Skipping grid execution recovery sweep: grid is disabled");
            return 0;
        }

        if (sweepsCounter != null) {
            sweepsCounter.increment();
        }

        long startTime = System.currentTimeMillis();
        int recoveredTotal = 0;

        try {
            int batchSize = gridProps.getRecoveryBatchSize();
            int gracePeriodSeconds = gridProps.getLeaseGracePeriodSeconds();
            Instant now = getAuthoritativeDatabaseTime();
            Instant expirationThreshold = now.minusSeconds(gracePeriodSeconds);

            // 1. Query candidate in-flight tasks from the dispatch queue
            List<ExecutionDispatchQueueEntity> inFlightTasks = queueRepository.findInFlightTasks();
            if (inFlightTasks == null || inFlightTasks.isEmpty()) {
                return 0;
            }

            int processedInBatch = 0;
            for (ExecutionDispatchQueueEntity queueItem : inFlightTasks) {
                if (processedInBatch >= batchSize) {
                    break;
                }

                String executionId = queueItem.getExecutionId();
                String queueId = queueItem.getQueueId();

                // Check candidate qualification before acquiring lock to minimize row-lock
                // contention
                boolean candidate = isRecoveryCandidate(queueItem, expirationThreshold);
                if (!candidate) {
                    continue;
                }

                if (expiredDetectedCounter != null) {
                    expiredDetectedCounter.increment();
                }

                boolean recovered = false;
                try {
                    if (transactionManager != null) {
                        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                        recovered = Boolean.TRUE
                                .equals(txTemplate.execute(status -> recoverSingleAssignment(queueId, executionId)));
                    } else {
                        recovered = recoverSingleAssignment(queueId, executionId);
                    }
                } catch (Exception ex) {
                    log.error("Failed to recover task [{}] for execution [{}]: {}", queueId, executionId,
                            ex.getMessage(), ex);
                }

                if (recovered) {
                    recoveredTotal++;
                    processedInBatch++;
                }
            }

            if (recoveredTotal > 0) {
                log.info(
                        "Grid execution recovery sweep completed: successfully recovered {} abandoned/expired assignment(s)",
                        recoveredTotal);
            }
        } catch (Exception e) {
            log.error("Unhandled exception during grid execution recovery sweep: {}", e.getMessage(), e);
        } finally {
            if (sweepDurationTimer != null) {
                sweepDurationTimer.record(Duration.ofMillis(System.currentTimeMillis() - startTime));
            }
        }

        return recoveredTotal;
    }

    /**
     * Checks if a queue task is a candidate for lease recovery:
     * (1) execution lease is expired, or
     * (2) assigned worker is TERMINATED or OFFLINE.
     */
    private boolean isRecoveryCandidate(ExecutionDispatchQueueEntity queueItem, Instant expirationThreshold) {
        Optional<ExecutionEntity> execOpt = executionRepository.findById(queueItem.getExecutionId());
        if (execOpt.isEmpty()) {
            return true; // Orphaned queue item without parent execution
        }

        ExecutionEntity exec = execOpt.get();
        if (exec.getClaimExpiresAt() != null && exec.getClaimExpiresAt().isBefore(expirationThreshold)) {
            return true;
        }

        // Also check if assigned worker is TERMINATED
        if (queueItem.getAssignedWorkerId() != null && queueItem.getAssignedWorkerIncarnationId() != null) {
            Optional<ExecutionWorkerEntity> workerOpt = workerRepository.findByWorkerIdAndWorkerIncarnationId(
                    queueItem.getAssignedWorkerId(), queueItem.getAssignedWorkerIncarnationId());
            if (workerOpt.isPresent()) {
                WorkerStatus ws = workerOpt.get().getStatus();
                if (ws == WorkerStatus.TERMINATED) {
                    return true;
                }
            } else {
                return true; // Worker registration record missing
            }
        }

        return false;
    }

    /**
     * Recovers a single expired grid assignment within an isolated transaction
     * (Propagation.REQUIRES_NEW).
     * Guarantees that failure or lock contention on one execution does not abort
     * recovery for other tasks in the batch.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recoverSingleAssignmentTransactional(String queueId, String executionId) {
        return recoverSingleAssignment(queueId, executionId);
    }

    /**
     * Recovers a single expired or abandoned assignment using strict row-level
     * pessimistic locking and generation fencing.
     */
    @Transactional
    public boolean recoverSingleAssignment(String queueId, String executionId) {
        // 1. Lock the parent ExecutionEntity under SELECT ... FOR UPDATE
        Optional<ExecutionEntity> execOpt = executionRepository.findByIdForUpdate(executionId);
        if (execOpt.isEmpty()) {
            log.warn("Recovery sweeper: Parent execution [{}] missing for queue item [{}]. Dead-lettering queue item.",
                    executionId, queueId);
            queueRepository.findById(queueId).ifPresent(q -> {
                q.setStatus(DispatchQueueStatus.DEAD_LETTER);
                queueRepository.save(q);
            });
            return true;
        }

        ExecutionEntity execution = execOpt.get();

        // 2. Lock and retrieve dispatch queue entity
        Optional<ExecutionDispatchQueueEntity> queueOpt = queueRepository.findByExecutionId(executionId);
        if (queueOpt.isEmpty()) {
            log.warn("Recovery sweeper: Dispatch queue item missing for execution [{}].", executionId);
            return false;
        }

        ExecutionDispatchQueueEntity queue = queueOpt.get();

        // 3. Skip if queue is not in flight (e.g. already recovered, requeued,
        // completed, or dead-lettered)
        if (queue.getStatus() != DispatchQueueStatus.CLAIMED && queue.getStatus() != DispatchQueueStatus.ASSIGNED) {
            log.debug("Recovery sweeper: Queue item [{}] is not in-flight (status: {}). Skipping recovery.",
                    queue.getQueueId(), queue.getStatus());
            return false;
        }

        Instant now = getAuthoritativeDatabaseTime();

        // 4. Concurrency Guard: Re-verify lease under pessimistic row lock using
        // PostgreSQL database time
        boolean workerTerminated = isAssignedWorkerTerminated(queue);
        if (!workerTerminated && isExecutionLeaseValid(execution)) {
            log.debug("Recovery skipped for execution [{}]: worker heartbeat extended lease under lock (expires: {})",
                    executionId, execution.getClaimExpiresAt());
            return false;
        }

        // 5. Handle Explicit User Cancellation
        if (execution.getStatus() == ExecutionStatus.CANCEL_PENDING ||
                execution.getStatus() == ExecutionStatus.CANCELLED ||
                execution.getCancellationRequestedAt() != null) {
            finalizeCancelledAssignment(execution, queue, now);
            return true;
        }

        // 6. Evaluate Retry Policy vs Dead-Letter Threshold
        int currentAttempts = queue.getAttempts();
        int maxAttempts = queue.getMaxAttempts() > 0 ? queue.getMaxAttempts() : 3;
        long oldGeneration = execution.getClaimGeneration();
        long newGeneration = oldGeneration + 1;
        String staleWorkerIdentity = execution.getClaimedByWorker();

        if (currentAttempts < maxAttempts) {
            // Requeue execution with exponential backoff: attempt 1 -> 5s, attempt 2 ->
            // 15s, attempt 3 -> 45s
            int delaySeconds = (int) (5 * Math.pow(3, Math.max(0, currentAttempts - 1)));
            Instant nextVisibleAt = now.plusSeconds(delaySeconds);

            // Update Queue: return to QUEUED with backoff visibility
            queue.setStatus(DispatchQueueStatus.QUEUED);
            queue.setNextVisibleAt(nextVisibleAt);
            queue.setAssignedWorkerId(null);
            queue.setAssignedWorkerIncarnationId(null);
            queueRepository.save(queue);

            // Update Execution: clear ownership, advance claim generation (fencing stale
            // worker)
            execution.setStatus(ExecutionStatus.QUEUED);
            execution.setClaimedByWorker(null);
            execution.setClaimExpiresAt(null);
            execution.setClaimGeneration(newGeneration);
            execution.setLastHeartbeatAt(now);
            executionRepository.save(execution);

            // Finalize prior assignment attempt in ledger & revoke upload token (releases
            // capacity per transitioned assignment)
            int finalizedRequeue = finalizeActiveAssignments(executionId, AssignmentStatus.FAILED,
                    "Execution lease expired; worker became unresponsive (attempt " + currentAttempts + "/"
                            + maxAttempts + ")",
                    now, true);

            if (requeuedCounter != null) {
                requeuedCounter.increment();
            }
            if (fencedCounter != null) {
                fencedCounter.increment();
            }

            log.warn(
                    "Recovered abandoned execution [{}] (attempt {}/{}). Advanced claim generation {} -> {}. Requeued with {}s backoff (visible at {}).",
                    executionId, currentAttempts, maxAttempts, oldGeneration, newGeneration, delaySeconds,
                    nextVisibleAt);

            recordRecoveryAudit("GRID_EXECUTION_REQUEUED", execution, Map.of(
                    "executionId", executionId,
                    "attempt", currentAttempts,
                    "maxAttempts", maxAttempts,
                    "delaySeconds", delaySeconds,
                    "fencedGeneration", oldGeneration,
                    "newGeneration", newGeneration));

            return true;
        } else {
            // Max attempts exhausted: transition to DEAD_LETTER and mark execution ERROR
            queue.setStatus(DispatchQueueStatus.DEAD_LETTER);
            queueRepository.save(queue);

            execution.setStatus(ExecutionStatus.ERROR);
            execution.setErrorMessage("Execution failed after " + currentAttempts
                    + " attempt(s): Worker lease expired or worker crashed");
            execution.setEndTime(now);
            execution.setClaimGeneration(newGeneration);
            executionRepository.save(execution);

            // Finalize prior assignment attempt in ledger & revoke upload token (releases
            // capacity per transitioned assignment)
            int finalizedDeadLetter = finalizeActiveAssignments(executionId, AssignmentStatus.FAILED,
                    "Execution dead-lettered after " + currentAttempts + " attempt(s)",
                    now, true);

            if (deadLetteredCounter != null) {
                deadLetteredCounter.increment();
            }
            if (fencedCounter != null) {
                fencedCounter.increment();
            }

            log.error(
                    "Execution [{}] dead-lettered after {} attempt(s). Advanced claim generation {} -> {}. Set status=ERROR.",
                    executionId, currentAttempts, oldGeneration, newGeneration);

            recordRecoveryAudit("GRID_EXECUTION_DEAD_LETTERED", execution, Map.of(
                    "executionId", executionId,
                    "attempt", currentAttempts,
                    "maxAttempts", maxAttempts,
                    "fencedGeneration", oldGeneration,
                    "newGeneration", newGeneration));

            return true;
        }
    }

    private boolean isAssignedWorkerTerminated(ExecutionDispatchQueueEntity queue) {
        if (queue.getAssignedWorkerId() != null && queue.getAssignedWorkerIncarnationId() != null) {
            Optional<ExecutionWorkerEntity> workerOpt = workerRepository.findByWorkerIdAndWorkerIncarnationId(
                    queue.getAssignedWorkerId(), queue.getAssignedWorkerIncarnationId());
            return workerOpt.isPresent() && workerOpt.get().getStatus() == WorkerStatus.TERMINATED;
        }
        return false;
    }

    private void finalizeCancelledAssignment(ExecutionEntity execution, ExecutionDispatchQueueEntity queue,
            Instant now) {
        long oldGen = execution.getClaimGeneration();
        long newGen = oldGen + 1;
        String staleWorker = execution.getClaimedByWorker();

        queue.setStatus(DispatchQueueStatus.CANCELLED);
        queueRepository.save(queue);

        execution.setStatus(ExecutionStatus.CANCELLED);
        execution.setClaimGeneration(newGen);
        execution.setClaimedByWorker(null);
        execution.setClaimExpiresAt(null);
        execution.setEndTime(now);
        executionRepository.save(execution);

        int finalizedCancelled = finalizeActiveAssignments(execution.getId(), AssignmentStatus.CANCELLED,
                "Execution cancelled by user or suite abort", now, true);

        log.info("Recovery sweeper finalized cancelled execution [{}]: advanced generation {} -> {}",
                execution.getId(), oldGen, newGen);
    }

    private int finalizeActiveAssignments(String executionId, AssignmentStatus terminalStatus,
            String errorSummary, Instant now, boolean revokeUploadToken) {
        List<ExecutionWorkerAssignmentEntity> activeAssignments = assignmentRepository
                .findActiveByExecutionId(executionId);
        int count = 0;
        for (ExecutionWorkerAssignmentEntity assignment : activeAssignments) {
            assignment.setStatus(terminalStatus);
            assignment.setErrorSummary(errorSummary);
            assignment.setCompletedAt(now);
            if (revokeUploadToken) {
                assignment.setUploadTokenRevoked(true);
            }
            assignmentRepository.save(assignment);

            // Exactly-once capacity accounting: release exactly 1 capacity slot for each
            // active assignment transitioned to terminal
            decrementWorkerActiveConcurrency(null, assignment.getWorkerId(), assignment.getWorkerIncarnationId());
            count++;
        }
        return count;
    }

    private void decrementWorkerActiveConcurrency(String claimedByWorker, String assignedWorkerId,
            String assignedWorkerIncarnationId) {
        String workerId = assignedWorkerId;
        String incarnationId = assignedWorkerIncarnationId;

        if ((workerId == null || incarnationId == null) && claimedByWorker != null && claimedByWorker.contains(":")) {
            String[] parts = claimedByWorker.split(":", 2);
            workerId = parts[0];
            incarnationId = parts[1];
        }

        if (workerId != null && incarnationId != null) {
            workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).ifPresent(w -> {
                w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
                if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
                    w.setStatus(WorkerStatus.ONLINE);
                }
                workerRepository.save(w);
            });
        }
    }

    /**
     * Scheduled wrapper gating worker liveness sweep behind startup readiness without opening idle DB transactions.
     */
    @Scheduled(scheduler = "recoveryTaskScheduler", fixedDelayString = "${openautomate.grid.worker-sweep-interval-ms:15000}", initialDelayString = "${openautomate.grid.worker-sweep-initial-delay-ms:10000}")
    public int scheduledSweepWorkerLiveness() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        int markedOfflineCount = (self != null ? self : this).sweepWorkerLiveness();
        (self != null ? self : this).pruneTerminatedWorkersSafely();
        return markedOfflineCount;
    }

    /**
     * Periodic scanner monitoring worker liveness:
     * 1. Detects workers that stopped sending heartbeats past the offline threshold
     * and marks them OFFLINE.
     * 2. Prunes terminated workers older than the retention period (default: 7
     * days) to prevent table bloat.
     *
     * @return number of workers marked offline
     */
    @Transactional
    public int sweepWorkerLiveness() {
        if (!isLeaderNode()) {
            return 0;
        }

        OpenAutomateProperties.GridProperties gridProps = properties.getGrid();
        if (gridProps == null || !gridProps.isEnabled()) {
            return 0;
        }

        Instant now = Instant.now();
        int offlineThresholdSeconds = gridProps.getWorkerOfflineThresholdSeconds() > 0
                ? gridProps.getWorkerOfflineThresholdSeconds()
                : 15;
        Instant threshold = now.minusSeconds(offlineThresholdSeconds);
        // Personal Agents heartbeat every 15s (vs 5s for Grid workers); allow 3 missed beats (45s) before marking OFFLINE.
        int personalAgentOfflineThresholdSeconds = Math.max(45, offlineThresholdSeconds * 3);
        Instant personalAgentThreshold = now.minusSeconds(personalAgentOfflineThresholdSeconds);

        List<ExecutionWorkerEntity> staleWorkers = workerRepository.findStaleActiveWorkers(threshold);
        int markedOfflineCount = 0;

        for (ExecutionWorkerEntity worker : staleWorkers) {
            boolean isPersonalAgent = "PERSONAL_AGENT".equals(worker.getWorkerScope());
            if (isPersonalAgent && worker.getLastHeartbeatAt() != null
                    && !worker.getLastHeartbeatAt().isBefore(personalAgentThreshold)) {
                continue;
            }
            int effectiveThreshold = isPersonalAgent ? personalAgentOfflineThresholdSeconds : offlineThresholdSeconds;
            worker.setStatus(WorkerStatus.OFFLINE);
            workerRepository.save(worker);
            markedOfflineCount++;

            if (workersOfflineCounter != null) {
                workersOfflineCounter.increment();
            }

            log.warn("Worker [{}:{}] marked OFFLINE after missing heartbeats for > {}s (last heartbeat: {})",
                    worker.getWorkerId(), worker.getWorkerIncarnationId(), effectiveThreshold,
                    worker.getLastHeartbeatAt());

            if (auditService != null) {
                auditService.recordAuditEvent(
                        "GRID_WORKER_OFFLINE",
                        null,
                        "system:worker-grid",
                        null,
                        "worker-health-monitor",
                        Map.of(
                                "workerId", worker.getWorkerId(),
                                "workerIncarnationId", worker.getWorkerIncarnationId(),
                                "lastHeartbeatAt", String.valueOf(worker.getLastHeartbeatAt())));
            }
        }

        return markedOfflineCount;
    }

    /**
     * Prunes terminated workers older than retention days in an isolated transaction
     * so any FK constraint or cleanup error cannot roll back the liveness sweep.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void pruneTerminatedWorkersSafely() {
        if (!isLeaderNode()) {
            return;
        }
        OpenAutomateProperties.GridProperties gridProps = properties.getGrid();
        if (gridProps == null || !gridProps.isEnabled()) {
            return;
        }
        int pruneDays = gridProps.getWorkerPruneRetentionDays() > 0 ? gridProps.getWorkerPruneRetentionDays() : 7;
        Instant pruneCutoff = Instant.now().minus(Duration.ofDays(pruneDays));
        try {
            int prunedWorkers = workerRepository.pruneTerminatedWorkers(pruneCutoff);
            if (prunedWorkers > 0) {
                log.info("Pruned {} terminated worker(s) older than {} days", prunedWorkers, pruneDays);
            }
        } catch (Exception e) {
            log.warn("Failed to prune terminated workers: {}", e.getMessage());
        }
    }

    /**
     * Scheduled wrapper gating orphaned artifact temp cleanup behind startup readiness.
     */
    @Scheduled(scheduler = "maintenanceTaskScheduler", fixedDelayString = "${openautomate.grid.artifact-sweep-interval-ms:60000}", initialDelayString = "${openautomate.grid.artifact-sweep-initial-delay-ms:30000}")
    public int scheduledSweepIncompleteArtifacts() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        return sweepIncompleteArtifacts();
    }

    /**
     * Periodic scanner safely cleaning up abandoned temporary upload files (.tmp-*)
     * left by crashed workers
     * or interrupted streaming uploads.
     *
     * @return number of deleted temporary files
     */
    public int sweepIncompleteArtifacts() {
        if (!isLeaderNode()) {
            return 0;
        }

        OpenAutomateProperties.GridProperties gridProps = properties.getGrid();
        if (gridProps == null || !gridProps.isEnabled()) {
            return 0;
        }

        int retentionMinutes = gridProps.getTempArtifactRetentionMinutes() > 0
                ? gridProps.getTempArtifactRetentionMinutes()
                : 60;

        int deletedCount = storageService.cleanupOrphanedTempFiles(Duration.ofMinutes(retentionMinutes));
        if (deletedCount > 0) {
            if (tempArtifactsCleanedCounter != null) {
                tempArtifactsCleanedCounter.increment(deletedCount);
            }
            log.info("Cleaned up {} abandoned temporary artifact file(s) older than {} minutes", deletedCount,
                    retentionMinutes);
        }

        return deletedCount;
    }

    private boolean isExecutionLeaseValid(ExecutionEntity execution) {
        if (execution == null || execution.getId() == null) {
            return false;
        }
        Boolean valid;
        try {
            valid = executionRepository.isClaimLeaseValid(execution.getId());
        } catch (Exception ex) {
            log.error("Database clock lease check query failed for execution [{}]: {}",
                    execution.getId(), ex.getMessage());
            throw new DatabaseClockUnavailableException(
                    "Authoritative database clock is unavailable for lease validation", ex);
        }
        if (valid == null) {
            log.error("Database clock query returned null for lease validity on execution [{}]", execution.getId());
            throw new DatabaseClockUnavailableException(
                    "Authoritative database clock returned null for lease validation");
        }
        return valid;
    }

    private Instant getAuthoritativeDatabaseTime() {
        Instant dbTime;
        try {
            dbTime = executionRepository.getCurrentDatabaseTime();
        } catch (Exception ex) {
            log.error("Failed to retrieve authoritative database clock timestamp: {}", ex.getMessage());
            throw new DatabaseClockUnavailableException("Authoritative database clock is unavailable", ex);
        }
        if (dbTime == null) {
            log.error("Authoritative database clock query returned null");
            throw new DatabaseClockUnavailableException("Authoritative database clock returned null");
        }
        return dbTime;
    }

    private void recordRecoveryAudit(String action, ExecutionEntity execution, Map<String, Object> details) {
        if (auditService != null) {
            try {
                String projectId = execution.getProject() != null ? execution.getProject().getId() : null;
                Map<String, Object> enrichedDetails = new LinkedHashMap<>(details != null ? details : Map.of());
                if (projectId != null) {
                    enrichedDetails.put("projectId", projectId);
                }
                auditService.recordAuditEvent(
                        action,
                        null,
                        "system:reconciliation",
                        null,
                        "grid-recovery",
                        enrichedDetails);
            } catch (Exception ex) {
                log.warn("Failed to record recovery audit event {}: {}", action, ex.getMessage());
            }
        }
    }
}

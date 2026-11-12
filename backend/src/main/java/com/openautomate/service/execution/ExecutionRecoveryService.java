package com.openautomate.service.execution;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteTestCaseExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.SuiteTestCaseExecutionEntity;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.cluster.ClusterNodeRegistryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Service responsible for:
 * 1. Startup recovery: sweeping orphaned in-flight executions left by server crashes or restarts,
 *    strictly isolated to prior local incarnations and expired leases without aborting healthy peer runs.
 * 2. Periodic single execution lease recovery: detecting abandoned or stale workers whose lease has expired
 *    under Policy A (claim_expires_at < clock_timestamp()), atomically advancing claim_generation.
 * 3. Periodic suite execution lease recovery: executing the 5-phase suite recovery lifecycle with child execution
 *    drain and parent-first, child-second locking protocol.
 */
@Service
public class ExecutionRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionRecoveryService.class);

    private static final List<ExecutionStatus> ACTIVE_EXECUTION_STATUSES = List.of(
            ExecutionStatus.RUNNING,
            ExecutionStatus.CANCEL_PENDING
    );

    private static final List<SuiteExecutionStatus> ACTIVE_SUITE_STATUSES = List.of(
            SuiteExecutionStatus.RUNNING,
            SuiteExecutionStatus.CANCEL_PENDING
    );

    private final ExecutionJpaRepository executionJpaRepository;
    private final SuiteExecutionJpaRepository suiteExecutionJpaRepository;
    private final SuiteTestCaseExecutionJpaRepository suiteTestCaseExecutionJpaRepository;
    private final SecurityAuditService securityAuditService;
    private final ExecutionHeartbeatService heartbeatService;
    private final ClusterNodeRegistryService clusterNodeRegistryService;
    private final com.openautomate.repository.ExecutionDispatchQueueJpaRepository queueRepository;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Lazy
    @Autowired(required = false)
    private ExecutionRecoveryService self;

    public ExecutionRecoveryService(ExecutionJpaRepository executionJpaRepository,
                                    SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                    SecurityAuditService securityAuditService,
                                    ExecutionHeartbeatService heartbeatService) {
        this(executionJpaRepository, suiteExecutionJpaRepository, null, securityAuditService, heartbeatService, null, null);
    }

    public ExecutionRecoveryService(ExecutionJpaRepository executionJpaRepository,
                                    SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                    SuiteTestCaseExecutionJpaRepository suiteTestCaseExecutionJpaRepository,
                                    SecurityAuditService securityAuditService,
                                    ExecutionHeartbeatService heartbeatService,
                                    ClusterNodeRegistryService clusterNodeRegistryService) {
        this(executionJpaRepository, suiteExecutionJpaRepository, suiteTestCaseExecutionJpaRepository,
                securityAuditService, heartbeatService, clusterNodeRegistryService, null);
    }

    @Autowired
    public ExecutionRecoveryService(@Autowired(required = false) ExecutionJpaRepository executionJpaRepository,
                                    @Autowired(required = false) SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                    @Autowired(required = false) SuiteTestCaseExecutionJpaRepository suiteTestCaseExecutionJpaRepository,
                                    @Autowired(required = false) SecurityAuditService securityAuditService,
                                    @Autowired(required = false) ExecutionHeartbeatService heartbeatService,
                                    @Autowired(required = false) ClusterNodeRegistryService clusterNodeRegistryService,
                                    @Autowired(required = false) com.openautomate.repository.ExecutionDispatchQueueJpaRepository queueRepository) {
        this.executionJpaRepository = executionJpaRepository;
        this.suiteExecutionJpaRepository = suiteExecutionJpaRepository;
        this.suiteTestCaseExecutionJpaRepository = suiteTestCaseExecutionJpaRepository;
        this.securityAuditService = securityAuditService;
        this.heartbeatService = heartbeatService;
        this.clusterNodeRegistryService = clusterNodeRegistryService;
        this.queueRepository = queueRepository;
    }

    /**
     * Startup recovery sweeper triggered upon ApplicationReadyEvent.
     * Sweeps orphaned executions and suites left by previous local incarnations or expired leases,
     * maintaining node isolation so healthy peer nodes in a cluster are unaffected.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Order(30)
    @Transactional
    public void onStartup() {
        recoverOrphanedOnStartup();
    }

    /**
     * Recovers orphaned executions and suites left by server restarts.
     * Evaluates local node identification to preserve active valid leases of peer nodes.
     *
     * @return total number of orphaned executions and suites recovered
     */
    @Transactional
    public int recoverOrphanedOnStartup() {
        if (executionJpaRepository == null && suiteExecutionJpaRepository == null) {
            return 0;
        }

        Instant now = Instant.now();
        int recoveredExecutions = 0;
        int recoveredSuites = 0;

        String localNodeId = clusterNodeRegistryService != null ? clusterNodeRegistryService.getNodeId() : "local-node";
        String localIncarnationId = clusterNodeRegistryService != null ? clusterNodeRegistryService.getIncarnationId() : "default";
        String currentWorkerPrefix = localNodeId + ":" + localIncarnationId + ":";

        if (clusterNodeRegistryService != null) {
            if (executionJpaRepository != null) {
                recoveredExecutions = executionJpaRepository.recoverOrphanedOnStartupIsolated(
                        ACTIVE_EXECUTION_STATUSES,
                        ExecutionStatus.ERROR,
                        "UNCONFIRMED_TIMEOUT",
                        now,
                        "Execution aborted: server process restarted while execution was in-flight",
                        localNodeId,
                        currentWorkerPrefix,
                        now
                );
            }

            if (suiteExecutionJpaRepository != null) {
                recoveredSuites = suiteExecutionJpaRepository.recoverOrphanedSuitesOnStartupIsolated(
                        ACTIVE_SUITE_STATUSES,
                        SuiteExecutionStatus.ERROR,
                        "UNCONFIRMED_TIMEOUT",
                        now,
                        "Suite execution aborted: server process restarted while suite was in-flight",
                        localNodeId,
                        currentWorkerPrefix,
                        now
                );
            }
        } else {
            if (executionJpaRepository != null) {
                recoveredExecutions = executionJpaRepository.recoverOrphanedOnStartup(
                        ACTIVE_EXECUTION_STATUSES,
                        ExecutionStatus.ERROR,
                        "UNCONFIRMED_TIMEOUT",
                        now,
                        "Execution aborted: server process restarted while execution was in-flight"
                );
            }

            if (suiteExecutionJpaRepository != null) {
                recoveredSuites = suiteExecutionJpaRepository.recoverOrphanedSuitesOnStartup(
                        ACTIVE_SUITE_STATUSES,
                        SuiteExecutionStatus.ERROR,
                        "UNCONFIRMED_TIMEOUT",
                        now,
                        "Suite execution aborted: server process restarted while suite was in-flight"
                );
            }
        }

        if (recoveredExecutions > 0 || recoveredSuites > 0) {
            log.warn("Isolated startup recovery completed on node '{}': recovered {} orphaned execution(s) and {} orphaned suite(s)",
                    localNodeId, recoveredExecutions, recoveredSuites);

            if (securityAuditService != null) {
                try {
                    securityAuditService.recordAuditEvent(
                            "STARTUP_RECOVERY_COMPLETED",
                            null,
                            "system:reconciliation",
                            null,
                            "execution-recovery",
                            Map.of(
                                    "nodeId", localNodeId,
                                    "recoveredExecutions", recoveredExecutions,
                                    "recoveredSuites", recoveredSuites,
                                    "timestamp", now.toString()
                            )
                    );
                } catch (Exception ex) {
                    log.warn("Failed to audit startup recovery: {}", ex.getMessage());
                }
            }
        } else {
            log.info("Isolated startup recovery sweep completed on node '{}': zero orphaned executions found.", localNodeId);
        }

        return recoveredExecutions + recoveredSuites;
    }

    /**
     * Scheduled wrapper detecting expired worker leases once startup bootstrap/recovery completes.
     */
    @Scheduled(scheduler = "recoveryTaskScheduler", fixedDelayString = "${openautomate.execution.recovery-interval-ms:30000}", initialDelay = 10000)
    public int scheduledRecoverExpiredExecutions() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        return (self != null ? self : this).recoverExpiredExecutions();
    }

    /**
     * Periodic scanner detecting expired worker leases for single test case executions under Policy A.
     * Candidate executions are in RUNNING or CANCEL_PENDING status with claim_expires_at < clock_timestamp().
     * Atomically advances claim_generation and transitions execution to ERROR.
     *
     * @return number of expired executions successfully recovered
     */
    @Transactional
    public int recoverExpiredExecutions() {
        if (executionJpaRepository == null) {
            return 0;
        }

        Instant now = Instant.now();
        List<ExecutionEntity> expiredCandidates = executionJpaRepository.findExpiredExecutions(ACTIVE_EXECUTION_STATUSES, now);
        if (expiredCandidates == null || expiredCandidates.isEmpty()) {
            return 0;
        }

        int recoveredCount = 0;
        for (ExecutionEntity candidate : expiredCandidates) {
            String executionId = candidate.getId();

            // Distributed grid execution: leave for GridExecutionRecoveryService to apply retry/backoff policy
            if (queueRepository != null && queueRepository.findByExecutionId(executionId).isPresent()) {
                continue;
            }

            long oldGeneration = candidate.getClaimGeneration();

            int updated = executionJpaRepository.recoverExpiredExecution(
                    executionId,
                    ACTIVE_EXECUTION_STATUSES,
                    now,
                    ExecutionStatus.ERROR,
                    "UNCONFIRMED_TIMEOUT",
                    now,
                    "Execution lease expired: worker became stale or unresponsive"
            );

            if (updated > 0) {
                recoveredCount++;
                if (heartbeatService != null) {
                    heartbeatService.unregister(executionId);
                }

                log.warn("Recovered expired execution '{}': advanced generation {} -> {}, set status=ERROR (UNCONFIRMED_TIMEOUT)",
                        executionId, oldGeneration, (oldGeneration + 1));

                if (securityAuditService != null) {
                    try {
                        String projectId = candidate.getProject() != null ? candidate.getProject().getId() : null;
                        securityAuditService.recordProjectAuditEvent(
                                "EXECUTION_RECOVERED_LEASE_EXPIRED",
                                null,
                                "system:reconciliation",
                                projectId,
                                Map.of(
                                        "executionId", executionId,
                                        "fencedGeneration", oldGeneration,
                                        "newGeneration", (oldGeneration + 1),
                                        "timestamp", now.toString()
                                )
                        );
                    } catch (Exception ex) {
                        log.warn("Failed to audit lease recovery for execution '{}': {}", executionId, ex.getMessage());
                    }
                }
            } else {
                log.debug("Recovery attempt for execution '{}' lost race; already recovered or terminal", executionId);
            }
        }

        return recoveredCount;
    }

    /**
     * Scheduled wrapper running suite recovery sweeps once startup bootstrap/recovery completes.
     */
    @Scheduled(scheduler = "recoveryTaskScheduler", fixedDelayString = "${openautomate.execution.suite-recovery-interval-ms:30000}", initialDelay = 15000)
    public int scheduledRecoverExpiredSuiteExecutions() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        return (self != null ? self : this).recoverExpiredSuiteExecutions();
    }

    /**
     * Periodic scanner executing the 5-phase recovery lifecycle for expired suite executions.
     * Follows the parent-first, child-second locking protocol to prevent parent-child lock inversion.
     *
     * @return number of expired suite executions successfully recovered
     */
    @Transactional
    public int recoverExpiredSuiteExecutions() {
        if (suiteExecutionJpaRepository == null) {
            return 0;
        }

        Instant now = Instant.now();
        List<SuiteExecutionEntity> expiredCandidates = suiteExecutionJpaRepository.findExpiredSuiteExecutions(ACTIVE_SUITE_STATUSES, now);
        if (expiredCandidates == null || expiredCandidates.isEmpty()) {
            return 0;
        }

        String localNodeId = clusterNodeRegistryService != null ? clusterNodeRegistryService.getNodeId() : "local-node";
        String localIncarnationId = clusterNodeRegistryService != null ? clusterNodeRegistryService.getIncarnationId() : "default";

        int recoveredSuites = 0;

        for (SuiteExecutionEntity candidate : expiredCandidates) {
            String suiteExecutionId = candidate.getId();
            long expectedGeneration = candidate.getClaimGeneration();
            long newGeneration = expectedGeneration + 1;
            String recoveryWorkerId = localNodeId + ":" + localIncarnationId + ":suite-recovery-" + UUID.randomUUID().toString().substring(0, 8);
            Instant recoveryExpiresAt = now.plusSeconds(60);

            // Phase 1: Acquire Recovery Ownership (Non-Terminal Fencing)
            int claimed = suiteExecutionJpaRepository.claimExpiredSuiteExecution(
                    suiteExecutionId,
                    ACTIVE_SUITE_STATUSES,
                    expectedGeneration,
                    recoveryWorkerId,
                    recoveryExpiresAt,
                    "RECONCILIATION_IN_PROGRESS",
                    now
            );

            if (claimed == 0) {
                log.debug("Suite recovery attempt for '{}' lost race; already claimed or recovered", suiteExecutionId);
                continue;
            }

            log.info("Phase 1: Claimed expired suite '{}' for recovery with worker '{}' (generation {})",
                    suiteExecutionId, recoveryWorkerId, newGeneration);

            // Phase 2: Drain Child Executions & Conditional Recovery Lease Renewal
            if (suiteTestCaseExecutionJpaRepository != null) {
                List<SuiteTestCaseExecutionEntity> childSummaries =
                        suiteTestCaseExecutionJpaRepository.findBySuiteExecutionIdOrderByRunOrderAsc(suiteExecutionId);

                for (SuiteTestCaseExecutionEntity child : childSummaries) {
                    if (child.getExecutionId() != null && executionJpaRepository != null) {
                        Optional<ExecutionEntity> childExecOpt = executionJpaRepository.findById(child.getExecutionId());
                        if (childExecOpt.isPresent()) {
                            ExecutionEntity childExec = childExecOpt.get();
                            if (ACTIVE_EXECUTION_STATUSES.contains(childExec.getStatus())) {
                                // If child lease has expired, recover it to ERROR under Policy A
                                if (childExec.getClaimExpiresAt() != null && childExec.getClaimExpiresAt().isBefore(now)) {
                                    executionJpaRepository.recoverExpiredExecution(
                                            childExec.getId(),
                                            ACTIVE_EXECUTION_STATUSES,
                                            now,
                                            ExecutionStatus.ERROR,
                                            "UNCONFIRMED_TIMEOUT",
                                            now,
                                            "Child execution aborted: parent suite lease expired"
                                    );
                                }
                            }
                        }
                    }
                }

                // Phase 2 anti-resurrection guard: renew recovery lease conditionally
                int renewed = suiteExecutionJpaRepository.renewRecoveryLease(
                        suiteExecutionId,
                        newGeneration,
                        recoveryWorkerId,
                        ACTIVE_SUITE_STATUSES,
                        now.plusSeconds(60),
                        now
                );
                if (renewed == 0) {
                    log.warn("Recovery lease renewal failed for suite '{}'; recovery worker fenced or expired", suiteExecutionId);
                    continue;
                }
            }

            // Phase 3: Reconcile Child Summaries
            if (suiteTestCaseExecutionJpaRepository != null) {
                List<SuiteTestCaseExecutionEntity> childSummaries =
                        suiteTestCaseExecutionJpaRepository.findBySuiteExecutionIdOrderByRunOrderAsc(suiteExecutionId);

                for (SuiteTestCaseExecutionEntity child : childSummaries) {
                    if (child.getExecutionId() != null && executionJpaRepository != null) {
                        Optional<ExecutionEntity> childExecOpt = executionJpaRepository.findById(child.getExecutionId());
                        if (childExecOpt.isPresent()) {
                            ExecutionEntity childExec = childExecOpt.get();
                            switch (childExec.getStatus()) {
                                case PASSED -> child.setStatus(TestCaseExecutionSummaryStatus.PASSED);
                                case FAILED -> child.setStatus(TestCaseExecutionSummaryStatus.FAILED);
                                case ERROR -> child.setStatus(TestCaseExecutionSummaryStatus.ERROR);
                                case CANCELLED -> child.setStatus(TestCaseExecutionSummaryStatus.CANCELLED);
                                default -> {
                                    child.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                                    child.setErrorMessage("Suite aborted due to coordinator lease expiry");
                                }
                            }
                            child.setDurationMs(childExec.getDurationMs());
                            suiteTestCaseExecutionJpaRepository.save(child);
                        }
                    } else if (child.getStatus() == TestCaseExecutionSummaryStatus.QUEUED || child.getStatus() == TestCaseExecutionSummaryStatus.NOT_RUN) {
                        child.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                        child.setErrorMessage("Suite aborted due to coordinator lease expiry");
                        suiteTestCaseExecutionJpaRepository.save(child);
                    }
                }
            }

            // Phase 4 & Phase 5: Atomic Counter Synchronization & Fenced Finalization
            // Lock parent suite FIRST
            Optional<SuiteExecutionEntity> lockedSuiteOpt = suiteExecutionJpaRepository.findByIdForUpdate(suiteExecutionId);
            if (lockedSuiteOpt.isEmpty()) {
                continue;
            }
            SuiteExecutionEntity lockedSuite = lockedSuiteOpt.get();

            // Lock child summaries in order SECOND
            List<SuiteTestCaseExecutionEntity> lockedChildren = suiteTestCaseExecutionJpaRepository != null
                    ? suiteTestCaseExecutionJpaRepository.findBySuiteExecutionIdOrderByRunOrderAsc(suiteExecutionId)
                    : List.of();

            int passedCount = 0;
            int failedCount = 0;
            int notRunCount = 0;

            for (SuiteTestCaseExecutionEntity ch : lockedChildren) {
                if (ch.getStatus() == TestCaseExecutionSummaryStatus.PASSED) {
                    passedCount++;
                } else if (ch.getStatus() == TestCaseExecutionSummaryStatus.FAILED) {
                    failedCount++;
                } else {
                    notRunCount++;
                }
            }

            SuiteExecutionStatus terminalStatus = lockedSuite.getStatus() == SuiteExecutionStatus.CANCEL_PENDING
                    ? SuiteExecutionStatus.CANCELLED
                    : SuiteExecutionStatus.ERROR;

            long durationMs = lockedSuite.getStartTime() != null
                    ? Duration.between(lockedSuite.getStartTime(), now).toMillis()
                    : 0L;

            int finalized = suiteExecutionJpaRepository.finalizeSuiteFenced(
                    suiteExecutionId,
                    newGeneration,
                    recoveryWorkerId,
                    ACTIVE_SUITE_STATUSES,
                    terminalStatus,
                    "COMPLETED",
                    "Suite coordinator lease expired; reconciled by recovery worker",
                    "Suite aborted due to coordinator lease expiry",
                    passedCount,
                    failedCount,
                    notRunCount,
                    now,
                    durationMs,
                    now
            );

            if (finalized > 0) {
                recoveredSuites++;
                if (heartbeatService != null) {
                    heartbeatService.unregisterSuite(suiteExecutionId);
                }
                log.warn("Phase 5: Recovered expired suite '{}': generation {} -> {}, status={}, passed={}, failed={}, notRun={}",
                        suiteExecutionId, expectedGeneration, newGeneration, terminalStatus, passedCount, failedCount, notRunCount);
            } else {
                log.warn("Phase 5: Fenced finalization for suite '{}' returned 0 rows. Recovery lease expired or superseded.",
                        suiteExecutionId);
            }
        }

        return recoveredSuites;
    }
}

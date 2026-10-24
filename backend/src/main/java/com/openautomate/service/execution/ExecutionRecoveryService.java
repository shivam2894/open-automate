package com.openautomate.service.execution;

import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Service responsible for:
 * 1. Startup recovery: sweeping orphaned in-flight executions left by server crashes or restarts.
 * 2. Periodic lease recovery: detecting abandoned or stale workers whose lease has expired (> 5 min),
 *    atomically advancing claim_generation to fence out the stale worker, and marking the execution
 *    as ERROR with cleanup_status = UNCONFIRMED_TIMEOUT.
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
    private final SecurityAuditService securityAuditService;
    private final ExecutionHeartbeatService heartbeatService;

    @Autowired
    public ExecutionRecoveryService(@Autowired(required = false) ExecutionJpaRepository executionJpaRepository,
                                    @Autowired(required = false) SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                    @Autowired(required = false) SecurityAuditService securityAuditService,
                                    @Autowired(required = false) ExecutionHeartbeatService heartbeatService) {
        this.executionJpaRepository = executionJpaRepository;
        this.suiteExecutionJpaRepository = suiteExecutionJpaRepository;
        this.securityAuditService = securityAuditService;
        this.heartbeatService = heartbeatService;
    }

    /**
     * Startup recovery sweeper triggered upon ApplicationReadyEvent.
     * Sweeps all in-flight executions and suites that were orphaned by a server restart.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void onStartup() {
        recoverOrphanedOnStartup();
    }

    /**
     * Recovers orphaned executions and suites left by server restarts.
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

        if (recoveredExecutions > 0 || recoveredSuites > 0) {
            log.warn("Startup recovery completed: recovered {} orphaned execution(s) and {} orphaned suite(s)",
                    recoveredExecutions, recoveredSuites);

            if (securityAuditService != null) {
                try {
                    securityAuditService.recordAuditEvent(
                            "STARTUP_RECOVERY_COMPLETED",
                            null,
                            null,
                            null,
                            null,
                            Map.of(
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
            log.info("Startup recovery sweep completed: zero orphaned in-flight executions found.");
        }

        return recoveredExecutions + recoveredSuites;
    }

    /**
     * Periodic scanner detecting expired worker leases.
     * Candidate executions are in RUNNING or CANCEL_PENDING status with claim_expires_at < NOW().
     * Atomically advances claim_generation and transitions execution to ERROR.
     *
     * @return number of expired executions successfully recovered
     */
    @Scheduled(fixedDelayString = "${openautomate.execution.recovery-interval-ms:30000}", initialDelay = 10000)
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
                                null,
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
}

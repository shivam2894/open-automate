package com.openautomate.service.grid;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Scheduled leader task executing stale assignment reclamation and interrupted execution recovery.
 * Conforms strictly to Phase 06 Revision 06M (§3.2, §5, §5.1, §5.2, §5.3, DEP-02-P06-01).
 * <p>
 * Phase 1: Reclaims unstarted expired dispatches (executions.status = 'DISPATCHED', started_at IS NULL)
 * to QUEUED with generation increment and quota/capacity reconciliation.
 * Phase 2: Recovers interrupted executions (executions.status = 'RUNNING', started_at IS NOT NULL)
 * to ERROR / OUTCOME_UNKNOWN (zero blind redispatch).
 */
@Component
public class StaleExecutionAssignmentSweeperTask {

    private static final Logger log = LoggerFactory.getLogger(StaleExecutionAssignmentSweeperTask.class);

    private final JdbcTemplate jdbcTemplate;
    private final ExecutionJpaRepository executionRepository;
    private final SecurityAuditService auditService;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Autowired
    public StaleExecutionAssignmentSweeperTask(
            JdbcTemplate jdbcTemplate,
            ExecutionJpaRepository executionRepository,
            @Autowired(required = false) SecurityAuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.executionRepository = executionRepository;
        this.auditService = auditService;
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    public void sweep() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        sweepOfflineWorkers();
        sweepUnstartedDispatches();
        sweepInterruptedExecutions();
    }

    /**
     * Offline Worker Detection Sweeper (§3.2).
     */
    public int sweepOfflineWorkers() {
        try {
            int markedOffline = jdbcTemplate.update("""
                UPDATE public.execution_workers
                SET status = 'OFFLINE'
                WHERE status IN ('ONLINE', 'BUSY')
                  AND (
                    (worker_scope = 'PERSONAL_AGENT' AND last_heartbeat_at < clock_timestamp() - INTERVAL '45 seconds')
                    OR
                    ((worker_scope IS NULL OR worker_scope <> 'PERSONAL_AGENT') AND last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds')
                  )
            """);
            if (markedOffline > 0) {
                log.warn("Marked {} stale worker(s) as OFFLINE due to missed heartbeats (> 30s)", markedOffline);
            }
            return markedOffline;
        } catch (Exception ex) {
            log.error("Failed to sweep offline workers: {}", ex.getMessage());
            return 0;
        }
    }

    /**
     * Phase 1: Reclaims stale unstarted dispatches safely back to QUEUED.
     */
    public int sweepUnstartedDispatches() {
        List<String> candidateIds;
        try {
            candidateIds = jdbcTemplate.queryForList("""
                SELECT e.id
                FROM public.executions e
                JOIN public.execution_worker_assignments ewa ON e.current_assignment_id = ewa.assignment_id
                WHERE e.status = 'DISPATCHED'
                  AND (e.execution_target IS NULL OR e.execution_target <> 'PERSONAL_AGENT')
                  AND ewa.started_at IS NULL
                  AND e.claim_expires_at <= clock_timestamp()
                ORDER BY e.id ASC
                LIMIT 50
            """, String.class);
        } catch (Exception ex) {
            log.error("Failed to query unstarted expired dispatch candidates: {}", ex.getMessage());
            return 0;
        }

        int reclaimedCount = 0;
        for (String executionId : candidateIds) {
            try {
                Boolean reclaimed = executionRepository.reclaimStaleUnstartedDispatch(executionId);
                if (Boolean.TRUE.equals(reclaimed)) {
                    reclaimedCount++;
                    log.info("Reclaimed unstarted dispatch for execution [{}] back to QUEUED", executionId);
                }
            } catch (Exception ex) {
                log.error("Error reclaiming unstarted dispatch for execution [{}]: {}", executionId, ex.getMessage(), ex);
                recordInvariantAlert("INVARIANT_VIOLATION_SWEEPER_UNSTARTED_DISPATCH", executionId, ex.getMessage());
            }
        }
        return reclaimedCount;
    }

    /**
     * Phase 2: Recovers interrupted executions (started_at IS NOT NULL) to ERROR / OUTCOME_UNKNOWN.
     * ZERO blind redispatch is permitted.
     */
    public int sweepInterruptedExecutions() {
        List<String> candidateIds;
        try {
            candidateIds = jdbcTemplate.queryForList("""
                SELECT e.id
                FROM public.executions e
                JOIN public.execution_worker_assignments ewa ON e.current_assignment_id = ewa.assignment_id
                WHERE e.status = 'RUNNING'
                  AND (e.execution_target IS NULL OR e.execution_target <> 'PERSONAL_AGENT')
                  AND ewa.started_at IS NOT NULL
                  AND e.last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'
                ORDER BY e.id ASC
                LIMIT 50
            """, String.class);
        } catch (Exception ex) {
            log.error("Failed to query interrupted execution candidates: {}", ex.getMessage());
            return 0;
        }

        int recoveredCount = 0;
        for (String executionId : candidateIds) {
            try {
                Boolean recovered = executionRepository.recoverInterruptedExecution(executionId);
                if (Boolean.TRUE.equals(recovered)) {
                    recoveredCount++;
                    log.warn("Recovered interrupted in-progress execution [{}] to OUTCOME_UNKNOWN (zero redispatch)", executionId);
                }
            } catch (Exception ex) {
                log.error("Error recovering interrupted execution [{}]: {}", executionId, ex.getMessage(), ex);
                recordInvariantAlert("INVARIANT_VIOLATION_SWEEPER_INTERRUPTED_EXECUTION", executionId, ex.getMessage());
            }
        }
        return recoveredCount;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordInvariantAlert(String action, String executionId, String details) {
        if (auditService != null) {
            try {
                auditService.recordAuditEvent(
                        "SYSTEM_INVARIANT_ALERT",
                        null,
                        "system:worker-grid",
                        null,
                        "stale-assignment-sweeper",
                        Map.of(
                                "action", action,
                                "executionId", executionId,
                                "details", details != null ? details : "unknown"
                        )
                );
            } catch (Exception e) {
                log.error("Failed to persist security audit event for invariant alert: {}", e.getMessage());
            }
        }
    }
}


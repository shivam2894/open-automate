package com.openautomate.service.grid;

import com.openautomate.config.StartupReadinessCoordinator;
import tools.jackson.databind.ObjectMapper;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Scheduled leader task executing stale DRAINING worker recovery (§5.2.3 / P1-02 Reconciliation).
 * Sweeps workers stuck in DRAINING under dual conditions:
 * - Condition A: last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'
 * - Condition B: drained_at IS NULL AND drain_started_at < clock_timestamp() - INTERVAL '150 seconds'
 * Performs atomic CAS to OFFLINE, invalidates active executions to FAILED (OUTCOME_UNKNOWN),
 * reconciles project concurrency quotas in canonical project_id ASC order, and decrements worker capacity.
 */
@Component
public class StaleDrainingWorkerSweeperTask {

    private static final Logger log = LoggerFactory.getLogger(StaleDrainingWorkerSweeperTask.class);

    private final JdbcTemplate jdbcTemplate;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Autowired
    public StaleDrainingWorkerSweeperTask(
            JdbcTemplate jdbcTemplate,
            @Autowired(required = false) SecurityAuditService auditService,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Scheduled(fixedDelay = 10000, initialDelay = 10000)
    public void sweep() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        sweepStaleDrainingWorkers();
    }

    public int sweepStaleDrainingWorkers() {
        List<Map<String, Object>> candidates;
        try {
            candidates = jdbcTemplate.queryForList("""
                SELECT worker_id, worker_incarnation_id
                FROM public.execution_workers
                WHERE status = 'DRAINING'
                  AND (
                    last_heartbeat_at < clock_timestamp() - INTERVAL '30 seconds'
                    OR (drained_at IS NULL AND drain_started_at < clock_timestamp() - INTERVAL '150 seconds')
                  )
            """);
        } catch (Exception ex) {
            log.error("Failed to query stale DRAINING workers: {}", ex.getMessage());
            return 0;
        }

        if (candidates.isEmpty()) {
            return 0;
        }

        int recoveredCount = 0;
        for (Map<String, Object> candidate : candidates) {
            String workerId = (String) candidate.get("worker_id");
            String incarnationId = (String) candidate.get("worker_incarnation_id");
            try {
                if (recoverWorker(workerId, incarnationId)) {
                    recoveredCount++;
                }
            } catch (Exception ex) {
                log.error("Failed to recover stale DRAINING worker {}: {}", workerId, ex.getMessage(), ex);
            }
        }
        return recoveredCount;
    }

    @Transactional
    public boolean recoverWorker(String workerId, String incarnationId) {
        // 1. Conditional CAS: only transition if still DRAINING
        int rowsUpdated = jdbcTemplate.update("""
            UPDATE public.execution_workers
            SET status = 'OFFLINE',
                updated_at = clock_timestamp()
            WHERE worker_id = ?
              AND worker_incarnation_id = ?
              AND status = 'DRAINING'
        """, workerId, incarnationId);

        if (rowsUpdated == 0) {
            return false;
        }

        log.warn("Swept stale DRAINING worker {} (incarnation {}) to OFFLINE", workerId, incarnationId);

        // 2. Invalidate active executions
        List<Map<String, Object>> activeExecutions;
        try {
            activeExecutions = jdbcTemplate.queryForList("""
                UPDATE public.executions
                SET status = 'FAILED',
                    failure_category = 'OUTCOME_UNKNOWN',
                    end_time = clock_timestamp()
                WHERE claimed_by_worker = ?
                  AND worker_incarnation_id = ?
                  AND status IN ('DISPATCHED', 'RUNNING')
                RETURNING id, project_id
            """, workerId, incarnationId);
        } catch (Exception ex) {
            log.warn("Could not query/update executions using RETURNING: {}", ex.getMessage());
            activeExecutions = Collections.emptyList();
        }

        // 3. Multi-project concurrency aggregation
        Map<String, Integer> projectCounts = new TreeMap<>(); // sorted by project_id ASC
        int totalReleasedSlots = 0;
        for (Map<String, Object> exec : activeExecutions) {
            String projectId = (String) exec.get("project_id");
            if (projectId != null) {
                projectCounts.put(projectId, projectCounts.getOrDefault(projectId, 0) + 1);
                totalReleasedSlots++;
            }
        }

        // 4. Release project quotas in canonical ascending project_id order
        for (Map.Entry<String, Integer> entry : projectCounts.entrySet()) {
            String projectId = entry.getKey();
            int slots = entry.getValue();
            try {
                jdbcTemplate.queryForObject("SELECT openautomate_system.decrement_project_quota(?, ?)", Integer.class, projectId, slots);
            } catch (Exception ex) {
                log.warn("decrement_project_quota failed for project {}: {}", projectId, ex.getMessage());
            }
        }

        // 5. Worker-level capacity decrement
        if (totalReleasedSlots > 0) {
            try {
                jdbcTemplate.queryForObject("SELECT openautomate_system.decrement_worker_capacity(?, ?, ?)",
                        Integer.class, workerId, incarnationId, totalReleasedSlots);
            } catch (Exception ex) {
                log.warn("decrement_worker_capacity failed for worker {}: {}", workerId, ex.getMessage());
            }
        }

        // 6. Security Audit Event
        if (auditService != null) {
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("worker_id", workerId);
            metadata.put("worker_incarnation_id", incarnationId);
            metadata.put("total_released_slots", totalReleasedSlots);
            metadata.put("project_decrements", projectCounts);

            auditService.recordAuditEvent(
                    "WORKER_DRAIN_TIMEOUT_OFFLINE",
                    null,
                    "system:worker-grid",
                    null,
                    "stale-draining-sweeper",
                    metadata
            );
        }

        return true;
    }
}

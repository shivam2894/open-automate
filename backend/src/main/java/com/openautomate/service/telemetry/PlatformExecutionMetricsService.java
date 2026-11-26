package com.openautomate.service.telemetry;

import com.openautomate.model.execution.ExecutionStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Publishes Control Plane execution, suite, dispatch queue, and DLQ archival metrics
 * directly to Micrometer / Prometheus so dashboards and alerts work identically in
 * local development, Docker Compose, and standalone systemd deployments.
 */
@Service
public class PlatformExecutionMetricsService {

    private static final Logger log = LoggerFactory.getLogger(PlatformExecutionMetricsService.class);
    private static final List<String> TRACKED_STATUSES = List.of("PASSED", "FAILED", "ERROR", "RUNNING", "CANCELLED");

    private final MeterRegistry meterRegistry;
    private final JdbcTemplate jdbcTemplate;

    private final AtomicLong activeExecutions = new AtomicLong(0);
    private final AtomicLong dispatchQueueDepth = new AtomicLong(0);
    private final AtomicLong totalSuiteExecutions = new AtomicLong(0);
    private final AtomicLong totalExecutions = new AtomicLong(0);
    private final AtomicLong totalSuiteSchedules = new AtomicLong(0);
    private final AtomicLong activeSuiteSchedules = new AtomicLong(0);

    private final Map<String, AtomicLong> suiteExecutionsByStatus = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> executionsByStatus = new ConcurrentHashMap<>();
    private final Map<String, Counter> terminalExecutionCounters = new ConcurrentHashMap<>();
    private final Map<String, Counter> quotaStarvationCounters = new ConcurrentHashMap<>();
    private Counter dlqArchivalFailureCounter;
    private Counter quotaReconciliationDriftCounter;

    @Autowired
    public PlatformExecutionMetricsService(@Autowired(required = false) MeterRegistry meterRegistry,
                                           @Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.meterRegistry = meterRegistry;
        this.jdbcTemplate = jdbcTemplate;
        for (String status : TRACKED_STATUSES) {
            suiteExecutionsByStatus.put(status, new AtomicLong(0));
            executionsByStatus.put(status, new AtomicLong(0));
        }
    }

    @PostConstruct
    public void initialize() {
        if (meterRegistry == null) {
            log.warn("MeterRegistry is null; PlatformExecutionMetricsService cannot publish metrics.");
            return;
        }

        Gauge.builder("openautomate_executions_active", activeExecutions, AtomicLong::get)
                .description("Count of currently active browser test executions (RUNNING, DISPATCHED, CANCELLING)")
                .register(meterRegistry);

        Gauge.builder("openautomate_dispatch_queue_depth", dispatchQueueDepth, AtomicLong::get)
                .description("Depth of execution dispatch queue (QUEUED, RETRY_PENDING)")
                .register(meterRegistry);

        Gauge.builder("openautomate_suite_executions_count", totalSuiteExecutions, AtomicLong::get)
                .description("Total count of test suite executions recorded in platform database")
                .register(meterRegistry);

        Gauge.builder("openautomate_executions_count", totalExecutions, AtomicLong::get)
                .description("Total count of top-level test case executions recorded in platform database")
                .register(meterRegistry);

        Gauge.builder("openautomate_suite_schedules_total_count", totalSuiteSchedules, AtomicLong::get)
                .description("Total automated test suite cron schedules configured in platform")
                .register(meterRegistry);

        Gauge.builder("openautomate_suite_schedules_active_count", activeSuiteSchedules, AtomicLong::get)
                .description("Active enabled automated test suite cron schedules")
                .register(meterRegistry);

        for (String status : TRACKED_STATUSES) {
            Gauge.builder("openautomate_suite_executions_total", suiteExecutionsByStatus.get(status), AtomicLong::get)
                    .description("Count of test suite executions partitioned by status")
                    .tag("status", status)
                    .register(meterRegistry);

            Gauge.builder("openautomate_executions_total", executionsByStatus.get(status), AtomicLong::get)
                    .description("Count of top-level test case executions partitioned by status")
                    .tag("status", status)
                    .register(meterRegistry);
        }

        for (String status : List.of("PASSED", "FAILED", "ERROR", "CANCELLED", "SKIPPED", "STOPPED")) {
            getOrCreateTerminalExecutionCounter(status);
        }

        this.dlqArchivalFailureCounter = Counter.builder("openautomate_dlq_archival_failures_total")
                .description("Cumulative count of transactional outbox DLQ archival failures")
                .register(meterRegistry);

        for (String reason : List.of("PROJECT_QUOTA_EXCEEDED", "PROJECT_PERMIT_TIMEOUT", "GLOBAL_PERMIT_TIMEOUT")) {
            getOrCreateQuotaStarvationCounter(reason);
        }

        this.quotaReconciliationDriftCounter = Counter.builder("openautomate_quota_reconciliation_drift_total")
                .description("Cumulative count of project concurrency quota rows repaired due to allocation drift")
                .register(meterRegistry);

        refreshSnapshots();
    }

    @Scheduled(fixedDelay = 15000)
    public void refreshSnapshots() {
        if (jdbcTemplate == null || meterRegistry == null) {
            return;
        }
        try {
            Long active = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM executions WHERE status IN ('RUNNING', 'DISPATCHED', 'CANCELLING')",
                    Long.class);
            activeExecutions.set(active != null ? active : 0L);

            Long queueDepth = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM execution_dispatch_queue WHERE status IN ('QUEUED', 'RETRY_PENDING')",
                    Long.class);
            dispatchQueueDepth.set(queueDepth != null ? queueDepth : 0L);

            refreshStatusCounts(
                    "SELECT status, COUNT(*) AS cnt FROM suite_executions GROUP BY status",
                    suiteExecutionsByStatus,
                    totalSuiteExecutions
            );

            refreshStatusCounts(
                    "SELECT status, COUNT(*) AS cnt FROM executions WHERE parent_execution_id IS NULL GROUP BY status",
                    executionsByStatus,
                    totalExecutions
            );

            Long schedTotal = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM suite_schedules", Long.class);
            Long schedActive = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM suite_schedules WHERE enabled = true", Long.class);
            totalSuiteSchedules.set(schedTotal != null ? schedTotal : 0L);
            activeSuiteSchedules.set(schedActive != null ? schedActive : 0L);
        } catch (Exception ex) {
            log.debug("PlatformExecutionMetricsService snapshot refresh skipped: {}", ex.getMessage());
        }
    }

    public void recordTerminalExecution(ExecutionStatus status) {
        if (meterRegistry == null || status == null || !status.isTerminal()) {
            return;
        }
        getOrCreateTerminalExecutionCounter(status.name()).increment();
    }

    public void recordDlqArchivalFailure() {
        if (dlqArchivalFailureCounter != null) {
            dlqArchivalFailureCounter.increment();
        }
    }

    public void recordQuotaStarvation(String reason) {
        if (meterRegistry == null) {
            return;
        }
        String normalized = switch (reason != null ? reason.trim().toUpperCase() : "") {
            case "PROJECT_QUOTA_EXCEEDED", "PROJECT_PERMIT_TIMEOUT", "GLOBAL_PERMIT_TIMEOUT" -> reason.trim().toUpperCase();
            default -> "OTHER";
        };
        getOrCreateQuotaStarvationCounter(normalized).increment();
    }

    public void recordQuotaReconciliationDrift(int driftedProjects) {
        if (quotaReconciliationDriftCounter != null && driftedProjects > 0) {
            quotaReconciliationDriftCounter.increment(driftedProjects);
        }
    }

    private Counter getOrCreateQuotaStarvationCounter(String reason) {
        return quotaStarvationCounters.computeIfAbsent(reason, r ->
                Counter.builder("openautomate_quota_starvation_total")
                        .description("Cumulative count of execution dispatch/admission rejections due to concurrency quota exhaustion")
                        .tag("reason", r)
                        .register(meterRegistry)
        );
    }

    private Counter getOrCreateTerminalExecutionCounter(String status) {
        return terminalExecutionCounters.computeIfAbsent(status, s ->
                Counter.builder("openautomate_execution_terminal_outcomes_total")
                        .description("Cumulative count of completed terminal test executions partitioned by status")
                        .tag("status", s)
                        .register(meterRegistry)
        );
    }

    private void refreshStatusCounts(String sql, Map<String, AtomicLong> targetMap, AtomicLong totalTarget) {
        for (AtomicLong v : targetMap.values()) {
            v.set(0L);
        }
        long sum = 0L;
        long active = 0L;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        for (Map<String, Object> row : rows) {
            Object statusObj = row.get("status");
            Object cntObj = row.get("cnt");
            if (statusObj == null || cntObj == null) continue;
            String st = statusObj.toString().toUpperCase();
            long cnt = ((Number) cntObj).longValue();
            sum += cnt;
            if ("RUNNING".equals(st) || "QUEUED".equals(st) || "DISPATCHED".equals(st) || "CANCELLING".equals(st)) {
                active += cnt;
            } else if (targetMap.containsKey(st)) {
                targetMap.get(st).set(cnt);
            }
        }
        if (targetMap.containsKey("RUNNING")) {
            targetMap.get("RUNNING").set(active);
        }
        totalTarget.set(sum);
    }
}

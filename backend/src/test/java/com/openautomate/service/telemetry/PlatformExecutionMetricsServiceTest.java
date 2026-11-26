package com.openautomate.service.telemetry;

import com.openautomate.model.execution.ExecutionStatus;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlatformExecutionMetricsServiceTest {

    @Test
    void registersAndRefreshesActiveExecutionsQueueDepthSuitesAndTerminalCounters() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);

        when(jdbc.queryForObject(
                eq("SELECT COUNT(*) FROM executions WHERE status IN ('RUNNING', 'DISPATCHED', 'CANCELLING')"),
                eq(Long.class))).thenReturn(3L);
        when(jdbc.queryForObject(
                eq("SELECT COUNT(*) FROM execution_dispatch_queue WHERE status IN ('QUEUED', 'RETRY_PENDING')"),
                eq(Long.class))).thenReturn(7L);
        when(jdbc.queryForList(eq("SELECT status, COUNT(*) AS cnt FROM suite_executions GROUP BY status")))
                .thenReturn(List.of(
                        Map.of("status", "PASSED", "cnt", 4L),
                        Map.of("status", "FAILED", "cnt", 1L),
                        Map.of("status", "CANCELLED", "cnt", 1L)
                ));
        when(jdbc.queryForList(eq("SELECT status, COUNT(*) AS cnt FROM executions WHERE parent_execution_id IS NULL GROUP BY status")))
                .thenReturn(List.of(
                        Map.of("status", "PASSED", "cnt", 10L),
                        Map.of("status", "ERROR", "cnt", 2L),
                        Map.of("status", "RUNNING", "cnt", 3L)
                ));
        when(jdbc.queryForObject(eq("SELECT COUNT(*) FROM suite_schedules"), eq(Long.class))).thenReturn(5L);
        when(jdbc.queryForObject(eq("SELECT COUNT(*) FROM suite_schedules WHERE enabled = true"), eq(Long.class))).thenReturn(2L);

        PlatformExecutionMetricsService service = new PlatformExecutionMetricsService(registry, jdbc);
        service.initialize();

        assertThat(registry.get("openautomate_executions_active").gauge().value()).isEqualTo(3.0);
        assertThat(registry.get("openautomate_dispatch_queue_depth").gauge().value()).isEqualTo(7.0);
        assertThat(registry.get("openautomate_suite_executions_count").gauge().value()).isEqualTo(6.0);
        assertThat(registry.get("openautomate_suite_executions_total").tag("status", "PASSED").gauge().value()).isEqualTo(4.0);
        assertThat(registry.get("openautomate_suite_executions_total").tag("status", "CANCELLED").gauge().value()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_executions_count").gauge().value()).isEqualTo(15.0);
        assertThat(registry.get("openautomate_executions_total").tag("status", "PASSED").gauge().value()).isEqualTo(10.0);
        assertThat(registry.get("openautomate_executions_total").tag("status", "ERROR").gauge().value()).isEqualTo(2.0);
        assertThat(registry.get("openautomate_suite_schedules_total_count").gauge().value()).isEqualTo(5.0);
        assertThat(registry.get("openautomate_suite_schedules_active_count").gauge().value()).isEqualTo(2.0);

        service.recordTerminalExecution(ExecutionStatus.PASSED);
        service.recordTerminalExecution(ExecutionStatus.FAILED);
        service.recordTerminalExecution(ExecutionStatus.RUNNING); // non-terminal must not increment
        service.recordDlqArchivalFailure();
        service.recordQuotaStarvation("PROJECT_QUOTA_EXCEEDED");
        service.recordQuotaReconciliationDrift(0); // zero drift must not increment
        service.recordQuotaReconciliationDrift(2);

        assertThat(registry.get("openautomate_execution_terminal_outcomes_total").tag("status", "PASSED").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_execution_terminal_outcomes_total").tag("status", "FAILED").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_dlq_archival_failures_total").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_quota_starvation_total").tag("reason", "PROJECT_QUOTA_EXCEEDED").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_quota_starvation_total").tag("reason", "PROJECT_QUOTA_EXCEEDED").counter().getId().getTag("project_id")).isNull();
        assertThat(registry.get("openautomate_quota_reconciliation_drift_total").counter().count()).isEqualTo(2.0);
    }

    @Test
    void handlesDatabaseErrorsGracefullyDuringSnapshotRefresh() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenThrow(new RuntimeException("db unavailable"));

        PlatformExecutionMetricsService service = new PlatformExecutionMetricsService(registry, jdbc);
        service.initialize();

        assertThat(registry.get("openautomate_executions_active").gauge().value()).isEqualTo(0.0);
        assertThat(registry.get("openautomate_dispatch_queue_depth").gauge().value()).isEqualTo(0.0);
    }
}

package com.openautomate.service.telemetry;

import com.openautomate.exception.CapacityExceededException;
import com.openautomate.repository.ConcurrencyReservationJpaRepository;
import com.openautomate.repository.ProjectConcurrencyQuotaJpaRepository;
import com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper;
import com.openautomate.service.persistence.ConcurrencyReservationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConcurrencyQuotaMetricsTest {

    @Test
    @SuppressWarnings("unchecked")
    void reconcileProjectQuotasEmitsDriftOnlyWhenRowsUpdated() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PlatformExecutionMetricsService metrics = new PlatformExecutionMetricsService(registry, null);
        metrics.initialize();

        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ConcurrencyReservationJpaRepository resRepo = mock(ConcurrencyReservationJpaRepository.class);
        ProjectConcurrencyQuotaJpaRepository quotaRepo = mock(ProjectConcurrencyQuotaJpaRepository.class);
        ConcurrencyReservationService service = new ConcurrencyReservationService(jdbc, resRepo, quotaRepo);
        ReflectionTestUtils.setField(service, "platformExecutionMetricsService", metrics);

        when(jdbc.query(anyString(), any(RowMapper.class))).thenReturn(List.of("proj-1", "proj-2"));
        // First run: 0 rows updated -> no drift
        when(jdbc.update(anyString())).thenReturn(1, 0);
        service.reconcileProjectQuotas();
        assertThat(registry.get("openautomate_quota_reconciliation_drift_total").counter().count()).isEqualTo(0.0);

        // Second run: 2 rows updated -> +2 drift
        when(jdbc.update(anyString())).thenReturn(0, 2);
        service.reconcileProjectQuotas();
        assertThat(registry.get("openautomate_quota_reconciliation_drift_total").counter().count()).isEqualTo(2.0);
    }

    @Test
    void gatekeeperPermitTimeoutEmitsQuotaStarvationMetric() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PlatformExecutionMetricsService metrics = new PlatformExecutionMetricsService(registry, null);
        metrics.initialize();

        OpenAutomateConcurrencyGatekeeper gatekeeper = new OpenAutomateConcurrencyGatekeeper(null);
        ReflectionTestUtils.setField(gatekeeper, "platformExecutionMetricsService", metrics);
        ReflectionTestUtils.setField(gatekeeper, "maxProjectWorkers", 1);

        try (var permit = gatekeeper.acquirePermit("proj-starve", 500, TimeUnit.MILLISECONDS)) {
            assertThatThrownBy(() -> gatekeeper.acquirePermit("proj-starve", 50, TimeUnit.MILLISECONDS))
                    .isInstanceOf(CapacityExceededException.class);
        }

        assertThat(registry.get("openautomate_quota_starvation_total")
                .tag("reason", "PROJECT_PERMIT_TIMEOUT")
                .counter().count()).isEqualTo(1.0);
    }
}

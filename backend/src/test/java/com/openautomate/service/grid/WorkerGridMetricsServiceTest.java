package com.openautomate.service.grid;

import com.openautomate.model.deployment.DeploymentLifecycleState;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.service.deployment.DeploymentLifecycleService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkerGridMetricsServiceTest {

    @Mock
    private ExecutionWorkerJpaRepository workerRepository;

    @Mock
    private DeploymentLifecycleService deploymentLifecycleService;

    private MeterRegistry meterRegistry;
    private WorkerGridMetricsService metricsService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        metricsService = new WorkerGridMetricsService(workerRepository, deploymentLifecycleService, meterRegistry);
        metricsService.registerMeters();
    }

    @Test
    @DisplayName("Should export capacity state 1 (ACTIVE), desired 5, and registered 0 for active zero-worker capacity failure")
    void shouldExportActiveZeroWorkerCapacityFailure() {
        when(deploymentLifecycleService.getLifecycleState()).thenReturn(DeploymentLifecycleState.ACTIVE);
        when(deploymentLifecycleService.getDesiredWorkers()).thenReturn(5);
        when(workerRepository.findAll()).thenReturn(Collections.emptyList());

        metricsService.refreshTelemetry();

        assertThat(metricsService.getCapacityState()).isEqualTo(1);
        assertThat(metricsService.getDesiredWorkers()).isEqualTo(5);
        assertThat(metricsService.getRegisteredWorkers()).isEqualTo(0);
        assertThat(metricsService.getHealthyWorkers()).isEqualTo(0);

        Double capacityGauge = meterRegistry.get("openautomate_worker_grid_capacity_state").gauge().value();
        Double desiredGauge = meterRegistry.get("openautomate_worker_grid_desired_workers").gauge().value();
        Double registeredGauge = meterRegistry.get("openautomate_worker_grid_registered_workers").tag("status", "ACTIVE").gauge().value();

        assertThat(capacityGauge).isEqualTo(1.0);
        assertThat(desiredGauge).isEqualTo(5.0);
        assertThat(registeredGauge).isEqualTo(0.0);
    }

    @Test
    @DisplayName("Should accurately report healthy worker when heartbeat received within 30s")
    void shouldReportHealthyWorker() {
        when(deploymentLifecycleService.getLifecycleState()).thenReturn(DeploymentLifecycleState.ACTIVE);
        when(deploymentLifecycleService.getDesiredWorkers()).thenReturn(1);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-chromium-1");
        worker.setWorkerIncarnationId("inc-1");
        worker.setHostname("worker-host-1");
        worker.setOs("Linux");
        worker.setArchitecture("x86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setLastHeartbeatAt(Instant.now().minusSeconds(10)); // 10s ago <= 30s

        when(workerRepository.findAll()).thenReturn(List.of(worker));

        metricsService.refreshTelemetry();

        assertThat(metricsService.getRegisteredWorkers()).isEqualTo(1);
        assertThat(metricsService.getHealthyWorkers()).isEqualTo(1);

        Double available = meterRegistry.get("openautomate_worker_available").tag("worker_id", "worker-chromium-1").gauge().value();
        assertThat(available).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should report worker as unavailable (0.0) when heartbeat age exceeds 30s")
    void shouldReportStaleWorkerAsUnavailable() {
        when(deploymentLifecycleService.getLifecycleState()).thenReturn(DeploymentLifecycleState.ACTIVE);
        when(deploymentLifecycleService.getDesiredWorkers()).thenReturn(1);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-chromium-2");
        worker.setWorkerIncarnationId("inc-2");
        worker.setHostname("worker-host-2");
        worker.setOs("Linux");
        worker.setArchitecture("x86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setLastHeartbeatAt(Instant.now().minusSeconds(45)); // 45s ago > 30s

        when(workerRepository.findAll()).thenReturn(List.of(worker));

        metricsService.refreshTelemetry();

        assertThat(metricsService.getRegisteredWorkers()).isEqualTo(1);
        assertThat(metricsService.getHealthyWorkers()).isEqualTo(0);

        Double available = meterRegistry.get("openautomate_worker_available").tag("worker_id", "worker-chromium-2").gauge().value();
        assertThat(available).isEqualTo(0.0);
    }
}


package com.openautomate.config;

import com.openautomate.service.grid.GridExecutionRecoveryService;
import com.openautomate.service.grid.WorkerGridMetricsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

/**
 * Integration verification for production-mode startup sequencing and background scheduler activation.
 * Exercises @MockitoSpyBean ByteBuddy instrumentation concurrently with Java 21 virtual-thread
 * scheduled pollers and platform recovery-sched executors against live PostgreSQL, RabbitMQ, and Redis.
 */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "openautomate.scheduling.background-tasks-enabled=true",
        "openautomate.dev-admin.bootstrap.startup-enabled=true",
        "openautomate.grid.recovery-initial-delay-ms=50",
        "openautomate.grid.recovery-interval-ms=150",
        "openautomate.grid.worker-sweep-initial-delay-ms=50",
        "openautomate.grid.worker-sweep-interval-ms=150",
        "openautomate.grid.metrics-initial-delay-ms=50"
})
class ProductionStartupSchedulerActivationIntegrationTest {

    @Autowired
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @MockitoSpyBean
    private GridExecutionRecoveryService gridExecutionRecoveryService;

    @MockitoSpyBean
    private WorkerGridMetricsService workerGridMetricsService;

    @Test
    @DisplayName("Background schedulers activate after ApplicationReadyEvent and execute without class-init or VT pin stall")
    void schedulersExecuteCleanlyAfterApplicationReady() throws InterruptedException {
        assertThat(startupReadinessCoordinator.isApplicationReady()).isTrue();
        assertThat(startupReadinessCoordinator.isBackgroundSchedulingAllowed()).isTrue();

        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline)) {
            Thread.sleep(100);
            try {
                verify(gridExecutionRecoveryService, org.mockito.Mockito.atLeast(2)).scheduledRecoverExpiredGridAssignments();
                verify(gridExecutionRecoveryService, org.mockito.Mockito.atLeast(2)).scheduledSweepWorkerLiveness();
                verify(workerGridMetricsService, atLeastOnce()).pollWorkerGridTelemetry();
                break;
            } catch (AssertionError ignored) {
                // Poll until scheduled executors complete initial cycles
            }
        }

        verify(gridExecutionRecoveryService, org.mockito.Mockito.atLeast(2)).scheduledRecoverExpiredGridAssignments();
        verify(gridExecutionRecoveryService, org.mockito.Mockito.atLeast(2)).scheduledSweepWorkerLiveness();
        verify(workerGridMetricsService, atLeastOnce()).pollWorkerGridTelemetry();

        ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
        long[] deadlocked = threadBean.findDeadlockedThreads();
        assertThat(deadlocked).isNull();

        ThreadInfo[] allThreads = threadBean.dumpAllThreads(false, false);
        boolean anyThreadStalledInJvmtiOrJpaClinit = Arrays.stream(allThreads)
                .filter(ti -> ti.getThreadState() == Thread.State.WAITING
                        || ti.getThreadState() == Thread.State.BLOCKED)
                .flatMap(t -> Arrays.stream(t.getStackTrace()))
                .anyMatch(ste -> (ste.getClassName().equals("java.lang.VirtualThread")
                        && ste.getMethodName().contains("Jvmti"))
                        || ste.getClassName().contains("JpaQueryExecution"));
        assertThat(anyThreadStalledInJvmtiOrJpaClinit).isFalse();
    }
}


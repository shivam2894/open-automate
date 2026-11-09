package com.openautomate.worker;

import com.openautomate.worker.capability.WorkerCapabilityDetector;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.HandshakeResult;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.net.dto.WorkerRegistrationResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase 06 Worker SIGUSR1 Draining Test.
 * Verifies that draining stops accepting new executions, allows active executions to complete,
 * and initiates graceful shutdown once concurrency reaches zero.
 */
class Phase06Sigusr1DrainingTest {

    @Test
    @DisplayName("drainWorker when idle immediately initiates shutdown")
    void testDrainWhenIdle() throws Exception {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-1", "inc-123", "owk_sess_test_token",
                        Instant.now().plusSeconds(30), 5, "REGISTERED", Instant.now())
        );
        when(mockClient.hasActiveSession()).thenReturn(true);

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);
        manager.run();

        assertThat(manager.isOnline()).isTrue();
        assertThat(manager.isDraining()).isFalse();

        // Trigger drain
        manager.drainWorker();

        assertThat(manager.isDraining()).isTrue();
        assertThat(manager.isOnline()).isFalse();
        verify(mockClient).deregister(manager.getWorkerIncarnationId());
    }

    @Test
    @DisplayName("drainWorker with in-flight executions rejects new tasks and shuts down when last task finishes")
    void testDrainWithInFlightExecutions() throws Exception {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setMaxConcurrency(2);

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-1", "inc-123", "owk_sess_test_token",
                        Instant.now().plusSeconds(30), 2, "REGISTERED", Instant.now())
        );
        when(mockClient.hasActiveSession()).thenReturn(true);

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);
        manager.run();

        // Acquire slot for active task
        boolean acquired = manager.tryAcquireSlot();
        assertThat(acquired).isTrue();
        assertThat(manager.getActiveConcurrency()).isEqualTo(1);

        // Start drain asynchronously so it can wait or set flag
        Thread drainThread = new Thread(manager::drainWorker);
        drainThread.start();

        // Wait brief period for draining flag to engage
        long deadline = System.currentTimeMillis() + 2000;
        while (!manager.isDraining() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertThat(manager.isDraining()).isTrue();

        // While draining, new slot acquisition must be rejected
        boolean rejected = manager.tryAcquireSlot();
        assertThat(rejected).isFalse();

        // Still online while task is running
        assertThat(manager.getActiveConcurrency()).isEqualTo(1);

        // Now finish the running task
        manager.releaseSlot();
        assertThat(manager.getActiveConcurrency()).isEqualTo(0);

        drainThread.join(5000);

        // Once task finished, shutdown must have completed
        assertThat(manager.isOnline()).isFalse();
        verify(mockClient).deregister(manager.getWorkerIncarnationId());
    }
}


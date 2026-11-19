package com.openautomate.service.execution;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.CapacityExceededException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAutomateConcurrencyGatekeeperTest {

    private OpenAutomateConcurrencyGatekeeper gatekeeper;

    @AfterEach
    void tearDown() {
        if (gatekeeper != null) {
            gatekeeper.shutdown();
        }
    }

    @Test
    void testInitializationLimits() {
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(16, 8);
        assertThat(gatekeeper.getMaxGlobalWorkers()).isEqualTo(16);
        assertThat(gatekeeper.getMaxProjectWorkers()).isEqualTo(8);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(16);

        // Project limit cannot exceed global limit
        OpenAutomateConcurrencyGatekeeper clamped = new OpenAutomateConcurrencyGatekeeper(4, 10);
        assertThat(clamped.getMaxGlobalWorkers()).isEqualTo(4);
        assertThat(clamped.getMaxProjectWorkers()).isEqualTo(4);
        clamped.shutdown();
    }

    @Test
    void testAcquireAndReleasePermit() throws Exception {
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(4, 2);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-1")).isEqualTo(0);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(4);

        try (OpenAutomateConcurrencyGatekeeper.WorkerPermit permit = gatekeeper.acquirePermit("proj-1", 1, TimeUnit.SECONDS)) {
            assertThat(gatekeeper.getActiveProjectWorkers("proj-1")).isEqualTo(1);
            assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(3);
        }

        // After close, permit is released
        assertThat(gatekeeper.getActiveProjectWorkers("proj-1")).isEqualTo(0);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(4);
    }

    @Test
    void testPermitCloseIsIdempotent() throws Exception {
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(4, 2);
        OpenAutomateConcurrencyGatekeeper.WorkerPermit permit = gatekeeper.acquirePermit("proj-1", 1, TimeUnit.SECONDS);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(3);

        permit.close();
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(4);

        // Repeated close should not release extra permits
        permit.close();
        permit.close();
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(4);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-1")).isEqualTo(0);
    }

    @Test
    void testProjectFairnessCeilingEnforced() throws Exception {
        // max global 8, max per-project 2
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(8, 2);

        OpenAutomateConcurrencyGatekeeper.WorkerPermit p1 = gatekeeper.acquirePermit("proj-A", 1, TimeUnit.SECONDS);
        OpenAutomateConcurrencyGatekeeper.WorkerPermit p2 = gatekeeper.acquirePermit("proj-A", 1, TimeUnit.SECONDS);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-A")).isEqualTo(2);

        // 3rd attempt for proj-A must fail because max project workers is 2
        assertThatThrownBy(() -> gatekeeper.acquirePermit("proj-A", 100, TimeUnit.MILLISECONDS))
                .isInstanceOf(CapacityExceededException.class)
                .hasMessageContaining("Project worker ceiling (2) reached");

        // Another project (proj-B) should still be able to acquire permits!
        OpenAutomateConcurrencyGatekeeper.WorkerPermit pB1 = gatekeeper.acquirePermit("proj-B", 1, TimeUnit.SECONDS);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-B")).isEqualTo(1);

        p1.close();
        p2.close();
        pB1.close();
        assertThat(gatekeeper.getActiveProjectWorkers("proj-A")).isEqualTo(0);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-B")).isEqualTo(0);
    }

    @Test
    void testGlobalCapacityCeilingEnforced() throws Exception {
        // max global 3, max per-project 3
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(3, 3);

        OpenAutomateConcurrencyGatekeeper.WorkerPermit p1 = gatekeeper.acquirePermit("proj-A", 1, TimeUnit.SECONDS);
        OpenAutomateConcurrencyGatekeeper.WorkerPermit p2 = gatekeeper.acquirePermit("proj-B", 1, TimeUnit.SECONDS);
        OpenAutomateConcurrencyGatekeeper.WorkerPermit p3 = gatekeeper.acquirePermit("proj-C", 1, TimeUnit.SECONDS);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(0);

        // 4th permit must fail due to global limit
        assertThatThrownBy(() -> gatekeeper.acquirePermit("proj-D", 100, TimeUnit.MILLISECONDS))
                .isInstanceOf(CapacityExceededException.class)
                .hasMessageContaining("Global worker capacity (3) reached");

        // Verify project counter for proj-D was rolled back
        assertThat(gatekeeper.getActiveProjectWorkers("proj-D")).isEqualTo(0);

        p1.close();
        p2.close();
        p3.close();
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(3);
    }

    @Test
    void testConcurrentExecutionThroughSubmitTask() throws Exception {
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(4, 4);
        int taskCount = 4;
        CountDownLatch latch = new CountDownLatch(taskCount);
        AtomicInteger runningConcurrent = new AtomicInteger(0);
        AtomicInteger maxObserved = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < taskCount; i++) {
            futures.add(gatekeeper.submitTask(() -> {
                int current = runningConcurrent.incrementAndGet();
                maxObserved.updateAndGet(max -> Math.max(max, current));
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    runningConcurrent.decrementAndGet();
                    latch.countDown();
                }
            }));
        }

        boolean finished = latch.await(5, TimeUnit.SECONDS);
        assertThat(finished).isTrue();
        assertThat(maxObserved.get()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void testQuarantinePermitWithheldUntilThreadDeath() throws Exception {
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(4, 2);
        OpenAutomateConcurrencyGatekeeper.WorkerPermit permit = gatekeeper.acquirePermit("proj-1", 1, TimeUnit.SECONDS);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(3);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-1")).isEqualTo(1);

        CountDownLatch threadCanFinish = new CountDownLatch(1);
        Thread hungWorker = new Thread(() -> {
            try {
                threadCanFinish.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {}
        }, "simulated-hung-worker");
        hungWorker.start();

        // Quarantine permit while worker thread is alive
        permit.quarantine(hungWorker);

        // Permit must be withheld from pool
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(3);
        assertThat(gatekeeper.getQuarantinedPermitsCount()).isEqualTo(1);

        // Allow worker thread to terminate
        threadCanFinish.countDown();
        hungWorker.join(1000);

        // Wait for background quarantine monitor to sweep and release permit
        long deadline = System.currentTimeMillis() + 3000;
        while ((gatekeeper.getQuarantinedPermitsCount() > 0 || gatekeeper.getActiveProjectWorkers("proj-1") > 0)
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }

        assertThat(gatekeeper.getQuarantinedPermitsCount()).isEqualTo(0);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(4);
        assertThat(gatekeeper.getActiveProjectWorkers("proj-1")).isEqualTo(0);
    }
}

package com.openautomate.integration.cluster;

import com.openautomate.service.cluster.ClusteredLockKeyGenerator;
import com.openautomate.service.cluster.DistributedProjectLockService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeDistributedLockTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;
    private Path sharedWorkspace;
    private ExecutorService executor;

    @BeforeEach
    void setUp() throws Exception {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
        executor = Executors.newCachedThreadPool();
        sharedWorkspace = Files.createTempDirectory("openautomate-cluster-shared-workspace-").toRealPath();
        Map<String, Object> overrides = Map.of("openautomate.default-workspace", sharedWorkspace.toString());
        nodeA = ClusterTestHarness.startNode("lock-node-A", overrides);
        nodeB = ClusterTestHarness.startNode("lock-node-B", overrides);
    }

    @AfterEach
    void tearDown() {
        if (executor != null) {
            executor.shutdownNow();
        }
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
    }

    @Test
    @DisplayName("Scenario B: Cross-Node Project Lock Mutual Exclusion, Independent Concurrency & Crash Failover")
    void testDistributedProjectLockMutualExclusionAndFailover() throws Exception {
        DistributedProjectLockService lockServiceA = nodeA.getProjectLockService();
        DistributedProjectLockService lockServiceB = nodeB.getProjectLockService();

        String sharedProjectId = "proj-multi-node-shared";
        long lockKey = ClusteredLockKeyGenerator.projectKey(sharedProjectId);

        // --- SUB-SCENARIO 1: Mutual Exclusion on Same Resource ---
        // Node A acquires the distributed lock
        var handleA = lockServiceA.acquireProjectLock(sharedProjectId);
        assertThat(handleA).isNotNull();
        assertThat(ClusterTestHarness.isAdvisoryLockHeld(lockKey)).isTrue();

        // Node B attempts to acquire the same project lock in a background thread
        CountDownLatch bAttemptStarted = new CountDownLatch(1);
        AtomicBoolean bAcquired = new AtomicBoolean(false);

        Future<?> bFuture = executor.submit(() -> {
            bAttemptStarted.countDown();
            var handleB = lockServiceB.acquireProjectLock(sharedProjectId);
            try {
                bAcquired.set(true);
            } finally {
                handleB.close();
            }
        });

        assertThat(bAttemptStarted.await(2, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(300); // Allow thread B to enter blocking wait on PostgreSQL advisory lock

        // Assert Node B is blocked and cannot acquire while Node A holds the lock
        assertThat(bAcquired.get()).isFalse();

        // --- SUB-SCENARIO 2: Concurrent Operations on Independent Projects ---
        // Node B should be able to lock a completely independent project without waiting
        var handleBIndep = lockServiceB.acquireProjectLock("proj-independent-b");
        assertThat(handleBIndep).isNotNull();
        handleBIndep.close();

        // --- SUB-SCENARIO 3: Graceful Unlock and Handover ---
        // Node A releases the shared lock
        handleA.close();

        // Node B should immediately unblock and acquire the lock
        bFuture.get(3, TimeUnit.SECONDS);
        assertThat(bAcquired.get()).isTrue();

        // --- SUB-SCENARIO 4: Crash Failover via Server-Side Advisory Lock Release ---
        String crashProjectId = "proj-crash-failover";
        long crashLockKey = ClusteredLockKeyGenerator.projectKey(crashProjectId);

        // Node A acquires lock on crashProjectId
        var crashHandleA = lockServiceA.acquireProjectLock(crashProjectId);
        assertThat(crashHandleA).isNotNull();
        assertThat(ClusterTestHarness.isAdvisoryLockHeld(crashLockKey)).isTrue();

        int holderPid = ClusterTestHarness.getAdvisoryLockHolderPid(crashLockKey);
        assertThat(holderPid).isGreaterThan(0);

        // Terminate the holding session directly in PostgreSQL (simulating hard kill/crash of Node A)
        boolean terminated = ClusterTestHarness.terminateBackendPid(holderPid);
        assertThat(terminated).isTrue();

        // Verify PostgreSQL releases the advisory lock server-side within SLA
        ClusterTestHarness.awaitCondition(
                () -> !ClusterTestHarness.isAdvisoryLockHeld(crashLockKey),
                Duration.ofSeconds(3),
                "PostgreSQL must release session advisory lock upon backend termination"
        );

        // Node B now successfully acquires the lock on crashProjectId
        var handleBCrash = lockServiceB.acquireProjectLock(crashProjectId);
        assertThat(handleBCrash).isNotNull();
        handleBCrash.close();

        // --- SUB-SCENARIO 5: Filesystem Path Lock Across Nodes ---
        Path rawPath = nodeA.getProjectLockService().getCanonicalWorkspaceRoot().resolve("shared-workspace-dir");
        java.nio.file.Files.createDirectories(rawPath);
        final Path sharedPath = rawPath.toRealPath();
        var pathHandleA = lockServiceA.acquirePathLock(sharedPath);
        assertThat(pathHandleA).isNotNull();

        CountDownLatch pathAttemptStarted = new CountDownLatch(1);
        AtomicBoolean pathBAcquired = new AtomicBoolean(false);

        Future<?> pathFuture = executor.submit(() -> {
            pathAttemptStarted.countDown();
            var pathHandleB = lockServiceB.acquirePathLock(sharedPath);
            try {
                pathBAcquired.set(true);
            } finally {
                pathHandleB.close();
            }
        });

        assertThat(pathAttemptStarted.await(2, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(300);
        assertThat(pathBAcquired.get()).isFalse();

        pathHandleA.close();
        pathFuture.get(3, TimeUnit.SECONDS);
        assertThat(pathBAcquired.get()).isTrue();
    }
}

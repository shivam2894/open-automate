package com.openautomate.integration.cluster;

import com.openautomate.service.cluster.ClusteredLockKeyGenerator;
import com.openautomate.service.cluster.ClusterSchedulerLeaderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeSchedulerLeaderElectionTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;
    private long leaderLockKey;

    @BeforeEach
    void setUp() {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
        leaderLockKey = ClusteredLockKeyGenerator.schedulerLeaderKey();
    }

    @AfterEach
    void tearDown() {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
    }

    @Test
    @DisplayName("Scenario F: Scheduler Leader Election, Singleton Execution & Graceful Handover")
    void testSchedulerLeaderElectionAndGracefulHandover() throws Exception {
        Map<String, Object> leaderProps = Map.of(
                "openautomate.cluster.leader-election-enabled", "true",
                "openautomate.cluster.standby-poll-interval-ms", "300",
                "openautomate.cluster.keepalive-probe-interval-ms", "200"
        );

        // 1. Start Node A with leader election enabled
        nodeA = ClusterTestHarness.startNode("sched-lead-node-A", leaderProps);

        // Verify Node A acquires leadership and holds PostgreSQL advisory lock
        ClusterTestHarness.awaitCondition(
                () -> nodeA.getLeaderService().isLeader() && ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey),
                Duration.ofSeconds(5),
                "Node A must acquire scheduler leadership and hold 0x0300000000000000L lock"
        );
        assertThat(nodeA.getLeaderService().getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.LEADER);

        // 2. Start Node B with leader election enabled
        nodeB = ClusterTestHarness.startNode("sched-lead-node-B", leaderProps);

        // Node B must remain FOLLOWER because Node A holds the lock
        ClusterTestHarness.awaitCondition(
                () -> !nodeB.getLeaderService().isLeader() && nodeB.getLeaderService().getState() == ClusterSchedulerLeaderService.LeaderState.FOLLOWER,
                Duration.ofSeconds(5),
                "Node B must remain FOLLOWER because Node A holds the lock"
        );

        // 3. Gracefully stop leader Node A
        nodeA.stopGracefully();
        ClusterTestHarness.unregisterNode(nodeA);

        // 4. Verify Node B detects leadership release and promotes to LEADER
        ClusterTestHarness.awaitCondition(
                () -> nodeB.getLeaderService().isLeader() && nodeB.getLeaderService().getState() == ClusterSchedulerLeaderService.LeaderState.LEADER,
                Duration.ofSeconds(5),
                "Standby Node B must promote to LEADER after Node A stops gracefully"
        );

        assertThat(ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey)).isTrue();
    }

    @Test
    @DisplayName("Scenario G: Leader Crash, Server-Side Session Lock Severance & Failover")
    void testLeaderCrashAndDatabaseSessionSeverance() throws Exception {
        Map<String, Object> leaderProps = Map.of(
                "openautomate.cluster.leader-election-enabled", "true",
                "openautomate.cluster.standby-poll-interval-ms", "300",
                "openautomate.cluster.keepalive-probe-interval-ms", "200"
        );

        // 1. Start Node A and Node B
        nodeA = ClusterTestHarness.startNode("crash-lead-node-A", leaderProps);

        ClusterTestHarness.awaitCondition(
                () -> nodeA.getLeaderService().isLeader(),
                Duration.ofSeconds(5),
                "Node A must become initial leader"
        );

        nodeB = ClusterTestHarness.startNode("crash-lead-node-B", leaderProps);
        Thread.sleep(500);
        assertThat(nodeB.getLeaderService().isLeader()).isFalse();

        // 2. Retrieve the PostgreSQL backend PID of Node A's dedicated leader connection
        Connection dedicatedConn = nodeA.getLeaderService().getDedicatedConnection();
        assertThat(dedicatedConn).isNotNull();

        int leaderBackendPid;
        try (Statement stmt = dedicatedConn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            leaderBackendPid = rs.getInt(1);
        }
        assertThat(leaderBackendPid).isGreaterThan(0);

        // 3. Abruptly sever the connection at PostgreSQL level (simulating hard process crash/kernel drop)
        boolean terminated = ClusterTestHarness.terminateBackendPid(leaderBackendPid);
        assertThat(terminated).isTrue();

        // 4. Verify PostgreSQL releases the advisory lock server-side
        ClusterTestHarness.awaitCondition(
                () -> !ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey) || nodeB.getLeaderService().isLeader(),
                Duration.ofSeconds(5),
                "PostgreSQL must release the advisory lock upon backend PID termination"
        );

        // 5. Verify Node B acquires leadership upon lock release
        ClusterTestHarness.awaitCondition(
                () -> nodeB.getLeaderService().isLeader(),
                Duration.ofSeconds(5),
                "Node B must promote to LEADER following server-side lock severance"
        );
        assertThat(nodeB.getLeaderService().getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.LEADER);

        // 6. Verify Node A's keepalive probe detects severed connection and triggers fail-closed
        nodeA.getLeaderService().runElectionCycle();
        assertThat(nodeA.getLeaderService().isLeader()).isFalse();
    }
}


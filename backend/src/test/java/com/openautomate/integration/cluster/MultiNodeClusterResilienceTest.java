package com.openautomate.integration.cluster;

import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.ClusterNodeJpaRepository;
import com.openautomate.repository.entity.ClusterNodeEntity;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeClusterResilienceTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;
    private ClusterTestNode nodeC;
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
    @DisplayName("Scenario I: PostgreSQL Connection Severance, Fail-Closed Defense & Clean Re-Election")
    void testPostgresInterruptionAndReconnection() throws Exception {
        Map<String, Object> leaderProps = Map.of(
                "openautomate.cluster.leader-election-enabled", "true",
                "openautomate.cluster.standby-poll-interval-ms", "300",
                "openautomate.cluster.keepalive-probe-interval-ms", "200"
        );

        nodeA = ClusterTestHarness.startNode("resil-node-A", leaderProps);
        nodeB = ClusterTestHarness.startNode("resil-node-B", leaderProps);

        // Await leader establishment: exactly one leader
        ClusterTestHarness.awaitCondition(
                () -> (nodeA.getLeaderService().isLeader() ^ nodeB.getLeaderService().isLeader())
                        && ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey),
                Duration.ofSeconds(6),
                "One node must be elected leader holding 0x0300000000000000L"
        );

        ClusterTestNode initialLeader = nodeA.getLeaderService().isLeader() ? nodeA : nodeB;
        ClusterTestNode initialFollower = (initialLeader == nodeA) ? nodeB : nodeA;

        // Sever all active client connections to the active test database on PostgreSQL
        try (Connection adminConn = ClusterTestHarness.getAdminConnection();
             Statement stmt = adminConn.createStatement()) {
            stmt.execute(
                    "SELECT pg_terminate_backend(pid) FROM pg_stat_activity " +
                    "WHERE datname = current_database() AND pid <> pg_backend_pid()"
            );
        }

        // Both nodes must trigger fail-closed behavior upon connection probe failure
        ClusterTestHarness.awaitCondition(
                () -> !initialLeader.getLeaderService().isLeader() || !ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey),
                Duration.ofSeconds(4),
                "Leader must surrender or PostgreSQL must release advisory lock"
        );

        // After reconnection, cyclic election loop re-establishes leadership cleanly
        ClusterTestHarness.awaitCondition(
                () -> (nodeA.getLeaderService().isLeader() ^ nodeB.getLeaderService().isLeader())
                        && ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey),
                Duration.ofSeconds(6),
                "Cluster must cleanly re-elect exactly one leader after reconnection"
        );
    }

    @Test
    @DisplayName("Scenario J: Three-Node Resilience, Succession, Termination & Fresh Incarnation Rejoin")
    void testThreeNodeClusterResilienceAndRejoin() throws Exception {
        Map<String, Object> leaderProps = Map.of(
                "openautomate.cluster.leader-election-enabled", "true",
                "openautomate.cluster.standby-poll-interval-ms", "300",
                "openautomate.cluster.keepalive-probe-interval-ms", "200"
        );

        // 1. Start Node A, Node B, and Node C
        nodeA = ClusterTestHarness.startNode("tri-node-A", leaderProps);
        nodeB = ClusterTestHarness.startNode("tri-node-B", leaderProps);
        nodeC = ClusterTestHarness.startNode("tri-node-C", leaderProps);

        ClusterNodeJpaRepository repo = nodeB.getBean(ClusterNodeJpaRepository.class);

        // Verify all 3 nodes registered in PostgreSQL
        ClusterTestHarness.awaitCondition(() -> {
            Optional<ClusterNodeEntity> a = repo.findByNodeIdAndIncarnationId("tri-node-A", nodeA.getIncarnationId());
            Optional<ClusterNodeEntity> b = repo.findByNodeIdAndIncarnationId("tri-node-B", nodeB.getIncarnationId());
            Optional<ClusterNodeEntity> c = repo.findByNodeIdAndIncarnationId("tri-node-C", nodeC.getIncarnationId());
            return a.isPresent() && b.isPresent() && c.isPresent();
        }, Duration.ofSeconds(6), "All 3 nodes must register in cluster_nodes");

        // Await leader election among the 3 nodes
        ClusterTestHarness.awaitCondition(() -> {
            int leaderCount = (nodeA.getLeaderService().isLeader() ? 1 : 0)
                    + (nodeB.getLeaderService().isLeader() ? 1 : 0)
                    + (nodeC.getLeaderService().isLeader() ? 1 : 0);
            return leaderCount == 1 && ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey);
        }, Duration.ofSeconds(6), "Exactly one leader among the 3 nodes");

        ClusterTestNode firstLeader;
        ClusterTestNode survivor1;
        ClusterTestNode survivor2;

        if (nodeA.getLeaderService().isLeader()) {
            firstLeader = nodeA;
            survivor1 = nodeB;
            survivor2 = nodeC;
        } else if (nodeB.getLeaderService().isLeader()) {
            firstLeader = nodeB;
            survivor1 = nodeA;
            survivor2 = nodeC;
        } else {
            firstLeader = nodeC;
            survivor1 = nodeA;
            survivor2 = nodeB;
        }

        // 2. Abruptly terminate the elected leader
        firstLeader.simulateAbruptCrash();
        ClusterTestHarness.unregisterNode(firstLeader);

        // 3. Verify succession: One of the 2 surviving nodes assumes leadership
        ClusterTestHarness.awaitCondition(() -> {
            int survivorLeaders = (survivor1.getLeaderService().isLeader() ? 1 : 0)
                    + (survivor2.getLeaderService().isLeader() ? 1 : 0);
            return survivorLeaders == 1 && ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey);
        }, Duration.ofSeconds(6), "One survivor must assume leadership after leader crash");

        ClusterTestNode secondLeader = survivor1.getLeaderService().isLeader() ? survivor1 : survivor2;
        ClusterTestNode lastSurvivor = (secondLeader == survivor1) ? survivor2 : survivor1;

        // 4. Terminate secondLeader gracefully
        secondLeader.stopGracefully();
        ClusterTestHarness.unregisterNode(secondLeader);

        // 5. Verify the remaining survivor (lastSurvivor) takes over leadership
        ClusterTestHarness.awaitCondition(
                () -> lastSurvivor.getLeaderService().isLeader() && ClusterTestHarness.isAdvisoryLockHeld(leaderLockKey),
                Duration.ofSeconds(6),
                "Last surviving node must assume leadership"
        );

        // 6. Rejoin Node A as a fresh incarnation
        ClusterTestNode restartedA = ClusterTestHarness.startNode(firstLeader.getNodeId(), leaderProps);
        try {
            // Must have a new incarnation ID
            assertThat(restartedA.getIncarnationId()).isNotEqualTo(firstLeader.getIncarnationId());

            // Freshly joined node must join as FOLLOWER since lastSurvivor is active LEADER
            Thread.sleep(600);
            assertThat(restartedA.getLeaderService().isLeader()).isFalse();
            assertThat(restartedA.getLeaderService().getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);

            // Last survivor remains active LEADER
            assertThat(lastSurvivor.getLeaderService().isLeader()).isTrue();
        } finally {
            restartedA.stopGracefully();
            ClusterTestHarness.unregisterNode(restartedA);
        }
    }
}


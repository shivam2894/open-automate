package com.openautomate.integration.cluster;

import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.ClusterNodeJpaRepository;
import com.openautomate.repository.entity.ClusterNodeEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeClusterRegistrationTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;

    @BeforeEach
    void setUp() {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
    }

    @AfterEach
    void tearDown() {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
    }

    @Test
    @DisplayName("Scenario A: Cluster Node Registration, Independent Heartbeats, Graceful Deregistration & Reincarnation")
    void testClusterNodeRegistrationAndHeartbeatLifecycle() throws Exception {
        // 1. Start Node A and Node B with 500ms heartbeat interval for deterministic testing
        nodeA = ClusterTestHarness.startNode("reg-node-A", Map.of("openautomate.cluster.heartbeat-interval-ms", "500"));
        nodeB = ClusterTestHarness.startNode("reg-node-B", Map.of("openautomate.cluster.heartbeat-interval-ms", "500"));

        ClusterNodeJpaRepository repo = nodeA.getBean(ClusterNodeJpaRepository.class);

        // 2. Verify both nodes register independently in cluster_nodes
        ClusterTestHarness.awaitCondition(() -> {
            Optional<ClusterNodeEntity> entA = repo.findByNodeIdAndIncarnationId("reg-node-A", nodeA.getIncarnationId());
            Optional<ClusterNodeEntity> entB = repo.findByNodeIdAndIncarnationId("reg-node-B", nodeB.getIncarnationId());
            return entA.isPresent() && entB.isPresent();
        }, Duration.ofSeconds(5), "Both nodes should be registered in cluster_nodes");

        // 3. Verify distinct node IDs, distinct incarnation IDs, and ACTIVE status
        assertThat(nodeA.getNodeId()).isEqualTo("reg-node-A");
        assertThat(nodeB.getNodeId()).isEqualTo("reg-node-B");
        assertThat(nodeA.getIncarnationId()).isNotEqualTo(nodeB.getIncarnationId());

        Optional<ClusterNodeEntity> entA = repo.findByNodeIdAndIncarnationId("reg-node-A", nodeA.getIncarnationId());
        Optional<ClusterNodeEntity> entB = repo.findByNodeIdAndIncarnationId("reg-node-B", nodeB.getIncarnationId());
        assertThat(entA).isPresent();
        assertThat(entB).isPresent();
        assertThat(entA.get().getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);
        assertThat(entB.get().getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);

        // 4. Verify each node independently advances its heartbeat
        Instant initialHeartbeatA = entA.get().getLastHeartbeatAt();
        Instant initialHeartbeatB = entB.get().getLastHeartbeatAt();

        // Trigger manual or wait for scheduled heartbeat progression
        nodeA.getNodeRegistry().publishHeartbeat();
        nodeB.getNodeRegistry().publishHeartbeat();

        ClusterTestHarness.awaitCondition(() -> {
            Optional<ClusterNodeEntity> curA = repo.findByNodeIdAndIncarnationId("reg-node-A", nodeA.getIncarnationId());
            Optional<ClusterNodeEntity> curB = repo.findByNodeIdAndIncarnationId("reg-node-B", nodeB.getIncarnationId());
            return curA.isPresent() && curB.isPresent()
                    && curA.get().getLastHeartbeatAt().isAfter(initialHeartbeatA)
                    && curB.get().getLastHeartbeatAt().isAfter(initialHeartbeatB);
        }, Duration.ofSeconds(5), "Both nodes must advance their heartbeats independently");

        // 5. Gracefully stop Node A
        nodeA.stopGracefully();
        ClusterTestHarness.unregisterNode(nodeA);

        // 6. Verify Node A transitions to TERMINATED with drained_at set (queried from live Node B)
        ClusterNodeJpaRepository repoB = nodeB.getBean(ClusterNodeJpaRepository.class);
        ClusterTestHarness.awaitCondition(() -> {
            Optional<ClusterNodeEntity> stoppedA = repoB.findByNodeIdAndIncarnationId("reg-node-A", nodeA.getIncarnationId());
            return stoppedA.isPresent()
                    && stoppedA.get().getStatus() == ClusterNodeStatus.TERMINATED
                    && stoppedA.get().getDrainedAt() != null;
        }, Duration.ofSeconds(5), "Node A must transition to TERMINATED on graceful stop");

        // 7. Verify Node B continues operating normally as ACTIVE
        Optional<ClusterNodeEntity> activeB = repoB.findByNodeIdAndIncarnationId("reg-node-B", nodeB.getIncarnationId());
        assertThat(activeB).isPresent();
        assertThat(activeB.get().getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);

        // Node B publishes another heartbeat
        Instant beforeHb = activeB.get().getLastHeartbeatAt();
        nodeB.getNodeRegistry().publishHeartbeat();
        ClusterTestHarness.awaitCondition(() -> {
            Optional<ClusterNodeEntity> curB = repoB.findByNodeIdAndIncarnationId("reg-node-B", nodeB.getIncarnationId());
            return curB.isPresent() && curB.get().getLastHeartbeatAt().isAfter(beforeHb);
        }, Duration.ofSeconds(3), "Node B must continue updating heartbeats after Node A stops");

        // 8. Verify stale node eviction does NOT remove active Node B
        // Even if purge is executed for past records, active Node B remains present
        nodeB.getNodeRegistry().purgeExpiredNodes();
        assertThat(repoB.findByNodeIdAndIncarnationId("reg-node-B", nodeB.getIncarnationId())).isPresent();

        // 9. Reincarnation: restart a new node with the same nodeId "reg-node-A"
        ClusterTestNode reincarnatedA = ClusterTestHarness.startNode("reg-node-A");
        try {
            // Must have a new incarnation ID
            assertThat(reincarnatedA.getIncarnationId()).isNotEqualTo(nodeA.getIncarnationId());

            // Must register as ACTIVE with the new incarnation ID
            Optional<ClusterNodeEntity> newEntityA = repoB.findByNodeIdAndIncarnationId("reg-node-A", reincarnatedA.getIncarnationId());
            assertThat(newEntityA).isPresent();
            assertThat(newEntityA.get().getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);

            // Previous incarnation record remains preserved as TERMINATED for audit/history
            Optional<ClusterNodeEntity> oldEntityA = repoB.findByNodeIdAndIncarnationId("reg-node-A", nodeA.getIncarnationId());
            assertThat(oldEntityA).isPresent();
            assertThat(oldEntityA.get().getStatus()).isEqualTo(ClusterNodeStatus.TERMINATED);
        } finally {
            reincarnatedA.stopGracefully();
            ClusterTestHarness.unregisterNode(reincarnatedA);
        }
    }
}

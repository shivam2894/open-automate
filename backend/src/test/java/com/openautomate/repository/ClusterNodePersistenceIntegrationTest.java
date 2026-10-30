package com.openautomate.repository;

import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.entity.ClusterNodeEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ClusterNodePersistenceIntegrationTest {

    @Autowired
    private ClusterNodeJpaRepository clusterNodeRepository;

    @Test
    @DisplayName("Persist and retrieve cluster node by composite primary key (node_id, incarnation_id)")
    void testPersistAndRetrieveByCompositeKey() {
        String nodeId = "node-" + UUID.randomUUID().toString().substring(0, 8);
        String incarnationId = UUID.randomUUID().toString();

        ClusterNodeEntity node = new ClusterNodeEntity(nodeId, incarnationId, "test-host", "192.168.1.10", 8080);
        node.setStatus(ClusterNodeStatus.ACTIVE);
        node.setMetadata("{\"region\":\"us-east-1\",\"version\":\"1.0.0\"}");

        ClusterNodeEntity saved = clusterNodeRepository.saveAndFlush(node);
        assertThat(saved).isNotNull();

        Optional<ClusterNodeEntity> fetched = clusterNodeRepository.findById(
                new ClusterNodeEntity.ClusterNodeId(nodeId, incarnationId));
        assertThat(fetched).isPresent();
        ClusterNodeEntity entity = fetched.get();
        assertThat(entity.getNodeId()).isEqualTo(nodeId);
        assertThat(entity.getIncarnationId()).isEqualTo(incarnationId);
        assertThat(entity.getHostname()).isEqualTo("test-host");
        assertThat(entity.getIpAddress()).isEqualTo("192.168.1.10");
        assertThat(entity.getPort()).isEqualTo(8080);
        assertThat(entity.getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);
        assertThat(entity.getMetadata()).contains("us-east-1");
        assertThat(entity.getStartupTime()).isNotNull();
        assertThat(entity.getLastHeartbeatAt()).isNotNull();
        assertThat(entity.getDrainedAt()).isNull();
    }

    @Test
    @DisplayName("Query cluster nodes by status and heartbeat cutoff for liveness sweeps")
    void testLivenessQuery() {
        String nodeId = "liveness-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        ClusterNodeEntity activeNode = new ClusterNodeEntity(nodeId, UUID.randomUUID().toString(), "host1", "10.0.0.1", 8080);
        activeNode.setStatus(ClusterNodeStatus.ACTIVE);
        activeNode.setLastHeartbeatAt(now.minus(5, ChronoUnit.SECONDS));

        ClusterNodeEntity staleNode = new ClusterNodeEntity(nodeId, UUID.randomUUID().toString(), "host2", "10.0.0.2", 8080);
        staleNode.setStatus(ClusterNodeStatus.ACTIVE);
        staleNode.setLastHeartbeatAt(now.minus(45, ChronoUnit.SECONDS));

        ClusterNodeEntity terminatedNode = new ClusterNodeEntity(nodeId, UUID.randomUUID().toString(), "host3", "10.0.0.3", 8080);
        terminatedNode.setStatus(ClusterNodeStatus.TERMINATED);
        terminatedNode.setLastHeartbeatAt(now.minus(60, ChronoUnit.SECONDS));

        clusterNodeRepository.saveAllAndFlush(List.of(activeNode, staleNode, terminatedNode));

        Instant cutoff = now.minus(30, ChronoUnit.SECONDS);
        List<ClusterNodeEntity> deadCandidates = clusterNodeRepository.findByStatusAndLastHeartbeatAtBefore(
                ClusterNodeStatus.ACTIVE, cutoff);

        assertThat(deadCandidates)
                .extracting(ClusterNodeEntity::getIncarnationId)
                .contains(staleNode.getIncarnationId())
                .doesNotContain(activeNode.getIncarnationId())
                .doesNotContain(terminatedNode.getIncarnationId());
    }

    @Test
    @DisplayName("Purge expired cluster nodes older than retention cutoff")
    void testRetentionPurge() {
        String nodeId = "purge-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        ClusterNodeEntity oldNode = new ClusterNodeEntity(nodeId, UUID.randomUUID().toString(), "host-old", "10.0.0.1", 8080);
        oldNode.setLastHeartbeatAt(now.minus(10, ChronoUnit.DAYS));

        ClusterNodeEntity recentNode = new ClusterNodeEntity(nodeId, UUID.randomUUID().toString(), "host-recent", "10.0.0.2", 8080);
        recentNode.setLastHeartbeatAt(now.minus(1, ChronoUnit.DAYS));

        clusterNodeRepository.saveAllAndFlush(List.of(oldNode, recentNode));

        Instant cutoff = now.minus(7, ChronoUnit.DAYS);
        int deleted = clusterNodeRepository.deleteByLastHeartbeatAtBefore(cutoff);

        assertThat(deleted).isGreaterThanOrEqualTo(1);
        assertThat(clusterNodeRepository.findByNodeIdAndIncarnationId(nodeId, oldNode.getIncarnationId())).isEmpty();
        assertThat(clusterNodeRepository.findByNodeIdAndIncarnationId(nodeId, recentNode.getIncarnationId())).isPresent();
    }
}


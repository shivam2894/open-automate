package com.openautomate.service.cluster;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.ClusterNodeJpaRepository;
import com.openautomate.repository.entity.ClusterNodeEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClusterNodeRegistryServiceTest {

    @Mock
    private ClusterNodeJpaRepository clusterNodeRepository;

    private OpenAutomateProperties properties;
    private ClusterNodeRegistryService service;

    @BeforeEach
    void setUp() {
        properties = new OpenAutomateProperties();
        properties.getCluster().setNodeId("test-node-custom");
        properties.getCluster().setHeartbeatIntervalMs(10000L);
        properties.getCluster().setRetentionDays(7L);

        service = new ClusterNodeRegistryService(clusterNodeRepository, properties);
    }

    @Test
    @DisplayName("Startup registration saves active cluster node with generated incarnation UUID")
    void testStartupRegistration() {
        when(clusterNodeRepository.save(any(ClusterNodeEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.init();

        assertThat(service.isInitialized()).isTrue();
        assertThat(service.getNodeId()).isEqualTo("test-node-custom");
        assertThat(service.getIncarnationId()).isNotBlank();
        // Assert valid UUID format
        assertThat(UUID.fromString(service.getIncarnationId())).isNotNull();

        ArgumentCaptor<ClusterNodeEntity> captor = ArgumentCaptor.forClass(ClusterNodeEntity.class);
        verify(clusterNodeRepository, times(1)).save(captor.capture());

        ClusterNodeEntity saved = captor.getValue();
        assertThat(saved.getNodeId()).isEqualTo("test-node-custom");
        assertThat(saved.getIncarnationId()).isEqualTo(service.getIncarnationId());
        assertThat(saved.getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);
        assertThat(saved.getStartupTime()).isNotNull();
        assertThat(saved.getLastHeartbeatAt()).isNotNull();
        assertThat(saved.getDrainedAt()).isNull();
    }

    @Test
    @DisplayName("Heartbeat updates lastHeartbeatAt on existing node")
    void testHeartbeatUpdatesTimestamp() {
        when(clusterNodeRepository.save(any(ClusterNodeEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service.init();

        ClusterNodeEntity existing = new ClusterNodeEntity(service.getNodeId(), service.getIncarnationId(), "host1", "127.0.0.1", 8080);
        Instant initialHeartbeat = Instant.now().minusSeconds(30);
        existing.setLastHeartbeatAt(initialHeartbeat);

        when(clusterNodeRepository.findByNodeIdAndIncarnationId(service.getNodeId(), service.getIncarnationId()))
                .thenReturn(Optional.of(existing));

        service.publishHeartbeat();

        verify(clusterNodeRepository, times(2)).save(existing);
        assertThat(existing.getLastHeartbeatAt()).isAfter(initialHeartbeat);
        assertThat(existing.getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);
    }

    @Test
    @DisplayName("Heartbeat re-registers node if record was missing in database")
    void testHeartbeatReRegistersIfMissing() {
        when(clusterNodeRepository.save(any(ClusterNodeEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service.init();

        when(clusterNodeRepository.findByNodeIdAndIncarnationId(service.getNodeId(), service.getIncarnationId()))
                .thenReturn(Optional.empty());

        service.publishHeartbeat();

        ArgumentCaptor<ClusterNodeEntity> captor = ArgumentCaptor.forClass(ClusterNodeEntity.class);
        verify(clusterNodeRepository, times(2)).save(captor.capture());

        List<ClusterNodeEntity> savedEntities = captor.getAllValues();
        ClusterNodeEntity reRegistered = savedEntities.get(1);
        assertThat(reRegistered.getNodeId()).isEqualTo(service.getNodeId());
        assertThat(reRegistered.getIncarnationId()).isEqualTo(service.getIncarnationId());
        assertThat(reRegistered.getStatus()).isEqualTo(ClusterNodeStatus.ACTIVE);
    }

    @Test
    @DisplayName("Graceful deregistration marks node TERMINATED with drained timestamp")
    void testGracefulDeregistration() {
        when(clusterNodeRepository.save(any(ClusterNodeEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service.init();

        ClusterNodeEntity existing = new ClusterNodeEntity(service.getNodeId(), service.getIncarnationId(), "host1", "127.0.0.1", 8080);
        when(clusterNodeRepository.findByNodeIdAndIncarnationId(service.getNodeId(), service.getIncarnationId()))
                .thenReturn(Optional.of(existing));

        service.deregister();

        assertThat(existing.getStatus()).isEqualTo(ClusterNodeStatus.TERMINATED);
        assertThat(existing.getDrainedAt()).isNotNull();
        assertThat(service.isInitialized()).isFalse();
    }

    @Test
    @DisplayName("Retention purge deletes records older than configured retention period")
    void testRetentionPurge() {
        when(clusterNodeRepository.deleteByLastHeartbeatAtBefore(any(Instant.class))).thenReturn(3);

        int purged = service.purgeExpiredNodes();

        assertThat(purged).isEqualTo(3);
        ArgumentCaptor<Instant> cutoffCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(clusterNodeRepository).deleteByLastHeartbeatAtBefore(cutoffCaptor.capture());

        Instant cutoff = cutoffCaptor.getValue();
        // Configured retention is 7 days
        Instant expectedApproxCutoff = Instant.now().minus(Duration.ofDays(7));
        assertThat(cutoff).isBetween(expectedApproxCutoff.minusSeconds(5), expectedApproxCutoff.plusSeconds(5));
    }

    @Test
    @DisplayName("Diagnostic accessors return registered nodes and lookup by id")
    void testDiagnosticAccessors() {
        ClusterNodeEntity node1 = new ClusterNodeEntity("node-a", "inc-1", "host-a", "10.0.0.1", 8080);
        ClusterNodeEntity node2 = new ClusterNodeEntity("node-b", "inc-2", "host-b", "10.0.0.2", 8080);

        when(clusterNodeRepository.findAll()).thenReturn(List.of(node1, node2));
        when(clusterNodeRepository.findByNodeIdAndIncarnationId("node-a", "inc-1")).thenReturn(Optional.of(node1));

        List<ClusterNodeEntity> allNodes = service.getAllNodes();
        assertThat(allNodes).containsExactly(node1, node2);

        Optional<ClusterNodeEntity> found = service.findNode("node-a", "inc-1");
        assertThat(found).isPresent().contains(node1);
    }
}


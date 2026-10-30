package com.openautomate.dto.maintenance;

import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.entity.ClusterNodeEntity;

import java.time.Instant;

/**
 * Diagnostic DTO representing a cluster node instance.
 */
public record ClusterNodeResponse(
        String nodeId,
        String incarnationId,
        String hostname,
        String ipAddress,
        int port,
        ClusterNodeStatus status,
        Instant startupTime,
        Instant lastHeartbeatAt,
        Instant drainedAt,
        String metadata
) {
    public static ClusterNodeResponse fromEntity(ClusterNodeEntity entity) {
        if (entity == null) {
            return null;
        }
        return new ClusterNodeResponse(
                entity.getNodeId(),
                entity.getIncarnationId(),
                entity.getHostname(),
                entity.getIpAddress(),
                entity.getPort(),
                entity.getStatus(),
                entity.getStartupTime(),
                entity.getLastHeartbeatAt(),
                entity.getDrainedAt(),
                entity.getMetadata()
        );
    }
}


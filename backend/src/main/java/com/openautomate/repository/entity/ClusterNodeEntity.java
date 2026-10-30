package com.openautomate.repository.entity;

import com.openautomate.model.cluster.ClusterNodeStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * JPA entity representing a clustered OpenAutomate backend node instance.
 * Identity is composite: stable {@code nodeId} plus runtime incarnation UUID {@code incarnationId}.
 */
@Entity
@Table(name = "cluster_nodes")
@IdClass(ClusterNodeEntity.ClusterNodeId.class)
public class ClusterNodeEntity {

    @Id
    @Column(name = "node_id", length = 64, nullable = false)
    private String nodeId;

    @Id
    @Column(name = "incarnation_id", length = 36, nullable = false)
    private String incarnationId;

    @Column(name = "hostname", length = 255, nullable = false)
    private String hostname;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "port", nullable = false)
    private int port = 8080;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private ClusterNodeStatus status = ClusterNodeStatus.ACTIVE;

    @Column(name = "startup_time", nullable = false)
    private Instant startupTime = Instant.now();

    @Column(name = "last_heartbeat_at", nullable = false)
    private Instant lastHeartbeatAt = Instant.now();

    @Column(name = "drained_at")
    private Instant drainedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", columnDefinition = "jsonb")
    private String metadata;

    public ClusterNodeEntity() {
    }

    public ClusterNodeEntity(String nodeId, String incarnationId, String hostname, String ipAddress, int port) {
        this.nodeId = nodeId;
        this.incarnationId = incarnationId;
        this.hostname = hostname;
        this.ipAddress = ipAddress;
        this.port = port;
        this.status = ClusterNodeStatus.ACTIVE;
        this.startupTime = Instant.now();
        this.lastHeartbeatAt = Instant.now();
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public String getIncarnationId() {
        return incarnationId;
    }

    public void setIncarnationId(String incarnationId) {
        this.incarnationId = incarnationId;
    }

    public String getHostname() {
        return hostname;
    }

    public void setHostname(String hostname) {
        this.hostname = hostname;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public ClusterNodeStatus getStatus() {
        return status;
    }

    public void setStatus(ClusterNodeStatus status) {
        this.status = status;
    }

    public Instant getStartupTime() {
        return startupTime;
    }

    public void setStartupTime(Instant startupTime) {
        this.startupTime = startupTime;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public Instant getDrainedAt() {
        return drainedAt;
    }

    public void setDrainedAt(Instant drainedAt) {
        this.drainedAt = drainedAt;
    }

    public String getMetadata() {
        return metadata;
    }

    public void setMetadata(String metadata) {
        this.metadata = metadata;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ClusterNodeEntity that = (ClusterNodeEntity) o;
        return Objects.equals(nodeId, that.nodeId) && Objects.equals(incarnationId, that.incarnationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(nodeId, incarnationId);
    }

    public static class ClusterNodeId implements Serializable {
        private String nodeId;
        private String incarnationId;

        public ClusterNodeId() {
        }

        public ClusterNodeId(String nodeId, String incarnationId) {
            this.nodeId = nodeId;
            this.incarnationId = incarnationId;
        }

        public String getNodeId() {
            return nodeId;
        }

        public void setNodeId(String nodeId) {
            this.nodeId = nodeId;
        }

        public String getIncarnationId() {
            return incarnationId;
        }

        public void setIncarnationId(String incarnationId) {
            this.incarnationId = incarnationId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ClusterNodeId that = (ClusterNodeId) o;
            return Objects.equals(nodeId, that.nodeId) && Objects.equals(incarnationId, that.incarnationId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodeId, incarnationId);
        }
    }
}


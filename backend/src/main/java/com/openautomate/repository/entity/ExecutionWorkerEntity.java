package com.openautomate.repository.entity;

import com.openautomate.model.grid.WorkerStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * JPA entity representing a Distributed Grid Execution Worker.
 * Identity is composite: stable worker ID plus runtime incarnation UUID.
 */
@Entity
@Table(name = "execution_workers")
@IdClass(ExecutionWorkerEntity.ExecutionWorkerId.class)
public class ExecutionWorkerEntity {

    @Id
    @Column(name = "worker_id", length = 64, nullable = false)
    private String workerId;

    @Id
    @Column(name = "worker_incarnation_id", length = 36, nullable = false)
    private String workerIncarnationId;

    @Column(name = "hostname", length = 255, nullable = false)
    private String hostname;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "os", length = 32, nullable = false)
    private String os;

    @Column(name = "os_version", length = 64)
    private String osVersion;

    @Column(name = "architecture", length = 32, nullable = false)
    private String architecture;

    @Column(name = "cpu_cores", nullable = false)
    private int cpuCores = 1;

    @Column(name = "memory_mb", nullable = false)
    private int memoryMb = 1024;

    @Column(name = "max_concurrency", nullable = false)
    private int maxConcurrency = 2;

    @Column(name = "active_concurrency", nullable = false)
    private int activeConcurrency = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private WorkerStatus status = WorkerStatus.REGISTERED;

    @Column(name = "session_token_hash", length = 64)
    private String sessionTokenHash;

    @Column(name = "session_token_expires_at")
    private Instant sessionTokenExpiresAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "labels", columnDefinition = "jsonb")
    private String labels = "[]";

    @Column(name = "is_fenced", nullable = false)
    private boolean isFenced = false;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    @Column(name = "last_heartbeat_at", nullable = false)
    private Instant lastHeartbeatAt = Instant.now();

    @Column(name = "drain_started_at")
    private Instant drainStartedAt;

    @Column(name = "drained_at")
    private Instant drainedAt;

    @Column(name = "terminated_at")
    private Instant terminatedAt;

    @Column(name = "owner_user_id")
    private java.util.UUID ownerUserId;

    @Column(name = "worker_scope", length = 32, nullable = false)
    private String workerScope = "SHARED_GRID";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", columnDefinition = "jsonb")
    private String metadata;

    public ExecutionWorkerEntity() {
    }

    public ExecutionWorkerEntity(String workerId, String workerIncarnationId, String hostname,
                                 String os, String architecture) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.hostname = hostname;
        this.os = os;
        this.architecture = architecture;
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public java.util.UUID getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(java.util.UUID ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getWorkerScope() {
        return workerScope;
    }

    public void setWorkerScope(String workerScope) {
        this.workerScope = workerScope != null ? workerScope : "SHARED_GRID";
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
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

    public String getOs() {
        return os;
    }

    public void setOs(String os) {
        this.os = os;
    }

    public String getOsVersion() {
        return osVersion;
    }

    public void setOsVersion(String osVersion) {
        this.osVersion = osVersion;
    }

    public String getArchitecture() {
        return architecture;
    }

    public void setArchitecture(String architecture) {
        this.architecture = architecture;
    }

    public int getCpuCores() {
        return cpuCores;
    }

    public void setCpuCores(int cpuCores) {
        this.cpuCores = cpuCores;
    }

    public int getMemoryMb() {
        return memoryMb;
    }

    public void setMemoryMb(int memoryMb) {
        this.memoryMb = memoryMb;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public void setMaxConcurrency(int maxConcurrency) {
        this.maxConcurrency = maxConcurrency;
    }

    public int getActiveConcurrency() {
        return activeConcurrency;
    }

    public void setActiveConcurrency(int activeConcurrency) {
        this.activeConcurrency = activeConcurrency;
    }

    public WorkerStatus getStatus() {
        return status;
    }

    public void setStatus(WorkerStatus status) {
        this.status = status;
    }

    public String getSessionTokenHash() {
        return sessionTokenHash;
    }

    public void setSessionTokenHash(String sessionTokenHash) {
        this.sessionTokenHash = sessionTokenHash;
    }

    public Instant getSessionTokenExpiresAt() {
        return sessionTokenExpiresAt;
    }

    public void setSessionTokenExpiresAt(Instant sessionTokenExpiresAt) {
        this.sessionTokenExpiresAt = sessionTokenExpiresAt;
    }

    public String getLabels() {
        return labels;
    }

    public void setLabels(String labels) {
        this.labels = labels;
    }

    public boolean isFenced() {
        return isFenced;
    }

    public void setFenced(boolean fenced) {
        isFenced = fenced;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public void setRegisteredAt(Instant registeredAt) {
        this.registeredAt = registeredAt;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public Instant getDrainStartedAt() {
        return drainStartedAt;
    }

    public void setDrainStartedAt(Instant drainStartedAt) {
        this.drainStartedAt = drainStartedAt;
    }

    public Instant getDrainedAt() {
        return drainedAt;
    }

    public void setDrainedAt(Instant drainedAt) {
        this.drainedAt = drainedAt;
    }

    public Instant getTerminatedAt() {
        return terminatedAt;
    }

    public void setTerminatedAt(Instant terminatedAt) {
        this.terminatedAt = terminatedAt;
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
        ExecutionWorkerEntity that = (ExecutionWorkerEntity) o;
        return Objects.equals(workerId, that.workerId) &&
                Objects.equals(workerIncarnationId, that.workerIncarnationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workerId, workerIncarnationId);
    }

    /**
     * Composite primary key for ExecutionWorkerEntity.
     */
    public static class ExecutionWorkerId implements Serializable {
        private static final long serialVersionUID = 1L;

        private String workerId;
        private String workerIncarnationId;

        public ExecutionWorkerId() {
        }

        public ExecutionWorkerId(String workerId, String workerIncarnationId) {
            this.workerId = workerId;
            this.workerIncarnationId = workerIncarnationId;
        }

        public String getWorkerId() {
            return workerId;
        }

        public void setWorkerId(String workerId) {
            this.workerId = workerId;
        }

        public String getWorkerIncarnationId() {
            return workerIncarnationId;
        }

        public void setWorkerIncarnationId(String workerIncarnationId) {
            this.workerIncarnationId = workerIncarnationId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ExecutionWorkerId that = (ExecutionWorkerId) o;
            return Objects.equals(workerId, that.workerId) &&
                    Objects.equals(workerIncarnationId, that.workerIncarnationId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(workerId, workerIncarnationId);
        }
    }
}


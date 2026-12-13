package com.openautomate.repository.entity;

import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA entity representing a pending or active task in the execution dispatch queue.
 * Coordinates decentralized lock-free task claiming via PostgreSQL SKIP LOCKED.
 */
@Entity
@Table(name = "execution_dispatch_queue")
public class ExecutionDispatchQueueEntity {

    @Id
    @Column(name = "queue_id", length = 64, nullable = false)
    private String queueId;

    @Column(name = "execution_id", length = 64, nullable = false, unique = true)
    private String executionId;

    @Column(name = "suite_execution_id", length = 64)
    private String suiteExecutionId;

    @Column(name = "project_id", length = 64, nullable = false)
    private String projectId;

    @Column(name = "priority", nullable = false)
    private int priority = 100;

    @Enumerated(EnumType.STRING)
    @Column(name = "required_browser_engine", length = 32, nullable = false)
    private BrowserEngine requiredBrowserEngine = BrowserEngine.CHROMIUM;

    @Column(name = "required_browser_channel", length = 32)
    private String requiredBrowserChannel;

    @Column(name = "required_browser_version", length = 64)
    private String requiredBrowserVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "required_labels", columnDefinition = "jsonb")
    private String requiredLabels = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb", nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private DispatchQueueStatus status = DispatchQueueStatus.QUEUED;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 3;

    @Column(name = "enqueued_at", nullable = false)
    private Instant enqueuedAt = Instant.now();

    @Column(name = "next_visible_at", nullable = false)
    private Instant nextVisibleAt = Instant.now();

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "assigned_worker_id", length = 64)
    private String assignedWorkerId;

    @Column(name = "target_scope", length = 32, nullable = false)
    private String targetScope = "SHARED_GRID";

    @Column(name = "target_owner_user_id")
    private UUID targetOwnerUserId;

    @Column(name = "target_worker_id", length = 64)
    private String targetWorkerId;

    @Column(name = "assigned_worker_incarnation_id", length = 36)
    private String assignedWorkerIncarnationId;

    public ExecutionDispatchQueueEntity() {
        this.queueId = "queue-" + UUID.randomUUID().toString();
    }

    public ExecutionDispatchQueueEntity(String executionId, String projectId, BrowserEngine requiredBrowserEngine, String payload) {
        this.queueId = "queue-" + UUID.randomUUID().toString();
        this.executionId = executionId;
        this.projectId = projectId;
        this.requiredBrowserEngine = requiredBrowserEngine;
        this.payload = payload;
        this.enqueuedAt = Instant.now();
        this.nextVisibleAt = Instant.now();
    }

    public String getQueueId() {
        return queueId;
    }

    public void setQueueId(String queueId) {
        this.queueId = queueId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public BrowserEngine getRequiredBrowserEngine() {
        return requiredBrowserEngine;
    }

    public void setRequiredBrowserEngine(BrowserEngine requiredBrowserEngine) {
        this.requiredBrowserEngine = requiredBrowserEngine;
    }

    public String getRequiredBrowserChannel() {
        return requiredBrowserChannel;
    }

    public void setRequiredBrowserChannel(String requiredBrowserChannel) {
        this.requiredBrowserChannel = requiredBrowserChannel;
    }

    public String getRequiredBrowserVersion() {
        return requiredBrowserVersion;
    }

    public void setRequiredBrowserVersion(String requiredBrowserVersion) {
        this.requiredBrowserVersion = requiredBrowserVersion;
    }

    public String getRequiredLabels() {
        return requiredLabels;
    }

    public void setRequiredLabels(String requiredLabels) {
        this.requiredLabels = requiredLabels;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public DispatchQueueStatus getStatus() {
        return status;
    }

    public void setStatus(DispatchQueueStatus status) {
        this.status = status;
    }

    public int getAttempts() {
        return attempts;
    }

    public void setAttempts(int attempts) {
        this.attempts = attempts;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public Instant getEnqueuedAt() {
        return enqueuedAt;
    }

    public void setEnqueuedAt(Instant enqueuedAt) {
        this.enqueuedAt = enqueuedAt;
    }

    public Instant getNextVisibleAt() {
        return nextVisibleAt;
    }

    public void setNextVisibleAt(Instant nextVisibleAt) {
        this.nextVisibleAt = nextVisibleAt;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(Instant assignedAt) {
        this.assignedAt = assignedAt;
    }

    public String getAssignedWorkerId() {
        return assignedWorkerId;
    }

    public void setAssignedWorkerId(String assignedWorkerId) {
        this.assignedWorkerId = assignedWorkerId;
    }

    public String getAssignedWorkerIncarnationId() {
        return assignedWorkerIncarnationId;
    }

    public void setAssignedWorkerIncarnationId(String assignedWorkerIncarnationId) {
        this.assignedWorkerIncarnationId = assignedWorkerIncarnationId;
    }

    public String getTargetScope() {
        return targetScope;
    }

    public void setTargetScope(String targetScope) {
        this.targetScope = targetScope;
    }

    public UUID getTargetOwnerUserId() {
        return targetOwnerUserId;
    }

    public void setTargetOwnerUserId(UUID targetOwnerUserId) {
        this.targetOwnerUserId = targetOwnerUserId;
    }

    public String getTargetWorkerId() {
        return targetWorkerId;
    }

    public void setTargetWorkerId(String targetWorkerId) {
        this.targetWorkerId = targetWorkerId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ExecutionDispatchQueueEntity that = (ExecutionDispatchQueueEntity) o;
        return Objects.equals(queueId, that.queueId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(queueId);
    }
}


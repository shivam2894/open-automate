package com.openautomate.dto.grid;

import java.time.Instant;

/**
 * DTO representing an item in the distributed execution dispatch queue for administrative visibility.
 */
public class GridQueueItemDto {

    private String queueId;
    private String executionId;
    private String suiteExecutionId;
    private String projectId;
    private int priority;
    private String requiredBrowserEngine;
    private String requiredBrowserChannel;
    private String requiredBrowserVersion;
    private String status;
    private int attempts;
    private int maxAttempts;
    private Instant enqueuedAt;
    private Instant nextVisibleAt;
    private Instant assignedAt;
    private String assignedWorkerId;
    private String assignedWorkerIncarnationId;
    private long queuedDurationMs;

    public GridQueueItemDto() {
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

    public String getRequiredBrowserEngine() {
        return requiredBrowserEngine;
    }

    public void setRequiredBrowserEngine(String requiredBrowserEngine) {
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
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

    public long getQueuedDurationMs() {
        return queuedDurationMs;
    }

    public void setQueuedDurationMs(long queuedDurationMs) {
        this.queuedDurationMs = queuedDurationMs;
    }
}


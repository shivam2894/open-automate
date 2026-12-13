package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentHeartbeatResponse {

    private String assignmentId;
    private boolean acknowledged;
    private boolean fenced;
    private boolean cancelled;
    private String cancellationReason;
    private Instant leaseExpiresAt;
    private long currentGeneration;
    private String message;

    public AssignmentHeartbeatResponse() {
    }

    public AssignmentHeartbeatResponse(String assignmentId, boolean acknowledged, boolean fenced,
                                       boolean cancelled, String cancellationReason, Instant leaseExpiresAt,
                                       long currentGeneration, String message) {
        this.assignmentId = assignmentId;
        this.acknowledged = acknowledged;
        this.fenced = fenced;
        this.cancelled = cancelled;
        this.cancellationReason = cancellationReason;
        this.leaseExpiresAt = leaseExpiresAt;
        this.currentGeneration = currentGeneration;
        this.message = message;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public boolean isAcknowledged() {
        return acknowledged;
    }

    public void setAcknowledged(boolean acknowledged) {
        this.acknowledged = acknowledged;
    }

    public boolean isFenced() {
        return fenced;
    }

    public void setFenced(boolean fenced) {
        this.fenced = fenced;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public void setLeaseExpiresAt(Instant leaseExpiresAt) {
        this.leaseExpiresAt = leaseExpiresAt;
    }

    public long getCurrentGeneration() {
        return currentGeneration;
    }

    public void setCurrentGeneration(long currentGeneration) {
        this.currentGeneration = currentGeneration;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    private String executionStatus;
    private boolean resumed;
    private String resumeArtifactId;
    private String resumeFileName;
    private String resumeVariableName;

    public String getExecutionStatus() { return executionStatus; }
    public void setExecutionStatus(String executionStatus) { this.executionStatus = executionStatus; }
    public boolean isResumed() { return resumed; }
    public void setResumed(boolean resumed) { this.resumed = resumed; }
    public String getResumeArtifactId() { return resumeArtifactId; }
    public void setResumeArtifactId(String resumeArtifactId) { this.resumeArtifactId = resumeArtifactId; }
    public String getResumeFileName() { return resumeFileName; }
    public void setResumeFileName(String resumeFileName) { this.resumeFileName = resumeFileName; }
    public String getResumeVariableName() { return resumeVariableName; }
    public void setResumeVariableName(String resumeVariableName) { this.resumeVariableName = resumeVariableName; }

    // --- Control Plane Aliases ---

    @JsonProperty("renewed")
    public boolean isRenewed() {
        return acknowledged;
    }

    @JsonProperty("renewed")
    public void setRenewed(boolean renewed) {
        this.acknowledged = renewed;
    }

    @JsonProperty("newLeaseExpiresAt")
    public Instant getNewLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    @JsonProperty("newLeaseExpiresAt")
    public void setNewLeaseExpiresAt(Instant newLeaseExpiresAt) {
        this.leaseExpiresAt = newLeaseExpiresAt;
    }

    @JsonProperty("cancellationRequested")
    public boolean isCancellationRequested() {
        return cancelled;
    }

    @JsonProperty("cancellationRequested")
    public void setCancellationRequested(boolean cancellationRequested) {
        this.cancelled = cancellationRequested;
    }
}

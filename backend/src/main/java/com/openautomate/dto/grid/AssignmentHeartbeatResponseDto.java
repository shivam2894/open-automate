package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/**
 * Response body for execution task lease renewal.
 * Supports dual field names for compatibility across Control Plane and Grid Worker daemons.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentHeartbeatResponseDto {

    private boolean renewed;
    private Instant newLeaseExpiresAt;
    private boolean cancellationRequested;

    private String assignmentId;
    private boolean fenced;
    private long currentGeneration;
    private String message;

    public AssignmentHeartbeatResponseDto() {
    }

    public AssignmentHeartbeatResponseDto(boolean renewed, Instant newLeaseExpiresAt, boolean cancellationRequested) {
        this.renewed = renewed;
        this.newLeaseExpiresAt = newLeaseExpiresAt;
        this.cancellationRequested = cancellationRequested;
    }

    public boolean isRenewed() {
        return renewed;
    }

    public void setRenewed(boolean renewed) {
        this.renewed = renewed;
    }

    public Instant getNewLeaseExpiresAt() {
        return newLeaseExpiresAt;
    }

    public void setNewLeaseExpiresAt(Instant newLeaseExpiresAt) {
        this.newLeaseExpiresAt = newLeaseExpiresAt;
    }

    public boolean isCancellationRequested() {
        return cancellationRequested;
    }

    public void setCancellationRequested(boolean cancellationRequested) {
        this.cancellationRequested = cancellationRequested;
    }

    // --- Worker Daemon Compatibility Aliases ---

    @JsonProperty("acknowledged")
    public boolean isAcknowledged() {
        return renewed;
    }

    @JsonProperty("acknowledged")
    public void setAcknowledged(boolean acknowledged) {
        this.renewed = acknowledged;
    }

    @JsonProperty("leaseExpiresAt")
    public Instant getLeaseExpiresAt() {
        return newLeaseExpiresAt;
    }

    @JsonProperty("leaseExpiresAt")
    public void setLeaseExpiresAt(Instant leaseExpiresAt) {
        this.newLeaseExpiresAt = leaseExpiresAt;
    }

    @JsonProperty("cancelled")
    public boolean isCancelled() {
        return cancellationRequested;
    }

    @JsonProperty("cancelled")
    public void setCancelled(boolean cancelled) {
        this.cancellationRequested = cancelled;
    }

    @JsonProperty("assignmentId")
    public String getAssignmentId() {
        return assignmentId;
    }

    @JsonProperty("assignmentId")
    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    @JsonProperty("fenced")
    public boolean isFenced() {
        return fenced;
    }

    @JsonProperty("fenced")
    public void setFenced(boolean fenced) {
        this.fenced = fenced;
    }

    @JsonProperty("currentGeneration")
    public long getCurrentGeneration() {
        return currentGeneration;
    }

    @JsonProperty("currentGeneration")
    public void setCurrentGeneration(long currentGeneration) {
        this.currentGeneration = currentGeneration;
    }

    @JsonProperty("message")
    public String getMessage() {
        return message;
    }

    @JsonProperty("message")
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
}

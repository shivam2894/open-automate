package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Response body for worker assignment polling.
 * Supports dual field names for seamless compatibility across Control Plane and Grid Worker daemons.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkerAssignmentPollResponseDto {

    private boolean hasAssignment;
    private ExecutionAssignmentPackage assignment;
    private Integer retryAfterSeconds;
    private boolean drainRequested;

    private String status;
    private String message;

    public WorkerAssignmentPollResponseDto() {
    }

    public static WorkerAssignmentPollResponseDto assigned(ExecutionAssignmentPackage assignment) {
        WorkerAssignmentPollResponseDto dto = new WorkerAssignmentPollResponseDto();
        dto.setHasAssignment(true);
        dto.setAssignment(assignment);
        dto.setStatus("ASSIGNED");
        return dto;
    }

    public static WorkerAssignmentPollResponseDto empty(int retryAfterSeconds, boolean drainRequested) {
        WorkerAssignmentPollResponseDto dto = new WorkerAssignmentPollResponseDto();
        dto.setHasAssignment(false);
        dto.setRetryAfterSeconds(retryAfterSeconds);
        dto.setDrainRequested(drainRequested);
        dto.setStatus(drainRequested ? "DRAINING" : "NO_WORK");
        return dto;
    }

    public boolean isHasAssignment() {
        return hasAssignment || "ASSIGNED".equalsIgnoreCase(status) || assignment != null;
    }

    public void setHasAssignment(boolean hasAssignment) {
        this.hasAssignment = hasAssignment;
        if (hasAssignment && this.status == null) {
            this.status = "ASSIGNED";
        }
    }

    public ExecutionAssignmentPackage getAssignment() {
        return assignment;
    }

    public void setAssignment(ExecutionAssignmentPackage assignment) {
        this.assignment = assignment;
        if (assignment != null && this.status == null) {
            this.status = "ASSIGNED";
        }
    }

    public Integer getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    public void setRetryAfterSeconds(Integer retryAfterSeconds) {
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public boolean isDrainRequested() {
        return drainRequested || "DRAINING".equalsIgnoreCase(status);
    }

    public void setDrainRequested(boolean drainRequested) {
        this.drainRequested = drainRequested;
        if (drainRequested && this.status == null) {
            this.status = "DRAINING";
        }
    }

    // --- Worker Daemon Compatibility Aliases ---

    @JsonProperty("status")
    public String getStatus() {
        if (status != null) return status;
        if (drainRequested) return "DRAINING";
        return hasAssignment || assignment != null ? "ASSIGNED" : "NO_WORK";
    }

    @JsonProperty("status")
    public void setStatus(String status) {
        this.status = status;
        if ("ASSIGNED".equalsIgnoreCase(status)) {
            this.hasAssignment = true;
        } else if ("DRAINING".equalsIgnoreCase(status)) {
            this.drainRequested = true;
        }
    }

    @JsonProperty("assignmentPackage")
    public ExecutionAssignmentPackage getAssignmentPackage() {
        return assignment;
    }

    @JsonProperty("assignmentPackage")
    public void setAssignmentPackage(ExecutionAssignmentPackage assignmentPackage) {
        setAssignment(assignmentPackage);
    }

    @JsonProperty("pollDelaySeconds")
    public int getPollDelaySeconds() {
        return retryAfterSeconds != null ? retryAfterSeconds : 2;
    }

    @JsonProperty("pollDelaySeconds")
    public void setPollDelaySeconds(int pollDelaySeconds) {
        this.retryAfterSeconds = pollDelaySeconds;
    }

    @JsonProperty("message")
    public String getMessage() {
        return message;
    }

    @JsonProperty("message")
    public void setMessage(String message) {
        this.message = message;
    }
}

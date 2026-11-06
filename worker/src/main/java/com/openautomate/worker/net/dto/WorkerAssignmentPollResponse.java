package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkerAssignmentPollResponse {

    private String status; // NO_WORK, ASSIGNED, DRAINING, ERROR
    private ExecutionAssignmentPackage assignmentPackage;
    private int pollDelaySeconds;
    private String message;

    private boolean hasAssignment;
    private ExecutionAssignmentPackage assignment;
    private Integer retryAfterSeconds;
    private boolean drainRequested;

    public WorkerAssignmentPollResponse() {
    }

    public WorkerAssignmentPollResponse(String status, ExecutionAssignmentPackage assignmentPackage,
                                        int pollDelaySeconds, String message) {
        this.status = status;
        this.assignmentPackage = assignmentPackage;
        this.pollDelaySeconds = pollDelaySeconds;
        this.message = message;
    }

    public String getStatus() {
        if (status != null) return status;
        if (drainRequested) return "DRAINING";
        return hasAssignment || assignment != null || assignmentPackage != null ? "ASSIGNED" : "NO_WORK";
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public ExecutionAssignmentPackage getAssignmentPackage() {
        return assignmentPackage != null ? assignmentPackage : assignment;
    }

    public void setAssignmentPackage(ExecutionAssignmentPackage assignmentPackage) {
        this.assignmentPackage = assignmentPackage;
    }

    public int getPollDelaySeconds() {
        return retryAfterSeconds != null ? retryAfterSeconds : pollDelaySeconds;
    }

    public void setPollDelaySeconds(int pollDelaySeconds) {
        this.pollDelaySeconds = pollDelaySeconds;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    @JsonProperty("hasAssignment")
    public boolean isHasAssignment() {
        return hasAssignment || "ASSIGNED".equalsIgnoreCase(status) || assignmentPackage != null || assignment != null;
    }

    @JsonProperty("hasAssignment")
    public void setHasAssignment(boolean hasAssignment) {
        this.hasAssignment = hasAssignment;
        if (hasAssignment && this.status == null) {
            this.status = "ASSIGNED";
        }
    }

    @JsonProperty("assignment")
    public ExecutionAssignmentPackage getAssignment() {
        return assignment != null ? assignment : assignmentPackage;
    }

    @JsonProperty("assignment")
    public void setAssignment(ExecutionAssignmentPackage assignment) {
        this.assignment = assignment;
        if (this.assignmentPackage == null) {
            this.assignmentPackage = assignment;
        }
        if (assignment != null && this.status == null) {
            this.status = "ASSIGNED";
        }
    }

    @JsonProperty("retryAfterSeconds")
    public Integer getRetryAfterSeconds() {
        return retryAfterSeconds != null ? retryAfterSeconds : pollDelaySeconds;
    }

    @JsonProperty("retryAfterSeconds")
    public void setRetryAfterSeconds(Integer retryAfterSeconds) {
        this.retryAfterSeconds = retryAfterSeconds;
        if (retryAfterSeconds != null) {
            this.pollDelaySeconds = retryAfterSeconds;
        }
    }

    @JsonProperty("drainRequested")
    public boolean isDrainRequested() {
        return drainRequested || "DRAINING".equalsIgnoreCase(status);
    }

    @JsonProperty("drainRequested")
    public void setDrainRequested(boolean drainRequested) {
        this.drainRequested = drainRequested;
        if (drainRequested && this.status == null) {
            this.status = "DRAINING";
        }
    }
}

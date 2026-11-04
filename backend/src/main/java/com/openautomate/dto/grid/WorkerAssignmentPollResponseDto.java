package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Response body for worker assignment polling.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WorkerAssignmentPollResponseDto {

    private boolean hasAssignment;
    private ExecutionAssignmentPackage assignment;
    private Integer retryAfterSeconds;
    private boolean drainRequested;

    public WorkerAssignmentPollResponseDto() {
    }

    public static WorkerAssignmentPollResponseDto assigned(ExecutionAssignmentPackage assignment) {
        WorkerAssignmentPollResponseDto dto = new WorkerAssignmentPollResponseDto();
        dto.setHasAssignment(true);
        dto.setAssignment(assignment);
        return dto;
    }

    public static WorkerAssignmentPollResponseDto empty(int retryAfterSeconds, boolean drainRequested) {
        WorkerAssignmentPollResponseDto dto = new WorkerAssignmentPollResponseDto();
        dto.setHasAssignment(false);
        dto.setRetryAfterSeconds(retryAfterSeconds);
        dto.setDrainRequested(drainRequested);
        return dto;
    }

    public boolean isHasAssignment() {
        return hasAssignment;
    }

    public void setHasAssignment(boolean hasAssignment) {
        this.hasAssignment = hasAssignment;
    }

    public ExecutionAssignmentPackage getAssignment() {
        return assignment;
    }

    public void setAssignment(ExecutionAssignmentPackage assignment) {
        this.assignment = assignment;
    }

    public Integer getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    public void setRetryAfterSeconds(Integer retryAfterSeconds) {
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public boolean isDrainRequested() {
        return drainRequested;
    }

    public void setDrainRequested(boolean drainRequested) {
        this.drainRequested = drainRequested;
    }
}


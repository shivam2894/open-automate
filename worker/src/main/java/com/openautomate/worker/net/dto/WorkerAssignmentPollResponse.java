package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class WorkerAssignmentPollResponse {

    private String status; // NO_WORK, ASSIGNED, DRAINING, ERROR
    private ExecutionAssignmentPackage assignmentPackage;
    private int pollDelaySeconds;
    private String message;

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
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public ExecutionAssignmentPackage getAssignmentPackage() {
        return assignmentPackage;
    }

    public void setAssignmentPackage(ExecutionAssignmentPackage assignmentPackage) {
        this.assignmentPackage = assignmentPackage;
    }

    public int getPollDelaySeconds() {
        return pollDelaySeconds;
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
}


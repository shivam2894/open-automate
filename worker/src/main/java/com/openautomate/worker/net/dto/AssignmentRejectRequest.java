package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentRejectRequest {

    private String workerId;
    private String workerIncarnationId;
    private String assignmentId;
    private String executionId;
    private long claimGeneration;
    private String reason;
    private boolean requeue = true;

    public AssignmentRejectRequest() {
    }

    public AssignmentRejectRequest(String workerId, String workerIncarnationId, String assignmentId,
                                   String executionId, long claimGeneration, String reason, boolean requeue) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.assignmentId = assignmentId;
        this.executionId = executionId;
        this.claimGeneration = claimGeneration;
        this.reason = reason;
        this.requeue = requeue;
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

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public boolean isRequeue() {
        return requeue;
    }

    public void setRequeue(boolean requeue) {
        this.requeue = requeue;
    }
}


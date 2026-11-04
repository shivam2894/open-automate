package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentHeartbeatRequest {

    private String workerId;
    private String workerIncarnationId;
    private String assignmentId;
    private String executionId;
    private long claimGeneration;

    public AssignmentHeartbeatRequest() {
    }

    public AssignmentHeartbeatRequest(String workerId, String workerIncarnationId, String assignmentId,
                                      String executionId, long claimGeneration) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.assignmentId = assignmentId;
        this.executionId = executionId;
        this.claimGeneration = claimGeneration;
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
}


package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for rejecting an assigned task (e.g. unsupported capability, local resource exhaustion).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentRejectRequestDto {

    private String workerId;
    private String assignmentId;

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    @NotBlank(message = "executionId is required")
    private String executionId;

    @NotNull(message = "claimGeneration is required")
    private Long claimGeneration;

    @NotBlank(message = "reason is required")
    private String reason;

    private boolean retryable = true;

    public AssignmentRejectRequestDto() {
    }

    public AssignmentRejectRequestDto(String workerIncarnationId, String executionId, Long claimGeneration, String reason, boolean retryable) {
        this.workerIncarnationId = workerIncarnationId;
        this.executionId = executionId;
        this.claimGeneration = claimGeneration;
        this.reason = reason;
        this.retryable = retryable;
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public Long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(Long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public void setRetryable(boolean retryable) {
        this.retryable = retryable;
    }

    @com.fasterxml.jackson.annotation.JsonProperty("requeue")
    public void setRequeue(boolean requeue) {
        this.retryable = requeue;
    }
}

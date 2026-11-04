package com.openautomate.dto.grid;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for acknowledging an assigned test execution task.
 */
public class AssignmentAckRequestDto {

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    @NotBlank(message = "executionId is required")
    private String executionId;

    @NotNull(message = "claimGeneration is required")
    private Long claimGeneration;

    public AssignmentAckRequestDto() {
    }

    public AssignmentAckRequestDto(String workerIncarnationId, String executionId, Long claimGeneration) {
        this.workerIncarnationId = workerIncarnationId;
        this.executionId = executionId;
        this.claimGeneration = claimGeneration;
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
}


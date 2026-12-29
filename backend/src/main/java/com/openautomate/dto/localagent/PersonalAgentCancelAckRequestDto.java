package com.openautomate.dto.localagent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class PersonalAgentCancelAckRequestDto {
    private String executionId;
    @NotBlank
    private String workerIncarnationId;
    @NotNull
    private Long claimGeneration;
    private String cleanupStatus;
    private String terminalOutcome; // CANCELLED (default), FAILED, ERROR
    private String failureCategory;
    private String errorMessage;

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public Long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(Long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public String getCleanupStatus() {
        return cleanupStatus;
    }

    public void setCleanupStatus(String cleanupStatus) {
        this.cleanupStatus = cleanupStatus;
    }

    public String getTerminalOutcome() {
        return terminalOutcome;
    }

    public void setTerminalOutcome(String terminalOutcome) {
        this.terminalOutcome = terminalOutcome;
    }

    public String getFailureCategory() {
        return failureCategory;
    }

    public void setFailureCategory(String failureCategory) {
        this.failureCategory = failureCategory;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}

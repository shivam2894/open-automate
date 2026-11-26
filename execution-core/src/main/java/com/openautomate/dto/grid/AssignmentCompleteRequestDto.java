package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.execution.StepExecutionResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Final execution completion payload submitted by a Grid Worker to the Control Plane.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentCompleteRequestDto {

    private String workerIncarnationId;
    private String executionId;
    private long claimGeneration;
    private String status; // PASSED, FAILED, ERROR, CANCELLED
    private Instant startTime;
    private Instant endTime;
    private long durationMs;
    private Integer failedStepIndex;
    private String failedInvocationId;
    private String errorMessage;
    private String cleanupStatus; // CLEAN_EXIT, UNCONFIRMED_TIMEOUT
    private List<StepExecutionResult> stepResults = new ArrayList<>();

    public AssignmentCompleteRequestDto() {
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

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    public void setEndTime(Instant endTime) {
        this.endTime = endTime;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public Integer getFailedStepIndex() {
        return failedStepIndex;
    }

    public void setFailedStepIndex(Integer failedStepIndex) {
        this.failedStepIndex = failedStepIndex;
    }

    public String getFailedInvocationId() {
        return failedInvocationId;
    }

    public void setFailedInvocationId(String failedInvocationId) {
        this.failedInvocationId = failedInvocationId;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getCleanupStatus() {
        return cleanupStatus;
    }

    public void setCleanupStatus(String cleanupStatus) {
        this.cleanupStatus = cleanupStatus;
    }

    public List<StepExecutionResult> getStepResults() {
        return stepResults != null ? stepResults : new ArrayList<>();
    }

    public void setStepResults(List<StepExecutionResult> stepResults) {
        this.stepResults = stepResults != null ? stepResults : new ArrayList<>();
    }
}


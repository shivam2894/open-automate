package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class StepExecutionResult {

    private String stepId;
    private int stepIndex;
    private String stepName;
    private ActionType action;
    private StepExecutionStatus status;
    private String resolvedObjectId;
    private String resolvedObjectName;
    private LocatorStrategy matchedLocatorStrategy;
    private String matchedLocatorValue;
    private long durationMs;
    private String errorMessage;
    private String diagnostic;

    public StepExecutionResult() {
    }

    public StepExecutionResult(String stepId, int stepIndex, String stepName, ActionType action) {
        this.stepId = stepId;
        this.stepIndex = stepIndex;
        this.stepName = stepName;
        this.action = action;
        this.status = StepExecutionStatus.PASSED;
    }

    public String getStepId() {
        return stepId;
    }

    public void setStepId(String stepId) {
        this.stepId = stepId;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(int stepIndex) {
        this.stepIndex = stepIndex;
    }

    public String getStepName() {
        return stepName;
    }

    public void setStepName(String stepName) {
        this.stepName = stepName;
    }

    public ActionType getAction() {
        return action;
    }

    public void setAction(ActionType action) {
        this.action = action;
    }

    public StepExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(StepExecutionStatus status) {
        this.status = status;
    }

    public String getResolvedObjectId() {
        return resolvedObjectId;
    }

    public void setResolvedObjectId(String resolvedObjectId) {
        this.resolvedObjectId = resolvedObjectId;
    }

    public String getResolvedObjectName() {
        return resolvedObjectName;
    }

    public void setResolvedObjectName(String resolvedObjectName) {
        this.resolvedObjectName = resolvedObjectName;
    }

    public LocatorStrategy getMatchedLocatorStrategy() {
        return matchedLocatorStrategy;
    }

    public void setMatchedLocatorStrategy(LocatorStrategy matchedLocatorStrategy) {
        this.matchedLocatorStrategy = matchedLocatorStrategy;
    }

    public String getMatchedLocatorValue() {
        return matchedLocatorValue;
    }

    public void setMatchedLocatorValue(String matchedLocatorValue) {
        this.matchedLocatorValue = matchedLocatorValue;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getDiagnostic() {
        return diagnostic;
    }

    public void setDiagnostic(String diagnostic) {
        this.diagnostic = diagnostic;
    }

    private StepFailureDetails failureDetails;

    public StepFailureDetails getFailureDetails() {
        return failureDetails;
    }

    public void setFailureDetails(StepFailureDetails failureDetails) {
        this.failureDetails = failureDetails;
    }

    private String screenshotFilename;

    public String getScreenshotFilename() {
        return screenshotFilename;
    }

    public void setScreenshotFilename(String screenshotFilename) {
        this.screenshotFilename = screenshotFilename;
    }

    private long claimGeneration = 1L;

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    private int dataIterationIndex = 1;

    public int getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(int dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }
}

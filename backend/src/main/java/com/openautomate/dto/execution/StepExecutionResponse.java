package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class StepExecutionResponse {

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

    public StepExecutionResponse() {
    }

    public static StepExecutionResponse fromDomain(StepExecutionResult result) {
        if (result == null) return null;
        StepExecutionResponse resp = new StepExecutionResponse();
        resp.setStepId(result.getStepId());
        resp.setStepIndex(result.getStepIndex());
        resp.setStepName(result.getStepName());
        resp.setAction(result.getAction());
        resp.setStatus(result.getStatus());
        resp.setResolvedObjectId(result.getResolvedObjectId());
        resp.setResolvedObjectName(result.getResolvedObjectName());
        resp.setMatchedLocatorStrategy(result.getMatchedLocatorStrategy());
        resp.setMatchedLocatorValue(result.getMatchedLocatorValue());
        resp.setDurationMs(result.getDurationMs());
        resp.setErrorMessage(result.getErrorMessage());
        resp.setDiagnostic(result.getDiagnostic());
        resp.setScreenshotFilename(result.getScreenshotFilename());
        if (result.getFailureDetails() != null) {
            resp.setFailureDetails(StepFailureDetailsResponse.fromDomain(result.getFailureDetails()));
        }
        return resp;
    }

    private String screenshotFilename;

    public String getScreenshotFilename() {
        return screenshotFilename;
    }

    public void setScreenshotFilename(String screenshotFilename) {
        this.screenshotFilename = screenshotFilename;
    }

    private StepFailureDetailsResponse failureDetails;

    public StepFailureDetailsResponse getFailureDetails() {
        return failureDetails;
    }

    public void setFailureDetails(StepFailureDetailsResponse failureDetails) {
        this.failureDetails = failureDetails;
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
}

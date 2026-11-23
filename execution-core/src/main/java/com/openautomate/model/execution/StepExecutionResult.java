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
    private int frameLevel = 0;
    private String framePath = "root";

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

    public int getFrameLevel() {
        return frameLevel;
    }

    public void setFrameLevel(int frameLevel) {
        this.frameLevel = frameLevel;
    }

    public String getFramePath() {
        return framePath;
    }

    public void setFramePath(String framePath) {
        this.framePath = framePath;
    }

    private StepFailureDetails failureDetails;
    private boolean uncertain = false;

    public StepFailureDetails getFailureDetails() {
        return failureDetails;
    }

    public void setFailureDetails(StepFailureDetails failureDetails) {
        this.failureDetails = failureDetails;
    }

    public boolean isUncertain() {
        return uncertain;
    }

    public void setUncertain(boolean uncertain) {
        this.uncertain = uncertain;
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

    private DownloadArtifact downloadArtifact;

    public DownloadArtifact getDownloadArtifact() {
        return downloadArtifact;
    }

    public void setDownloadArtifact(DownloadArtifact downloadArtifact) {
        this.downloadArtifact = downloadArtifact;
    }

    private boolean sensitive = false;
    private java.util.Set<String> sensitiveParameterKeys = new java.util.LinkedHashSet<>();

    public boolean isSensitive() {
        return sensitive;
    }

    public void setSensitive(boolean sensitive) {
        this.sensitive = sensitive;
    }

    public java.util.Set<String> getSensitiveParameterKeys() {
        return sensitiveParameterKeys != null ? sensitiveParameterKeys : java.util.Collections.emptySet();
    }

    public void setSensitiveParameterKeys(java.util.Set<String> sensitiveParameterKeys) {
        this.sensitiveParameterKeys = sensitiveParameterKeys != null ? new java.util.LinkedHashSet<>(sensitiveParameterKeys) : new java.util.LinkedHashSet<>();
    }

    private java.util.List<String> consoleErrors = new java.util.ArrayList<>();

    public java.util.List<String> getConsoleErrors() {
        return consoleErrors != null ? consoleErrors : java.util.Collections.emptyList();
    }

    public void setConsoleErrors(java.util.List<String> consoleErrors) {
        this.consoleErrors = consoleErrors != null ? new java.util.ArrayList<>(consoleErrors) : new java.util.ArrayList<>();
    }
}

package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionRequest {

    private Boolean headless = true;
    private Integer timeoutMs = 15000;
    private Integer executionTimeoutMs;
    private Integer slowMoMs = 0;

    private Boolean screenshotOnFailure = true;
    private Boolean screenshotBeforeStep = false;
    private Boolean screenshotAfterStep = false;
    private Boolean fullPageScreenshot = false;
    private Boolean recordVideo = false;
    private Boolean captureConsoleLogs = false;
    private com.openautomate.model.execution.TraceRecordingMode traceMode = com.openautomate.model.execution.TraceRecordingMode.ON_FAILURE;
    private String executionId;
    private String suiteExecutionId;
    private Boolean distributed;
    private com.openautomate.model.execution.ExecutionTarget executionTarget;
    private String targetWorkerId;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private java.util.UUID targetOwnerUserId;

    public com.openautomate.model.execution.ExecutionTarget getExecutionTarget() {
        return executionTarget;
    }

    public void setExecutionTarget(com.openautomate.model.execution.ExecutionTarget executionTarget) {
        this.executionTarget = executionTarget;
    }

    public String getTargetWorkerId() {
        return targetWorkerId;
    }

    public void setTargetWorkerId(String targetWorkerId) {
        this.targetWorkerId = targetWorkerId;
    }

    public java.util.UUID getTargetOwnerUserId() {
        return targetOwnerUserId;
    }

    public void setTargetOwnerUserId(java.util.UUID targetOwnerUserId) {
        this.targetOwnerUserId = targetOwnerUserId;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public Boolean getDistributed() {
        return distributed;
    }

    public void setDistributed(Boolean distributed) {
        this.distributed = distributed;
    }

    public boolean isDistributed() {
        return Boolean.TRUE.equals(distributed);
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public ExecutionRequest() {
    }

    public ExecutionRequest(Boolean headless, Integer timeoutMs, Integer slowMoMs) {
        if (headless != null) this.headless = headless;
        if (timeoutMs != null) this.timeoutMs = timeoutMs;
        if (slowMoMs != null) this.slowMoMs = slowMoMs;
    }

    public Boolean getHeadless() {
        return headless != null ? headless : true;
    }

    public void setHeadless(Boolean headless) {
        this.headless = headless;
    }

    public Integer getTimeoutMs() {
        return timeoutMs != null && timeoutMs > 0 ? timeoutMs : 15000;
    }

    public void setTimeoutMs(Integer timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public Integer getExecutionTimeoutMs() {
        return executionTimeoutMs != null && executionTimeoutMs > 0 ? executionTimeoutMs : null;
    }

    public void setExecutionTimeoutMs(Integer executionTimeoutMs) {
        this.executionTimeoutMs = executionTimeoutMs;
    }

    public Integer getSlowMoMs() {
        return slowMoMs != null && slowMoMs >= 0 ? slowMoMs : 0;
    }

    public void setSlowMoMs(Integer slowMoMs) {
        this.slowMoMs = slowMoMs;
    }

    public Boolean getScreenshotOnFailure() {
        return screenshotOnFailure != null ? screenshotOnFailure : true;
    }

    public void setScreenshotOnFailure(Boolean screenshotOnFailure) {
        this.screenshotOnFailure = screenshotOnFailure;
    }

    public Boolean getScreenshotBeforeStep() {
        return screenshotBeforeStep != null ? screenshotBeforeStep : false;
    }

    public void setScreenshotBeforeStep(Boolean screenshotBeforeStep) {
        this.screenshotBeforeStep = screenshotBeforeStep;
    }

    public Boolean getScreenshotAfterStep() {
        return screenshotAfterStep != null ? screenshotAfterStep : false;
    }

    public void setScreenshotAfterStep(Boolean screenshotAfterStep) {
        this.screenshotAfterStep = screenshotAfterStep;
    }

    public Boolean getFullPageScreenshot() {
        return fullPageScreenshot != null ? fullPageScreenshot : false;
    }

    public void setFullPageScreenshot(Boolean fullPageScreenshot) {
        this.fullPageScreenshot = fullPageScreenshot;
    }

    public com.openautomate.model.execution.TraceRecordingMode getTraceMode() {
        return traceMode != null ? traceMode : com.openautomate.model.execution.TraceRecordingMode.ON_FAILURE;
    }

    public void setTraceMode(com.openautomate.model.execution.TraceRecordingMode traceMode) {
        this.traceMode = traceMode;
    }

    // Aliases for explicit Stage 8 property naming
    public Boolean getCaptureScreenshotsOnFailure() {
        return getScreenshotOnFailure();
    }

    public void setCaptureScreenshotsOnFailure(Boolean capture) {
        setScreenshotOnFailure(capture);
    }

    public Boolean getCaptureScreenshotsBeforeStep() {
        return getScreenshotBeforeStep();
    }

    public void setCaptureScreenshotsBeforeStep(Boolean capture) {
        setScreenshotBeforeStep(capture);
    }

    public Boolean getCaptureScreenshotsAfterStep() {
        return getScreenshotAfterStep();
    }

    public void setCaptureScreenshotsAfterStep(Boolean capture) {
        setScreenshotAfterStep(capture);
    }

    public Boolean getCaptureFullPageScreenshots() {
        return getFullPageScreenshot();
    }

    public void setCaptureFullPageScreenshots(Boolean capture) {
        setFullPageScreenshot(capture);
    }

    public com.openautomate.model.execution.TraceRecordingMode getTraceRecordingMode() {
        return getTraceMode();
    }

    public void setTraceRecordingMode(com.openautomate.model.execution.TraceRecordingMode traceRecordingMode) {
        setTraceMode(traceRecordingMode);
    }

    private String gitRevision;
    private com.openautomate.model.data.DataProviderConfig dataProvider;
    private Integer dataIterationIndex;
    private Integer totalIterations;
    private String iterationDataSummary;
    private String datasetPath;
    private String datasetSha256;
    private java.util.Map<String, String> iterationVariables;

    public String getGitRevision() {
        return gitRevision;
    }

    public void setGitRevision(String gitRevision) {
        this.gitRevision = gitRevision;
    }

    public com.openautomate.model.data.DataProviderConfig getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(com.openautomate.model.data.DataProviderConfig dataProvider) {
        this.dataProvider = dataProvider;
    }

    public Integer getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(Integer dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }

    public Integer getTotalIterations() {
        return totalIterations;
    }

    public void setTotalIterations(Integer totalIterations) {
        this.totalIterations = totalIterations;
    }

    public String getIterationDataSummary() {
        return iterationDataSummary;
    }

    public void setIterationDataSummary(String iterationDataSummary) {
        this.iterationDataSummary = iterationDataSummary;
    }

    public String getDatasetPath() {
        return datasetPath;
    }

    public void setDatasetPath(String datasetPath) {
        this.datasetPath = datasetPath;
    }

    public String getDatasetSha256() {
        return datasetSha256;
    }

    public void setDatasetSha256(String datasetSha256) {
        this.datasetSha256 = datasetSha256;
    }

    public java.util.Map<String, String> getIterationVariables() {
        return iterationVariables;
    }

    public void setIterationVariables(java.util.Map<String, String> iterationVariables) {
        this.iterationVariables = iterationVariables;
    }

    private com.openautomate.model.execution.BrowserEngine browser = com.openautomate.model.execution.BrowserEngine.CHROMIUM;

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
    }

    public com.openautomate.model.execution.BrowserEngine getBrowserEngine() {
        return getBrowser();
    }

    public void setBrowserEngine(com.openautomate.model.execution.BrowserEngine browserEngine) {
        setBrowser(browserEngine);
    }

    private String parentExecutionId;

    public String getParentExecutionId() {
        return parentExecutionId;
    }

    public void setParentExecutionId(String parentExecutionId) {
        this.parentExecutionId = parentExecutionId;
    }

    public Boolean getRecordVideo() {
        return recordVideo != null ? recordVideo : false;
    }

    public void setRecordVideo(Boolean recordVideo) {
        this.recordVideo = recordVideo;
    }

    public Boolean getCaptureConsoleLogs() {
        return captureConsoleLogs != null ? captureConsoleLogs : false;
    }

    public void setCaptureConsoleLogs(Boolean captureConsoleLogs) {
        this.captureConsoleLogs = captureConsoleLogs;
    }
}

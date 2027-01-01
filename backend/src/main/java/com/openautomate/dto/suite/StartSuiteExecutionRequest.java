package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.suite.SuiteBrowserMode;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class StartSuiteExecutionRequest {

    private Boolean headless = true;
    private Integer slowMoMs = 0;
    private Integer timeoutMs = 30000;
    private Integer executionTimeoutMs;
    private SuiteBrowserMode browserMode;
    private Integer parallelWorkers;

    private Boolean screenshotOnFailure = true;
    private Boolean screenshotBeforeStep = false;
    private Boolean screenshotAfterStep = false;
    private Boolean fullPageScreenshot = false;
    private com.openautomate.model.execution.TraceRecordingMode traceMode = com.openautomate.model.execution.TraceRecordingMode.ON_FAILURE;
    private String gitRevision;
    private Boolean recordVideo = false;
    private Boolean captureConsoleLogs = false;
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

    public StartSuiteExecutionRequest() {
    }

    public Integer getParallelWorkers() {
        return parallelWorkers;
    }

    public void setParallelWorkers(Integer parallelWorkers) {
        this.parallelWorkers = parallelWorkers;
    }

    public String getGitRevision() {
        return gitRevision;
    }

    public void setGitRevision(String gitRevision) {
        this.gitRevision = gitRevision;
    }

    public StartSuiteExecutionRequest(Boolean headless, Integer slowMoMs, Integer timeoutMs) {
        this(headless, slowMoMs, timeoutMs, null);
    }

    public StartSuiteExecutionRequest(Boolean headless, Integer slowMoMs, Integer timeoutMs, SuiteBrowserMode browserMode) {
        this.headless = headless != null ? headless : true;
        this.slowMoMs = slowMoMs != null ? slowMoMs : 0;
        this.timeoutMs = timeoutMs != null ? timeoutMs : 30000;
        this.browserMode = browserMode;
    }

    public Boolean getHeadless() {
        return headless;
    }

    public void setHeadless(Boolean headless) {
        this.headless = headless != null ? headless : true;
    }

    public Integer getSlowMoMs() {
        return slowMoMs;
    }

    public void setSlowMoMs(Integer slowMoMs) {
        this.slowMoMs = slowMoMs != null ? slowMoMs : 0;
    }

    public Integer getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(Integer timeoutMs) {
        this.timeoutMs = timeoutMs != null ? timeoutMs : 30000;
    }

    public Integer getExecutionTimeoutMs() {
        return executionTimeoutMs != null && executionTimeoutMs > 0 ? executionTimeoutMs : null;
    }

    public void setExecutionTimeoutMs(Integer executionTimeoutMs) {
        this.executionTimeoutMs = executionTimeoutMs;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode;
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

    // Aliases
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

    private String scheduleId;
    private String triggerIdempotencyKey;

    public String getScheduleId() {
        return scheduleId;
    }

    public void setScheduleId(String scheduleId) {
        this.scheduleId = scheduleId;
    }

    public String getTriggerIdempotencyKey() {
        return triggerIdempotencyKey;
    }

    public void setTriggerIdempotencyKey(String triggerIdempotencyKey) {
        this.triggerIdempotencyKey = triggerIdempotencyKey;
    }

    private com.openautomate.model.execution.BrowserEngine browser;

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser;
    }

    public com.openautomate.model.execution.BrowserEngine getBrowserEngine() {
        return getBrowser();
    }

    public void setBrowserEngine(com.openautomate.model.execution.BrowserEngine browserEngine) {
        setBrowser(browserEngine);
    }
}

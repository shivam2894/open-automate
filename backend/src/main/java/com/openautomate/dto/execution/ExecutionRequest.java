package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionRequest {

    private Boolean headless = true;
    private Integer timeoutMs = 15000;
    private Integer slowMoMs = 0;

    private Boolean screenshotOnFailure = true;
    private Boolean screenshotBeforeStep = false;
    private Boolean screenshotAfterStep = false;
    private Boolean fullPageScreenshot = false;
    private com.openautomate.model.execution.TraceRecordingMode traceMode = com.openautomate.model.execution.TraceRecordingMode.ON_FAILURE;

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

    public String getGitRevision() {
        return gitRevision;
    }

    public void setGitRevision(String gitRevision) {
        this.gitRevision = gitRevision;
    }
}

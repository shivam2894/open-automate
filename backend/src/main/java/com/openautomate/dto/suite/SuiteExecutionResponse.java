package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.TestCaseExecutionSummary;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class SuiteExecutionResponse {

    private String suiteExecutionId;
    private String projectId;
    private String suiteId;
    private String suiteName;
    private SuiteExecutionStatus status;
    private FailurePolicy failurePolicy;
    private SuiteBrowserMode browserMode;
    private com.openautomate.model.execution.BrowserEngine browser;
    private int parallelWorkers = 1;
    private String startTime;
    private String endTime;
    private long durationMs;
    private int totalTestCases;
    private int passedCount;
    private int failedCount;
    private int notRunCount;
    private int currentTestCaseIndex;
    private String currentTestCaseName;
    private String currentTestCaseId;
    private List<TestCaseExecutionSummary> testCaseResults = new ArrayList<>();
    private String failureSummary;
    private String stopReason;
    private String gitCommitSha;

    public SuiteExecutionResponse() {
    }

    public static SuiteExecutionResponse fromDomain(SuiteExecutionResult result) {
        if (result == null) return null;
        SuiteExecutionResponse resp = new SuiteExecutionResponse();
        resp.setSuiteExecutionId(result.getSuiteExecutionId());
        resp.setProjectId(result.getProjectId());
        resp.setSuiteId(result.getSuiteId());
        resp.setSuiteName(result.getSuiteName());
        resp.setStatus(result.getStatus());
        resp.setFailurePolicy(result.getFailurePolicy());
        resp.setBrowserMode(result.getBrowserMode() != null ? result.getBrowserMode() : SuiteBrowserMode.ISOLATED);
        resp.setBrowser(result.getBrowser() != null ? result.getBrowser() : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        resp.setParallelWorkers(result.getParallelWorkers());
        resp.setStartTime(result.getStartTime() != null ? result.getStartTime().toString() : null);
        resp.setEndTime(result.getEndTime() != null ? result.getEndTime().toString() : null);
        resp.setDurationMs(result.getDurationMs());
        resp.setTotalTestCases(result.getTotalTestCases());
        resp.setPassedCount(result.getPassedCount());
        resp.setFailedCount(result.getFailedCount());
        resp.setNotRunCount(result.getNotRunCount());
        resp.setCurrentTestCaseIndex(result.getCurrentTestCaseIndex());
        resp.setCurrentTestCaseName(result.getCurrentTestCaseName());
        resp.setCurrentTestCaseId(result.getCurrentTestCaseId());
        resp.setTestCaseResults(result.getTestCaseResults());
        resp.setFailureSummary(result.getFailureSummary());
        resp.setStopReason(result.getStopReason());
        resp.setGitCommitSha(result.getGitCommitSha());
        resp.setScreenshotOnFailure(result.getScreenshotOnFailure());
        resp.setScreenshotBeforeStep(result.getScreenshotBeforeStep());
        resp.setScreenshotAfterStep(result.getScreenshotAfterStep());
        resp.setFullPageScreenshot(result.getFullPageScreenshot());
        resp.setTraceMode(result.getTraceMode());
        resp.setCancellationReason(result.getCancellationReason());
        resp.setCancellationRequestedAt(result.getCancellationRequestedAt() != null ? result.getCancellationRequestedAt().toString() : null);
        resp.setCleanupStatus(result.getCleanupStatus());
        resp.setScheduleId(result.getScheduleId());
        resp.setTriggerIdempotencyKey(result.getTriggerIdempotencyKey());
        return resp;
    }

    private String cancellationReason;
    private String cancellationRequestedAt;
    private String cleanupStatus;
    private String scheduleId;
    private String triggerIdempotencyKey;

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public Instant getCancellationRequestedAt() {
        return cancellationRequestedAt != null ? Instant.parse(cancellationRequestedAt) : null;
    }

    public String getCancellationRequestedAtString() {
        return cancellationRequestedAt;
    }

    public void setCancellationRequestedAt(String cancellationRequestedAt) {
        this.cancellationRequestedAt = cancellationRequestedAt;
    }

    public String getCleanupStatus() {
        return cleanupStatus;
    }

    public void setCleanupStatus(String cleanupStatus) {
        this.cleanupStatus = cleanupStatus;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getSuiteId() {
        return suiteId;
    }

    public void setSuiteId(String suiteId) {
        this.suiteId = suiteId;
    }

    public String getSuiteName() {
        return suiteName;
    }

    public void setSuiteName(String suiteName) {
        this.suiteName = suiteName;
    }

    public SuiteExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(SuiteExecutionStatus status) {
        this.status = status;
    }

    public FailurePolicy getFailurePolicy() {
        return failurePolicy;
    }

    public void setFailurePolicy(FailurePolicy failurePolicy) {
        this.failurePolicy = failurePolicy;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode;
    }

    public int getParallelWorkers() {
        return parallelWorkers;
    }

    public void setParallelWorkers(int parallelWorkers) {
        this.parallelWorkers = parallelWorkers;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public int getTotalTestCases() {
        return totalTestCases;
    }

    public void setTotalTestCases(int totalTestCases) {
        this.totalTestCases = totalTestCases;
    }

    public int getPassedCount() {
        return passedCount;
    }

    public void setPassedCount(int passedCount) {
        this.passedCount = passedCount;
    }

    public int getFailedCount() {
        return failedCount;
    }

    public void setFailedCount(int failedCount) {
        this.failedCount = failedCount;
    }

    public int getNotRunCount() {
        return notRunCount;
    }

    public void setNotRunCount(int notRunCount) {
        this.notRunCount = notRunCount;
    }

    public int getCurrentTestCaseIndex() {
        return currentTestCaseIndex;
    }

    public void setCurrentTestCaseIndex(int currentTestCaseIndex) {
        this.currentTestCaseIndex = currentTestCaseIndex;
    }

    public String getCurrentTestCaseName() {
        return currentTestCaseName;
    }

    public void setCurrentTestCaseName(String currentTestCaseName) {
        this.currentTestCaseName = currentTestCaseName;
    }

    public String getCurrentTestCaseId() {
        return currentTestCaseId;
    }

    public void setCurrentTestCaseId(String currentTestCaseId) {
        this.currentTestCaseId = currentTestCaseId;
    }

    public List<TestCaseExecutionSummary> getTestCaseResults() {
        return testCaseResults;
    }

    public void setTestCaseResults(List<TestCaseExecutionSummary> testCaseResults) {
        this.testCaseResults = testCaseResults;
    }

    public String getFailureSummary() {
        return failureSummary;
    }

    public void setFailureSummary(String failureSummary) {
        this.failureSummary = failureSummary;
    }

    public String getStopReason() {
        return stopReason;
    }

    public void setStopReason(String stopReason) {
        this.stopReason = stopReason;
    }

    private Boolean screenshotOnFailure;
    private Boolean screenshotBeforeStep;
    private Boolean screenshotAfterStep;
    private Boolean fullPageScreenshot;
    private com.openautomate.model.execution.TraceRecordingMode traceMode;

    public Boolean getScreenshotOnFailure() {
        return screenshotOnFailure;
    }

    public void setScreenshotOnFailure(Boolean screenshotOnFailure) {
        this.screenshotOnFailure = screenshotOnFailure;
    }

    public Boolean getScreenshotBeforeStep() {
        return screenshotBeforeStep;
    }

    public void setScreenshotBeforeStep(Boolean screenshotBeforeStep) {
        this.screenshotBeforeStep = screenshotBeforeStep;
    }

    public Boolean getScreenshotAfterStep() {
        return screenshotAfterStep;
    }

    public void setScreenshotAfterStep(Boolean screenshotAfterStep) {
        this.screenshotAfterStep = screenshotAfterStep;
    }

    public Boolean getFullPageScreenshot() {
        return fullPageScreenshot;
    }

    public void setFullPageScreenshot(Boolean fullPageScreenshot) {
        this.fullPageScreenshot = fullPageScreenshot;
    }

    public com.openautomate.model.execution.TraceRecordingMode getTraceMode() {
        return traceMode;
    }

    public void setTraceMode(com.openautomate.model.execution.TraceRecordingMode traceMode) {
        this.traceMode = traceMode;
    }

    public String getGitCommitSha() {
        return gitCommitSha;
    }

    public void setGitCommitSha(String gitCommitSha) {
        this.gitCommitSha = gitCommitSha;
    }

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

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser;
    }
}

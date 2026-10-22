package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Domain entity representing the complete execution of a test suite.
 * Retains aggregate metrics, status, failure policy snapshot, and individual test case execution summaries.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SuiteExecutionResult {

    private String suiteExecutionId;
    private String projectId;
    private String suiteId;
    private String suiteName;
    private SuiteExecutionStatus status = SuiteExecutionStatus.QUEUED;
    private FailurePolicy failurePolicy = FailurePolicy.CONTINUE_ON_FAILURE;
    private SuiteBrowserMode browserMode = SuiteBrowserMode.ISOLATED;
    private Instant startTime;
    private Instant endTime;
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

    public SuiteExecutionResult() {
    }

    public SuiteExecutionResult(String suiteExecutionId, String projectId, String suiteId, String suiteName, FailurePolicy failurePolicy) {
        this(suiteExecutionId, projectId, suiteId, suiteName, failurePolicy, SuiteBrowserMode.ISOLATED);
    }

    public SuiteExecutionResult(String suiteExecutionId, String projectId, String suiteId, String suiteName, FailurePolicy failurePolicy, SuiteBrowserMode browserMode) {
        this.suiteExecutionId = suiteExecutionId;
        this.projectId = projectId;
        this.suiteId = suiteId;
        this.suiteName = suiteName;
        this.failurePolicy = failurePolicy != null ? failurePolicy : FailurePolicy.CONTINUE_ON_FAILURE;
        this.browserMode = browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
        this.status = SuiteExecutionStatus.QUEUED;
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
        this.failurePolicy = failurePolicy != null ? failurePolicy : FailurePolicy.CONTINUE_ON_FAILURE;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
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
        this.testCaseResults = testCaseResults != null ? testCaseResults : new ArrayList<>();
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
}

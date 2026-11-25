package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Domain entity representing the complete execution of a test suite.
 * Retains aggregate metrics, status, failure policy snapshot, and individual
 * test case execution summaries.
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
    private int parallelWorkers = 1;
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

    public SuiteExecutionResult(String suiteExecutionId, String projectId, String suiteId, String suiteName,
            FailurePolicy failurePolicy) {
        this(suiteExecutionId, projectId, suiteId, suiteName, failurePolicy, SuiteBrowserMode.ISOLATED, 1);
    }

    public SuiteExecutionResult(String suiteExecutionId, String projectId, String suiteId, String suiteName,
            FailurePolicy failurePolicy, SuiteBrowserMode browserMode) {
        this(suiteExecutionId, projectId, suiteId, suiteName, failurePolicy, browserMode, 1);
    }

    public SuiteExecutionResult(String suiteExecutionId, String projectId, String suiteId, String suiteName,
            FailurePolicy failurePolicy, SuiteBrowserMode browserMode, int parallelWorkers) {
        this.suiteExecutionId = suiteExecutionId;
        this.projectId = projectId;
        this.suiteId = suiteId;
        this.suiteName = suiteName;
        this.failurePolicy = failurePolicy != null ? failurePolicy : FailurePolicy.CONTINUE_ON_FAILURE;
        this.browserMode = browserMode != null ? browserMode : SuiteBrowserMode.ISOLATED;
        this.parallelWorkers = parallelWorkers >= 1 ? parallelWorkers : 1;
        this.status = SuiteExecutionStatus.QUEUED;
    }

    public int getParallelWorkers() {
        return parallelWorkers >= 1 ? parallelWorkers : 1;
    }

    public void setParallelWorkers(int parallelWorkers) {
        this.parallelWorkers = parallelWorkers >= 1 ? parallelWorkers : 1;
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
    private Boolean recordVideo = false;
    private Boolean captureConsoleLogs = false;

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

    public String getGitCommitSha() {
        return gitCommitSha;
    }

    public void setGitCommitSha(String gitCommitSha) {
        this.gitCommitSha = gitCommitSha;
    }

    private String cancellationReason;
    private Instant cancellationRequestedAt;
    private java.util.UUID cancelledByUserId;
    private String cleanupStatus = "NOT_APPLICABLE";

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public Instant getCancellationRequestedAt() {
        return cancellationRequestedAt;
    }

    public void setCancellationRequestedAt(Instant cancellationRequestedAt) {
        this.cancellationRequestedAt = cancellationRequestedAt;
    }

    public java.util.UUID getCancelledByUserId() {
        return cancelledByUserId;
    }

    public void setCancelledByUserId(java.util.UUID cancelledByUserId) {
        this.cancelledByUserId = cancelledByUserId;
    }

    public String getCleanupStatus() {
        return cleanupStatus;
    }

    public void setCleanupStatus(String cleanupStatus) {
        this.cleanupStatus = cleanupStatus != null ? cleanupStatus : "NOT_APPLICABLE";
    }

    private String datasetPath;
    private String datasetSha256;
    private String scheduleId;
    private String triggerIdempotencyKey;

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

    private com.openautomate.model.execution.BrowserEngine browser = com.openautomate.model.execution.BrowserEngine.CHROMIUM;

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
    }

    private Boolean dataDriven;

    private String claimedByWorker;
    private Instant claimExpiresAt;
    private long claimGeneration = 1L;
    private Instant lastHeartbeatAt;

    public String getClaimedByWorker() {
        return claimedByWorker;
    }

    public void setClaimedByWorker(String claimedByWorker) {
        this.claimedByWorker = claimedByWorker;
    }

    public Instant getClaimExpiresAt() {
        return claimExpiresAt;
    }

    public void setClaimExpiresAt(Instant claimExpiresAt) {
        this.claimExpiresAt = claimExpiresAt;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public Boolean getDataDriven() {
        return dataDriven;
    }

    public void setDataDriven(Boolean dataDriven) {
        this.dataDriven = dataDriven;
    }

    public boolean isDataDriven() {
        if (Boolean.TRUE.equals(dataDriven)) {
            return true;
        }
        if (datasetPath != null && !datasetPath.isBlank()) {
            return true;
        }
        if (testCaseResults != null && testCaseResults.stream()
                .anyMatch(tc -> (tc.getDatasetId() != null && !tc.getDatasetId().isBlank()) ||
                        (tc.getDatasetPath() != null && !tc.getDatasetPath().isBlank()) ||
                        (tc.getTotalIterations() != null && tc.getTotalIterations() > 1) ||
                        (tc.getIterationIndex() != null && tc.getIterationIndex() > 1))) {
            return true;
        }
        return false;
    }
}

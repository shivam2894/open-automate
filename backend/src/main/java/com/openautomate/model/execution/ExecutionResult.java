package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionResult {

    private String executionId;
    private String projectId;
    private String testCaseId;
    private String testCaseName;
    private ExecutionStatus status;
    private Instant startTime;
    private Instant endTime;
    private long durationMs;
    private int totalSteps;
    private String errorMessage;
    private Integer failedStepIndex;
    private String failedInvocationId;
    private StepFailureDetails failureDetails;
    private List<StepExecutionResult> stepResults = new ArrayList<>();
    private List<DownloadArtifact> downloads = new ArrayList<>();

    public ExecutionResult() {
    }

    public ExecutionResult(String executionId, String projectId, String testCaseId, String testCaseName) {
        this.executionId = executionId;
        this.projectId = projectId;
        this.testCaseId = testCaseId;
        this.testCaseName = testCaseName;
        this.status = ExecutionStatus.RUNNING;
        this.startTime = Instant.now();
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(String testCaseId) {
        this.testCaseId = testCaseId;
    }

    public String getTestCaseName() {
        return testCaseName;
    }

    public void setTestCaseName(String testCaseName) {
        this.testCaseName = testCaseName;
    }

    public ExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(ExecutionStatus status) {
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

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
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

    public int getTotalSteps() {
        return totalSteps;
    }

    public void setTotalSteps(int totalSteps) {
        this.totalSteps = totalSteps;
    }

    public StepFailureDetails getFailureDetails() {
        return failureDetails;
    }

    public void setFailureDetails(StepFailureDetails failureDetails) {
        this.failureDetails = failureDetails;
    }

    public List<StepExecutionResult> getStepResults() {
        return stepResults;
    }

    public void setStepResults(List<StepExecutionResult> stepResults) {
        this.stepResults = stepResults != null ? stepResults : new ArrayList<>();
    }

    public List<DownloadArtifact> getDownloads() {
        return downloads;
    }

    public void setDownloads(List<DownloadArtifact> downloads) {
        this.downloads = downloads != null ? downloads : new ArrayList<>();
    }

    private TraceArtifact traceArtifact;
    private List<ScreenshotArtifact> screenshots = new ArrayList<>();
    private List<VideoArtifact> videoArtifacts = new ArrayList<>();
    private Boolean recordVideo = false;
    private Boolean captureConsoleLogs = false;
    private String jsonReportPath;
    private String htmlReportPath;

    public List<VideoArtifact> getVideoArtifacts() {
        return videoArtifacts;
    }

    public void setVideoArtifacts(List<VideoArtifact> videoArtifacts) {
        this.videoArtifacts = videoArtifacts != null ? videoArtifacts : new ArrayList<>();
    }

    public Boolean getRecordVideo() {
        return recordVideo != null ? recordVideo : false;
    }

    public boolean isRecordVideo() {
        return Boolean.TRUE.equals(recordVideo);
    }

    public void setRecordVideo(Boolean recordVideo) {
        this.recordVideo = recordVideo;
    }

    public Boolean getCaptureConsoleLogs() {
        return captureConsoleLogs != null ? captureConsoleLogs : false;
    }

    public boolean isCaptureConsoleLogs() {
        return Boolean.TRUE.equals(captureConsoleLogs);
    }

    public void setCaptureConsoleLogs(Boolean captureConsoleLogs) {
        this.captureConsoleLogs = captureConsoleLogs;
    }

    public TraceArtifact getTraceArtifact() {
        return traceArtifact;
    }

    public void setTraceArtifact(TraceArtifact traceArtifact) {
        this.traceArtifact = traceArtifact;
    }

    public List<ScreenshotArtifact> getScreenshots() {
        return screenshots;
    }

    public void setScreenshots(List<ScreenshotArtifact> screenshots) {
        this.screenshots = screenshots != null ? screenshots : new ArrayList<>();
    }

    public String getJsonReportPath() {
        return jsonReportPath;
    }

    public void setJsonReportPath(String jsonReportPath) {
        this.jsonReportPath = jsonReportPath;
    }

    public String getHtmlReportPath() {
        return htmlReportPath;
    }

    public void setHtmlReportPath(String htmlReportPath) {
        this.htmlReportPath = htmlReportPath;
    }

    private Boolean screenshotOnFailure;
    private Boolean screenshotBeforeStep;
    private Boolean screenshotAfterStep;
    private Boolean fullPageScreenshot;
    private TraceRecordingMode traceMode;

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

    public TraceRecordingMode getTraceMode() {
        return traceMode;
    }

    public void setTraceMode(TraceRecordingMode traceMode) {
        this.traceMode = traceMode;
    }

    private String gitCommitSha;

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

    private String pauseInstruction;
    private String pauseVariableName;
    private Instant pauseExpiresAt;
    private Integer pauseStepIndex;
    private String resumeArtifactId;
    private Instant resumedAt;

    public String getPauseInstruction() { return pauseInstruction; }
    public void setPauseInstruction(String pauseInstruction) { this.pauseInstruction = pauseInstruction; }
    public String getPauseVariableName() { return pauseVariableName; }
    public void setPauseVariableName(String pauseVariableName) { this.pauseVariableName = pauseVariableName; }
    public Instant getPauseExpiresAt() { return pauseExpiresAt; }
    public void setPauseExpiresAt(Instant pauseExpiresAt) { this.pauseExpiresAt = pauseExpiresAt; }
    public Integer getPauseStepIndex() { return pauseStepIndex; }
    public void setPauseStepIndex(Integer pauseStepIndex) { this.pauseStepIndex = pauseStepIndex; }
    public String getResumeArtifactId() { return resumeArtifactId; }
    public void setResumeArtifactId(String resumeArtifactId) { this.resumeArtifactId = resumeArtifactId; }
    public Instant getResumedAt() { return resumedAt; }
    public void setResumedAt(Instant resumedAt) { this.resumedAt = resumedAt; }

    private Integer dataIterationIndex;
    private Integer totalIterations;
    private String iterationDataSummary;
    private String datasetPath;
    private String datasetSha256;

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

    private BrowserEngine browser = BrowserEngine.CHROMIUM;

    public BrowserEngine getBrowser() {
        return browser != null ? browser : BrowserEngine.CHROMIUM;
    }

    public void setBrowser(BrowserEngine browser) {
        this.browser = browser != null ? browser : BrowserEngine.CHROMIUM;
    }

    private Boolean distributed = false;

    public Boolean isDistributed() {
        return distributed != null && distributed;
    }

    public void setDistributed(Boolean distributed) {
        this.distributed = distributed;
    }

    private String suiteExecutionId;

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    private String parentExecutionId;

    public String getParentExecutionId() {
        return parentExecutionId;
    }

    public void setParentExecutionId(String parentExecutionId) {
        this.parentExecutionId = parentExecutionId;
    }

    private List<ExecutionResult> childIterations = new ArrayList<>();

    public List<ExecutionResult> getChildIterations() {
        return childIterations != null ? childIterations : (childIterations = new ArrayList<>());
    }

    public void setChildIterations(List<ExecutionResult> childIterations) {
        this.childIterations = childIterations != null ? childIterations : new ArrayList<>();
    }

    private ExecutionTarget executionTarget;
    private String targetWorkerId;
    private String agentDisplayName;
    private String agentOs;
    private String agentVersion;
    private String browserVersion;

    public ExecutionTarget getExecutionTarget() {
        return executionTarget;
    }

    public void setExecutionTarget(ExecutionTarget executionTarget) {
        this.executionTarget = executionTarget;
    }

    public String getTargetWorkerId() {
        return targetWorkerId;
    }

    public void setTargetWorkerId(String targetWorkerId) {
        this.targetWorkerId = targetWorkerId;
    }

    public String getAgentDisplayName() {
        return agentDisplayName;
    }

    public void setAgentDisplayName(String agentDisplayName) {
        this.agentDisplayName = agentDisplayName;
    }

    public String getAgentOs() {
        return agentOs;
    }

    public void setAgentOs(String agentOs) {
        this.agentOs = agentOs;
    }

    public String getAgentVersion() {
        return agentVersion;
    }

    public void setAgentVersion(String agentVersion) {
        this.agentVersion = agentVersion;
    }

    public String getBrowserVersion() {
        return browserVersion;
    }

    public void setBrowserVersion(String browserVersion) {
        this.browserVersion = browserVersion;
    }
}

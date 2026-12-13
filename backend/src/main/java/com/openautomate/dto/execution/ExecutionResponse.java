package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionResponse {

    private String executionId;
    private String projectId;
    private String testCaseId;
    private String testCaseName;
    private ExecutionStatus status;
    private String startTime;
    private String endTime;
    private long durationMs;
    private int totalSteps;
    private String errorMessage;
    private Integer failedStepIndex;
    private String failedInvocationId;
    private StepFailureDetailsResponse failureDetails;
    private List<StepExecutionResponse> stepResults = new ArrayList<>();

    public ExecutionResponse() {
    }

    public static ExecutionResponse fromDomain(ExecutionResult result) {
        if (result == null) return null;
        ExecutionResponse resp = new ExecutionResponse();
        resp.setExecutionId(result.getExecutionId());
        resp.setProjectId(result.getProjectId());
        resp.setTestCaseId(result.getTestCaseId());
        resp.setTestCaseName(result.getTestCaseName());
        resp.setStatus(result.getStatus());
        resp.setStartTime(result.getStartTime() != null ? result.getStartTime().toString() : null);
        resp.setEndTime(result.getEndTime() != null ? result.getEndTime().toString() : null);
        resp.setDurationMs(result.getDurationMs());
        resp.setTotalSteps(result.getTotalSteps() > 0 ? result.getTotalSteps() : (result.getStepResults() != null ? result.getStepResults().size() : 0));
        resp.setErrorMessage(result.getErrorMessage());
        resp.setFailedStepIndex(result.getFailedStepIndex());
        resp.setFailedInvocationId(result.getFailedInvocationId());
        if (result.getFailureDetails() != null) {
            resp.setFailureDetails(StepFailureDetailsResponse.fromDomain(result.getFailureDetails()));
        }
        if (result.getStepResults() != null) {
            resp.setStepResults(result.getStepResults().stream()
                    .map(StepExecutionResponse::fromDomain)
                    .collect(Collectors.toList()));
        }
        resp.setTraceArtifact(result.getTraceArtifact());
        resp.setScreenshots(result.getScreenshots());
        resp.setJsonReportPath(result.getJsonReportPath());
        resp.setHtmlReportPath(result.getHtmlReportPath());
        resp.setScreenshotOnFailure(result.getScreenshotOnFailure());
        resp.setScreenshotBeforeStep(result.getScreenshotBeforeStep());
        resp.setScreenshotAfterStep(result.getScreenshotAfterStep());
        resp.setFullPageScreenshot(result.getFullPageScreenshot());
        resp.setTraceMode(result.getTraceMode());
        resp.setGitCommitSha(result.getGitCommitSha());
        resp.setCancellationReason(result.getCancellationReason());
        resp.setCancellationRequestedAt(result.getCancellationRequestedAt() != null ? result.getCancellationRequestedAt().toString() : null);
        resp.setCleanupStatus(result.getCleanupStatus());
        resp.setClaimGeneration(result.getClaimGeneration());
        resp.setClaimedByWorker(result.getClaimedByWorker());
        resp.setClaimExpiresAt(result.getClaimExpiresAt() != null ? result.getClaimExpiresAt().toString() : null);
        resp.setLastHeartbeatAt(result.getLastHeartbeatAt() != null ? result.getLastHeartbeatAt().toString() : null);
        resp.setPauseInstruction(result.getPauseInstruction());
        resp.setPauseVariableName(result.getPauseVariableName());
        resp.setPauseExpiresAt(result.getPauseExpiresAt() != null ? result.getPauseExpiresAt().toString() : null);
        resp.setPauseStepIndex(result.getPauseStepIndex());
        resp.setResumeArtifactId(result.getResumeArtifactId());
        resp.setResumedAt(result.getResumedAt() != null ? result.getResumedAt().toString() : null);
        resp.setBrowser(result.getBrowser());
        resp.setDistributed(result.isDistributed());
        resp.setExecutionTarget(result.getExecutionTarget());
        resp.setTargetWorkerId(result.getTargetWorkerId());
        resp.setAgentDisplayName(result.getAgentDisplayName());
        resp.setAgentOs(result.getAgentOs());
        resp.setAgentVersion(result.getAgentVersion());
        resp.setBrowserVersion(result.getBrowserVersion());
        resp.setParentExecutionId(result.getParentExecutionId());
        resp.setDataIterationIndex(result.getDataIterationIndex());
        resp.setTotalIterations(result.getTotalIterations());
        resp.setIterationDataSummary(result.getIterationDataSummary());
        resp.setDatasetPath(result.getDatasetPath());
        resp.setDatasetSha256(result.getDatasetSha256());
        resp.setSuiteExecutionId(result.getSuiteExecutionId());
        boolean hasVideo = result.isRecordVideo() || (result.getVideoArtifacts() != null && !result.getVideoArtifacts().isEmpty());
        resp.setRecordVideo(hasVideo);
        resp.setCaptureConsoleLogs(result.isCaptureConsoleLogs());
        if (result.getVideoArtifacts() != null && !result.getVideoArtifacts().isEmpty()) {
            resp.setVideoArtifacts(new ArrayList<>(result.getVideoArtifacts()));
        }
        return resp;
    }

    private com.openautomate.model.execution.BrowserEngine browser;
    private String cancellationReason;
    private String cancellationRequestedAt;
    private String cleanupStatus;

    public String getFailedInvocationId() {
        return failedInvocationId;
    }

    public void setFailedInvocationId(String failedInvocationId) {
        this.failedInvocationId = failedInvocationId;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public String getCancellationRequestedAt() {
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

    private String gitCommitSha;

    public String getGitCommitSha() {
        return gitCommitSha;
    }

    public void setGitCommitSha(String gitCommitSha) {
        this.gitCommitSha = gitCommitSha;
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

    public int getTotalSteps() {
        return totalSteps;
    }

    public void setTotalSteps(int totalSteps) {
        this.totalSteps = totalSteps;
    }

    public StepFailureDetailsResponse getFailureDetails() {
        return failureDetails;
    }

    public void setFailureDetails(StepFailureDetailsResponse failureDetails) {
        this.failureDetails = failureDetails;
    }

    public List<StepExecutionResponse> getStepResults() {
        return stepResults;
    }

    public void setStepResults(List<StepExecutionResponse> stepResults) {
        this.stepResults = stepResults != null ? stepResults : new ArrayList<>();
    }

    private com.openautomate.model.execution.TraceArtifact traceArtifact;
    private List<com.openautomate.model.execution.ScreenshotArtifact> screenshots = new ArrayList<>();
    private String jsonReportPath;
    private String htmlReportPath;

    public com.openautomate.model.execution.TraceArtifact getTraceArtifact() {
        return traceArtifact;
    }

    public void setTraceArtifact(com.openautomate.model.execution.TraceArtifact traceArtifact) {
        this.traceArtifact = traceArtifact;
    }

    public List<com.openautomate.model.execution.ScreenshotArtifact> getScreenshots() {
        return screenshots;
    }

    public void setScreenshots(List<com.openautomate.model.execution.ScreenshotArtifact> screenshots) {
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

    private Long claimGeneration;
    private String claimedByWorker;
    private String claimExpiresAt;
    private String lastHeartbeatAt;

    public Long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(Long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public String getClaimedByWorker() {
        return claimedByWorker;
    }

    public void setClaimedByWorker(String claimedByWorker) {
        this.claimedByWorker = claimedByWorker;
    }

    public String getClaimExpiresAt() {
        return claimExpiresAt;
    }

    public void setClaimExpiresAt(String claimExpiresAt) {
        this.claimExpiresAt = claimExpiresAt;
    }

    private String pauseInstruction;
    private String pauseVariableName;
    private String pauseExpiresAt;
    private Integer pauseStepIndex;
    private String resumeArtifactId;
    private String resumedAt;

    public String getPauseInstruction() { return pauseInstruction; }
    public void setPauseInstruction(String pauseInstruction) { this.pauseInstruction = pauseInstruction; }
    public String getPauseVariableName() { return pauseVariableName; }
    public void setPauseVariableName(String pauseVariableName) { this.pauseVariableName = pauseVariableName; }
    public String getPauseExpiresAt() { return pauseExpiresAt; }
    public void setPauseExpiresAt(String pauseExpiresAt) { this.pauseExpiresAt = pauseExpiresAt; }
    public Integer getPauseStepIndex() { return pauseStepIndex; }
    public void setPauseStepIndex(Integer pauseStepIndex) { this.pauseStepIndex = pauseStepIndex; }
    public String getResumeArtifactId() { return resumeArtifactId; }
    public void setResumeArtifactId(String resumeArtifactId) { this.resumeArtifactId = resumeArtifactId; }
    public String getResumedAt() { return resumedAt; }
    public void setResumedAt(String resumedAt) { this.resumedAt = resumedAt; }

    public String getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(String lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser != null ? browser : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser;
    }

    private Boolean distributed;

    public Boolean isDistributed() {
        return distributed;
    }

    public void setDistributed(Boolean distributed) {
        this.distributed = distributed;
    }

    private String parentExecutionId;

    public String getParentExecutionId() {
        return parentExecutionId;
    }

    public void setParentExecutionId(String parentExecutionId) {
        this.parentExecutionId = parentExecutionId;
    }

    private Integer dataIterationIndex;
    private Integer totalIterations;
    private String iterationDataSummary;
    private String datasetPath;
    private String datasetSha256;
    private String suiteExecutionId;
    private Boolean recordVideo;
    private Boolean captureConsoleLogs;
    private List<com.openautomate.model.execution.VideoArtifact> videoArtifacts = new ArrayList<>();

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public Boolean getRecordVideo() {
        return recordVideo;
    }

    public void setRecordVideo(Boolean recordVideo) {
        this.recordVideo = recordVideo;
    }

    public Boolean getCaptureConsoleLogs() {
        return captureConsoleLogs;
    }

    public void setCaptureConsoleLogs(Boolean captureConsoleLogs) {
        this.captureConsoleLogs = captureConsoleLogs;
    }

    public List<com.openautomate.model.execution.VideoArtifact> getVideoArtifacts() {
        return videoArtifacts;
    }

    public void setVideoArtifacts(List<com.openautomate.model.execution.VideoArtifact> videoArtifacts) {
        this.videoArtifacts = videoArtifacts != null ? videoArtifacts : new ArrayList<>();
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

    private com.openautomate.model.execution.ExecutionTarget executionTarget;
    private String targetWorkerId;
    private String agentDisplayName;
    private String agentOs;
    private String agentVersion;
    private String browserVersion;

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

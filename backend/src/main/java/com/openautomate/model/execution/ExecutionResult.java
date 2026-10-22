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
    private StepFailureDetails failureDetails;
    private List<StepExecutionResult> stepResults = new ArrayList<>();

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

    private TraceArtifact traceArtifact;
    private List<ScreenshotArtifact> screenshots = new ArrayList<>();
    private String jsonReportPath;
    private String htmlReportPath;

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
}

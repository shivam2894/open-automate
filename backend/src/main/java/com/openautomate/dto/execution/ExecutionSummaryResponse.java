package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionSummaryResponse {

    private String executionId;
    private String projectId;
    private String testCaseId;
    private String testCaseName;
    private ExecutionStatus status;
    private String startTime;
    private String endTime;
    private long durationMs;
    private int totalSteps;
    private int passedSteps;
    private int failedSteps;
    private String errorMessage;
    private String claimedByWorker;
    private com.openautomate.model.execution.BrowserEngine browser;
    private Integer dataIterationIndex;
    private Integer totalIterations;
    private String datasetPath;
    private String parentExecutionId;

    public ExecutionSummaryResponse() {
    }

    public static ExecutionSummaryResponse fromDomain(ExecutionResult result) {
        if (result == null) return null;
        ExecutionSummaryResponse resp = new ExecutionSummaryResponse();
        resp.setExecutionId(result.getExecutionId());
        resp.setProjectId(result.getProjectId());
        resp.setTestCaseId(result.getTestCaseId());
        resp.setTestCaseName(result.getTestCaseName());
        resp.setStatus(result.getStatus());
        resp.setStartTime(result.getStartTime() != null ? result.getStartTime().toString() : null);
        resp.setEndTime(result.getEndTime() != null ? result.getEndTime().toString() : null);
        resp.setDurationMs(result.getDurationMs());
        resp.setErrorMessage(result.getErrorMessage());

        resp.setTotalSteps(result.getTotalSteps() > 0 ? result.getTotalSteps() : (result.getStepResults() != null ? result.getStepResults().size() : 0));
        if (result.getStepResults() != null) {
            resp.setPassedSteps((int) result.getStepResults().stream()
                    .filter(s -> s != null && s.getStatus() != null && s.getStatus().name().equals("PASSED"))
                    .count());
            resp.setFailedSteps((int) result.getStepResults().stream()
                    .filter(s -> s != null && s.getStatus() != null && (s.getStatus().name().equals("FAILED") || s.getStatus().name().equals("ERROR")))
                    .count());
        }
        resp.setGitCommitSha(result.getGitCommitSha());
        resp.setClaimedByWorker(result.getClaimedByWorker());
        resp.setBrowser(result.getBrowser());
        resp.setDataIterationIndex(result.getDataIterationIndex());
        resp.setTotalIterations(result.getTotalIterations());
        resp.setDatasetPath(result.getDatasetPath());
        resp.setParentExecutionId(result.getParentExecutionId());

        if (result.getTotalIterations() != null && result.getTotalIterations() > 0 && result.getDataIterationIndex() == null) {
            if (result.getChildIterations() != null && !result.getChildIterations().isEmpty()) {
                long passedIters = result.getChildIterations().stream()
                        .filter(c -> c.getStatus() == ExecutionStatus.PASSED)
                        .count();
                resp.setPassedSteps((int) passedIters);
                resp.setTotalSteps(result.getTotalIterations());
            }
        }
        return resp;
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

    public String getDatasetPath() {
        return datasetPath;
    }

    public void setDatasetPath(String datasetPath) {
        this.datasetPath = datasetPath;
    }

    public String getParentExecutionId() {
        return parentExecutionId;
    }

    public void setParentExecutionId(String parentExecutionId) {
        this.parentExecutionId = parentExecutionId;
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

    public int getTotalSteps() {
        return totalSteps;
    }

    public void setTotalSteps(int totalSteps) {
        this.totalSteps = totalSteps;
    }

    public int getPassedSteps() {
        return passedSteps;
    }

    public void setPassedSteps(int passedSteps) {
        this.passedSteps = passedSteps;
    }

    public int getFailedSteps() {
        return failedSteps;
    }

    public void setFailedSteps(int failedSteps) {
        this.failedSteps = failedSteps;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getClaimedByWorker() {
        return claimedByWorker;
    }

    public void setClaimedByWorker(String claimedByWorker) {
        this.claimedByWorker = claimedByWorker;
    }

    public com.openautomate.model.execution.BrowserEngine getBrowser() {
        return browser;
    }

    public void setBrowser(com.openautomate.model.execution.BrowserEngine browser) {
        this.browser = browser;
    }
}

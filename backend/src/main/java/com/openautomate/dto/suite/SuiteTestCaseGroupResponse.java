package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.execution.TraceArtifact;
import com.openautomate.model.suite.TestCaseExecutionSummary;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * High-level summary of a configured test case within a suite execution.
 * Aggregates all dataset iterations for data-driven test cases, or represents
 * a single execution unit for standard test cases.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SuiteTestCaseGroupResponse {

    private String testCaseId;
    private String testCaseName;
    private boolean dataDriven;
    private String datasetPath;
    private String datasetId;
    private int totalIterations;
    private int completedIterations;
    private int passedCount;
    private int failedCount;
    private int runningCount;
    private int pendingCount;
    private int cancelledCount;
    private int errorCount;
    private TestCaseExecutionSummaryStatus status = TestCaseExecutionSummaryStatus.QUEUED;
    private long durationMs;
    private String errorMessage;
    private String executionId;
    private TraceArtifact traceArtifact;
    private List<TestCaseExecutionSummary> iterations = new ArrayList<>();

    public SuiteTestCaseGroupResponse() {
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

    public boolean isDataDriven() {
        return dataDriven;
    }

    public void setDataDriven(boolean dataDriven) {
        this.dataDriven = dataDriven;
    }

    public String getDatasetPath() {
        return datasetPath;
    }

    public void setDatasetPath(String datasetPath) {
        this.datasetPath = datasetPath;
    }

    public String getDatasetId() {
        return datasetId;
    }

    public void setDatasetId(String datasetId) {
        this.datasetId = datasetId;
    }

    public int getTotalIterations() {
        return totalIterations;
    }

    public void setTotalIterations(int totalIterations) {
        this.totalIterations = totalIterations;
    }

    public int getCompletedIterations() {
        return completedIterations;
    }

    public void setCompletedIterations(int completedIterations) {
        this.completedIterations = completedIterations;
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

    public int getRunningCount() {
        return runningCount;
    }

    public void setRunningCount(int runningCount) {
        this.runningCount = runningCount;
    }

    public int getPendingCount() {
        return pendingCount;
    }

    public void setPendingCount(int pendingCount) {
        this.pendingCount = pendingCount;
    }

    public int getCancelledCount() {
        return cancelledCount;
    }

    public void setCancelledCount(int cancelledCount) {
        this.cancelledCount = cancelledCount;
    }

    public int getErrorCount() {
        return errorCount;
    }

    public void setErrorCount(int errorCount) {
        this.errorCount = errorCount;
    }

    public TestCaseExecutionSummaryStatus getStatus() {
        return status;
    }

    public void setStatus(TestCaseExecutionSummaryStatus status) {
        this.status = status;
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

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public TraceArtifact getTraceArtifact() {
        return traceArtifact;
    }

    public void setTraceArtifact(TraceArtifact traceArtifact) {
        this.traceArtifact = traceArtifact;
    }

    public List<TestCaseExecutionSummary> getIterations() {
        return iterations;
    }

    public void setIterations(List<TestCaseExecutionSummary> iterations) {
        this.iterations = iterations != null ? iterations : new ArrayList<>();
    }
}

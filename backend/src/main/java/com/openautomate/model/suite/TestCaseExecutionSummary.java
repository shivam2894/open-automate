package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Summary record of a test case run within a suite execution.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestCaseExecutionSummary {

    private int order;
    private String testCaseId;
    private String testCaseName;
    private String executionId; // Links to individual ExecutionResult from Stage 4
    private TestCaseExecutionSummaryStatus status = TestCaseExecutionSummaryStatus.QUEUED;
    private long durationMs;
    private String errorMessage;
    private com.openautomate.model.execution.TraceArtifact traceArtifact;

    public TestCaseExecutionSummary() {
    }

    public TestCaseExecutionSummary(int order, String testCaseId, String testCaseName) {
        this.order = order;
        this.testCaseId = testCaseId;
        this.testCaseName = testCaseName;
        this.status = TestCaseExecutionSummaryStatus.QUEUED;
    }

    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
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

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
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

    public com.openautomate.model.execution.TraceArtifact getTraceArtifact() {
        return traceArtifact;
    }

    public void setTraceArtifact(com.openautomate.model.execution.TraceArtifact traceArtifact) {
        this.traceArtifact = traceArtifact;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TestCaseExecutionSummary that = (TestCaseExecutionSummary) o;
        return order == that.order &&
                Objects.equals(testCaseId, that.testCaseId) &&
                Objects.equals(executionId, that.executionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(order, testCaseId, executionId);
    }
}

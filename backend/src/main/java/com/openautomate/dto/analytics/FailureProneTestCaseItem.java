package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class FailureProneTestCaseItem {

    private String testCaseId;
    private String testCaseName;
    private long failureCount;
    private long executionCount;
    private double failureRate;
    private Instant mostRecentFailureAt;
    private boolean lowSample;

    public FailureProneTestCaseItem() {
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

    public long getFailureCount() {
        return failureCount;
    }

    public void setFailureCount(long failureCount) {
        this.failureCount = failureCount;
    }

    public long getExecutionCount() {
        return executionCount;
    }

    public void setExecutionCount(long executionCount) {
        this.executionCount = executionCount;
    }

    public double getFailureRate() {
        return failureRate;
    }

    public void setFailureRate(double failureRate) {
        this.failureRate = failureRate;
    }

    public Instant getMostRecentFailureAt() {
        return mostRecentFailureAt;
    }

    public void setMostRecentFailureAt(Instant mostRecentFailureAt) {
        this.mostRecentFailureAt = mostRecentFailureAt;
    }

    public boolean isLowSample() {
        return lowSample;
    }

    public void setLowSample(boolean lowSample) {
        this.lowSample = lowSample;
    }
}

package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class SlowestTestCaseItem {

    private String testCaseId;
    private String testCaseName;
    private long executionCount;
    private long averageDurationMs;
    private long maxDurationMs;
    private String mostRecentStatus;

    public SlowestTestCaseItem() {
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

    public long getExecutionCount() {
        return executionCount;
    }

    public void setExecutionCount(long executionCount) {
        this.executionCount = executionCount;
    }

    public long getAverageDurationMs() {
        return averageDurationMs;
    }

    public void setAverageDurationMs(long averageDurationMs) {
        this.averageDurationMs = averageDurationMs;
    }

    public long getMaxDurationMs() {
        return maxDurationMs;
    }

    public void setMaxDurationMs(long maxDurationMs) {
        this.maxDurationMs = maxDurationMs;
    }

    public String getMostRecentStatus() {
        return mostRecentStatus;
    }

    public void setMostRecentStatus(String mostRecentStatus) {
        this.mostRecentStatus = mostRecentStatus;
    }
}

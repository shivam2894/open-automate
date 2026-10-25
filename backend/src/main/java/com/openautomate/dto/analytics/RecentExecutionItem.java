package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class RecentExecutionItem {

    private String executionId;
    private String testCaseId;
    private String testCaseName;
    private String status;
    private Instant startTime;
    private long durationMs;
    private String browser;
    private boolean dataDriven;
    private Integer iterationIndex;
    private Integer totalIterations;

    public RecentExecutionItem() {
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public String getBrowser() {
        return browser;
    }

    public void setBrowser(String browser) {
        this.browser = browser;
    }

    public boolean isDataDriven() {
        return dataDriven;
    }

    public void setDataDriven(boolean dataDriven) {
        this.dataDriven = dataDriven;
    }

    public Integer getIterationIndex() {
        return iterationIndex;
    }

    public void setIterationIndex(Integer iterationIndex) {
        this.iterationIndex = iterationIndex;
    }

    public Integer getTotalIterations() {
        return totalIterations;
    }

    public void setTotalIterations(Integer totalIterations) {
        this.totalIterations = totalIterations;
    }
}

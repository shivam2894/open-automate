package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ProjectExecutionAnalyticsResponse {

    private String projectId;
    private String timeRange;
    private Instant periodStart;
    private Instant periodEnd;

    // Summary KPIs (Test Case Executions)
    private long totalExecutions;
    private long passedExecutions;
    private long failedExecutions;
    private long errorExecutions;
    private long cancelledExecutions;
    private long activeExecutions;
    private Double passRate;
    private long totalDistinctTestCases;
    private long totalIterationsExecuted;
    private long averageDurationMs;

    // Suite-level KPIs
    private long totalSuiteExecutions;
    private long passedSuiteExecutions;
    private long failedSuiteExecutions;
    private Double suitePassRate;
    private long averageSuiteDurationMs;

    // Period comparison
    private PeriodComparison periodComparison;

    // Outcome Distribution (terminal)
    private List<OutcomeDistributionItem> outcomeDistribution = new ArrayList<>();

    // Time Series
    private List<TimeSeriesBucket> timeSeries = new ArrayList<>();

    // Duration Metrics
    private DurationMetrics durationMetrics;

    // Rankings
    private List<SlowestTestCaseItem> slowestTestCases = new ArrayList<>();
    private List<FailureProneTestCaseItem> failureProneTestCases = new ArrayList<>();

    // Recent Execution Activity
    private List<RecentExecutionItem> recentExecutions = new ArrayList<>();

    public ProjectExecutionAnalyticsResponse() {
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getTimeRange() {
        return timeRange;
    }

    public void setTimeRange(String timeRange) {
        this.timeRange = timeRange;
    }

    public Instant getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(Instant periodStart) {
        this.periodStart = periodStart;
    }

    public Instant getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(Instant periodEnd) {
        this.periodEnd = periodEnd;
    }

    public long getTotalExecutions() {
        return totalExecutions;
    }

    public void setTotalExecutions(long totalExecutions) {
        this.totalExecutions = totalExecutions;
    }

    public long getPassedExecutions() {
        return passedExecutions;
    }

    public void setPassedExecutions(long passedExecutions) {
        this.passedExecutions = passedExecutions;
    }

    public long getFailedExecutions() {
        return failedExecutions;
    }

    public void setFailedExecutions(long failedExecutions) {
        this.failedExecutions = failedExecutions;
    }

    public long getErrorExecutions() {
        return errorExecutions;
    }

    public void setErrorExecutions(long errorExecutions) {
        this.errorExecutions = errorExecutions;
    }

    public long getCancelledExecutions() {
        return cancelledExecutions;
    }

    public void setCancelledExecutions(long cancelledExecutions) {
        this.cancelledExecutions = cancelledExecutions;
    }

    public long getActiveExecutions() {
        return activeExecutions;
    }

    public void setActiveExecutions(long activeExecutions) {
        this.activeExecutions = activeExecutions;
    }

    public Double getPassRate() {
        return passRate;
    }

    public void setPassRate(Double passRate) {
        this.passRate = passRate;
    }

    public long getTotalDistinctTestCases() {
        return totalDistinctTestCases;
    }

    public void setTotalDistinctTestCases(long totalDistinctTestCases) {
        this.totalDistinctTestCases = totalDistinctTestCases;
    }

    public long getTotalIterationsExecuted() {
        return totalIterationsExecuted;
    }

    public void setTotalIterationsExecuted(long totalIterationsExecuted) {
        this.totalIterationsExecuted = totalIterationsExecuted;
    }

    public long getAverageDurationMs() {
        return averageDurationMs;
    }

    public void setAverageDurationMs(long averageDurationMs) {
        this.averageDurationMs = averageDurationMs;
    }

    public long getTotalSuiteExecutions() {
        return totalSuiteExecutions;
    }

    public void setTotalSuiteExecutions(long totalSuiteExecutions) {
        this.totalSuiteExecutions = totalSuiteExecutions;
    }

    public long getPassedSuiteExecutions() {
        return passedSuiteExecutions;
    }

    public void setPassedSuiteExecutions(long passedSuiteExecutions) {
        this.passedSuiteExecutions = passedSuiteExecutions;
    }

    public long getFailedSuiteExecutions() {
        return failedSuiteExecutions;
    }

    public void setFailedSuiteExecutions(long failedSuiteExecutions) {
        this.failedSuiteExecutions = failedSuiteExecutions;
    }

    public Double getSuitePassRate() {
        return suitePassRate;
    }

    public void setSuitePassRate(Double suitePassRate) {
        this.suitePassRate = suitePassRate;
    }

    public long getAverageSuiteDurationMs() {
        return averageSuiteDurationMs;
    }

    public void setAverageSuiteDurationMs(long averageSuiteDurationMs) {
        this.averageSuiteDurationMs = averageSuiteDurationMs;
    }

    public PeriodComparison getPeriodComparison() {
        return periodComparison;
    }

    public void setPeriodComparison(PeriodComparison periodComparison) {
        this.periodComparison = periodComparison;
    }

    public List<OutcomeDistributionItem> getOutcomeDistribution() {
        return outcomeDistribution;
    }

    public void setOutcomeDistribution(List<OutcomeDistributionItem> outcomeDistribution) {
        this.outcomeDistribution = outcomeDistribution;
    }

    public List<TimeSeriesBucket> getTimeSeries() {
        return timeSeries;
    }

    public void setTimeSeries(List<TimeSeriesBucket> timeSeries) {
        this.timeSeries = timeSeries;
    }

    public DurationMetrics getDurationMetrics() {
        return durationMetrics;
    }

    public void setDurationMetrics(DurationMetrics durationMetrics) {
        this.durationMetrics = durationMetrics;
    }

    public List<SlowestTestCaseItem> getSlowestTestCases() {
        return slowestTestCases;
    }

    public void setSlowestTestCases(List<SlowestTestCaseItem> slowestTestCases) {
        this.slowestTestCases = slowestTestCases;
    }

    public List<FailureProneTestCaseItem> getFailureProneTestCases() {
        return failureProneTestCases;
    }

    public void setFailureProneTestCases(List<FailureProneTestCaseItem> failureProneTestCases) {
        this.failureProneTestCases = failureProneTestCases;
    }

    public List<RecentExecutionItem> getRecentExecutions() {
        return recentExecutions;
    }

    public void setRecentExecutions(List<RecentExecutionItem> recentExecutions) {
        this.recentExecutions = recentExecutions;
    }
}

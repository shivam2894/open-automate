package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class EntityHistoricalAnalyticsResponse {

    private String entityId;
    private String entityName;
    private String entityType; // "TEST_CASE" or "TEST_SUITE"
    private String timeRange;
    private Instant periodStart;
    private Instant periodEnd;

    private long totalExecutions;
    private long passedCount;
    private long failedCount;
    private long errorCount;
    private long cancelledCount;
    private Double passRate;
    private long averageDurationMs;

    private String mostRecentResult;
    private Instant lastSuccessfulExecutionAt;
    private Instant mostRecentFailureAt;

    private List<TimeSeriesBucket> timeSeries = new ArrayList<>();
    private List<RecentExecutionItem> recentExecutions = new ArrayList<>();

    public EntityHistoricalAnalyticsResponse() {
    }

    public String getEntityId() {
        return entityId;
    }

    public void setEntityId(String entityId) {
        this.entityId = entityId;
    }

    public String getEntityName() {
        return entityName;
    }

    public void setEntityName(String entityName) {
        this.entityName = entityName;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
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

    public long getPassedCount() {
        return passedCount;
    }

    public void setPassedCount(long passedCount) {
        this.passedCount = passedCount;
    }

    public long getFailedCount() {
        return failedCount;
    }

    public void setFailedCount(long failedCount) {
        this.failedCount = failedCount;
    }

    public long getErrorCount() {
        return errorCount;
    }

    public void setErrorCount(long errorCount) {
        this.errorCount = errorCount;
    }

    public long getCancelledCount() {
        return cancelledCount;
    }

    public void setCancelledCount(long cancelledCount) {
        this.cancelledCount = cancelledCount;
    }

    public Double getPassRate() {
        return passRate;
    }

    public void setPassRate(Double passRate) {
        this.passRate = passRate;
    }

    public long getAverageDurationMs() {
        return averageDurationMs;
    }

    public void setAverageDurationMs(long averageDurationMs) {
        this.averageDurationMs = averageDurationMs;
    }

    public String getMostRecentResult() {
        return mostRecentResult;
    }

    public void setMostRecentResult(String mostRecentResult) {
        this.mostRecentResult = mostRecentResult;
    }

    public Instant getLastSuccessfulExecutionAt() {
        return lastSuccessfulExecutionAt;
    }

    public void setLastSuccessfulExecutionAt(Instant lastSuccessfulExecutionAt) {
        this.lastSuccessfulExecutionAt = lastSuccessfulExecutionAt;
    }

    public Instant getMostRecentFailureAt() {
        return mostRecentFailureAt;
    }

    public void setMostRecentFailureAt(Instant mostRecentFailureAt) {
        this.mostRecentFailureAt = mostRecentFailureAt;
    }

    public List<TimeSeriesBucket> getTimeSeries() {
        return timeSeries;
    }

    public void setTimeSeries(List<TimeSeriesBucket> timeSeries) {
        this.timeSeries = timeSeries;
    }

    public List<RecentExecutionItem> getRecentExecutions() {
        return recentExecutions;
    }

    public void setRecentExecutions(List<RecentExecutionItem> recentExecutions) {
        this.recentExecutions = recentExecutions;
    }
}

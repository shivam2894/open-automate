package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class PeriodComparison {

    private boolean hasPreviousPeriod;
    private Double passRateDelta; // percentage points: current - previous
    private Double failedExecutionsDeltaPercent; // % change: (current - previous) / previous * 100
    private Double averageDurationDeltaPercent; // % change: (current - previous) / previous * 100
    private Double totalExecutionsDeltaPercent; // % change: (current - previous) / previous * 100

    public PeriodComparison() {
    }

    public boolean isHasPreviousPeriod() {
        return hasPreviousPeriod;
    }

    public void setHasPreviousPeriod(boolean hasPreviousPeriod) {
        this.hasPreviousPeriod = hasPreviousPeriod;
    }

    public Double getPassRateDelta() {
        return passRateDelta;
    }

    public void setPassRateDelta(Double passRateDelta) {
        this.passRateDelta = passRateDelta;
    }

    public Double getFailedExecutionsDeltaPercent() {
        return failedExecutionsDeltaPercent;
    }

    public void setFailedExecutionsDeltaPercent(Double failedExecutionsDeltaPercent) {
        this.failedExecutionsDeltaPercent = failedExecutionsDeltaPercent;
    }

    public Double getAverageDurationDeltaPercent() {
        return averageDurationDeltaPercent;
    }

    public void setAverageDurationDeltaPercent(Double averageDurationDeltaPercent) {
        this.averageDurationDeltaPercent = averageDurationDeltaPercent;
    }

    public Double getTotalExecutionsDeltaPercent() {
        return totalExecutionsDeltaPercent;
    }

    public void setTotalExecutionsDeltaPercent(Double totalExecutionsDeltaPercent) {
        this.totalExecutionsDeltaPercent = totalExecutionsDeltaPercent;
    }
}

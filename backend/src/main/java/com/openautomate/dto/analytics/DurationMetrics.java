package com.openautomate.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DurationMetrics {

    private long averageDurationMs;
    private long medianDurationMs;
    private long p90DurationMs;
    private long minDurationMs;
    private long maxDurationMs;
    private long sampleCount;

    public DurationMetrics() {
    }

    public long getAverageDurationMs() {
        return averageDurationMs;
    }

    public void setAverageDurationMs(long averageDurationMs) {
        this.averageDurationMs = averageDurationMs;
    }

    public long getMedianDurationMs() {
        return medianDurationMs;
    }

    public void setMedianDurationMs(long medianDurationMs) {
        this.medianDurationMs = medianDurationMs;
    }

    public long getP90DurationMs() {
        return p90DurationMs;
    }

    public void setP90DurationMs(long p90DurationMs) {
        this.p90DurationMs = p90DurationMs;
    }

    public long getMinDurationMs() {
        return minDurationMs;
    }

    public void setMinDurationMs(long minDurationMs) {
        this.minDurationMs = minDurationMs;
    }

    public long getMaxDurationMs() {
        return maxDurationMs;
    }

    public void setMaxDurationMs(long maxDurationMs) {
        this.maxDurationMs = maxDurationMs;
    }

    public long getSampleCount() {
        return sampleCount;
    }

    public void setSampleCount(long sampleCount) {
        this.sampleCount = sampleCount;
    }
}

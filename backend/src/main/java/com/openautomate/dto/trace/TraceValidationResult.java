package com.openautomate.dto.trace;

import java.util.Map;

public class TraceValidationResult {
    private boolean valid;
    private String errorMessage;
    private String browserName;
    private String browserVersion;
    private Long durationMs;
    private int entryCount;
    private long uncompressedSizeBytes;
    private Map<String, Object> details;

    public TraceValidationResult() {
    }

    public static TraceValidationResult success(String browserName, String browserVersion, Long durationMs, int entryCount, long uncompressedSizeBytes, Map<String, Object> details) {
        TraceValidationResult res = new TraceValidationResult();
        res.valid = true;
        res.browserName = browserName;
        res.browserVersion = browserVersion;
        res.durationMs = durationMs;
        res.entryCount = entryCount;
        res.uncompressedSizeBytes = uncompressedSizeBytes;
        res.details = details;
        return res;
    }

    public static TraceValidationResult failure(String errorMessage) {
        TraceValidationResult res = new TraceValidationResult();
        res.valid = false;
        res.errorMessage = errorMessage;
        return res;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getBrowserName() {
        return browserName;
    }

    public void setBrowserName(String browserName) {
        this.browserName = browserName;
    }

    public String getBrowserVersion() {
        return browserVersion;
    }

    public void setBrowserVersion(String browserVersion) {
        this.browserVersion = browserVersion;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
    }

    public int getEntryCount() {
        return entryCount;
    }

    public void setEntryCount(int entryCount) {
        this.entryCount = entryCount;
    }

    public long getUncompressedSizeBytes() {
        return uncompressedSizeBytes;
    }

    public void setUncompressedSizeBytes(long uncompressedSizeBytes) {
        this.uncompressedSizeBytes = uncompressedSizeBytes;
    }

    public Map<String, Object> getDetails() {
        return details;
    }

    public void setDetails(Map<String, Object> details) {
        this.details = details;
    }
}

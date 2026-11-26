package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Policy configuration for {@link RetryNode} (reserved AST contract for Phase 6).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RetryPolicy {

    private int maxAttempts = 2;
    private long backoffMs = 500L;
    private boolean exponentialBackoff;
    private List<String> retryOnReasons = new ArrayList<>();

    public RetryPolicy() {
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public long getBackoffMs() {
        return backoffMs;
    }

    public void setBackoffMs(long backoffMs) {
        this.backoffMs = backoffMs;
    }

    public boolean isExponentialBackoff() {
        return exponentialBackoff;
    }

    public void setExponentialBackoff(boolean exponentialBackoff) {
        this.exponentialBackoff = exponentialBackoff;
    }

    public List<String> getRetryOnReasons() {
        return retryOnReasons != null ? retryOnReasons : new ArrayList<>();
    }

    public void setRetryOnReasons(List<String> retryOnReasons) {
        this.retryOnReasons = retryOnReasons != null ? new ArrayList<>(retryOnReasons) : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RetryPolicy that)) return false;
        return maxAttempts == that.maxAttempts
                && backoffMs == that.backoffMs
                && exponentialBackoff == that.exponentialBackoff
                && Objects.equals(retryOnReasons, that.retryOnReasons);
    }

    @Override
    public int hashCode() {
        return Objects.hash(maxAttempts, backoffMs, exponentialBackoff, retryOnReasons);
    }
}

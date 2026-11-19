package com.openautomate.service.execution.wait;

/**
 * Encapsulates the verified outcome of a wait condition evaluation.
 */
public class WaitResult {

    private final boolean satisfied;
    private final long elapsedDurationMs;
    private final WaitFailureReason failureReason;
    private final String diagnostic;
    private final Object expectedValue;
    private final Object actualValue;
    private final String framePath;

    private WaitResult(boolean satisfied, long elapsedDurationMs, WaitFailureReason failureReason,
                       String diagnostic, Object expectedValue, Object actualValue, String framePath) {
        this.satisfied = satisfied;
        this.elapsedDurationMs = elapsedDurationMs;
        this.failureReason = failureReason;
        this.diagnostic = diagnostic;
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
        this.framePath = framePath;
    }

    public static WaitResult satisfied(long elapsedDurationMs, String diagnostic) {
        return new WaitResult(true, elapsedDurationMs, null, diagnostic, null, null, null);
    }

    public static WaitResult satisfied(long elapsedDurationMs, String diagnostic, Object actualValue) {
        return new WaitResult(true, elapsedDurationMs, null, diagnostic, null, actualValue, null);
    }

    public static WaitResult failed(long elapsedDurationMs, WaitFailureReason failureReason,
                                    String diagnostic, Object expectedValue, Object actualValue, String framePath) {
        return new WaitResult(false, elapsedDurationMs, failureReason, diagnostic, expectedValue, actualValue, framePath);
    }

    public boolean isSatisfied() {
        return satisfied;
    }

    public long getElapsedDurationMs() {
        return elapsedDurationMs;
    }

    public WaitFailureReason getFailureReason() {
        return failureReason;
    }

    public String getDiagnostic() {
        return diagnostic;
    }

    public Object getExpectedValue() {
        return expectedValue;
    }

    public Object getActualValue() {
        return actualValue;
    }

    public String getFramePath() {
        return framePath;
    }
}

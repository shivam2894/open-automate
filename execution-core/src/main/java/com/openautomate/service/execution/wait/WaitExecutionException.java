package com.openautomate.service.execution.wait;

/**
 * Canonical runtime exception thrown when a Phase 6 wait action fails or times out.
 */
public class WaitExecutionException extends RuntimeException {

    private final WaitFailureReason reason;
    private final String diagnosticCode;
    private final long elapsedDurationMs;
    private final Object expectedValue;
    private final Object actualValue;
    private final String framePath;

    public WaitExecutionException(WaitFailureReason reason, String message) {
        this(reason, message, 0L, null, null, null, null);
    }

    public WaitExecutionException(WaitFailureReason reason, String message, Throwable cause) {
        this(reason, message, 0L, null, null, null, cause);
    }

    public WaitExecutionException(WaitFailureReason reason, String message, long elapsedDurationMs,
                                  Object expectedValue, Object actualValue, String framePath) {
        this(reason, message, elapsedDurationMs, expectedValue, actualValue, framePath, null);
    }

    public WaitExecutionException(WaitFailureReason reason, String message, long elapsedDurationMs,
                                  Object expectedValue, Object actualValue, String framePath, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.diagnosticCode = "[" + (reason != null ? reason.name() : "WAIT_UNKNOWN") + "]";
        this.elapsedDurationMs = elapsedDurationMs;
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
        this.framePath = framePath;
    }

    public WaitFailureReason getReason() {
        return reason;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public long getElapsedDurationMs() {
        return elapsedDurationMs;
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

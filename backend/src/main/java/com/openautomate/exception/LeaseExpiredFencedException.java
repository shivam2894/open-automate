package com.openautomate.exception;

/**
 * Thrown when a worker attempt to execute or commit results is rejected because
 * its execution lease has expired under Policy A (claim_expires_at < clock_timestamp()).
 */
public class LeaseExpiredFencedException extends OpenAutomateException {

    private final String executionId;

    public LeaseExpiredFencedException(String executionId) {
        super(String.format("Execution lease expired for execution '%s' under Policy A.", executionId));
        this.executionId = executionId;
    }

    public LeaseExpiredFencedException(String message, Throwable cause) {
        super(message, cause);
        this.executionId = null;
    }

    public String getExecutionId() {
        return executionId;
    }
}


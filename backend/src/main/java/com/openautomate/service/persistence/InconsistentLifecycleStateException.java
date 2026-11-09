package com.openautomate.service.persistence;

/**
 * Thrown when an outbox, DLQ, or execution lifecycle state transition detects
 * inconsistent record counts or violated prerequisite states during atomic CTE execution.
 */
public class InconsistentLifecycleStateException extends RuntimeException {

    public InconsistentLifecycleStateException(String message) {
        super(message);
    }

    public InconsistentLifecycleStateException(String message, Throwable cause) {
        super(message, cause);
    }
}


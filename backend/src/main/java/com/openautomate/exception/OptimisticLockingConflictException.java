package com.openautomate.exception;

/**
 * Thrown when an update or delete operation fails an optimistic locking check
 * due to an ETag / If-Match mismatch, indicating the resource was modified concurrently.
 */
public class OptimisticLockingConflictException extends OpenAutomateException {

    private final String expectedRevision;
    private final String currentRevision;

    public OptimisticLockingConflictException(String message) {
        super(message);
        this.expectedRevision = null;
        this.currentRevision = null;
    }

    public OptimisticLockingConflictException(String message, String expectedRevision, String currentRevision) {
        super(message);
        this.expectedRevision = expectedRevision;
        this.currentRevision = currentRevision;
    }

    public String getExpectedRevision() {
        return expectedRevision;
    }

    public String getCurrentRevision() {
        return currentRevision;
    }
}

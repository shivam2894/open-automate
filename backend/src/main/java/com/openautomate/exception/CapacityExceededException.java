package com.openautomate.exception;

/**
 * Thrown when execution cannot proceed because global or per-project worker capacity
 * is saturated and permit acquisition times out.
 */
public class CapacityExceededException extends OpenAutomateException {

    public CapacityExceededException(String message) {
        super(message);
    }

    public CapacityExceededException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.openautomate.service.execution.assertion;

/**
 * Thrown when an assertion is cancelled before or during evaluation.
 */
public class AssertionCancellationException extends RuntimeException {

    public AssertionCancellationException(String message) {
        super(message);
    }

    public AssertionCancellationException(String message, Throwable cause) {
        super(message, cause);
    }
}

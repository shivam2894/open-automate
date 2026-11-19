package com.openautomate.service.execution;

/**
 * Exception thrown when a browser dialog interaction fails (e.g. timeout, mismatch, cancellation).
 */
public class DialogExecutionException extends RuntimeException {

    private final String errorCategory;

    public DialogExecutionException(String errorCategory, String message) {
        super(message);
        this.errorCategory = errorCategory;
    }

    public DialogExecutionException(String errorCategory, String message, Throwable cause) {
        super(message, cause);
        this.errorCategory = errorCategory;
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}

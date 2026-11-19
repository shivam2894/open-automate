package com.openautomate.service.execution;

/**
 * Exception thrown when a file download operation or verification fails.
 */
public class DownloadExecutionException extends RuntimeException {

    private final String errorCategory;

    public DownloadExecutionException(String errorCategory, String message) {
        super(message);
        this.errorCategory = errorCategory;
    }

    public DownloadExecutionException(String errorCategory, String message, Throwable cause) {
        super(message, cause);
        this.errorCategory = errorCategory;
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}

package com.openautomate.exception;

/**
 * Thrown when an error occurs during Web Recorder session management or step processing.
 */
public class WebRecorderException extends RuntimeException {
    public WebRecorderException(String message) {
        super(message);
    }

    public WebRecorderException(String message, Throwable cause) {
        super(message, cause);
    }
}

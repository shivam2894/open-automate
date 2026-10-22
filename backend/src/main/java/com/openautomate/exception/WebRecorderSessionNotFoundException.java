package com.openautomate.exception;

/**
 * Thrown when a requested Web Recorder session is not found or has expired.
 */
public class WebRecorderSessionNotFoundException extends RuntimeException {
    public WebRecorderSessionNotFoundException(String sessionId) {
        super("Web Recorder session not found or has expired: " + sessionId);
    }
}

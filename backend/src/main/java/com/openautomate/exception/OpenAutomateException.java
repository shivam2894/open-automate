package com.openautomate.exception;

public class OpenAutomateException extends RuntimeException {

    public OpenAutomateException(String message) {
        super(message);
    }

    public OpenAutomateException(String message, Throwable cause) {
        super(message, cause);
    }
}

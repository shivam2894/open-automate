package com.openautomate.exception;

public class WebSpyException extends RuntimeException {

    public WebSpyException(String message) {
        super(message);
    }

    public WebSpyException(String message, Throwable cause) {
        super(message, cause);
    }
}

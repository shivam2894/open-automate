package com.openautomate.exception;

public class FilesystemOperationException extends OpenAutomateException {

    public FilesystemOperationException(String message) {
        super(message);
    }

    public FilesystemOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}

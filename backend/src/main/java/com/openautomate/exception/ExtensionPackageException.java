package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when the browser extension ZIP distribution artifact is invalid, corrupt, or unreadable.
 */
@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class ExtensionPackageException extends RuntimeException {

    public ExtensionPackageException(String message) {
        super(message);
    }

    public ExtensionPackageException(String message, Throwable cause) {
        super(message, cause);
    }
}


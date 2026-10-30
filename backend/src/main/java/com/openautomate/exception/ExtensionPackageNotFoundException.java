package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when the browser extension ZIP distribution artifact cannot be found.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ExtensionPackageNotFoundException extends RuntimeException {

    public ExtensionPackageNotFoundException(String message) {
        super(message);
    }

    public ExtensionPackageNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}


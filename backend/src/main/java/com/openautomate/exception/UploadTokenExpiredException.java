package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.FORBIDDEN)
public class UploadTokenExpiredException extends RuntimeException {

    public UploadTokenExpiredException(String message) {
        super(message);
    }

    public UploadTokenExpiredException(String message, Throwable cause) {
        super(message, cause);
    }
}


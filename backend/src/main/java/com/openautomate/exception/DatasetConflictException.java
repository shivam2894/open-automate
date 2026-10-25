package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class DatasetConflictException extends RuntimeException {
    public DatasetConflictException(String message) {
        super(message);
    }
}

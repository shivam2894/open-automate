package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class DatasetValidationException extends RuntimeException {
    public DatasetValidationException(String message) {
        super(message);
    }
}

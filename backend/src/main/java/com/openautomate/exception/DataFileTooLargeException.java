package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class DataFileTooLargeException extends RuntimeException {
    public DataFileTooLargeException(String message) {
        super(message);
    }
}

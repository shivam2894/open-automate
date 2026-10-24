package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class DataRowLimitExceededException extends RuntimeException {
    public DataRowLimitExceededException(String message) {
        super(message);
    }
}

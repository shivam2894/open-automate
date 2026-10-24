package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class DatasetParseException extends RuntimeException {
    public DatasetParseException(String message) {
        super(message);
    }

    public DatasetParseException(String message, Throwable cause) {
        super(message, cause);
    }
}

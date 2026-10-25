package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class TraceNotFoundException extends RuntimeException {
    public TraceNotFoundException(String message) {
        super(message);
    }

    public TraceNotFoundException(String projectId, String traceId) {
        super("Trace '" + traceId + "' not found in project '" + projectId + "'");
    }
}

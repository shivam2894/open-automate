package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when the authoritative PostgreSQL database clock or lease-validation query
 * is unavailable, throws an exception, or returns null.
 *
 * <p>Under Policy A, PostgreSQL is the sole authoritative clock for execution lease decisions.
 * When the database clock cannot be queried, lease-critical operations must fail closed.
 * This exception maps to HTTP 503 Service Unavailable, distinguishing infrastructure/database
 * failures from ordinary stale-worker conflicts (HTTP 409).</p>
 */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class DatabaseClockUnavailableException extends OpenAutomateException {

    public DatabaseClockUnavailableException(String message) {
        super(message);
    }

    public DatabaseClockUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}


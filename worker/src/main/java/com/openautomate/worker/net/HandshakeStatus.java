package com.openautomate.worker.net;

/**
 * Categorized status outcome of a Worker-to-Control-Plane handshake attempt.
 */
public enum HandshakeStatus {
    /**
     * Handshake succeeded with HTTP 200 and valid JSON payload.
     */
    SUCCESS,

    /**
     * Permanent failure: Invalid or expired bootstrap token (HTTP 401).
     */
    UNAUTHORIZED,

    /**
     * Permanent failure: Grid subsystem disabled or access forbidden (HTTP 403).
     */
    FORBIDDEN,

    /**
     * Permanent failure: Handshake endpoint not found or incorrect URL path (HTTP 404).
     */
    NOT_FOUND,

    /**
     * Transient failure: Control plane internal server error (HTTP 500-599).
     */
    SERVER_ERROR,

    /**
     * Transient failure: Network unreachable, DNS resolution failed, or connection refused.
     */
    CONNECTION_FAILED,

    /**
     * Transient failure: Network connection or socket read timed out.
     */
    TIMEOUT,

    /**
     * TLS failure: Certificate validation failed or SSL handshake error.
     */
    TLS_ERROR,

    /**
     * Permanent configuration error: Missing bootstrap token or malformed URL.
     */
    INVALID_CONFIG,

    /**
     * Unexpected response status or unparseable body.
     */
    UNEXPECTED_RESPONSE;

    /**
     * Determines whether this error status is considered transient and eligible for retry.
     */
    public boolean isTransient() {
        return this == SERVER_ERROR || this == CONNECTION_FAILED || this == TIMEOUT;
    }
}


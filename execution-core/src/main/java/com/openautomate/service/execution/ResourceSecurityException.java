package com.openautomate.service.execution;

/**
 * Thrown when a file path or project resource access violates security boundaries,
 * including path traversal attempts, symlink escapes, unauthorized cross-project access,
 * or absolute path specifications.
 */
public class ResourceSecurityException extends RuntimeException {

    private final String attemptedPath;
    private final String securityReason;

    public ResourceSecurityException(String message) {
        super(message);
        this.attemptedPath = null;
        this.securityReason = message;
    }

    public ResourceSecurityException(String message, String attemptedPath, String securityReason) {
        super(message);
        this.attemptedPath = attemptedPath;
        this.securityReason = securityReason;
    }

    public String getAttemptedPath() {
        return attemptedPath;
    }

    public String getSecurityReason() {
        return securityReason;
    }
}

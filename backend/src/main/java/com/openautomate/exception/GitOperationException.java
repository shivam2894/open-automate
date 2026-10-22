package com.openautomate.exception;

/**
 * Thrown when an internal JGit operation fails (e.g. repository initialization,
 * tree walk traversal, commit creation, or index resolution).
 */
public class GitOperationException extends OpenAutomateException {

    public GitOperationException(String message) {
        super(message);
    }

    public GitOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.openautomate.exception;

/**
 * Thrown when a Git operation cannot proceed due to an expected state conflict,
 * such as a dirty working tree preventing checkout, local branch name collisions,
 * checkout file collisions, or deleting protected/current branches.
 * Maps to HTTP 409 Conflict.
 */
public class GitConflictException extends GitOperationException {

    public GitConflictException(String message) {
        super(message);
    }

    public GitConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}

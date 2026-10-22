package com.openautomate.exception;

/**
 * Thrown when a user-supplied Git revision (SHA, branch name, or tag) cannot be resolved
 * in the project repository. Maps to HTTP 400 Bad Request.
 */
public class InvalidGitRevisionException extends RuntimeException {

    private final String revision;

    public InvalidGitRevisionException(String revision) {
        super(String.format("Cannot resolve Git revision '%s'. Ensure the specified commit SHA, branch, or tag exists.", revision));
        this.revision = revision;
    }

    public String getRevision() {
        return revision;
    }
}

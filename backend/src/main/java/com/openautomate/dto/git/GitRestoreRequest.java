package com.openautomate.dto.git;

/**
 * Request payload for restoring project definitions to a historical Git commit.
 */
public class GitRestoreRequest {

    private String commitMessage;

    public GitRestoreRequest() {}

    public GitRestoreRequest(String commitMessage) {
        this.commitMessage = commitMessage;
    }

    public String getCommitMessage() {
        return commitMessage;
    }

    public void setCommitMessage(String commitMessage) {
        this.commitMessage = commitMessage;
    }
}

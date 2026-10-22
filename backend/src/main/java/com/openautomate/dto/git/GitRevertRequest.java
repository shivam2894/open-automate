package com.openautomate.dto.git;

/**
 * Request payload for reverting a historical Git commit.
 */
public class GitRevertRequest {

    private String commitMessage;

    public GitRevertRequest() {}

    public GitRevertRequest(String commitMessage) {
        this.commitMessage = commitMessage;
    }

    public String getCommitMessage() {
        return commitMessage;
    }

    public void setCommitMessage(String commitMessage) {
        this.commitMessage = commitMessage;
    }
}

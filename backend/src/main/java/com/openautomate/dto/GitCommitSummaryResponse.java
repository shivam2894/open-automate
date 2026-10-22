package com.openautomate.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitCommitSummaryResponse {

    private String sha;
    private String shortMessage;
    private String fullMessage;
    private String authorName;
    private String authorEmail;
    private String committedAt;

    public GitCommitSummaryResponse() {
    }

    public GitCommitSummaryResponse(String sha, String shortMessage, String fullMessage,
                                    String authorName, String authorEmail, String committedAt) {
        this.sha = sha;
        this.shortMessage = shortMessage;
        this.fullMessage = fullMessage;
        this.authorName = authorName;
        this.authorEmail = authorEmail;
        this.committedAt = committedAt;
    }

    public String getSha() {
        return sha;
    }

    public String getCommitSha() {
        return sha;
    }

    public void setSha(String sha) {
        this.sha = sha;
    }

    public void setCommitSha(String sha) {
        this.sha = sha;
    }

    public String getShortMessage() {
        return shortMessage;
    }

    public void setShortMessage(String shortMessage) {
        this.shortMessage = shortMessage;
    }

    public String getFullMessage() {
        return fullMessage;
    }

    public void setFullMessage(String fullMessage) {
        this.fullMessage = fullMessage;
    }

    public String getAuthorName() {
        return authorName;
    }

    public void setAuthorName(String authorName) {
        this.authorName = authorName;
    }

    public String getAuthorEmail() {
        return authorEmail;
    }

    public void setAuthorEmail(String authorEmail) {
        this.authorEmail = authorEmail;
    }

    public String getCommittedAt() {
        return committedAt;
    }

    public void setCommittedAt(String committedAt) {
        this.committedAt = committedAt;
    }
}

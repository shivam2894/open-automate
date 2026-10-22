package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitCommitDetailResponse {

    private String sha;
    private String shortMessage;
    private String fullMessage;
    private String authorName;
    private String authorEmail;
    private String committedAt;
    private List<String> parentShas = new ArrayList<>();
    private List<GitDiffEntryDto> changedFiles = new ArrayList<>();

    public GitCommitDetailResponse() {
    }

    public GitCommitDetailResponse(String sha, String shortMessage, String fullMessage,
                                   String authorName, String authorEmail, String committedAt,
                                   List<String> parentShas, List<GitDiffEntryDto> changedFiles) {
        this.sha = sha;
        this.shortMessage = shortMessage;
        this.fullMessage = fullMessage;
        this.authorName = authorName;
        this.authorEmail = authorEmail;
        this.committedAt = committedAt;
        this.parentShas = parentShas != null ? parentShas : new ArrayList<>();
        this.changedFiles = changedFiles != null ? changedFiles : new ArrayList<>();
    }

    public String getSha() {
        return sha;
    }

    public void setSha(String sha) {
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

    public List<String> getParentShas() {
        return parentShas;
    }

    public void setParentShas(List<String> parentShas) {
        this.parentShas = parentShas;
    }

    public List<GitDiffEntryDto> getChangedFiles() {
        return changedFiles;
    }

    public void setChangedFiles(List<GitDiffEntryDto> changedFiles) {
        this.changedFiles = changedFiles;
    }
}

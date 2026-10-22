package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitPullResponse {

    public enum PullStatus {
        FAST_FORWARD,
        ALREADY_UP_TO_DATE,
        MERGED,
        CONFLICT,
        ERROR
    }

    private boolean success;
    private PullStatus status;
    private String statusText;
    private String message;
    private String headCommitSha;
    private List<String> updatedFiles = new ArrayList<>();
    private List<String> conflictingFiles = new ArrayList<>();

    public GitPullResponse() {
    }

    public GitPullResponse(PullStatus status, String message, String headCommitSha) {
        this.status = status;
        this.statusText = status != null ? status.name() : null;
        this.success = status != PullStatus.CONFLICT && status != PullStatus.ERROR;
        this.message = message;
        this.headCommitSha = headCommitSha;
    }

    public GitPullResponse(boolean success, String statusText, String message, List<String> conflictingFiles, String headCommitSha) {
        this.success = success;
        this.statusText = statusText;
        this.message = message;
        this.conflictingFiles = conflictingFiles != null ? conflictingFiles : new ArrayList<>();
        this.headCommitSha = headCommitSha;
        try {
            this.status = PullStatus.valueOf(statusText);
        } catch (Exception ignored) {
            this.status = success ? PullStatus.MERGED : PullStatus.ERROR;
        }
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public PullStatus getStatus() {
        return status;
    }

    public void setStatus(PullStatus status) {
        this.status = status;
        this.statusText = status != null ? status.name() : null;
    }

    public String getStatusText() {
        return statusText != null ? statusText : (status != null ? status.name() : null);
    }

    public void setStatusText(String statusText) {
        this.statusText = statusText;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getHeadCommitSha() {
        return headCommitSha;
    }

    public void setHeadCommitSha(String headCommitSha) {
        this.headCommitSha = headCommitSha;
    }

    public List<String> getUpdatedFiles() {
        return updatedFiles;
    }

    public void setUpdatedFiles(List<String> updatedFiles) {
        this.updatedFiles = updatedFiles;
    }

    public List<String> getConflictingFiles() {
        return conflictingFiles;
    }

    public void setConflictingFiles(List<String> conflictingFiles) {
        this.conflictingFiles = conflictingFiles;
    }
}

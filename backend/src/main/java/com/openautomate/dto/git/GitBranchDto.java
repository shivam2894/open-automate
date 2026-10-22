package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitBranchDto {

    private String name;
    private String refName;
    private boolean isCurrent;
    private boolean isRemote;
    private String commitSha;
    private String commitMessage;
    private String commitAuthor;
    private String committedAt;
    private String upstreamBranch;

    public GitBranchDto() {
    }

    public GitBranchDto(String name, boolean isCurrent, boolean isRemote, String commitSha) {
        this.name = name;
        this.refName = name;
        this.isCurrent = isCurrent;
        this.isRemote = isRemote;
        this.commitSha = commitSha;
    }

    public GitBranchDto(String name, String refName, boolean isCurrent, boolean isRemote,
                        String commitSha, String commitMessage, String commitAuthor, String committedAt) {
        this.name = name;
        this.refName = refName;
        this.isCurrent = isCurrent;
        this.isRemote = isRemote;
        this.commitSha = commitSha;
        this.commitMessage = commitMessage;
        this.commitAuthor = commitAuthor;
        this.committedAt = committedAt;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRefName() {
        return refName;
    }

    public void setRefName(String refName) {
        this.refName = refName;
    }

    public boolean isCurrent() {
        return isCurrent;
    }

    public void setCurrent(boolean current) {
        isCurrent = current;
    }

    public boolean isRemote() {
        return isRemote;
    }

    public void setRemote(boolean remote) {
        isRemote = remote;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public void setCommitSha(String commitSha) {
        this.commitSha = commitSha;
    }

    public String getCommitMessage() {
        return commitMessage;
    }

    public void setCommitMessage(String commitMessage) {
        this.commitMessage = commitMessage;
    }

    public String getCommitAuthor() {
        return commitAuthor;
    }

    public void setCommitAuthor(String commitAuthor) {
        this.commitAuthor = commitAuthor;
    }

    public String getCommittedAt() {
        return committedAt;
    }

    public void setCommittedAt(String committedAt) {
        this.committedAt = committedAt;
    }

    public String getUpstreamBranch() {
        return upstreamBranch;
    }

    public void setUpstreamBranch(String upstreamBranch) {
        this.upstreamBranch = upstreamBranch;
    }
}

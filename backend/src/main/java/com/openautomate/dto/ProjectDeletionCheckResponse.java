package com.openautomate.dto;

import java.util.ArrayList;
import java.util.List;

public class ProjectDeletionCheckResponse {

    private String projectId;
    private String projectName;
    private String projectPath;
    private boolean gitRepo;
    private boolean hasUncommittedChanges;
    private List<String> uncommittedFiles = new ArrayList<>();
    private boolean hasUnpushedCommits;
    private int unpushedCommitCount;
    private String branch;
    private String upstreamBranch;
    private String pushStatus; // PUSHED, UNPUSHED, NO_UPSTREAM, NO_REMOTE, UNREACHABLE_REMOTE, DIVERGED, NOT_GIT, EMPTY_REPO
    private String remoteUrl;
    private List<String> unpushedCommitSummary = new ArrayList<>();
    private boolean canPush;

    public ProjectDeletionCheckResponse() {
    }

    public ProjectDeletionCheckResponse(String projectId, String projectName, String projectPath,
                                        boolean gitRepo, boolean hasUncommittedChanges, List<String> uncommittedFiles,
                                        boolean hasUnpushedCommits, int unpushedCommitCount, String branch,
                                        String upstreamBranch, String pushStatus, String remoteUrl,
                                        List<String> unpushedCommitSummary, boolean canPush) {
        this.projectId = projectId;
        this.projectName = projectName;
        this.projectPath = projectPath;
        this.gitRepo = gitRepo;
        this.hasUncommittedChanges = hasUncommittedChanges;
        this.uncommittedFiles = uncommittedFiles != null ? uncommittedFiles : new ArrayList<>();
        this.hasUnpushedCommits = hasUnpushedCommits;
        this.unpushedCommitCount = unpushedCommitCount;
        this.branch = branch;
        this.upstreamBranch = upstreamBranch;
        this.pushStatus = pushStatus;
        this.remoteUrl = remoteUrl;
        this.unpushedCommitSummary = unpushedCommitSummary != null ? unpushedCommitSummary : new ArrayList<>();
        this.canPush = canPush;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getProjectPath() {
        return projectPath;
    }

    public void setProjectPath(String projectPath) {
        this.projectPath = projectPath;
    }

    public boolean isGitRepo() {
        return gitRepo;
    }

    public void setGitRepo(boolean gitRepo) {
        this.gitRepo = gitRepo;
    }

    public boolean isHasUncommittedChanges() {
        return hasUncommittedChanges;
    }

    public void setHasUncommittedChanges(boolean hasUncommittedChanges) {
        this.hasUncommittedChanges = hasUncommittedChanges;
    }

    public List<String> getUncommittedFiles() {
        return uncommittedFiles;
    }

    public void setUncommittedFiles(List<String> uncommittedFiles) {
        this.uncommittedFiles = uncommittedFiles;
    }

    public boolean isHasUnpushedCommits() {
        return hasUnpushedCommits;
    }

    public void setHasUnpushedCommits(boolean hasUnpushedCommits) {
        this.hasUnpushedCommits = hasUnpushedCommits;
    }

    public int getUnpushedCommitCount() {
        return unpushedCommitCount;
    }

    public void setUnpushedCommitCount(int unpushedCommitCount) {
        this.unpushedCommitCount = unpushedCommitCount;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getUpstreamBranch() {
        return upstreamBranch;
    }

    public void setUpstreamBranch(String upstreamBranch) {
        this.upstreamBranch = upstreamBranch;
    }

    public String getPushStatus() {
        return pushStatus;
    }

    public void setPushStatus(String pushStatus) {
        this.pushStatus = pushStatus;
    }

    public String getRemoteUrl() {
        return remoteUrl;
    }

    public void setRemoteUrl(String remoteUrl) {
        this.remoteUrl = remoteUrl;
    }

    public List<String> getUnpushedCommitSummary() {
        return unpushedCommitSummary;
    }

    public void setUnpushedCommitSummary(List<String> unpushedCommitSummary) {
        this.unpushedCommitSummary = unpushedCommitSummary;
    }

    public boolean isCanPush() {
        return canPush;
    }

    public void setCanPush(boolean canPush) {
        this.canPush = canPush;
    }
}

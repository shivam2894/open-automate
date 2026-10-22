package com.openautomate.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitStatusResponse {

    private boolean initialized = true;
    private String branch;
    private String upstreamBranch;
    private Integer aheadCount = 0;
    private Integer behindCount = 0;
    private String headCommitSha;
    private boolean clean;
    private List<String> modifiedFiles = new ArrayList<>();
    private List<String> untrackedFiles = new ArrayList<>();
    private List<String> stagedFiles = new ArrayList<>();
    private List<String> conflictingFiles = new ArrayList<>();
    private boolean hasConflicts;
    private int totalCommits;
    private String latestCommitMessage;
    private String latestCommitAuthor;
    private String latestCommitAt;

    public GitStatusResponse() {
    }

    public GitStatusResponse(String branch, String headCommitSha, boolean clean,
                             List<String> modifiedFiles, List<String> untrackedFiles, int totalCommits) {
        this.branch = branch;
        this.headCommitSha = headCommitSha;
        this.clean = clean;
        this.modifiedFiles = modifiedFiles != null ? modifiedFiles : new ArrayList<>();
        this.untrackedFiles = untrackedFiles != null ? untrackedFiles : new ArrayList<>();
        this.totalCommits = totalCommits;
    }

    public boolean isInitialized() {
        return initialized;
    }

    public void setInitialized(boolean initialized) {
        this.initialized = initialized;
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

    public Integer getAheadCount() {
        return aheadCount;
    }

    public void setAheadCount(Integer aheadCount) {
        this.aheadCount = aheadCount;
    }

    public Integer getBehindCount() {
        return behindCount;
    }

    public void setBehindCount(Integer behindCount) {
        this.behindCount = behindCount;
    }

    public String getHeadCommitSha() {
        return headCommitSha;
    }

    public void setHeadCommitSha(String headCommitSha) {
        this.headCommitSha = headCommitSha;
    }

    public boolean isClean() {
        return clean;
    }

    public void setClean(boolean clean) {
        this.clean = clean;
    }

    public List<String> getModifiedFiles() {
        return modifiedFiles;
    }

    public void setModifiedFiles(List<String> modifiedFiles) {
        this.modifiedFiles = modifiedFiles;
    }

    public List<String> getUntrackedFiles() {
        return untrackedFiles;
    }

    public void setUntrackedFiles(List<String> untrackedFiles) {
        this.untrackedFiles = untrackedFiles;
    }

    public List<String> getStagedFiles() {
        return stagedFiles;
    }

    public void setStagedFiles(List<String> stagedFiles) {
        this.stagedFiles = stagedFiles;
    }

    public List<String> getConflictingFiles() {
        return conflictingFiles;
    }

    public void setConflictingFiles(List<String> conflictingFiles) {
        this.conflictingFiles = conflictingFiles;
        this.hasConflicts = conflictingFiles != null && !conflictingFiles.isEmpty();
    }

    public boolean isHasConflicts() {
        return hasConflicts;
    }

    public void setHasConflicts(boolean hasConflicts) {
        this.hasConflicts = hasConflicts;
    }

    public int getTotalCommits() {
        return totalCommits;
    }

    public int getCommitCount() {
        return totalCommits;
    }

    public void setTotalCommits(int totalCommits) {
        this.totalCommits = totalCommits;
    }

    public String getLatestCommitMessage() {
        return latestCommitMessage;
    }

    public void setLatestCommitMessage(String latestCommitMessage) {
        this.latestCommitMessage = latestCommitMessage;
    }

    public String getLatestCommitAuthor() {
        return latestCommitAuthor;
    }

    public void setLatestCommitAuthor(String latestCommitAuthor) {
        this.latestCommitAuthor = latestCommitAuthor;
    }

    public String getLatestCommitAt() {
        return latestCommitAt;
    }

    public void setLatestCommitAt(String latestCommitAt) {
        this.latestCommitAt = latestCommitAt;
    }
}

package com.openautomate.dto;

public class GitHeadComparisonResult {

    /**
     * Comparison status: MATCH, DIFFER, REMOTE_UNAVAILABLE, NOT_GIT, EMPTY_REPO, UNKNOWN
     */
    private String status;
    private String localHeadSha;
    private String localHeadAbbreviated;
    private String remoteHeadSha;
    private String remoteHeadAbbreviated;
    private String message;

    public GitHeadComparisonResult() {
    }

    public GitHeadComparisonResult(String status, String localHeadSha, String localHeadAbbreviated,
                                   String remoteHeadSha, String remoteHeadAbbreviated, String message) {
        this.status = status;
        this.localHeadSha = localHeadSha;
        this.localHeadAbbreviated = localHeadAbbreviated;
        this.remoteHeadSha = remoteHeadSha;
        this.remoteHeadAbbreviated = remoteHeadAbbreviated;
        this.message = message;
    }

    public static GitHeadComparisonResult match(String sha) {
        String shortSha = (sha != null && sha.length() >= 7) ? sha.substring(0, 7) : sha;
        return new GitHeadComparisonResult("MATCH", sha, shortSha, sha, shortSha,
                "Local and remote repositories point to the same commit (" + shortSha + ").");
    }

    public static GitHeadComparisonResult differ(String localSha, String remoteSha) {
        String localShort = (localSha != null && localSha.length() >= 7) ? localSha.substring(0, 7) : localSha;
        String remoteShort = (remoteSha != null && remoteSha.length() >= 7) ? remoteSha.substring(0, 7) : remoteSha;
        return new GitHeadComparisonResult("DIFFER", localSha, localShort, remoteSha, remoteShort,
                "The existing project and the selected remote repository are at different commits. " +
                        "Reusing the existing project will keep its current local state. " +
                        "Review the differences before proceeding if you intended to use the remote version.");
    }

    public static GitHeadComparisonResult remoteUnavailable(String localSha, String reason) {
        String localShort = (localSha != null && localSha.length() >= 7) ? localSha.substring(0, 7) : localSha;
        return new GitHeadComparisonResult("REMOTE_UNAVAILABLE", localSha, localShort, null, null,
                "Remote commit comparison is unavailable: " + reason);
    }

    public static GitHeadComparisonResult notGit(String reason) {
        return new GitHeadComparisonResult("NOT_GIT", null, null, null, null, reason);
    }

    public static GitHeadComparisonResult emptyRepo(String reason) {
        return new GitHeadComparisonResult("EMPTY_REPO", null, null, null, null, reason);
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getLocalHeadSha() {
        return localHeadSha;
    }

    public void setLocalHeadSha(String localHeadSha) {
        this.localHeadSha = localHeadSha;
    }

    public String getLocalHeadAbbreviated() {
        return localHeadAbbreviated;
    }

    public void setLocalHeadAbbreviated(String localHeadAbbreviated) {
        this.localHeadAbbreviated = localHeadAbbreviated;
    }

    public String getRemoteHeadSha() {
        return remoteHeadSha;
    }

    public void setRemoteHeadSha(String remoteHeadSha) {
        this.remoteHeadSha = remoteHeadSha;
    }

    public String getRemoteHeadAbbreviated() {
        return remoteHeadAbbreviated;
    }

    public void setRemoteHeadAbbreviated(String remoteHeadAbbreviated) {
        this.remoteHeadAbbreviated = remoteHeadAbbreviated;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

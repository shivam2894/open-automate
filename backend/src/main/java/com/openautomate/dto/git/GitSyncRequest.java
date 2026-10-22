package com.openautomate.dto.git;

public class GitSyncRequest {

    private String remoteName = "origin";
    private String branch;
    private String username;
    private String password; // or personal access token
    private boolean force = false;

    public GitSyncRequest() {
    }

    public GitSyncRequest(String remoteName, String branch) {
        this.remoteName = remoteName;
        this.branch = branch;
    }

    public String getRemoteName() {
        return remoteName != null && !remoteName.isBlank() ? remoteName : "origin";
    }

    public void setRemoteName(String remoteName) {
        this.remoteName = remoteName;
    }

    public String getRemote() {
        return getRemoteName();
    }

    public void setRemote(String remote) {
        this.remoteName = remote;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getToken() {
        return password;
    }

    public void setToken(String token) {
        this.password = token;
    }

    public boolean isForce() {
        return force;
    }

    public void setForce(boolean force) {
        this.force = force;
    }

    @Override
    public String toString() {
        return "GitSyncRequest{" +
                "remoteName='" + remoteName + '\'' +
                ", branch='" + branch + '\'' +
                ", username='" + username + '\'' +
                ", password='[REDACTED]'" +
                ", force=" + force +
                '}';
    }
}

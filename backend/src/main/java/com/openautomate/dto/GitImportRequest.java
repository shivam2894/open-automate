package com.openautomate.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class GitImportRequest {

    @NotBlank(message = "Project name is required")
    @Size(min = 1, max = 64, message = "Project name must be between 1 and 64 characters")
    @Pattern(
            regexp = "^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$",
            message = "Project name must contain only alphanumeric characters, underscores, hyphens, and spaces, and cannot start with a space"
    )
    private String name;

    private String location;

    @NotBlank(message = "Remote repository URL is required")
    private String remoteUrl;

    private String branchOrTag;
    private String username;
    private String token;
    private boolean saveCredentials = false;
    private boolean reuseExisting = false;

    public GitImportRequest() {
    }

    public GitImportRequest(String name, String location, String remoteUrl, String branchOrTag, String username, String token, boolean saveCredentials) {
        this(name, location, remoteUrl, branchOrTag, username, token, saveCredentials, false);
    }

    public GitImportRequest(String name, String location, String remoteUrl, String branchOrTag, String username, String token, boolean saveCredentials, boolean reuseExisting) {
        this.name = name;
        this.location = location;
        this.remoteUrl = remoteUrl;
        this.branchOrTag = branchOrTag;
        this.username = username;
        this.token = token;
        this.saveCredentials = saveCredentials;
        this.reuseExisting = reuseExisting;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getRemoteUrl() {
        return remoteUrl;
    }

    public void setRemoteUrl(String remoteUrl) {
        this.remoteUrl = remoteUrl;
    }

    public String getBranchOrTag() {
        return branchOrTag;
    }

    public void setBranchOrTag(String branchOrTag) {
        this.branchOrTag = branchOrTag;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public boolean isSaveCredentials() {
        return saveCredentials;
    }

    public void setSaveCredentials(boolean saveCredentials) {
        this.saveCredentials = saveCredentials;
    }

    public boolean isReuseExisting() {
        return reuseExisting;
    }

    public void setReuseExisting(boolean reuseExisting) {
        this.reuseExisting = reuseExisting;
    }

    @Override
    public String toString() {
        return "GitImportRequest{" +
                "name='" + name + '\'' +
                ", remoteUrl='" + remoteUrl + '\'' +
                ", branchOrTag='" + branchOrTag + '\'' +
                ", username='" + username + '\'' +
                ", token='[REDACTED]'" +
                ", saveCredentials=" + saveCredentials +
                '}';
    }
}

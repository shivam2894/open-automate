package com.openautomate.dto;

import jakarta.validation.constraints.NotBlank;

public class InspectDestinationRequest {

    @NotBlank(message = "Project name is required")
    private String name;

    private String location;
    private String remoteUrl;
    private String branchOrTag;
    private String username;
    private String token;

    public InspectDestinationRequest() {
    }

    public InspectDestinationRequest(String name, String location, String remoteUrl, String branchOrTag, String username, String token) {
        this.name = name;
        this.location = location;
        this.remoteUrl = remoteUrl;
        this.branchOrTag = branchOrTag;
        this.username = username;
        this.token = token;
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
}

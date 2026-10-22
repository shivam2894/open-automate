package com.openautomate.dto.git;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class AddRemoteRequest {

    @NotBlank(message = "Remote name is required")
    @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "Remote name must be alphanumeric")
    private String name;

    @NotBlank(message = "Remote URL is required")
    private String url;

    public AddRemoteRequest() {
    }

    public AddRemoteRequest(String name, String url) {
        this.name = name;
        this.url = url;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }
}

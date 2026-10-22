package com.openautomate.dto;

import jakarta.validation.constraints.NotBlank;

public class RegisterExistingProjectRequest {

    @NotBlank(message = "Project path is required")
    private String path;

    private String name;
    private String description;

    public RegisterExistingProjectRequest() {
    }

    public RegisterExistingProjectRequest(String path, String name, String description) {
        this.path = path;
        this.name = name;
        this.description = description;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}

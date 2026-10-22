package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ProjectDescriptor {

    private String schemaVersion = "1.0";
    private String name;
    private String description;
    private String projectType;
    private String createdAt;

    public ProjectDescriptor() {
    }

    public ProjectDescriptor(String schemaVersion, String name, String description, String projectType, String createdAt) {
        this.schemaVersion = schemaVersion;
        this.name = name;
        this.description = description;
        this.projectType = projectType;
        this.createdAt = createdAt;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion;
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

    public String getProjectType() {
        return projectType;
    }

    public void setProjectType(String projectType) {
        this.projectType = projectType;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}

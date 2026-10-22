package com.openautomate.dto;

import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;

import java.time.Instant;

public class ProjectSummaryResponse {

    private String id;
    private String name;
    private String description;
    private ProjectType projectType;
    private String path;
    private Instant createdAt;

    public ProjectSummaryResponse() {
    }

    public ProjectSummaryResponse(String id, String name, String description, ProjectType projectType, String path, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.projectType = projectType;
        this.path = path;
        this.createdAt = createdAt;
    }

    public static ProjectSummaryResponse from(Project project) {
        return new ProjectSummaryResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getProjectType(),
                project.getPath(),
                project.getCreatedAt()
        );
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public ProjectType getProjectType() {
        return projectType;
    }

    public void setProjectType(ProjectType projectType) {
        this.projectType = projectType;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

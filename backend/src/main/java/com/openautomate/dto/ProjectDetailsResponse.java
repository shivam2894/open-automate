package com.openautomate.dto;

import com.openautomate.model.Project;
import com.openautomate.model.ProjectDescriptor;
import com.openautomate.model.ProjectType;

import java.time.Instant;
import java.util.List;

public class ProjectDetailsResponse {

    private String id;
    private String name;
    private String description;
    private ProjectType projectType;
    private String path;
    private Instant createdAt;
    private Instant updatedAt;
    private List<String> folders;
    private ProjectDescriptor descriptor;
    private boolean valid;

    public ProjectDetailsResponse() {
    }

    public ProjectDetailsResponse(String id, String name, String description, ProjectType projectType, String path,
                                  Instant createdAt, Instant updatedAt, List<String> folders,
                                  ProjectDescriptor descriptor, boolean valid) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.projectType = projectType;
        this.path = path;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.folders = folders;
        this.descriptor = descriptor;
        this.valid = valid;
    }

    public static ProjectDetailsResponse from(Project project, List<String> folders, ProjectDescriptor descriptor, boolean valid) {
        return new ProjectDetailsResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getProjectType(),
                project.getPath(),
                project.getCreatedAt(),
                project.getUpdatedAt(),
                folders,
                descriptor,
                valid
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<String> getFolders() {
        return folders;
    }

    public void setFolders(List<String> folders) {
        this.folders = folders;
    }

    public ProjectDescriptor getDescriptor() {
        return descriptor;
    }

    public void setDescriptor(ProjectDescriptor descriptor) {
        this.descriptor = descriptor;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }
}

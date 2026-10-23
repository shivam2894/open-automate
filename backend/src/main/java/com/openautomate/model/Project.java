package com.openautomate.model;

import java.time.Instant;
import java.util.Objects;

public class Project {

    private String id;
    private String name;
    private String description;
    private ProjectType projectType;
    private String path;
    private Instant createdAt;
    private Instant updatedAt;
    private java.util.UUID ownerId;
    private String createdBy;

    public Project() {
    }

    public Project(String id, String name, String description, ProjectType projectType, String path, Instant createdAt, Instant updatedAt) {
        this(id, name, description, projectType, path, createdAt, updatedAt, null, null);
    }

    public Project(String id, String name, String description, ProjectType projectType, String path, Instant createdAt, Instant updatedAt, java.util.UUID ownerId) {
        this(id, name, description, projectType, path, createdAt, updatedAt, ownerId, ownerId != null ? ownerId.toString() : null);
    }

    public Project(String id, String name, String description, ProjectType projectType, String path, Instant createdAt, Instant updatedAt, java.util.UUID ownerId, String createdBy) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.projectType = projectType;
        this.path = path;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.ownerId = ownerId;
        this.createdBy = createdBy;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public java.util.UUID getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(java.util.UUID ownerId) {
        this.ownerId = ownerId;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Project project)) return false;
        return Objects.equals(id, project.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}

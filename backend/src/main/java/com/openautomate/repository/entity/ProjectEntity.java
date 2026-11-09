package com.openautomate.repository.entity;

import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "projects")
public class ProjectEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "name", length = 255, nullable = false)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "default_branch", length = 64, nullable = false)
    private String defaultBranch = "main";

    @Enumerated(EnumType.STRING)
    @Column(name = "project_type", length = 32, nullable = false)
    private ProjectType projectType = ProjectType.WEB;

    @Column(name = "filesystem_path", length = 1024)
    private String filesystemPath;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "created_by", length = 64)
    private String createdBy;

    @Column(name = "owner_id", nullable = false)
    private java.util.UUID ownerId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id", insertable = false, updatable = false)
    private UserEntity owner;

    public ProjectEntity() {
    }

    public ProjectEntity(String id, String name, String description, ProjectType projectType, String filesystemPath, Instant createdAt, Instant updatedAt) {
        this(id, name, description, projectType, filesystemPath, createdAt, updatedAt, null);
    }

    public ProjectEntity(String id, String name, String description, ProjectType projectType, String filesystemPath, Instant createdAt, Instant updatedAt, java.util.UUID ownerId) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.projectType = projectType;
        this.filesystemPath = filesystemPath;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.ownerId = ownerId;
    }

    public static ProjectEntity fromModel(Project model) {
        if (model == null) return null;
        ProjectEntity entity = new ProjectEntity();
        entity.setId(model.getId());
        entity.setName(model.getName());
        entity.setDescription(model.getDescription());
        entity.setProjectType(model.getProjectType());
        entity.setFilesystemPath(model.getPath());
        entity.setCreatedAt(model.getCreatedAt());
        entity.setUpdatedAt(model.getUpdatedAt());
        entity.setOwnerId(model.getOwnerId());
        entity.setCreatedBy(model.getCreatedBy());
        return entity;
    }

    public Project toModel() {
        Project model = new Project();
        model.setId(this.id);
        model.setName(this.name);
        model.setDescription(this.description);
        model.setProjectType(this.projectType != null ? this.projectType : ProjectType.WEB);
        String path = this.filesystemPath;
        if (path == null) {
            path = java.nio.file.Paths.get(System.getProperty("user.home"), "openautomate-workspace", this.id).toString();
        }
        model.setPath(path);
        model.setCreatedAt(this.createdAt);
        model.setUpdatedAt(this.updatedAt);
        model.setOwnerId(this.ownerId);
        model.setCreatedBy(this.createdBy);
        return model;
    }

    public String getDefaultBranch() {
        return defaultBranch;
    }

    public void setDefaultBranch(String defaultBranch) {
        this.defaultBranch = defaultBranch;
    }

    public java.util.UUID getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(java.util.UUID ownerId) {
        this.ownerId = ownerId;
    }

    public UserEntity getOwner() {
        return owner;
    }

    public void setOwner(UserEntity owner) {
        this.owner = owner;
        if (owner != null) {
            this.ownerId = owner.getId();
        }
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

    public String getFilesystemPath() {
        return filesystemPath;
    }

    public void setFilesystemPath(String filesystemPath) {
        this.filesystemPath = filesystemPath;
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

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ProjectEntity that = (ProjectEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}

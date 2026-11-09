package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "project_concurrency_quotas")
public class ProjectConcurrencyQuotaEntity {

    @Id
    @Column(name = "project_id", length = 64, nullable = false)
    private String projectId;

    @Column(name = "max_concurrent_executions", nullable = false)
    private int maxConcurrentExecutions = 4;

    @Column(name = "allocated_executions", nullable = false)
    private int allocatedExecutions = 0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public ProjectConcurrencyQuotaEntity() {
    }

    public ProjectConcurrencyQuotaEntity(String projectId, int maxConcurrentExecutions, int allocatedExecutions) {
        this.projectId = projectId;
        this.maxConcurrentExecutions = maxConcurrentExecutions;
        this.allocatedExecutions = allocatedExecutions;
        this.updatedAt = Instant.now();
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public int getMaxConcurrentExecutions() {
        return maxConcurrentExecutions;
    }

    public void setMaxConcurrentExecutions(int maxConcurrentExecutions) {
        this.maxConcurrentExecutions = maxConcurrentExecutions;
    }

    public int getAllocatedExecutions() {
        return allocatedExecutions;
    }

    public void setAllocatedExecutions(int allocatedExecutions) {
        this.allocatedExecutions = allocatedExecutions;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}


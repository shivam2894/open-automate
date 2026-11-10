package com.openautomate.repository.entity;

import com.openautomate.model.deployment.DeploymentLifecycleState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * JPA entity for authoritative cluster deployment configuration and capacity lifecycle.
 * Maintained as a singleton row (id = 1) in PostgreSQL table `system_deployment_configuration`.
 */
@Entity
@Table(name = "system_deployment_configuration")
public class SystemDeploymentConfigurationEntity {

    public static final int SINGLETON_ID = 1;

    @Id
    @Column(name = "id", nullable = false)
    private Integer id = SINGLETON_ID;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_state", nullable = false, length = 32)
    private DeploymentLifecycleState lifecycleState = DeploymentLifecycleState.UNPROVISIONED;

    @Column(name = "desired_workers", nullable = false)
    private int desiredWorkers = 0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "updated_by", nullable = false, length = 128)
    private String updatedBy = "SYSTEM";

    public SystemDeploymentConfigurationEntity() {
    }

    public SystemDeploymentConfigurationEntity(DeploymentLifecycleState lifecycleState, int desiredWorkers, String updatedBy) {
        this.id = SINGLETON_ID;
        this.lifecycleState = lifecycleState != null ? lifecycleState : DeploymentLifecycleState.UNPROVISIONED;
        this.desiredWorkers = Math.max(0, desiredWorkers);
        this.updatedAt = Instant.now();
        this.updatedBy = updatedBy != null ? updatedBy : "SYSTEM";
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public DeploymentLifecycleState getLifecycleState() {
        return lifecycleState;
    }

    public void setLifecycleState(DeploymentLifecycleState lifecycleState) {
        this.lifecycleState = lifecycleState;
        this.updatedAt = Instant.now();
    }

    public int getDesiredWorkers() {
        return desiredWorkers;
    }

    public void setDesiredWorkers(int desiredWorkers) {
        this.desiredWorkers = Math.max(0, desiredWorkers);
        this.updatedAt = Instant.now();
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SystemDeploymentConfigurationEntity that = (SystemDeploymentConfigurationEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}


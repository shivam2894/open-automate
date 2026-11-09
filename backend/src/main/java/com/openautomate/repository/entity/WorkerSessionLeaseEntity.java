package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "worker_session_leases")
public class WorkerSessionLeaseEntity {

    @Id
    @Column(name = "session_id", length = 64, nullable = false)
    private String sessionId;

    @Column(name = "worker_id", length = 64, nullable = false)
    private String workerId;

    @Column(name = "worker_incarnation_id", length = 36, nullable = false)
    private String workerIncarnationId;

    @Column(name = "project_id", length = 64, nullable = false)
    private String projectId;

    @Column(name = "suite_execution_id", length = 64, nullable = false)
    private String suiteExecutionId;

    @Column(name = "browser_engine", length = 32, nullable = false)
    private String browserEngine;

    @Column(name = "status", length = 32, nullable = false)
    private String status = "ACQUIRED";

    @Column(name = "acquired_at", nullable = false)
    private Instant acquiredAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    public WorkerSessionLeaseEntity() {
    }

    public WorkerSessionLeaseEntity(String sessionId, String workerId, String workerIncarnationId,
                                    String projectId, String suiteExecutionId, String browserEngine, Instant expiresAt) {
        this.sessionId = sessionId;
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.projectId = projectId;
        this.suiteExecutionId = suiteExecutionId;
        this.browserEngine = browserEngine;
        this.status = "ACQUIRED";
        this.acquiredAt = Instant.now();
        this.expiresAt = expiresAt;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public String getBrowserEngine() {
        return browserEngine;
    }

    public void setBrowserEngine(String browserEngine) {
        this.browserEngine = browserEngine;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getAcquiredAt() {
        return acquiredAt;
    }

    public void setAcquiredAt(Instant acquiredAt) {
        this.acquiredAt = acquiredAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }

    public void setReleasedAt(Instant releasedAt) {
        this.releasedAt = releasedAt;
    }
}


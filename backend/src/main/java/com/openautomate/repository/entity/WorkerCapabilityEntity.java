package com.openautomate.repository.entity;

import com.openautomate.model.grid.BrowserEngine;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA entity representing a detected browser capability advertised by an execution worker.
 */
@Entity
@Table(name = "execution_worker_capabilities")
public class WorkerCapabilityEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "worker_id", length = 64, nullable = false)
    private String workerId;

    @Column(name = "worker_incarnation_id", length = 36, nullable = false)
    private String workerIncarnationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "browser_engine", length = 32, nullable = false)
    private BrowserEngine browserEngine;

    @Column(name = "browser_channel", length = 32)
    private String browserChannel;

    @Column(name = "browser_version", length = 64, nullable = false)
    private String browserVersion;

    @Column(name = "playwright_revision", length = 64, nullable = false)
    private String playwrightRevision;

    @Column(name = "supports_headless", nullable = false)
    private boolean supportsHeadless = true;

    @Column(name = "supports_headed", nullable = false)
    private boolean supportsHeaded = false;

    @Column(name = "executable_path", length = 512)
    private String executablePath;

    @Column(name = "detected_at", nullable = false)
    private Instant detectedAt = Instant.now();

    public WorkerCapabilityEntity() {
        this.id = UUID.randomUUID().toString();
    }

    public WorkerCapabilityEntity(String workerId, String workerIncarnationId, BrowserEngine browserEngine,
                                  String browserChannel, String browserVersion, String playwrightRevision) {
        this.id = UUID.randomUUID().toString();
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.browserEngine = browserEngine;
        this.browserChannel = browserChannel;
        this.browserVersion = browserVersion;
        this.playwrightRevision = playwrightRevision;
        this.detectedAt = Instant.now();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public BrowserEngine getBrowserEngine() {
        return browserEngine;
    }

    public void setBrowserEngine(BrowserEngine browserEngine) {
        this.browserEngine = browserEngine;
    }

    public String getBrowserChannel() {
        return browserChannel;
    }

    public void setBrowserChannel(String browserChannel) {
        this.browserChannel = browserChannel;
    }

    public String getBrowserVersion() {
        return browserVersion;
    }

    public void setBrowserVersion(String browserVersion) {
        this.browserVersion = browserVersion;
    }

    public String getPlaywrightRevision() {
        return playwrightRevision;
    }

    public void setPlaywrightRevision(String playwrightRevision) {
        this.playwrightRevision = playwrightRevision;
    }

    public boolean isSupportsHeadless() {
        return supportsHeadless;
    }

    public void setSupportsHeadless(boolean supportsHeadless) {
        this.supportsHeadless = supportsHeadless;
    }

    public boolean isSupportsHeaded() {
        return supportsHeaded;
    }

    public void setSupportsHeaded(boolean supportsHeaded) {
        this.supportsHeaded = supportsHeaded;
    }

    public String getExecutablePath() {
        return executablePath;
    }

    public void setExecutablePath(String executablePath) {
        this.executablePath = executablePath;
    }

    public Instant getDetectedAt() {
        return detectedAt;
    }

    public void setDetectedAt(Instant detectedAt) {
        this.detectedAt = detectedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        WorkerCapabilityEntity that = (WorkerCapabilityEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}


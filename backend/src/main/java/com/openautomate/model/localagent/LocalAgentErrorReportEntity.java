package com.openautomate.model.localagent;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "local_agent_error_reports")
public class LocalAgentErrorReportEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "worker_id", length = 128)
    private String workerId;

    @Column(name = "platform_os", nullable = false, length = 64)
    private String platformOs;

    @Column(name = "os_version", length = 128)
    private String osVersion;

    @Column(name = "architecture", length = 32)
    private String architecture;

    @Column(name = "app_version", nullable = false, length = 64)
    private String appVersion;

    @Column(name = "agent_version", length = 64)
    private String agentVersion;

    @Column(name = "action", nullable = false, length = 128)
    private String action;

    @Column(name = "server_url", length = 512)
    private String serverUrl;

    @Column(name = "friendly_message", nullable = false, columnDefinition = "TEXT")
    private String friendlyMessage;

    @Column(name = "raw_error", nullable = false, columnDefinition = "TEXT")
    private String rawError;

    @Column(name = "user_note", columnDefinition = "TEXT")
    private String userNote;

    @Column(name = "status", nullable = false, length = 32)
    private String status = "OPEN";

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "reported_at", nullable = false)
    private Instant reportedAt;

    @Column(name = "acknowledged_by", length = 128)
    private String acknowledgedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (reportedAt == null) {
            reportedAt = Instant.now();
        }
        if (occurredAt == null) {
            occurredAt = reportedAt;
        }
        if (status == null || status.isBlank()) {
            status = "OPEN";
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getWorkerId() { return workerId; }
    public void setWorkerId(String workerId) { this.workerId = workerId; }

    public String getPlatformOs() { return platformOs; }
    public void setPlatformOs(String platformOs) { this.platformOs = platformOs; }

    public String getOsVersion() { return osVersion; }
    public void setOsVersion(String osVersion) { this.osVersion = osVersion; }

    public String getArchitecture() { return architecture; }
    public void setArchitecture(String architecture) { this.architecture = architecture; }

    public String getAppVersion() { return appVersion; }
    public void setAppVersion(String appVersion) { this.appVersion = appVersion; }

    public String getAgentVersion() { return agentVersion; }
    public void setAgentVersion(String agentVersion) { this.agentVersion = agentVersion; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getServerUrl() { return serverUrl; }
    public void setServerUrl(String serverUrl) { this.serverUrl = serverUrl; }

    public String getFriendlyMessage() { return friendlyMessage; }
    public void setFriendlyMessage(String friendlyMessage) { this.friendlyMessage = friendlyMessage; }

    public String getRawError() { return rawError; }
    public void setRawError(String rawError) { this.rawError = rawError; }

    public String getUserNote() { return userNote; }
    public void setUserNote(String userNote) { this.userNote = userNote; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }

    public Instant getReportedAt() { return reportedAt; }
    public void setReportedAt(Instant reportedAt) { this.reportedAt = reportedAt; }

    public String getAcknowledgedBy() { return acknowledgedBy; }
    public void setAcknowledgedBy(String acknowledgedBy) { this.acknowledgedBy = acknowledgedBy; }

    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
}

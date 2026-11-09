package com.openautomate.repository.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "security_audit_events")
public class SecurityAuditEventEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "event_type", length = 64, nullable = false)
    private String eventType;

    @Column(name = "actor_user_id")
    private UUID userId;

    @Column(name = "actor_username", length = 255, nullable = false)
    private String userEmail = "system:anonymous";

    @Column(name = "target_resource", length = 255)
    private String targetResource;

    @Column(name = "target_id", length = 64)
    private String projectId;

    @Column(name = "client_ip", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 512)
    private String userAgent;

    @Column(name = "description", columnDefinition = "TEXT", nullable = false)
    private String description = "Security audit event";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", columnDefinition = "jsonb")
    private String details;

    @Transient
    private UUID serviceAccountId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public SecurityAuditEventEntity() {
    }

    public SecurityAuditEventEntity(String eventType, UUID userId, String userEmail, String ipAddress,
                                    String userAgent, String projectId, String details) {
        this(eventType, userId, userEmail, ipAddress, userAgent, projectId, details, null);
    }

    public SecurityAuditEventEntity(String eventType, UUID userId, String userEmail, String ipAddress,
                                    String userAgent, String projectId, String details, UUID serviceAccountId) {
        this.id = UUID.randomUUID();
        this.eventType = eventType;
        this.userId = userId;
        this.userEmail = (userEmail != null && !userEmail.isBlank()) ? userEmail : "system:anonymous";
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.projectId = projectId;
        this.details = details;
        this.serviceAccountId = serviceAccountId;
        this.description = "Security audit event: " + eventType;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = (userEmail != null && !userEmail.isBlank()) ? userEmail : "system:anonymous";
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }

    public UUID getServiceAccountId() {
        return serviceAccountId;
    }

    public void setServiceAccountId(UUID serviceAccountId) {
        this.serviceAccountId = serviceAccountId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getTargetResource() {
        return targetResource;
    }

    public void setTargetResource(String targetResource) {
        this.targetResource = targetResource;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SecurityAuditEventEntity that = (SecurityAuditEventEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}

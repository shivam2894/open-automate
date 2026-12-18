package com.openautomate.repository.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "locator_healing_proposals")
public class LocatorHealingProposalEntity {

    public static final String STATUS_PENDING_APPROVAL = "PENDING_APPROVAL";
    public static final String STATUS_GIT_APPLIED = "GIT_APPLIED";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final String STATUS_SUPERSEDED = "SUPERSEDED";

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "project_id", nullable = false, length = 64)
    private String projectId;

    @Column(name = "object_id", nullable = false, length = 128)
    private String objectId;

    @Column(name = "test_case_id", length = 128)
    private String testCaseId;

    @Column(name = "step_id", length = 128)
    private String stepId;

    @Column(name = "execution_id", length = 128)
    private String executionId;

    @Column(name = "original_strategy", nullable = false, length = 32)
    private String originalStrategy;

    @Column(name = "original_value", nullable = false, length = 1024)
    private String originalValue;

    @Column(name = "proposed_strategy", nullable = false, length = 32)
    private String proposedStrategy;

    @Column(name = "proposed_value", nullable = false, length = 1024)
    private String proposedValue;

    @Column(name = "reference_fingerprint_id")
    private UUID referenceFingerprintId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "candidate_fingerprint_json", columnDefinition = "jsonb")
    private String candidateFingerprintJson;

    @Column(name = "confidence_score", precision = 5, scale = 4)
    private BigDecimal confidenceScore;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "confidence_evidence_json", columnDefinition = "jsonb", nullable = false)
    private String confidenceEvidenceJson = "{}";

    @Column(name = "action_risk", length = 32)
    private String actionRisk;

    @Column(name = "status", nullable = false, length = 24)
    private String status = STATUS_PENDING_APPROVAL;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "object_revision", length = 128)
    private String objectRevision;

    @Column(name = "resolved_revision", length = 128)
    private String resolvedRevision;

    @Column(name = "rejection_reason", length = 512)
    private String rejectionReason;

    @Column(name = "supersession_reason", length = 512)
    private String supersessionReason;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null || status.isBlank()) status = STATUS_PENDING_APPROVAL;
        if (confidenceEvidenceJson == null || confidenceEvidenceJson.isBlank()) confidenceEvidenceJson = "{}";
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean isTerminal() {
        return STATUS_APPROVED.equals(status)
                || STATUS_REJECTED.equals(status)
                || STATUS_EXPIRED.equals(status)
                || STATUS_SUPERSEDED.equals(status);
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getObjectId() { return objectId; }
    public void setObjectId(String objectId) { this.objectId = objectId; }
    public String getTestCaseId() { return testCaseId; }
    public void setTestCaseId(String testCaseId) { this.testCaseId = testCaseId; }
    public String getStepId() { return stepId; }
    public void setStepId(String stepId) { this.stepId = stepId; }
    public String getExecutionId() { return executionId; }
    public void setExecutionId(String executionId) { this.executionId = executionId; }
    public String getOriginalStrategy() { return originalStrategy; }
    public void setOriginalStrategy(String originalStrategy) { this.originalStrategy = originalStrategy; }
    public String getOriginalValue() { return originalValue; }
    public void setOriginalValue(String originalValue) { this.originalValue = originalValue; }
    public String getProposedStrategy() { return proposedStrategy; }
    public void setProposedStrategy(String proposedStrategy) { this.proposedStrategy = proposedStrategy; }
    public String getProposedValue() { return proposedValue; }
    public void setProposedValue(String proposedValue) { this.proposedValue = proposedValue; }
    public UUID getReferenceFingerprintId() { return referenceFingerprintId; }
    public void setReferenceFingerprintId(UUID referenceFingerprintId) { this.referenceFingerprintId = referenceFingerprintId; }
    public String getCandidateFingerprintJson() { return candidateFingerprintJson; }
    public void setCandidateFingerprintJson(String candidateFingerprintJson) { this.candidateFingerprintJson = candidateFingerprintJson; }
    public BigDecimal getConfidenceScore() { return confidenceScore; }
    public void setConfidenceScore(BigDecimal confidenceScore) { this.confidenceScore = confidenceScore; }
    public String getConfidenceEvidenceJson() { return confidenceEvidenceJson; }
    public void setConfidenceEvidenceJson(String confidenceEvidenceJson) { this.confidenceEvidenceJson = confidenceEvidenceJson; }
    public String getActionRisk() { return actionRisk; }
    public void setActionRisk(String actionRisk) { this.actionRisk = actionRisk; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getObjectRevision() { return objectRevision; }
    public void setObjectRevision(String objectRevision) { this.objectRevision = objectRevision; }
    public String getResolvedRevision() { return resolvedRevision; }
    public void setResolvedRevision(String resolvedRevision) { this.resolvedRevision = resolvedRevision; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public String getSupersessionReason() { return supersessionReason; }
    public void setSupersessionReason(String supersessionReason) { this.supersessionReason = supersessionReason; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public UUID getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(UUID resolvedBy) { this.resolvedBy = resolvedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}

package com.openautomate.repository.entity;

import com.openautomate.model.grid.AssignmentStatus;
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
 * JPA entity representing an individual assignment attempt in the execution worker assignments ledger.
 * Preserves the immutable audit trail and historical record of dispatch attempts.
 */
@Entity
@Table(name = "execution_worker_assignments")
public class ExecutionWorkerAssignmentEntity {

    @Id
    @Column(name = "assignment_id", length = 64, nullable = false)
    private String assignmentId;

    @Column(name = "execution_id", length = 64, nullable = false)
    private String executionId;

    @Column(name = "worker_id", length = 64, nullable = false)
    private String workerId;

    @Column(name = "worker_incarnation_id", length = 36, nullable = false)
    private String workerIncarnationId;

    @Column(name = "claim_generation", nullable = false)
    private long claimGeneration = 1L;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private AssignmentStatus status = AssignmentStatus.ASSIGNED;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt = Instant.now();

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "last_heartbeat_at", nullable = false)
    private Instant lastHeartbeatAt = Instant.now();

    @Column(name = "error_summary", columnDefinition = "TEXT")
    private String errorSummary;

    @Column(name = "upload_token_hash", length = 64)
    private String uploadTokenHash;

    @Column(name = "upload_token_expires_at")
    private Instant uploadTokenExpiresAt;

    @Column(name = "upload_token_revoked", nullable = false)
    private boolean uploadTokenRevoked = false;

    @Column(name = "cancel_ack_token_hash", length = 64)
    private String cancelAckTokenHash;

    @Column(name = "cancel_ack_expires_at")
    private Instant cancelAckExpiresAt;

    @Column(name = "cancel_ack_consumed_at")
    private Instant cancelAckConsumedAt;

    public ExecutionWorkerAssignmentEntity() {
        this.assignmentId = "asgn-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    public ExecutionWorkerAssignmentEntity(String executionId, String workerId, String workerIncarnationId,
                                           long claimGeneration, int attemptNumber) {
        this.assignmentId = "asgn-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        this.executionId = executionId;
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.claimGeneration = claimGeneration;
        this.attemptNumber = attemptNumber;
        this.status = AssignmentStatus.ASSIGNED;
        this.assignedAt = Instant.now();
        this.lastHeartbeatAt = Instant.now();
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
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

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public void setAttemptNumber(int attemptNumber) {
        this.attemptNumber = attemptNumber;
    }

    public AssignmentStatus getStatus() {
        return status;
    }

    public void setStatus(AssignmentStatus status) {
        this.status = status;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(Instant assignedAt) {
        this.assignedAt = assignedAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(Instant acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public String getErrorSummary() {
        return errorSummary;
    }

    public void setErrorSummary(String errorSummary) {
        this.errorSummary = errorSummary;
    }

    public String getUploadTokenHash() {
        return uploadTokenHash;
    }

    public void setUploadTokenHash(String uploadTokenHash) {
        this.uploadTokenHash = uploadTokenHash;
    }

    public Instant getUploadTokenExpiresAt() {
        return uploadTokenExpiresAt;
    }

    public void setUploadTokenExpiresAt(Instant uploadTokenExpiresAt) {
        this.uploadTokenExpiresAt = uploadTokenExpiresAt;
    }

    public boolean isUploadTokenRevoked() {
        return uploadTokenRevoked;
    }

    public void setUploadTokenRevoked(boolean uploadTokenRevoked) {
        this.uploadTokenRevoked = uploadTokenRevoked;
    }

    public String getCancelAckTokenHash() {
        return cancelAckTokenHash;
    }

    public void setCancelAckTokenHash(String cancelAckTokenHash) {
        this.cancelAckTokenHash = cancelAckTokenHash;
    }

    public Instant getCancelAckExpiresAt() {
        return cancelAckExpiresAt;
    }

    public void setCancelAckExpiresAt(Instant cancelAckExpiresAt) {
        this.cancelAckExpiresAt = cancelAckExpiresAt;
    }

    public Instant getCancelAckConsumedAt() {
        return cancelAckConsumedAt;
    }

    public void setCancelAckConsumedAt(Instant cancelAckConsumedAt) {
        this.cancelAckConsumedAt = cancelAckConsumedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ExecutionWorkerAssignmentEntity that = (ExecutionWorkerAssignmentEntity) o;
        return Objects.equals(assignmentId, that.assignmentId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(assignmentId);
    }
}


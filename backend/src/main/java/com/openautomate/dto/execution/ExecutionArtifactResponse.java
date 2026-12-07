package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExecutionArtifactResponse {

    private String id;
    private String executionId;
    private String invocationId;
    private String artifactType;
    private String filename;
    private String storageKey;
    private String contentType;
    private long fileSizeBytes;
    private String sha256Hash;
    private Integer stepIndex;
    private String screenshotPhase;
    private String traceCaptureStatus;
    private Instant capturedAt;
    private boolean existsOnDisk;
    private Boolean integrityValid;
    private String localReferencePath;
    private Instant deletedAt;
    private String deletionReason;
    private Instant retentionExpiresAt;

    public ExecutionArtifactResponse() {
    }

    public ExecutionArtifactResponse(String id,
                                   String executionId,
                                   String artifactType,
                                   String filename,
                                   String storageKey,
                                   String contentType,
                                   long fileSizeBytes,
                                   String sha256Hash,
                                   Integer stepIndex,
                                   String screenshotPhase,
                                   String traceCaptureStatus,
                                   Instant capturedAt,
                                   boolean existsOnDisk,
                                   Boolean integrityValid) {
        this.id = id;
        this.executionId = executionId;
        this.artifactType = artifactType;
        this.filename = filename;
        this.storageKey = storageKey;
        this.contentType = contentType;
        this.fileSizeBytes = fileSizeBytes;
        this.sha256Hash = sha256Hash;
        this.stepIndex = stepIndex;
        this.screenshotPhase = screenshotPhase;
        this.traceCaptureStatus = traceCaptureStatus;
        this.capturedAt = capturedAt;
        this.existsOnDisk = existsOnDisk;
        this.integrityValid = integrityValid;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getInvocationId() {
        return invocationId;
    }

    public void setInvocationId(String invocationId) {
        this.invocationId = invocationId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getArtifactType() {
        return artifactType;
    }

    public void setArtifactType(String artifactType) {
        this.artifactType = artifactType;
    }

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public void setFileSizeBytes(long fileSizeBytes) {
        this.fileSizeBytes = fileSizeBytes;
    }

    public String getSha256Hash() {
        return sha256Hash;
    }

    public void setSha256Hash(String sha256Hash) {
        this.sha256Hash = sha256Hash;
    }

    public Integer getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(Integer stepIndex) {
        this.stepIndex = stepIndex;
    }

    public String getScreenshotPhase() {
        return screenshotPhase;
    }

    public void setScreenshotPhase(String screenshotPhase) {
        this.screenshotPhase = screenshotPhase;
    }

    public String getTraceCaptureStatus() {
        return traceCaptureStatus;
    }

    public void setTraceCaptureStatus(String traceCaptureStatus) {
        this.traceCaptureStatus = traceCaptureStatus;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public boolean isExistsOnDisk() {
        return existsOnDisk;
    }

    public void setExistsOnDisk(boolean existsOnDisk) {
        this.existsOnDisk = existsOnDisk;
    }

    public Boolean getIntegrityValid() {
        return integrityValid;
    }

    public void setIntegrityValid(Boolean integrityValid) {
        this.integrityValid = integrityValid;
    }

    public String getLocalReferencePath() {
        return localReferencePath;
    }

    public void setLocalReferencePath(String localReferencePath) {
        this.localReferencePath = localReferencePath;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getDeletionReason() {
        return deletionReason;
    }

    public void setDeletionReason(String deletionReason) {
        this.deletionReason = deletionReason;
    }

    public Instant getRetentionExpiresAt() {
        return retentionExpiresAt;
    }

    public void setRetentionExpiresAt(Instant retentionExpiresAt) {
        this.retentionExpiresAt = retentionExpiresAt;
    }
}

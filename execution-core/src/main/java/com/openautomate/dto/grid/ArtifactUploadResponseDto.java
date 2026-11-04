package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ArtifactUploadResponseDto {

    private String artifactId;
    private String executionId;
    private String assignmentId;
    private String artifactType;
    private String filename;
    private long storedSizeBytes;
    private String sha256Checksum;
    private String uploadStatus;
    private boolean idempotentRetry;
    private String message;
    private Instant uploadedAt;

    public ArtifactUploadResponseDto() {
    }

    public ArtifactUploadResponseDto(String artifactId, String executionId, String assignmentId,
                                   String artifactType, String filename, long storedSizeBytes,
                                   String sha256Checksum, String uploadStatus, boolean idempotentRetry) {
        this.artifactId = artifactId;
        this.executionId = executionId;
        this.assignmentId = assignmentId;
        this.artifactType = artifactType;
        this.filename = filename;
        this.storedSizeBytes = storedSizeBytes;
        this.sha256Checksum = sha256Checksum;
        this.uploadStatus = uploadStatus;
        this.idempotentRetry = idempotentRetry;
        this.uploadedAt = Instant.now();
    }

    public String getArtifactId() {
        return artifactId;
    }

    public void setArtifactId(String artifactId) {
        this.artifactId = artifactId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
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

    public long getStoredSizeBytes() {
        return storedSizeBytes;
    }

    public void setStoredSizeBytes(long storedSizeBytes) {
        this.storedSizeBytes = storedSizeBytes;
    }

    public String getSha256Checksum() {
        return sha256Checksum;
    }

    public void setSha256Checksum(String sha256Checksum) {
        this.sha256Checksum = sha256Checksum;
    }

    public String getUploadStatus() {
        return uploadStatus;
    }

    public void setUploadStatus(String uploadStatus) {
        this.uploadStatus = uploadStatus;
    }

    public boolean isIdempotentRetry() {
        return idempotentRetry;
    }

    public void setIdempotentRetry(boolean idempotentRetry) {
        this.idempotentRetry = idempotentRetry;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }
}


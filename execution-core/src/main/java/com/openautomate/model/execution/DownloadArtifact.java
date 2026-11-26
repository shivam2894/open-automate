package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Metadata record representing a captured browser download artifact.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DownloadArtifact {

    private String id;
    private String executionId;
    private String invocationId;
    private Integer executionSeq;
    private int stepIndex;
    private String originalFilename;
    private String sanitizedFilename;
    private String storageKey;
    private long fileSizeBytes;
    private String sha256Hash;
    private String contentType; // Nullable / advisory only (Playwright Download does not expose observed MIME type)
    private String downloadStatus; // SUCCESS, FAILED, TIMED_OUT, CANCELLED
    private Instant capturedAt;

    public DownloadArtifact() {
    }

    public DownloadArtifact(String id, String executionId, int stepIndex, String originalFilename,
                            String sanitizedFilename, String storageKey, long fileSizeBytes,
                            String sha256Hash, String contentType, String downloadStatus) {
        this(id, executionId, stepIndex, originalFilename, sanitizedFilename, storageKey,
             fileSizeBytes, sha256Hash, contentType, downloadStatus, Instant.now());
    }

    public DownloadArtifact(String id, String executionId, int stepIndex, String originalFilename,
                            String sanitizedFilename, String storageKey, long fileSizeBytes,
                            String sha256Hash, String contentType, String downloadStatus, Instant capturedAt) {
        this.id = id;
        this.executionId = executionId;
        this.stepIndex = stepIndex;
        this.originalFilename = originalFilename;
        this.sanitizedFilename = sanitizedFilename;
        this.storageKey = storageKey;
        this.fileSizeBytes = fileSizeBytes;
        this.sha256Hash = sha256Hash;
        this.contentType = contentType;
        this.downloadStatus = downloadStatus;
        this.capturedAt = capturedAt != null ? capturedAt : Instant.now();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(int stepIndex) {
        this.stepIndex = stepIndex;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public void setOriginalFilename(String originalFilename) {
        this.originalFilename = originalFilename;
    }

    public String getSanitizedFilename() {
        return sanitizedFilename;
    }

    public void setSanitizedFilename(String sanitizedFilename) {
        this.sanitizedFilename = sanitizedFilename;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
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

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getDownloadStatus() {
        return downloadStatus;
    }

    public void setDownloadStatus(String downloadStatus) {
        this.downloadStatus = downloadStatus;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public String getInvocationId() {
        return invocationId;
    }

    public void setInvocationId(String invocationId) {
        this.invocationId = invocationId;
    }

    public Integer getExecutionSeq() {
        return executionSeq;
    }

    public void setExecutionSeq(Integer executionSeq) {
        this.executionSeq = executionSeq;
    }
}

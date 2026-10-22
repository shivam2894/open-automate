package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Metadata record for a persisted Playwright trace artifact.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TraceArtifact {

    private String filename;
    private String storageKey;
    private TraceCaptureStatus status;
    private Instant capturedAt;
    private long fileSizeBytes;
    private String sha256Hash;
    private String contentType;
    private String errorMessage;

    public TraceArtifact() {
    }

    public TraceArtifact(String filename, String storageKey, TraceCaptureStatus status, Instant capturedAt, long fileSizeBytes) {
        this(filename, storageKey, status, capturedAt, fileSizeBytes, null, "application/zip");
    }

    public TraceArtifact(String filename, String storageKey, TraceCaptureStatus status, Instant capturedAt, long fileSizeBytes, String sha256Hash, String contentType) {
        this.filename = filename;
        this.storageKey = storageKey;
        this.status = status;
        this.capturedAt = capturedAt != null ? capturedAt : Instant.now();
        this.fileSizeBytes = fileSizeBytes;
        this.sha256Hash = sha256Hash;
        this.contentType = contentType != null ? contentType : "application/zip";
    }

    public static TraceArtifact statusOnly(TraceCaptureStatus status) {
        TraceArtifact artifact = new TraceArtifact();
        artifact.setStatus(status);
        return artifact;
    }

    public static TraceArtifact failed(String errorMessage) {
        TraceArtifact artifact = new TraceArtifact();
        artifact.setStatus(TraceCaptureStatus.FAILED);
        artifact.setErrorMessage(errorMessage);
        return artifact;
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

    public TraceCaptureStatus getStatus() {
        return status;
    }

    public void setStatus(TraceCaptureStatus status) {
        this.status = status;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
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

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}

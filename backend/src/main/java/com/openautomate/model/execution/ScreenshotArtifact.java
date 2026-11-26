package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Metadata record for a persisted execution screenshot artifact.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ScreenshotArtifact {

    private String id;
    private String invocationId;
    private Integer executionSeq;
    private int stepIndex;
    private ScreenshotPhase phase;
    private String filename;
    private String storageKey;
    private Instant capturedAt;
    private long fileSizeBytes;
    private String sha256Hash;
    private String contentType;

    public ScreenshotArtifact() {
    }

    public ScreenshotArtifact(String id, int stepIndex, ScreenshotPhase phase, String filename, String storageKey, Instant capturedAt, long fileSizeBytes) {
        this(id, stepIndex, phase, filename, storageKey, capturedAt, fileSizeBytes, null, "image/png");
    }

    public ScreenshotArtifact(String id, int stepIndex, ScreenshotPhase phase, String filename, String storageKey, Instant capturedAt, long fileSizeBytes, String sha256Hash, String contentType) {
        this.id = id;
        this.stepIndex = stepIndex;
        this.phase = phase;
        this.filename = filename;
        this.storageKey = storageKey;
        this.capturedAt = capturedAt != null ? capturedAt : Instant.now();
        this.fileSizeBytes = fileSizeBytes;
        this.sha256Hash = sha256Hash;
        this.contentType = contentType != null ? contentType : "image/png";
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

    public Integer getExecutionSeq() {
        return executionSeq;
    }

    public void setExecutionSeq(Integer executionSeq) {
        this.executionSeq = executionSeq;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(int stepIndex) {
        this.stepIndex = stepIndex;
    }

    public ScreenshotPhase getPhase() {
        return phase;
    }

    public void setPhase(ScreenshotPhase phase) {
        this.phase = phase;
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
}

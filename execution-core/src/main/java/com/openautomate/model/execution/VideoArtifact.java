package com.openautomate.model.execution;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Objects;

/**
 * Metadata record for a persisted browser video recording artifact.
 * Conforms to Phase 10 Canonical Contract §7 and artifact type 'VIDEO'.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VideoArtifact {

    private String id;
    private String executionId;
    private String pageId;
    private Integer popupIndex;
    private String filename;
    private String storageKey;
    private String contentType;
    private long fileSizeBytes;
    private String sha256Hash;
    private Instant capturedAt;

    public VideoArtifact() {
    }

    public VideoArtifact(String id, String executionId, String pageId, Integer popupIndex,
                         String filename, String storageKey, String contentType,
                         long fileSizeBytes, String sha256Hash, Instant capturedAt) {
        this.id = id;
        this.executionId = executionId;
        this.pageId = pageId;
        this.popupIndex = popupIndex;
        this.filename = filename;
        this.storageKey = storageKey;
        this.contentType = contentType != null ? contentType : "video/webm";
        this.fileSizeBytes = fileSizeBytes;
        this.sha256Hash = sha256Hash;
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

    public String getPageId() {
        return pageId;
    }

    public void setPageId(String pageId) {
        this.pageId = pageId;
    }

    public Integer getPopupIndex() {
        return popupIndex;
    }

    public void setPopupIndex(Integer popupIndex) {
        this.popupIndex = popupIndex;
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

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        VideoArtifact that = (VideoArtifact) o;
        return fileSizeBytes == that.fileSizeBytes &&
                Objects.equals(id, that.id) &&
                Objects.equals(executionId, that.executionId) &&
                Objects.equals(filename, that.filename) &&
                Objects.equals(storageKey, that.storageKey) &&
                Objects.equals(sha256Hash, that.sha256Hash);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, executionId, filename, storageKey, fileSizeBytes, sha256Hash);
    }

    @Override
    public String toString() {
        return "VideoArtifact{" +
                "id='" + id + '\'' +
                ", filename='" + filename + '\'' +
                ", storageKey='" + storageKey + '\'' +
                ", size=" + fileSizeBytes +
                ", sha256='" + sha256Hash + '\'' +
                '}';
    }
}

package com.openautomate.model.storage;

import java.nio.file.Path;
import java.time.Instant;

/**
 * Metadata record produced when an execution artifact is stored and verified.
 */
public class StoredArtifactMetadata {

    private final String storageKey;
    private final String filename;
    private final long fileSizeBytes;
    private final String sha256Hash;
    private final String contentType;
    private final Instant storedAt;
    private final Path physicalPath;

    public StoredArtifactMetadata(String storageKey,
                                  String filename,
                                  long fileSizeBytes,
                                  String sha256Hash,
                                  String contentType,
                                  Instant storedAt,
                                  Path physicalPath) {
        this.storageKey = storageKey;
        this.filename = filename;
        this.fileSizeBytes = fileSizeBytes;
        this.sha256Hash = sha256Hash;
        this.contentType = contentType;
        this.storedAt = storedAt != null ? storedAt : Instant.now();
        this.physicalPath = physicalPath;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getFilename() {
        return filename;
    }

    public long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public String getSha256Hash() {
        return sha256Hash;
    }

    public String getContentType() {
        return contentType;
    }

    public Instant getStoredAt() {
        return storedAt;
    }

    public Path getPhysicalPath() {
        return physicalPath;
    }
}

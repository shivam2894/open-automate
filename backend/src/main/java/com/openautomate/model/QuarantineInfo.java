package com.openautomate.model;

import java.time.Instant;

/**
 * Canonical metadata stored inside quarantined workspace directories as .quarantine-info.json.
 * Defines the single, non-legacy format for workspace quarantine tracking.
 */
public record QuarantineInfo(
        String schemaVersion,
        String quarantineId,
        String originalDirName,
        String originalPath,
        Instant quarantinedAt,
        String quarantinedBy,
        String classification,
        String reason,
        long directorySizeBytes,
        int fileCount
) {
    public static final String METADATA_FILENAME = ".quarantine-info.json";
    public static final String CURRENT_SCHEMA_VERSION = "1.0";
}

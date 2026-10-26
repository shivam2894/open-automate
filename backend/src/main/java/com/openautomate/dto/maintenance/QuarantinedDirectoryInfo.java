package com.openautomate.dto.maintenance;

import java.time.Instant;

/**
 * DTO representing an individual quarantined workspace entry for administrative inspection.
 */
public record QuarantinedDirectoryInfo(
        String quarantineId,
        String originalDirName,
        Instant quarantinedAt,
        String quarantinedBy,
        String classification,
        String reason,
        long directorySizeBytes,
        int fileCount,
        boolean metadataValid,
        boolean purgeEligible,
        String ineligibilityReason
) {}

package com.openautomate.dto.log;

import java.time.Instant;

/**
 * Representation of a discovered functional log source in OpenAutomate.
 */
public record LogSourceDto(
        String id,
        String name,
        String filename,
        long sizeBytes,
        Instant lastModified,
        boolean available,
        boolean active,
        String nodeId
) {}

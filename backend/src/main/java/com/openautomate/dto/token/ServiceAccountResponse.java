package com.openautomate.dto.token;

import java.time.Instant;
import java.util.UUID;

public record ServiceAccountResponse(
        UUID id,
        String projectId,
        String name,
        String description,
        String role,
        String status,
        UUID createdByUserId,
        Instant createdAt,
        Instant updatedAt
) {}

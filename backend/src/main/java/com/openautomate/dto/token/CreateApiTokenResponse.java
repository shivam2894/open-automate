package com.openautomate.dto.token;

import java.time.Instant;
import java.util.UUID;

public record CreateApiTokenResponse(
        UUID id,
        String keyId,
        String name,
        String tokenType,
        String rawToken, // Returned strictly once upon creation
        String scopes,
        Instant expiresAt,
        Instant createdAt
) {}

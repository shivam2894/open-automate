package com.openautomate.dto.token;

import java.time.Instant;
import java.util.UUID;

public record ApiTokenSummaryResponse(
        UUID id,
        String keyId,
        String name,
        String tokenType,
        UUID serviceAccountId,
        UUID userId,
        String scopes,
        Instant expiresAt,
        Instant lastUsedAt,
        Instant revokedAt,
        boolean isExpired,
        boolean isRevoked,
        Instant createdAt
) {}

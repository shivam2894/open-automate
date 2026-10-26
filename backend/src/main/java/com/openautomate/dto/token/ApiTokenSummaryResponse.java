package com.openautomate.dto.token;

import com.fasterxml.jackson.annotation.JsonProperty;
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
        @JsonProperty("isExpired") boolean isExpired,
        @JsonProperty("isRevoked") boolean isRevoked,
        Instant createdAt
) {
    @JsonProperty("expired")
    public boolean expired() {
        return isExpired;
    }

    @JsonProperty("revoked")
    public boolean revoked() {
        return isRevoked;
    }
}

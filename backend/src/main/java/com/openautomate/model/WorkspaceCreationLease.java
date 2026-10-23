package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

/**
 * Creation lifecycle lease marker (.openautomate-creation-lease.json).
 * Guarantees immunity from workspace orphan reconciliation sweeps during active project creation.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkspaceCreationLease(
        UUID leaseId,
        String projectId,
        UUID ownerId,
        Instant createdAt,
        Instant leaseExpiresAt,
        String status
) {
    public static final String LEASE_FILENAME = ".openautomate-creation-lease.json";
    public static final String STATUS_INITIALIZING = "INITIALIZING";

    @JsonIgnore
    public boolean isExpired() {
        return leaseExpiresAt != null && Instant.now().isAfter(leaseExpiresAt);
    }
}

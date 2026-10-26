package com.openautomate.dto.maintenance;

/**
 * Request payload for permanent quarantine purge enforcing two-step typed confirmation.
 */
public record PurgeQuarantineRequest(
        String confirmation
) {}

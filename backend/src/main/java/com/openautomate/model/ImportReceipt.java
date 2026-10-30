package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Immutable receipt of a completed recorded test case import.
 * Stored directly in the TestCase YAML header to provide durable,
 * Git-backed idempotency and exact replay reconstruction without
 * dual-write hazards.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ImportReceipt(
        String operationId,
        String payloadSha256,
        String importedAt,
        List<String> createdObjectIds,
        List<String> reusedObjectIds,
        int importedStepCount,
        int omittedStepCount,
        List<String> warnings
) {
    public ImportReceipt {
        createdObjectIds = createdObjectIds != null ? List.copyOf(createdObjectIds) : List.of();
        reusedObjectIds = reusedObjectIds != null ? List.copyOf(reusedObjectIds) : List.of();
        warnings = warnings != null ? List.copyOf(warnings) : List.of();
    }
}


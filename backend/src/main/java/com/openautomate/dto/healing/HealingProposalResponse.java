package com.openautomate.dto.healing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record HealingProposalResponse(
        UUID id,
        String projectId,
        String objectId,
        String testCaseId,
        String stepId,
        String executionId,
        String originalStrategy,
        String originalValue,
        String proposedStrategy,
        String proposedValue,
        UUID referenceFingerprintId,
        BigDecimal confidenceScore,
        Map<String, Object> confidenceEvidence,
        String actionRisk,
        String status,
        String objectRevision,
        String resolvedRevision,
        String rejectionReason,
        String supersessionReason,
        UUID createdBy,
        UUID resolvedBy,
        Instant createdAt,
        Instant updatedAt,
        Instant expiresAt,
        Instant resolvedAt,
        Long version
) {}

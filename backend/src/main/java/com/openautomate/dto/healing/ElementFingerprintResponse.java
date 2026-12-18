package com.openautomate.dto.healing;

import com.openautomate.model.healing.ElementFingerprint;

import java.time.Instant;
import java.util.UUID;

public record ElementFingerprintResponse(
        UUID id,
        String projectId,
        String objectId,
        String testCaseId,
        String stepId,
        String fingerprintVersion,
        String status,
        ElementFingerprint fingerprint,
        Instant capturedAt,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt
) {}

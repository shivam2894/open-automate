package com.openautomate.dto.admin;

import com.openautomate.model.auth.ProjectRole;

import java.time.Instant;
import java.util.UUID;

public record AdminTransferProjectOwnershipResponse(
        String projectId,
        UUID previousOwnerId,
        UUID newOwnerId,
        String newOwnerEmail,
        ProjectRole newOwnerRole,
        Instant transferredAt
) {}

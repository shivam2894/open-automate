package com.openautomate.dto.admin;

import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.UserStatus;

import java.time.Instant;
import java.util.UUID;

public record AdminProjectSummaryResponse(
        String id,
        String name,
        ProjectType projectType,
        Instant createdAt,
        Instant updatedAt,
        UUID ownerId,
        String ownerEmail,
        String ownerFullName,
        UserStatus ownerStatus,
        long memberCount,
        String createdById,
        String createdByEmail,
        String createdByFullName
) {}

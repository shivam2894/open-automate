package com.openautomate.dto.admin;

import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;

import java.time.Instant;
import java.util.UUID;

public record AdminProjectMemberResponse(
        UUID membershipId,
        UUID userId,
        String email,
        String fullName,
        ProjectRole role,
        UserStatus status,
        Instant joinedAt
) {
    public AdminProjectMemberResponse(UUID membershipId, UUID userId, String email, String fullName, ProjectRole role, UserStatus status) {
        this(membershipId, userId, email, fullName, role, status, null);
    }
}

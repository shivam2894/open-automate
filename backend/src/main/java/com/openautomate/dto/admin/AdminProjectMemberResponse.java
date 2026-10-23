package com.openautomate.dto.admin;

import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;

import java.util.UUID;

public record AdminProjectMemberResponse(
        UUID membershipId,
        UUID userId,
        String email,
        String fullName,
        ProjectRole role,
        UserStatus status
) {}

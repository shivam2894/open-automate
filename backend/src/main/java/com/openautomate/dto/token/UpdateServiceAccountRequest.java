package com.openautomate.dto.token;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateServiceAccountRequest(
        @Size(max = 1024, message = "Description must not exceed 1024 characters")
        String description,

        @Pattern(regexp = "^(MAINTAINER|VIEWER)$", message = "Service account role must be MAINTAINER or VIEWER")
        String role,

        @Pattern(regexp = "^(ACTIVE|SUSPENDED|REVOKED)$", message = "Status must be ACTIVE, SUSPENDED, or REVOKED")
        String status
) {}

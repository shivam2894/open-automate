package com.openautomate.dto.token;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateServiceAccountRequest(
        @NotBlank(message = "Service account name must not be blank")
        @Size(min = 2, max = 128, message = "Service account name must be between 2 and 128 characters")
        String name,

        @Size(max = 1024, message = "Description must not exceed 1024 characters")
        String description,

        @Pattern(regexp = "^(MAINTAINER|VIEWER)$", message = "Service account role must be MAINTAINER or VIEWER")
        String role
) {}

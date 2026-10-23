package com.openautomate.dto.token;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateApiTokenRequest(
        @NotBlank(message = "Token name must not be blank")
        @Size(min = 2, max = 128, message = "Token name must be between 2 and 128 characters")
        String name,

        @Min(value = 1, message = "Expiration must be at least 1 day")
        @Max(value = 365, message = "Expiration cannot exceed 365 days")
        Integer expiresInDays,

        @Size(max = 255, message = "Scopes must not exceed 255 characters")
        String scopes
) {}

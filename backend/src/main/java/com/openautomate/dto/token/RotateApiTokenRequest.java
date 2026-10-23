package com.openautomate.dto.token;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record RotateApiTokenRequest(
        @Min(value = 1, message = "Expiration must be at least 1 day")
        @Max(value = 365, message = "Expiration cannot exceed 365 days")
        Integer expiresInDays
) {}

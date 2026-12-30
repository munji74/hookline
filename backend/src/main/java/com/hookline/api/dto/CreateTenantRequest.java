package com.hookline.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTenantRequest(
        @NotBlank(message = "Tenant name is required")
        @Size(max = 255, message = "Tenant name must not exceed 255 characters")
        String name,

        @Min(value = 1, message = "rateLimitPerMinute must be at least 1")
        @Max(value = 100000, message = "rateLimitPerMinute must not exceed 100000")
        Integer rateLimitPerMinute
) {
}

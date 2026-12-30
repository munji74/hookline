package com.hookline.api.dto;

import com.hookline.service.TenantService;

import java.time.Instant;
import java.util.UUID;

public record CreateTenantResponse(
        UUID id,
        String name,
        String apiKey,
        String signingSecret,
        int rateLimitPerMinute,
        boolean active,
        Instant createdAt
) {
    public static CreateTenantResponse from(TenantService.CreatedTenant created) {
        var tenant = created.tenant();
        return new CreateTenantResponse(
                tenant.getId(),
                tenant.getName(),
                created.rawApiKey(),
                created.rawSigningSecret(),
                tenant.getRateLimitPerMinute(),
                tenant.isActive(),
                tenant.getCreatedAt()
        );
    }
}

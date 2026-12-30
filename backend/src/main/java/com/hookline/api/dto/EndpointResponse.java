package com.hookline.api.dto;

import com.hookline.domain.WebhookEndpoint;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EndpointResponse(
        UUID id,
        String url,
        List<String> eventTypes,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
    public static EndpointResponse from(WebhookEndpoint endpoint) {
        return new EndpointResponse(
                endpoint.getId(),
                endpoint.getUrl(),
                List.copyOf(endpoint.getEventTypes()),
                endpoint.isActive(),
                endpoint.getCreatedAt(),
                endpoint.getUpdatedAt()
        );
    }
}

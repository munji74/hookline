package com.hookline.api.dto;

import com.hookline.domain.Event;
import com.hookline.domain.EventStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record EventResponse(
        UUID id,
        String idempotencyKey,
        String eventType,
        Map<String, Object> payload,
        EventStatus status,
        Instant createdAt
) {
    public static EventResponse from(Event event) {
        return new EventResponse(
                event.getId(),
                event.getIdempotencyKey(),
                event.getEventType(),
                event.getPayload(),
                event.getStatus(),
                event.getCreatedAt()
        );
    }
}

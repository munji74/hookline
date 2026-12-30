package com.hookline.api.dto;

import com.hookline.domain.DeliveryAttempt;
import com.hookline.domain.DeliveryAttemptStatus;

import java.time.Instant;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        UUID eventId,
        UUID endpointId,
        int attemptNumber,
        Integer responseStatus,
        String responseBody,
        Long latencyMs,
        String errorMessage,
        DeliveryAttemptStatus status,
        Instant createdAt
) {
    public static DeliveryAttemptResponse from(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.getId(),
                attempt.getEvent().getId(),
                attempt.getEndpoint().getId(),
                attempt.getAttemptNumber(),
                attempt.getResponseStatus(),
                attempt.getResponseBody(),
                attempt.getLatencyMs(),
                attempt.getErrorMessage(),
                attempt.getStatus(),
                attempt.getCreatedAt()
        );
    }
}

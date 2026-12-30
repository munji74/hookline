package com.hookline.messaging;

import java.util.UUID;

public record DeliveryJob(
        UUID eventId,
        UUID endpointId,
        UUID tenantId,
        int attemptNumber
) {
}

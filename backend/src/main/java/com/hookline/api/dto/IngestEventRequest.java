package com.hookline.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record IngestEventRequest(
        @NotBlank(message = "eventType is required")
        @Size(max = 255, message = "eventType must not exceed 255 characters")
        String eventType,

        @NotNull(message = "payload is required")
        Map<String, Object> payload
) {
}

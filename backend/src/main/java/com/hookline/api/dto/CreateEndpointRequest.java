package com.hookline.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateEndpointRequest(
        @NotBlank(message = "Webhook URL is required")
        @Size(max = 2048, message = "Webhook URL must not exceed 2048 characters")
        @Pattern(regexp = "^https?://.+", message = "Webhook URL must start with http:// or https://")
        String url,

        @NotEmpty(message = "At least one event type is required")
        List<@NotBlank(message = "Event type must not be blank") String> eventTypes
) {
}

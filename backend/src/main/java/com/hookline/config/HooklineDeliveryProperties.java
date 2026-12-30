package com.hookline.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "hookline.delivery")
public record HooklineDeliveryProperties(
        int maxAttempts,
        List<Long> retryDelaysMs,
        int connectTimeoutMs,
        int readTimeoutMs,
        int maxResponseBodyLength
) {
    public HooklineDeliveryProperties {
        if (maxAttempts < 1) {
            maxAttempts = 3;
        }
        if (retryDelaysMs == null || retryDelaysMs.isEmpty()) {
            retryDelaysMs = List.of(10_000L, 60_000L, 300_000L);
        }
        if (connectTimeoutMs <= 0) {
            connectTimeoutMs = 5_000;
        }
        if (readTimeoutMs <= 0) {
            readTimeoutMs = 10_000;
        }
        if (maxResponseBodyLength <= 0) {
            maxResponseBodyLength = 2048;
        }
    }
}

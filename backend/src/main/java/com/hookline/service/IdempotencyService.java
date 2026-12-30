package com.hookline.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdempotencyService {

    public static final String PENDING_MARKER = "PENDING";
    private static final Duration TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisTemplate;

    public IdempotencyService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public boolean tryAcquire(UUID tenantId, String idempotencyKey) {
        String key = buildKey(tenantId, idempotencyKey);
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, PENDING_MARKER, TTL);
        return Boolean.TRUE.equals(acquired);
    }

    public void storeEventId(UUID tenantId, String idempotencyKey, UUID eventId) {
        String key = buildKey(tenantId, idempotencyKey);
        redisTemplate.opsForValue().set(key, eventId.toString(), TTL);
    }

    public Optional<String> getValue(UUID tenantId, String idempotencyKey) {
        String key = buildKey(tenantId, idempotencyKey);
        return Optional.ofNullable(redisTemplate.opsForValue().get(key));
    }

    public void release(UUID tenantId, String idempotencyKey) {
        redisTemplate.delete(buildKey(tenantId, idempotencyKey));
    }

    public String buildKey(UUID tenantId, String idempotencyKey) {
        return "idempotency:" + tenantId + ":" + idempotencyKey;
    }
}

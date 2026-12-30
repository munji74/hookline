package com.hookline.service;

import com.hookline.api.error.RateLimitExceededException;
import com.hookline.domain.Tenant;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class RateLimiterService {

    private static final long WINDOW_SECONDS = 60L;

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            local ttl = redis.call('TTL', KEYS[1])
            return {current, ttl}
            """, List.class);

    private final StringRedisTemplate redisTemplate;

    public RateLimiterService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public RateLimitResult checkAndConsume(Tenant tenant) {
        int limit = tenant.getRateLimitPerMinute();
        long epochMinute = Instant.now().getEpochSecond() / WINDOW_SECONDS;
        String key = "ratelimit:" + tenant.getId() + ":" + epochMinute;

        @SuppressWarnings("unchecked")
        List<Long> result = (List<Long>) redisTemplate.execute(
                RATE_LIMIT_SCRIPT,
                List.of(key),
                String.valueOf(WINDOW_SECONDS)
        );

        if (result == null || result.size() < 2) {
            throw new IllegalStateException("Unexpected Redis rate limit script result");
        }

        long currentCount = result.get(0);
        long ttl = Math.max(1L, result.get(1));

        if (currentCount > limit) {
            throw new RateLimitExceededException(ttl);
        }

        int remaining = (int) Math.max(0L, limit - currentCount);
        return new RateLimitResult(limit, remaining, ttl);
    }

    public record RateLimitResult(int limit, int remaining, long resetSeconds) {
    }
}

package com.payments.fraud;

import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Counts payments per card per minute in Redis: key fraud:vel:{token}:{epochMinute}. */
@Component
@RequiredArgsConstructor
public class VelocityCounter {
    private final StringRedisTemplate redis;

    public long incrementAndGet(String cardToken) {
        String key = "fraud:vel:" + cardToken + ":" + (Instant.now().getEpochSecond() / 60);
        Long count = redis.opsForValue().increment(key);
        redis.expire(key, Duration.ofMinutes(2));
        return count == null ? 0 : count;
    }
}

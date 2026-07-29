package com.fraudengine.engine.rules;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Null Object facade over Redis: every method returns a safe neutral value (null / false)
 * when Redis is unavailable or the circuit breaker is open, so callers never need to
 * handle Redis failures explicitly — they observe the same interface whether Redis is up or down.
 */
@Component
public class RedisCircuitBreakerFacade {

    private final StringRedisTemplate redis;
    private final CircuitBreaker circuitBreaker;

    public RedisCircuitBreakerFacade(StringRedisTemplate redis, CircuitBreakerRegistry registry) {
        this.redis = redis;
        this.circuitBreaker = registry.circuitBreaker("redis");
    }

    /**
     * Records a velocity event and returns the window count.
     * Returns null on Redis unavailability — callers treat null as 0 (no flag).
     */
    public Long velocityRecord(String key, String memberId, double score, double windowStartScore, Duration ttl) {
        try {
            return circuitBreaker.executeSupplier(() -> {
                redis.opsForZSet().add(key, memberId, score);
                redis.opsForZSet().removeRangeByScore(key, 0, windowStartScore);
                redis.expire(key, ttl);
                return redis.opsForZSet().zCard(key);
            });
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Checks for a duplicate fingerprint and registers it if new.
     * Returns false on Redis unavailability — safe default (no false block).
     */
    public boolean isDuplicate(String key, String transactionId, Duration ttl) {
        try {
            return circuitBreaker.executeSupplier(() -> {
                Boolean exists = redis.hasKey(key);
                if (Boolean.FALSE.equals(exists)) {
                    redis.opsForValue().set(key, transactionId, ttl);
                }
                return Boolean.TRUE.equals(exists);
            });
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Fetches the last known country for an account and updates it to the new value.
     * Returns null on Redis unavailability — callers treat null as "no prior location" (no flag).
     */
    public String getAndSetLocation(String key, String newCountry, Duration ttl) {
        try {
            return circuitBreaker.executeSupplier(() -> {
                String last = redis.opsForValue().get(key);
                redis.opsForValue().set(key, newCountry, ttl);
                return last;
            });
        } catch (Exception e) {
            return null;
        }
    }
}

package com.fraudengine.engine.rules;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisCircuitBreakerFacadeTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ZSetOperations<String, String> zSetOps;
    @Mock ValueOperations<String, String> valueOps;

    private RedisCircuitBreakerFacade facade;
    private CircuitBreaker circuitBreaker;

    @BeforeEach
    void setUp() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(2)
                .failureRateThreshold(100)
                .waitDurationInOpenState(Duration.ofMinutes(10))
                .build();
        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(config);
        circuitBreaker = registry.circuitBreaker("redis");
        facade = new RedisCircuitBreakerFacade(redisTemplate, registry);
    }

    // --- velocityRecord ---

    @Test
    void velocityRecord_redisAvailable_returnsCount() {
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        when(zSetOps.add(anyString(), anyString(), anyDouble())).thenReturn(true);
        when(zSetOps.removeRangeByScore(anyString(), anyDouble(), anyDouble())).thenReturn(0L);
        when(redisTemplate.expire(anyString(), any())).thenReturn(true);
        when(zSetOps.zCard(anyString())).thenReturn(3L);

        Long count = facade.velocityRecord("key", "id", 1000.0, 500.0, Duration.ofSeconds(120));

        assertThat(count).isEqualTo(3L);
    }

    @Test
    void velocityRecord_circuitOpen_returnsNull() {
        forceCircuitOpen();

        Long count = facade.velocityRecord("key", "id", 1000.0, 500.0, Duration.ofSeconds(120));

        assertThat(count).isNull();
    }

    // --- isDuplicate ---

    @Test
    void isDuplicate_redisAvailable_newKey_returnsFalse() {
        when(redisTemplate.hasKey(anyString())).thenReturn(Boolean.FALSE);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        boolean result = facade.isDuplicate("dup:key", "txn-1", Duration.ofSeconds(300));

        assertThat(result).isFalse();
    }

    @Test
    void isDuplicate_redisAvailable_existingKey_returnsTrue() {
        when(redisTemplate.hasKey(anyString())).thenReturn(Boolean.TRUE);

        boolean result = facade.isDuplicate("dup:key", "txn-1", Duration.ofSeconds(300));

        assertThat(result).isTrue();
    }

    @Test
    void isDuplicate_circuitOpen_returnsFalse() {
        forceCircuitOpen();

        boolean result = facade.isDuplicate("dup:key", "txn-1", Duration.ofSeconds(300));

        assertThat(result).isFalse();
    }

    // --- getAndSetLocation ---

    @Test
    void getAndSetLocation_redisAvailable_returnsPreviousCountry() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("geo:acc-1")).thenReturn("ZA");

        String last = facade.getAndSetLocation("geo:acc-1", "US", Duration.ofDays(30));

        assertThat(last).isEqualTo("ZA");
    }

    @Test
    void getAndSetLocation_circuitOpen_returnsNull() {
        forceCircuitOpen();

        String last = facade.getAndSetLocation("geo:acc-1", "US", Duration.ofDays(30));

        assertThat(last).isNull();
    }

    private void forceCircuitOpen() {
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        when(zSetOps.add(anyString(), anyString(), anyDouble())).thenThrow(new RuntimeException("Redis down"));
        facade.velocityRecord("key", "id", 1.0, 0.0, Duration.ofSeconds(1));
        facade.velocityRecord("key", "id", 1.0, 0.0, Duration.ofSeconds(1));
    }
}

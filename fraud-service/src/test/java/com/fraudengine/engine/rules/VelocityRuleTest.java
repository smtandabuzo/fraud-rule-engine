package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.util.TransactionFixtures;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VelocityRuleTest {

    @Mock RedisCircuitBreakerFacade redis;
    @Mock RuleConfigService ruleConfigService;

    private VelocityRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(40);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new VelocityRule(redis, 60, 5, ruleConfigService, ObservationRegistry.NOOP);
    }

    @ParameterizedTest(name = "count={0} → triggered={1}, score={2}")
    @CsvSource({
        "1,  false, 0",    // well within limit
        "4,  false, 0",    // one below limit
        "5,  false, 0",    // at limit — rule fires on count > limit, not >=
        "6,  true,  40",   // one above limit
        "10, true,  40"    // well above limit
    })
    void evaluate_countBoundaries(long count, boolean expectedTriggered, int expectedScore) {
        when(redis.velocityRecord(anyString(), anyString(), anyDouble(), anyDouble(), any(Duration.class))).thenReturn(count);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isEqualTo(expectedTriggered);
        assertThat(result.score()).isEqualTo(expectedScore);
        if (expectedTriggered) assertThat(result.reason()).contains(String.valueOf(count));
    }

    @Test
    void evaluate_nullCount_doesNotTrigger() {
        when(redis.velocityRecord(anyString(), anyString(), anyDouble(), anyDouble(), any(Duration.class))).thenReturn(null);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void evaluate_redisUnavailable_doesNotTrigger() {
        when(redis.velocityRecord(anyString(), anyString(), anyDouble(), anyDouble(), any(Duration.class))).thenReturn(null);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("VELOCITY_CHECK");
        assertThat(rule.maxScore()).isEqualTo(40);
    }
}

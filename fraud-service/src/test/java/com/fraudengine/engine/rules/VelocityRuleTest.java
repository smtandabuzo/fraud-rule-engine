package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.util.TransactionFixtures;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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

    @Test
    void evaluate_countWithinLimit_doesNotTrigger() {
        when(redis.velocityRecord(anyString(), anyString(), anyDouble(), anyDouble(), any(Duration.class))).thenReturn(3L);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
        assertThat(result.ruleName()).isEqualTo("VELOCITY_CHECK");
    }

    @Test
    void evaluate_countAtExactLimit_doesNotTrigger() {
        when(redis.velocityRecord(anyString(), anyString(), anyDouble(), anyDouble(), any(Duration.class))).thenReturn(5L);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void evaluate_countExceedsLimit_triggers() {
        when(redis.velocityRecord(anyString(), anyString(), anyDouble(), anyDouble(), any(Duration.class))).thenReturn(6L);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(40);
        assertThat(result.reason()).contains("6");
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

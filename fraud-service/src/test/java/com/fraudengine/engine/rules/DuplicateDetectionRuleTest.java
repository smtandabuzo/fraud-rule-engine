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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DuplicateDetectionRuleTest {

    @Mock RedisCircuitBreakerFacade redis;
    @Mock RuleConfigService ruleConfigService;

    private DuplicateDetectionRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(55);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new DuplicateDetectionRule(redis, 300, ruleConfigService, ObservationRegistry.NOOP);
    }

    @Test
    void evaluate_newFingerprint_doesNotTrigger() {
        when(redis.isDuplicate(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_existingFingerprint_triggers() {
        when(redis.isDuplicate(anyString(), anyString(), any(Duration.class))).thenReturn(true);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(55);
        assertThat(result.reason()).contains("Duplicate");
    }

    @Test
    void evaluate_redisUnavailable_doesNotTrigger() {
        when(redis.isDuplicate(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("DUPLICATE_DETECTION");
        assertThat(rule.maxScore()).isEqualTo(55);
    }
}

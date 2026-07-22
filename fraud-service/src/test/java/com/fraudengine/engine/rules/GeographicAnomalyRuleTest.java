package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GeographicAnomalyRuleTest {

    @Mock RedisCircuitBreakerFacade redis;

    private GeographicAnomalyRule rule;

    @BeforeEach
    void setUp() {
        rule = new GeographicAnomalyRule(redis);
    }

    @Test
    void evaluate_noLastLocation_establishesBaseline() {
        when(redis.getAndSetLocation(anyString(), anyString(), any(Duration.class))).thenReturn(null);

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("ZA"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
        assertThat(result.reason()).contains("baseline");
    }

    @Test
    void evaluate_sameCountry_doesNotTrigger() {
        when(redis.getAndSetLocation(anyString(), anyString(), any(Duration.class))).thenReturn("ZA");

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("ZA"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_differentCountry_triggers() {
        when(redis.getAndSetLocation(anyString(), anyString(), any(Duration.class))).thenReturn("ZA");

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("NG"));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(45);
        assertThat(result.reason()).contains("ZA").contains("NG");
    }

    @Test
    void evaluate_redisUnavailable_doesNotTrigger() {
        when(redis.getAndSetLocation(anyString(), anyString(), any(Duration.class))).thenReturn(null);

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("ZA"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("GEOGRAPHIC_ANOMALY");
        assertThat(rule.maxScore()).isEqualTo(45);
    }
}

package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GeographicAnomalyRuleTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;

    private GeographicAnomalyRule rule;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        rule = new GeographicAnomalyRule(redisTemplate);
    }

    @Test
    void evaluate_noLastLocation_establishesBaseline() {
        when(valueOps.get(anyString())).thenReturn(null);

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("ZA"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
        assertThat(result.reason()).contains("baseline");
    }

    @Test
    void evaluate_sameCountry_doesNotTrigger() {
        when(valueOps.get(anyString())).thenReturn("ZA");

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("ZA"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_differentCountry_triggers() {
        when(valueOps.get(anyString())).thenReturn("ZA");

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("NG"));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(45);
        assertThat(result.reason()).contains("ZA").contains("NG");
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("GEOGRAPHIC_ANOMALY");
        assertThat(rule.maxScore()).isEqualTo(45);
    }
}

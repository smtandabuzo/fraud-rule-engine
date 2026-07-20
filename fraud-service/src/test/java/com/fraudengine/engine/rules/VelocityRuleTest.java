package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VelocityRuleTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ZSetOperations<String, String> zSetOps;

    private VelocityRule rule;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        when(zSetOps.add(anyString(), anyString(), anyDouble())).thenReturn(true);
        when(zSetOps.removeRangeByScore(anyString(), anyDouble(), anyDouble())).thenReturn(0L);
        when(redisTemplate.expire(anyString(), any())).thenReturn(true);

        rule = new VelocityRule(redisTemplate, 60, 5);
    }

    @Test
    void evaluate_countWithinLimit_doesNotTrigger() {
        when(zSetOps.zCard(anyString())).thenReturn(3L);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
        assertThat(result.ruleName()).isEqualTo("VELOCITY_CHECK");
    }

    @Test
    void evaluate_countAtExactLimit_doesNotTrigger() {
        when(zSetOps.zCard(anyString())).thenReturn(5L);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void evaluate_countExceedsLimit_triggers() {
        when(zSetOps.zCard(anyString())).thenReturn(6L);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(40);
        assertThat(result.reason()).contains("6");
    }

    @Test
    void evaluate_nullCount_doesNotTrigger() {
        when(zSetOps.zCard(anyString())).thenReturn(null);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("VELOCITY_CHECK");
        assertThat(rule.maxScore()).isEqualTo(40);
    }
}

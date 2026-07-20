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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DuplicateDetectionRuleTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;

    private DuplicateDetectionRule rule;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        rule = new DuplicateDetectionRule(redisTemplate, 300);
    }

    @Test
    void evaluate_newFingerprint_doesNotTrigger() {
        when(redisTemplate.hasKey(anyString())).thenReturn(Boolean.FALSE);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
        verify(valueOps).set(anyString(), anyString(), any());
    }

    @Test
    void evaluate_existingFingerprint_triggers() {
        when(redisTemplate.hasKey(anyString())).thenReturn(Boolean.TRUE);

        RuleResult result = rule.evaluate(TransactionFixtures.standard());

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(55);
        assertThat(result.reason()).contains("Duplicate");
        verify(valueOps, never()).set(anyString(), anyString(), any());
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("DUPLICATE_DETECTION");
        assertThat(rule.maxScore()).isEqualTo(55);
    }
}

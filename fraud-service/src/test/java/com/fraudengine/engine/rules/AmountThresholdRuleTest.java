package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class AmountThresholdRuleTest {

    private AmountThresholdRule rule;

    @BeforeEach
    void setUp() {
        rule = new AmountThresholdRule(new BigDecimal("50000"));
    }

    @Test
    void evaluate_amountAboveThreshold_triggersWithFullScore() {
        RuleResult result = rule.evaluate(TransactionFixtures.withAmount(new BigDecimal("50001")));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(50);
        assertThat(result.ruleName()).isEqualTo("AMOUNT_THRESHOLD");
    }

    @Test
    void evaluate_amountExactlyAtThreshold_doesNotTrigger() {
        RuleResult result = rule.evaluate(TransactionFixtures.withAmount(new BigDecimal("50000")));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_amountBelowThreshold_doesNotTrigger() {
        RuleResult result = rule.evaluate(TransactionFixtures.withAmount(new BigDecimal("100")));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("AMOUNT_THRESHOLD");
        assertThat(rule.maxScore()).isEqualTo(50);
    }
}

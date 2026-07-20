package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantRiskRuleTest {

    private MerchantRiskRule rule;

    @BeforeEach
    void setUp() {
        rule = new MerchantRiskRule("7995,6211,4829");
    }

    @ParameterizedTest(name = "high-risk MCC={0}")
    @ValueSource(strings = {"7995", "6211", "4829"})
    void evaluate_highRiskMcc_triggers(String mcc) {
        RuleResult result = rule.evaluate(TransactionFixtures.withMcc(mcc));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(35);
        assertThat(result.reason()).contains(mcc);
    }

    @ParameterizedTest(name = "normal MCC={0}")
    @ValueSource(strings = {"5411", "5812", "7011"})
    void evaluate_normalMcc_doesNotTrigger(String mcc) {
        RuleResult result = rule.evaluate(TransactionFixtures.withMcc(mcc));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("MERCHANT_RISK");
        assertThat(rule.maxScore()).isEqualTo(35);
    }
}

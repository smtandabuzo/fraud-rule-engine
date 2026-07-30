package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.util.TransactionFixtures;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class MerchantRiskRuleTest {

    @Mock RuleConfigService ruleConfigService;

    private MerchantRiskRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(35);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new MerchantRiskRule("7995,6211,4829", ruleConfigService, ObservationRegistry.NOOP);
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

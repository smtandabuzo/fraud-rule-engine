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

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class AmountThresholdRuleTest {

    @Mock RuleConfigService ruleConfigService;

    private AmountThresholdRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(50);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new AmountThresholdRule(new BigDecimal("50000"), ruleConfigService, ObservationRegistry.NOOP);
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
    void evaluate_configuredThresholdOverridesDefault() {
        lenient().when(ruleConfigService.getParameter("AMOUNT_THRESHOLD", "threshold"))
                .thenReturn(Optional.of("10000"));

        RuleResult result = rule.evaluate(TransactionFixtures.withAmount(new BigDecimal("15000")));

        assertThat(result.triggered()).isTrue();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("AMOUNT_THRESHOLD");
        assertThat(rule.maxScore()).isEqualTo(50);
    }
}

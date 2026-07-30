package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.util.TransactionFixtures;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @ParameterizedTest(name = "amount={0} → triggered={1}, score={2}")
    @CsvSource({
        "99999999, true,  50",   // well above threshold
        "50001,    true,  50",   // one above threshold
        "50000,    false, 0",    // at threshold — rule fires on amount > threshold, not >=
        "49999,    false, 0",    // one below threshold
        "1,        false, 0"     // well below threshold
    })
    void evaluate_amountBoundaries(String amountStr, boolean expectedTriggered, int expectedScore) {
        RuleResult result = rule.evaluate(TransactionFixtures.withAmount(new BigDecimal(amountStr)));

        assertThat(result.triggered()).isEqualTo(expectedTriggered);
        assertThat(result.score()).isEqualTo(expectedScore);
        if (expectedTriggered) assertThat(result.ruleName()).isEqualTo("AMOUNT_THRESHOLD");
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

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
class TimeOfDayRuleTest {

    @Mock RuleConfigService ruleConfigService;

    private TimeOfDayRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(20);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new TimeOfDayRule(ruleConfigService, ObservationRegistry.NOOP);
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("TIME_OF_DAY");
        assertThat(rule.maxScore()).isEqualTo(20);
    }

    @ParameterizedTest(name = "suspicious SAST hour={0}")
    @ValueSource(ints = {0, 1, 2, 3, 4})
    void evaluate_earlyHours_triggers(int hour) {
        RuleResult result = rule.evaluate(TransactionFixtures.atSastHour(hour));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(20);
        assertThat(result.reason()).contains(String.valueOf(hour));
    }

    @ParameterizedTest(name = "normal SAST hour={0}")
    @ValueSource(ints = {5, 9, 12, 17, 23})
    void evaluate_normalHours_doesNotTrigger(int hour) {
        RuleResult result = rule.evaluate(TransactionFixtures.atSastHour(hour));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }
}

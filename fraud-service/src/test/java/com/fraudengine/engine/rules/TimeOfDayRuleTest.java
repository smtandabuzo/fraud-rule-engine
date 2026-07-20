package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TimeOfDayRuleTest {

    private TimeOfDayRule rule;

    @BeforeEach
    void setUp() {
        rule = new TimeOfDayRule();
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

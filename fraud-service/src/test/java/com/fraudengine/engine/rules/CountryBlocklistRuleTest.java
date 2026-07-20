package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CountryBlocklistRuleTest {

    private CountryBlocklistRule rule;

    @BeforeEach
    void setUp() {
        rule = new CountryBlocklistRule("NG,KP,IR");
    }

    @ParameterizedTest(name = "blocked country={0}")
    @ValueSource(strings = {"NG", "KP", "IR"})
    void evaluate_blockedCountry_triggersWithFullScore(String country) {
        RuleResult result = rule.evaluate(TransactionFixtures.withCountry(country));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(80);
        assertThat(result.reason()).contains(country);
    }

    @ParameterizedTest(name = "allowed country={0}")
    @ValueSource(strings = {"ZA", "GB", "US", "DE"})
    void evaluate_allowedCountry_doesNotTrigger(String country) {
        RuleResult result = rule.evaluate(TransactionFixtures.withCountry(country));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("COUNTRY_BLOCKLIST");
        assertThat(rule.maxScore()).isEqualTo(80);
    }
}

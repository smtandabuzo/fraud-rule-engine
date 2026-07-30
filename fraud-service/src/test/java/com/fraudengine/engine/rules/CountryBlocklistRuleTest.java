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
class CountryBlocklistRuleTest {

    @Mock RuleConfigService ruleConfigService;

    private CountryBlocklistRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(80);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new CountryBlocklistRule("NG,KP,IR", ruleConfigService, ObservationRegistry.NOOP);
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
    void evaluate_configuredBlocklistOverridesDefault() {
        lenient().when(ruleConfigService.getParameter("COUNTRY_BLOCKLIST", "blocked-countries"))
                .thenReturn(Optional.of("ZA,US"));

        RuleResult result = rule.evaluate(TransactionFixtures.withCountry("ZA"));

        assertThat(result.triggered()).isTrue();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("COUNTRY_BLOCKLIST");
        assertThat(rule.maxScore()).isEqualTo(80);
    }
}

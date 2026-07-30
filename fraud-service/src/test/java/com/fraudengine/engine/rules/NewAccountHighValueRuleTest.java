package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.util.TransactionFixtures;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class NewAccountHighValueRuleTest {

    @Mock RuleConfigService ruleConfigService;

    private NewAccountHighValueRule rule;

    @BeforeEach
    void setUp() {
        lenient().when(ruleConfigService.getWeight(anyString())).thenReturn(40);
        lenient().when(ruleConfigService.getParameter(anyString(), anyString())).thenReturn(Optional.empty());
        rule = new NewAccountHighValueRule(new BigDecimal("10000"), ruleConfigService, ObservationRegistry.NOOP);
    }

    @Test
    void evaluate_newAccountAboveThreshold_triggers() {
        Transaction txn = new Transaction(
                "txn-001", "EXT-001", "CUST001", "NEW-ACC-001", "MERCH001",
                "5411", new BigDecimal("15000"), "ZAR", "ZA", "10.0.0.1", Instant.now());

        RuleResult result = rule.evaluate(txn);

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(40);
    }

    @Test
    void evaluate_newAccountBelowThreshold_doesNotTrigger() {
        RuleResult result = rule.evaluate(TransactionFixtures.withAccountId("NEW-ACC-001"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_establishedAccountHighValue_doesNotTrigger() {
        Transaction txn = new Transaction(
                "txn-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", new BigDecimal("20000"), "ZAR", "ZA", "10.0.0.1", Instant.now());

        RuleResult result = rule.evaluate(txn);

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void evaluate_newAccountAtExactThreshold_doesNotTrigger() {
        Transaction txn = new Transaction(
                "txn-001", "EXT-001", "CUST001", "NEW-ACC-001", "MERCH001",
                "5411", new BigDecimal("10000"), "ZAR", "ZA", "10.0.0.1", Instant.now());

        RuleResult result = rule.evaluate(txn);

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void evaluate_newCustomerPrefixHighValue_triggers() {
        Transaction txn = new Transaction(
                "txn-001", "EXT-001", "NEW-CUST-001", "ACC-REGULAR", "MERCH001",
                "5411", new BigDecimal("15000"), "ZAR", "ZA", "10.0.0.1", Instant.now());

        assertThat(rule.evaluate(txn).triggered()).isTrue();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("NEW_ACCOUNT_HIGH_VALUE");
        assertThat(rule.maxScore()).isEqualTo(40);
    }
}

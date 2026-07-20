package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class NewAccountHighValueRuleTest {

    private NewAccountHighValueRule rule;

    @BeforeEach
    void setUp() {
        rule = new NewAccountHighValueRule(new BigDecimal("10000"));
    }

    @Test
    void evaluate_newAccountAboveThreshold_triggers() {
        RuleResult result = rule.evaluate(
                TransactionFixtures.withAccountId("NEW-ACC-001")
        );
        // standard amount is 1000, below threshold
        assertThat(result.triggered()).isFalse();

        // now with high amount
        var txn = new com.fraudengine.domain.model.Transaction(
                "txn-001", "EXT-001", "CUST001", "NEW-ACC-001", "MERCH001",
                "5411", new BigDecimal("15000"), "ZAR", "ZA",
                "10.0.0.1", java.time.Instant.now()
        );
        RuleResult triggered = rule.evaluate(txn);
        assertThat(triggered.triggered()).isTrue();
        assertThat(triggered.score()).isEqualTo(40);
    }

    @Test
    void evaluate_establishedAccountHighValue_doesNotTrigger() {
        var txn = new com.fraudengine.domain.model.Transaction(
                "txn-001", "EXT-001", "CUST001", "ACC001", "MERCH001",
                "5411", new BigDecimal("20000"), "ZAR", "ZA",
                "10.0.0.1", java.time.Instant.now()
        );
        RuleResult result = rule.evaluate(txn);

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_newAccountBelowThreshold_doesNotTrigger() {
        var txn = new com.fraudengine.domain.model.Transaction(
                "txn-001", "EXT-001", "CUST001", "NEW-001", "MERCH001",
                "5411", new BigDecimal("500"), "ZAR", "ZA",
                "10.0.0.1", java.time.Instant.now()
        );
        RuleResult result = rule.evaluate(txn);

        assertThat(result.triggered()).isFalse();
    }

    @Test
    void evaluate_newCustomerPrefixHighValue_triggers() {
        var txn = new com.fraudengine.domain.model.Transaction(
                "txn-001", "EXT-001", "NEW-CUST-001", "ACC-REGULAR", "MERCH001",
                "5411", new BigDecimal("15000"), "ZAR", "ZA",
                "10.0.0.1", java.time.Instant.now()
        );
        RuleResult result = rule.evaluate(txn);

        assertThat(result.triggered()).isTrue();
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("NEW_ACCOUNT_HIGH_VALUE");
        assertThat(rule.maxScore()).isEqualTo(40);
    }
}

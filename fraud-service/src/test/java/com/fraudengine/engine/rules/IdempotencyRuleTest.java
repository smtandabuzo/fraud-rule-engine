package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.util.TransactionFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyRuleTest {

    @Mock FraudEvaluationRepository fraudEvaluationRepository;

    private IdempotencyRule rule;

    @BeforeEach
    void setUp() {
        rule = new IdempotencyRule(fraudEvaluationRepository);
    }

    @Test
    void evaluate_newTransactionId_doesNotTrigger() {
        when(fraudEvaluationRepository.existsByTransactionId("txn-new-001")).thenReturn(false);

        RuleResult result = rule.evaluate(TransactionFixtures.withTransactionId("txn-new-001"));

        assertThat(result.triggered()).isFalse();
        assertThat(result.score()).isZero();
    }

    @Test
    void evaluate_existingTransactionId_triggers() {
        when(fraudEvaluationRepository.existsByTransactionId("txn-duplicate-001")).thenReturn(true);

        RuleResult result = rule.evaluate(TransactionFixtures.withTransactionId("txn-duplicate-001"));

        assertThat(result.triggered()).isTrue();
        assertThat(result.score()).isEqualTo(60);
        assertThat(result.reason()).contains("txn-duplicate-001");
    }

    @Test
    void name_returnsExpectedConstant() {
        assertThat(rule.name()).isEqualTo("IDEMPOTENCY_CHECK");
        assertThat(rule.maxScore()).isEqualTo(60);
    }
}

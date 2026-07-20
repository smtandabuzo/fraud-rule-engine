package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import org.springframework.stereotype.Component;

@Component
public class IdempotencyRule implements FraudRule {

    private final FraudEvaluationRepository fraudEvaluationRepository;

    public IdempotencyRule(FraudEvaluationRepository fraudEvaluationRepository) {
        this.fraudEvaluationRepository = fraudEvaluationRepository;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        boolean exists = fraudEvaluationRepository.existsByTransactionId(transaction.transactionId());
        return new RuleResult(
                name(), exists, exists ? 60 : 0,
                exists
                        ? "Transaction ID already evaluated: " + transaction.transactionId()
                        : "Transaction ID is unique"
        );
    }

    @Override public String name()        { return "IDEMPOTENCY_CHECK"; }
    @Override public String description() { return "Flags duplicate transaction submissions based on transactionId"; }
    @Override public int maxScore()       { return 60; }
}

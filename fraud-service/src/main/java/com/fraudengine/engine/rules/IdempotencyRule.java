package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import org.springframework.stereotype.Component;

@Component
public class IdempotencyRule implements FraudRule {

    private final FraudEvaluationRepository fraudEvaluationRepository;
    private final RuleConfigService ruleConfigService;

    public IdempotencyRule(FraudEvaluationRepository fraudEvaluationRepository, RuleConfigService ruleConfigService) {
        this.fraudEvaluationRepository = fraudEvaluationRepository;
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        int weight = ruleConfigService.getWeight(name());
        boolean exists = fraudEvaluationRepository.existsByTransactionId(transaction.transactionId());
        return new RuleResult(
                name(), exists, exists ? weight : 0,
                exists
                        ? "Transaction ID already evaluated: " + transaction.transactionId()
                        : "Transaction ID is unique"
        );
    }

    @Override public String name()        { return "IDEMPOTENCY_CHECK"; }
    @Override public String description() { return "Flags duplicate transaction submissions based on transactionId"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}

package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.AbstractFraudRule;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.stereotype.Component;

@Component
public class IdempotencyRule extends AbstractFraudRule {

    private final FraudEvaluationRepository fraudEvaluationRepository;

    public IdempotencyRule(FraudEvaluationRepository fraudEvaluationRepository, RuleConfigService ruleConfigService,
                          ObservationRegistry observationRegistry) {
        super(ruleConfigService, observationRegistry);
        this.fraudEvaluationRepository = fraudEvaluationRepository;
    }

    @Override
    protected RuleResult doEvaluate(Transaction transaction, int weight) {
        boolean exists = fraudEvaluationRepository.existsByTransactionId(transaction.transactionId());
        return result(exists, weight,
                "Transaction ID already evaluated: " + transaction.transactionId(),
                "Transaction ID is unique");
    }

    @Override public String name()        { return "IDEMPOTENCY_CHECK"; }
    @Override public String description() { return "Flags duplicate transaction submissions based on transactionId"; }
}

package com.fraudengine.engine;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;

public abstract class AbstractFraudRule implements FraudRule {

    protected final RuleConfigService ruleConfigService;

    protected AbstractFraudRule(RuleConfigService ruleConfigService) {
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public final RuleResult evaluate(Transaction transaction) {
        int weight = ruleConfigService.getWeight(name());
        return doEvaluate(transaction, weight);
    }

    @Override
    public int maxScore() {
        return ruleConfigService.getWeight(name());
    }

    protected abstract RuleResult doEvaluate(Transaction transaction, int weight);

    protected final RuleResult result(boolean triggered, int weight, String triggeredReason, String clearedReason) {
        return new RuleResult(name(), triggered, triggered ? weight : 0, triggered ? triggeredReason : clearedReason);
    }
}

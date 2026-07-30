package com.fraudengine.engine;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;

public abstract class AbstractFraudRule implements FraudRule {

    protected final RuleConfigService ruleConfigService;
    private final ObservationRegistry observationRegistry;

    protected AbstractFraudRule(RuleConfigService ruleConfigService, ObservationRegistry observationRegistry) {
        this.ruleConfigService = ruleConfigService;
        this.observationRegistry = observationRegistry;
    }

    @Override
    public final RuleResult evaluate(Transaction transaction) {
        int weight = ruleConfigService.getWeight(name());
        Observation observation = Observation.createNotStarted("fraud.rule", observationRegistry)
                .contextualName(name())
                .start();
        try (Observation.Scope ignored = observation.openScope()) {
            return doEvaluate(transaction, weight);
        } finally {
            observation.stop();
        }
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

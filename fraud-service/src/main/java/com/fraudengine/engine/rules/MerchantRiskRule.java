package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.AbstractFraudRule;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class MerchantRiskRule extends AbstractFraudRule {

    private final Set<String> defaultHighRiskCategories;

    public MerchantRiskRule(
            @Value("${fraud.rules.high-risk-merchant-categories:7995,6211,4829}") String categories,
            RuleConfigService ruleConfigService,
            ObservationRegistry observationRegistry) {
        super(ruleConfigService, observationRegistry);
        this.defaultHighRiskCategories = Set.of(categories.split(","));
    }

    @Override
    protected RuleResult doEvaluate(Transaction transaction, int weight) {
        Set<String> highRiskCategories = ruleConfigService.getParameter(name(), "high-risk-categories")
                .map(v -> Set.of(v.split(",")))
                .orElse(defaultHighRiskCategories);
        boolean triggered = highRiskCategories.contains(transaction.merchantCategory());
        return result(triggered, weight,
                "Merchant category " + transaction.merchantCategory() + " is classified as high risk",
                "Merchant category is within acceptable range");
    }

    @Override public String name()        { return "MERCHANT_RISK"; }
    @Override public String description() { return "Flags transactions from high-risk merchant categories (gambling, crypto, wire transfers)"; }
}

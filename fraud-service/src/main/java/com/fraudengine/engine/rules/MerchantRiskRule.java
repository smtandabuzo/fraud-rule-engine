package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class MerchantRiskRule implements FraudRule {

    private final Set<String> defaultHighRiskCategories;
    private final RuleConfigService ruleConfigService;

    public MerchantRiskRule(
            @Value("${fraud.rules.high-risk-merchant-categories:7995,6211,4829}") String categories,
            RuleConfigService ruleConfigService) {
        this.defaultHighRiskCategories = Set.of(categories.split(","));
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        Set<String> highRiskCategories = ruleConfigService.getParameter(name(), "high-risk-categories")
                .map(v -> Set.of(v.split(",")))
                .orElse(defaultHighRiskCategories);
        int weight = ruleConfigService.getWeight(name());
        boolean triggered = highRiskCategories.contains(transaction.merchantCategory());
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Merchant category " + transaction.merchantCategory() + " is classified as high risk"
                        : "Merchant category is within acceptable range"
        );
    }

    @Override public String name()        { return "MERCHANT_RISK"; }
    @Override public String description() { return "Flags transactions from high-risk merchant categories (gambling, crypto, wire transfers)"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}

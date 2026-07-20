package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class MerchantRiskRule implements FraudRule {

    private final Set<String> highRiskCategories;

    public MerchantRiskRule(@Value("${fraud.rules.high-risk-merchant-categories:7995,6211,4829}") String categories) {
        this.highRiskCategories = Set.of(categories.split(","));
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        boolean triggered = highRiskCategories.contains(transaction.merchantCategory());
        return new RuleResult(
                name(), triggered, triggered ? 35 : 0,
                triggered
                        ? "Merchant category " + transaction.merchantCategory() + " is classified as high risk"
                        : "Merchant category is within acceptable range"
        );
    }

    @Override public String name()        { return "MERCHANT_RISK"; }
    @Override public String description() { return "Flags transactions from high-risk merchant categories (gambling, crypto, wire transfers)"; }
    @Override public int maxScore()       { return 35; }
}

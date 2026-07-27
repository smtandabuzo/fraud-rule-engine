package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class AmountThresholdRule implements FraudRule {

    private final BigDecimal defaultThreshold;
    private final RuleConfigService ruleConfigService;

    public AmountThresholdRule(
            @Value("${fraud.rules.amount-threshold:50000}") BigDecimal defaultThreshold,
            RuleConfigService ruleConfigService) {
        this.defaultThreshold = defaultThreshold;
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        BigDecimal threshold = ruleConfigService.getParameter(name(), "threshold")
                .map(BigDecimal::new)
                .orElse(defaultThreshold);
        int weight = ruleConfigService.getWeight(name());
        boolean triggered = transaction.amount().compareTo(threshold) > 0;
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "Amount " + transaction.amount() + " exceeds threshold of " + threshold
                        : "Amount within acceptable range"
        );
    }

    @Override public String name()        { return "AMOUNT_THRESHOLD"; }
    @Override public String description() { return "Flags transactions exceeding R" + defaultThreshold; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}

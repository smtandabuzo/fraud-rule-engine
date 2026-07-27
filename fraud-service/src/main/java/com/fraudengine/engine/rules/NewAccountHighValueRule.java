package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class NewAccountHighValueRule implements FraudRule {

    private final BigDecimal defaultHighValueThreshold;
    private final RuleConfigService ruleConfigService;

    public NewAccountHighValueRule(
            @Value("${fraud.rules.high-value-threshold:10000}") BigDecimal defaultHighValueThreshold,
            RuleConfigService ruleConfigService) {
        this.defaultHighValueThreshold = defaultHighValueThreshold;
        this.ruleConfigService = ruleConfigService;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        BigDecimal threshold = ruleConfigService.getParameter(name(), "threshold")
                .map(BigDecimal::new)
                .orElse(defaultHighValueThreshold);
        int weight = ruleConfigService.getWeight(name());
        // In production this derives account age from an account service.
        // Demo: accounts prefixed with "NEW" represent recently onboarded accounts.
        boolean isNewAccount = transaction.accountId().startsWith("NEW") || transaction.customerId().startsWith("NEW");
        boolean isHighValue = transaction.amount().compareTo(threshold) > 0;
        boolean triggered = isNewAccount && isHighValue;
        return new RuleResult(
                name(), triggered, triggered ? weight : 0,
                triggered
                        ? "New account high-value transaction: amount=" + transaction.amount() + " threshold=" + threshold
                        : "Account age and amount within acceptable parameters"
        );
    }

    @Override public String name()        { return "NEW_ACCOUNT_HIGH_VALUE"; }
    @Override public String description() { return "Flags high-value transactions from newly onboarded accounts"; }
    @Override public int maxScore()       { return ruleConfigService.getWeight(name()); }
}

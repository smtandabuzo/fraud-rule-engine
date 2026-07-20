package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class AmountThresholdRule implements FraudRule {

    private final BigDecimal threshold;

    public AmountThresholdRule(@Value("${fraud.rules.amount-threshold:50000}") BigDecimal threshold) {
        this.threshold = threshold;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        boolean triggered = transaction.amount().compareTo(threshold) > 0;
        return new RuleResult(
                name(), triggered, triggered ? 50 : 0,
                triggered
                        ? "Amount " + transaction.amount() + " exceeds threshold of " + threshold
                        : "Amount within acceptable range"
        );
    }

    @Override public String name()        { return "AMOUNT_THRESHOLD"; }
    @Override public String description() { return "Flags transactions exceeding R" + threshold; }
    @Override public int maxScore()       { return 50; }
}

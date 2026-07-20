package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.engine.FraudRule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class NewAccountHighValueRule implements FraudRule {

    private final BigDecimal highValueThreshold;

    public NewAccountHighValueRule(@Value("${fraud.rules.high-value-threshold:10000}") BigDecimal highValueThreshold) {
        this.highValueThreshold = highValueThreshold;
    }

    @Override
    public RuleResult evaluate(Transaction transaction) {
        // In production this derives account age from an account service.
        // Demo: accounts prefixed with "NEW" represent recently onboarded accounts.
        boolean isNewAccount = transaction.accountId().startsWith("NEW") || transaction.customerId().startsWith("NEW");
        boolean isHighValue = transaction.amount().compareTo(highValueThreshold) > 0;
        boolean triggered = isNewAccount && isHighValue;
        return new RuleResult(
                name(), triggered, triggered ? 40 : 0,
                triggered
                        ? "New account high-value transaction: amount=" + transaction.amount() + " threshold=" + highValueThreshold
                        : "Account age and amount within acceptable parameters"
        );
    }

    @Override public String name()        { return "NEW_ACCOUNT_HIGH_VALUE"; }
    @Override public String description() { return "Flags high-value transactions from newly onboarded accounts"; }
    @Override public int maxScore()       { return 40; }
}

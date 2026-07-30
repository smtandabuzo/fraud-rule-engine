package com.fraudengine.engine.rules;

import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.AbstractFraudRule;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class AmountThresholdRule extends AbstractFraudRule {

    private final BigDecimal defaultThreshold;

    public AmountThresholdRule(
            @Value("${fraud.rules.amount-threshold:50000}") BigDecimal defaultThreshold,
            RuleConfigService ruleConfigService,
            ObservationRegistry observationRegistry) {
        super(ruleConfigService, observationRegistry);
        this.defaultThreshold = defaultThreshold;
    }

    @Override
    protected RuleResult doEvaluate(Transaction transaction, int weight) {
        BigDecimal threshold = ruleConfigService.getParameter(name(), "threshold")
                .map(BigDecimal::new)
                .orElse(defaultThreshold);
        boolean triggered = transaction.amount().compareTo(threshold) > 0;
        return result(triggered, weight,
                "Amount " + transaction.amount() + " exceeds threshold of " + threshold,
                "Amount within acceptable range");
    }

    @Override public String name()        { return "AMOUNT_THRESHOLD"; }
    @Override public String description() { return "Flags transactions exceeding R" + defaultThreshold; }
}

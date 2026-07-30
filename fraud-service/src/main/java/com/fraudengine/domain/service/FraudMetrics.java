package com.fraudengine.domain.service;

import com.fraudengine.domain.model.FraudEvaluation;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class FraudMetrics {

    private static final String DECISIONS = "fraud.decisions";
    private static final String SCORE     = "fraud.risk_score";

    private final MeterRegistry registry;
    private final DistributionSummary scoreDistribution;

    public FraudMetrics(MeterRegistry registry) {
        this.registry = registry;
        // Pre-register all outcomes so they appear in Prometheus before the first evaluation
        for (String decision : List.of("APPROVED", "FLAGGED", "BLOCKED")) {
            Counter.builder(DECISIONS)
                    .description("Fraud evaluation decisions by outcome")
                    .tag("decision", decision)
                    .register(registry);
        }
        this.scoreDistribution = DistributionSummary.builder(SCORE)
                .description("Distribution of fraud risk scores (0-100)")
                .baseUnit("score")
                .minimumExpectedValue(1.0)
                .maximumExpectedValue(100.0)
                .publishPercentileHistogram()
                .register(registry);
    }

    public void record(FraudEvaluation evaluation) {
        registry.counter(DECISIONS, "decision", evaluation.decision().decisionName()).increment();
        scoreDistribution.record(evaluation.riskScore());
    }
}

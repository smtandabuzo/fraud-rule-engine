package com.fraudengine.engine;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.RuleResult;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.exception.FraudEngineException;
import io.micrometer.context.ContextSnapshot;
import io.micrometer.context.ContextSnapshotFactory;
import io.micrometer.observation.annotation.Observed;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

@Slf4j
@Component
public class FraudRuleEngine {

    private static final ContextSnapshotFactory CONTEXT_SNAPSHOT_FACTORY = ContextSnapshotFactory.builder().build();

    private final List<FraudRule> rules;
    private final RuleConfigService ruleConfigService;

    public FraudRuleEngine(List<FraudRule> rules, RuleConfigService ruleConfigService) {
        this.rules = rules;
        this.ruleConfigService = ruleConfigService;
    }

    // StructuredTaskScope (JEP 505) is still preview in Java 25.
    // Using newVirtualThreadPerTaskExecutor() — GA since Java 21 — gives the same
    // concurrent virtual-thread execution without requiring --enable-preview.
    @Observed(name = "fraud.rule.engine", contextualName = "evaluate-rules")
    public EngineResult evaluate(Transaction transaction) {
        List<FraudRule> enabledRules = rules.stream()
                .filter(r -> ruleConfigService.isEnabled(r.name()))
                .toList();

        ContextSnapshot snapshot = CONTEXT_SNAPSHOT_FACTORY.captureAll();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<RuleResult>> futures = enabledRules.stream()
                    .map(rule -> executor.submit(() -> {
                        try (ContextSnapshot.Scope ignored = snapshot.setThreadLocals()) {
                            return rule.evaluate(transaction);
                        }
                    }))
                    .toList();

            List<RuleResult> results = futures.stream()
                    .map(f -> {
                        try {
                            return f.get();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new FraudEngineException("Rule evaluation interrupted: " + e.getMessage());
                        } catch (ExecutionException e) {
                            Throwable cause = e.getCause();
                            throw new FraudEngineException(
                                    "Rule evaluation failed: " + (cause != null ? cause.getMessage() : e.getMessage()),
                                    cause != null ? cause : e);
                        }
                    })
                    .toList();

            int totalScore = Math.min(100, results.stream()
                    .filter(RuleResult::triggered)
                    .mapToInt(RuleResult::score)
                    .sum());

            String triggeredRules = results.stream()
                    .filter(RuleResult::triggered)
                    .map(RuleResult::ruleName)
                    .collect(Collectors.joining(", "));

            String reason = triggeredRules.isBlank() ? "No fraud indicators detected" : triggeredRules;
            FraudDecision decision = FraudDecision.fromScore(totalScore, reason);

            log.info("transactionId={} totalScore={} decision={} triggeredRules={}",
                    transaction.transactionId(), totalScore, decision.decisionName(), triggeredRules);

            return new EngineResult(results, totalScore, decision);
        }
    }

    public List<FraudRule> activeRules() {
        return rules.stream()
                .filter(r -> ruleConfigService.isEnabled(r.name()))
                .toList();
    }

    public List<FraudRule> allRules() {
        return List.copyOf(rules);
    }

    public record EngineResult(List<RuleResult> ruleResults, int totalScore, FraudDecision decision) {}
}

package com.fraudengine.authorization;

import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.engine.FraudRule;
import com.fraudengine.engine.AtmRuleRegistry;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Narrow ATM-only fraud policy. Never runs merchant/MCC/merchant-based duplicate
 * rules, and never fabricates a merchant. An unavailable/disabled policy is not
 * approval. Source authenticity is enforced by the SYSTEM-protected controller;
 * its caller must resolve account, customer and terminal context independently.
 *
 * This is a first, synchronous rule slice, not the full Spec 06 policy or a
 * substitute for authoritative reconciliation/recovery.
 */
@Service
public final class AtmRuleAssessmentService {
    public enum Verdict { APPROVED, BLOCKED, UNAVAILABLE }
    public record Request(String terminalId, String accountId, String customerId,
                          String terminalCountryCode, long amountMinor, Instant occurredAt) {
        public Request {
            if (terminalId == null || !terminalId.matches("[A-Z0-9]{8}")
                    || accountId == null || accountId.isBlank() || accountId.length() > 64
                    || customerId == null || customerId.isBlank() || customerId.length() > 64
                    || terminalCountryCode == null || !terminalCountryCode.matches("[A-Z]{2}")
                    || amountMinor <= 0 || amountMinor > 999999999999L
                    || occurredAt == null || occurredAt.isAfter(Instant.now()))
                throw new IllegalArgumentException("Invalid trusted ATM rule context");
        }
    }
    /** The actual rules evaluated, not a synthesized list of configured controls. */
    public record RuleOutcome(String ruleName, boolean triggered) {}
    public record Response(String policyVersion, Verdict verdict, String correlationId,
                           Instant evaluatedAt, List<RuleOutcome> ruleResults) {
        public Response(String policyVersion, Verdict verdict) {
            this(policyVersion, verdict, null, null, List.of());
        }
        public Response {
            ruleResults = List.copyOf(ruleResults);
        }
        public Response withTrace(String correlationId, Instant evaluatedAt) {
            return new Response(policyVersion, verdict, correlationId, evaluatedAt, ruleResults);
        }
    }
    private static final Set<String> ATM_RULES =
            AtmRuleRegistry.mandatoryNames();
    private final List<FraudRule> rules;
    private final RuleConfigService configs;

    public AtmRuleAssessmentService(List<FraudRule> rules, RuleConfigService configs) {
        this.rules = List.copyOf(Objects.requireNonNull(rules));
        this.configs = Objects.requireNonNull(configs);
    }

    public Response assess(Request request) {
        Objects.requireNonNull(request);
        // Fail closed if any of the minimum policy controls is absent/disabled,
        // or if the rule configuration cannot be read.
        var evaluated = new ArrayList<RuleOutcome>();
        try {
            var selected = rules.stream().filter(rule -> ATM_RULES.contains(rule.name())).toList();
            // Inspect one configuration snapshot for all mandatory ATM rules.
            // Missing configs must never inherit RuleConfigService's general
            // default-enabled behavior or silently permit ATM authorization.
            var configured = configs.loadAll();
            if (selected.size() != ATM_RULES.size()
                    || selected.stream().map(FraudRule::name).distinct().count() != ATM_RULES.size()
                    || configured == null
                    || selected.stream().anyMatch(rule -> {
                        var config = configured.get(rule.name());
                        return config == null || !config.enabled();
                    }))
                return new Response("ATM-V1", Verdict.UNAVAILABLE, null, null, evaluated);

            // Evaluate all rules against the same verified policy snapshot.
            // Each rule's weight and parameter reads previously triggered
            // redundant Redis deserializations under concurrent load.
            // The scope is request-thread-local and removed even on failures.
            try (var ignored = configs.useAssessmentSnapshot(configured)) {
                // No merchant identifier/category/IP is invented for the ATM channel.
                var transaction = new Transaction(
                        "ATM-POLICY-EPHEMERAL", "ATM-POLICY-EPHEMERAL",
                        request.customerId(), request.accountId(), null, null,
                        BigDecimal.valueOf(request.amountMinor(), 2), "ZAR",
                        request.terminalCountryCode(), null, request.occurredAt());
                for (var rule : selected) {
                    var result = rule.evaluate(transaction);
                    if (result == null || !rule.name().equals(result.ruleName()))
                        return new Response("ATM-V1", Verdict.UNAVAILABLE, null, null, evaluated);
                    evaluated.add(new RuleOutcome(result.ruleName(), result.triggered()));
                    if (result.triggered()) return new Response("ATM-V1", Verdict.BLOCKED, null, null, evaluated);
                }
                return new Response("ATM-V1", Verdict.APPROVED, null, null, evaluated);
            }
        } catch (RuntimeException invalidPolicyOrDependency) {
            // Never expose raw customer/transaction context or dependency errors.
            return new Response("ATM-V1", Verdict.UNAVAILABLE, null, null, evaluated);
        }
    }
}

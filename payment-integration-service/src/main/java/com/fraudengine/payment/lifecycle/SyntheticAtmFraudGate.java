package com.fraudengine.payment.lifecycle;

import java.time.Duration;
import java.util.Objects;
import java.util.List;
import java.time.Instant;

/**
 * Spec 09's ATM-specific assessment boundary, pending the Spec 06 channel-aware API.
 * Does not call the legacy merchant assessment API or supply fabricated merchant/MCC data.
 * A returned APPROVED means fraud screening permits consideration of an independent issuer
 * simulator decision; it is never sufficient to authorize payment or dispense.
 */
public final class SyntheticAtmFraudGate {
    private SyntheticAtmFraudGate() {}

    public enum Verdict { APPROVED, FLAGGED, BLOCKED, UNAVAILABLE }
    public enum Outcome { CONTINUE_TO_SIMULATED_ISSUER, DECLINED_BY_FRAUD, UNKNOWN }

    /**
     * Caller must resolve this information through an authenticated server-side fixture;
     * nothing in a financial 0200 supplies trusted account/customer or country identity.
     */
    public record TrustedAtmContext(String syntheticAccountId, String syntheticCustomerId,
                                    String terminalCountryCode, String contextVersion) {
        public TrustedAtmContext {
            if (syntheticAccountId == null || syntheticAccountId.isBlank()
                    || syntheticCustomerId == null || syntheticCustomerId.isBlank()
                    || terminalCountryCode == null || !terminalCountryCode.matches("[A-Z]{2}")
                    || contextVersion == null || contextVersion.isBlank()) {
                throw new IllegalArgumentException("Missing critical trusted ATM assessment context");
            }
        }
    }

    public record Assessment(SyntheticPaymentCommand command, TrustedAtmContext context) {
        public Assessment {
            Objects.requireNonNull(command, "command");
            Objects.requireNonNull(context, "context");
        }
    }

    public record RuleOutcome(String ruleName, boolean triggered) {}
    public record Evidence(String correlationId, Instant evaluatedAt, String policyVersion,
                           Verdict verdict, List<RuleOutcome> ruleResults) {
        public Evidence {
            Objects.requireNonNull(correlationId);
            Objects.requireNonNull(evaluatedAt);
            Objects.requireNonNull(policyVersion);
            Objects.requireNonNull(verdict);
            ruleResults = List.copyOf(ruleResults);
        }
    }
    public record Evaluated(Outcome outcome, Evidence evidence) {}
    public interface Client {
        /**
         * Implementations MUST enforce a bounded end-to-end deadline and authenticated
         * channel-aware rule policy. Do not delegate to the legacy merchant-only API.
         */
        Verdict assess(Assessment assessment, Duration deadline) throws Exception;
        /** Existing test clients remain valid but cannot invent persisted evidence. */
        default Evidence assessWithEvidence(Assessment assessment, Duration deadline) throws Exception {
            assess(assessment, deadline);
            return null;
        }
    }

    public static Outcome evaluate(Assessment assessment, Client client, Duration deadline) {
        return evaluateDetailed(assessment, client, deadline, false).outcome();
    }

    public static Evaluated evaluateDetailed(Assessment assessment, Client client, Duration deadline,
                                              boolean requireEvidence) {
        Objects.requireNonNull(client, "client");
        if (deadline == null || deadline.isZero() || deadline.isNegative()
                || deadline.compareTo(Duration.ofSeconds(30)) > 0) {
            throw new IllegalArgumentException("Fraud assessment deadline must be within (0,30s]");
        }
        if (assessment == null || assessment.command() == null || assessment.context() == null)
            return new Evaluated(Outcome.UNKNOWN, null);
        try {
            Evidence evidence = requireEvidence ? client.assessWithEvidence(assessment, deadline) : null;
            Verdict verdict = requireEvidence ? (evidence == null ? Verdict.UNAVAILABLE : evidence.verdict())
                                              : client.assess(assessment, deadline);
            if (verdict == null) return new Evaluated(Outcome.UNKNOWN, null);
            Outcome outcome = switch (verdict) {
                case APPROVED -> Outcome.CONTINUE_TO_SIMULATED_ISSUER;
                case FLAGGED, BLOCKED -> Outcome.DECLINED_BY_FRAUD;
                case UNAVAILABLE -> Outcome.UNKNOWN;
            };
            return new Evaluated(outcome, evidence);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new Evaluated(Outcome.UNKNOWN, null);
        } catch (Exception ex) {
            // Never log exception text or synthetic identifiers.
            return new Evaluated(Outcome.UNKNOWN, null);
        }
    }
}

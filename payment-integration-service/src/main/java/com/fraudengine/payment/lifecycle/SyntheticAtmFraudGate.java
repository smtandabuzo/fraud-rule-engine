package com.fraudengine.payment.lifecycle;

import java.time.Duration;
import java.util.Objects;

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

    public interface Client {
        /**
         * Implementations MUST enforce a bounded end-to-end deadline and authenticated
         * channel-aware rule policy. Do not delegate to the legacy merchant-only API.
         */
        Verdict assess(Assessment assessment, Duration deadline) throws Exception;
    }

    public static Outcome evaluate(Assessment assessment, Client client, Duration deadline) {
        Objects.requireNonNull(client, "client");
        if (deadline == null || deadline.isZero() || deadline.isNegative()
                || deadline.compareTo(Duration.ofSeconds(30)) > 0) {
            throw new IllegalArgumentException("Fraud assessment deadline must be within (0,30s]");
        }
        if (assessment == null || assessment.command() == null || assessment.context() == null)
            return Outcome.UNKNOWN;
        try {
            Verdict verdict = client.assess(assessment, deadline);
            if (verdict == null) return Outcome.UNKNOWN;
            return switch (verdict) {
                case APPROVED -> Outcome.CONTINUE_TO_SIMULATED_ISSUER;
                case FLAGGED, BLOCKED -> Outcome.DECLINED_BY_FRAUD;
                case UNAVAILABLE -> Outcome.UNKNOWN;
            };
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Outcome.UNKNOWN;
        } catch (Exception ex) {
            // Never log exception text or synthetic identifiers.
            return Outcome.UNKNOWN;
        }
    }
}

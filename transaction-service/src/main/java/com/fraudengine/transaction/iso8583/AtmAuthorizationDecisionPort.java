package com.fraudengine.transaction.iso8583;

import java.time.Instant;
import java.util.Objects;

/**
 * Application-level dependency on the existing durable synthetic authorization capability.
 * Implementations must delegate to Spec 06 rather than run fraud evaluation or persist replay.
 * No ISO MTI conversion or financial posting occurs at this boundary.
 */
public interface AtmAuthorizationDecisionPort {
    record TrustedSimulationContext(String syntheticCustomerId, String syntheticAccountId,
                                    String currencyAlpha, String countryCode,
                                    Instant occurredAt, long simulatedAvailableMinorUnits) {
        public TrustedSimulationContext {
            if (syntheticCustomerId == null || syntheticCustomerId.isBlank()
                    || syntheticAccountId == null || syntheticAccountId.isBlank()
                    || !"ZAR".equals(currencyAlpha) || !"ZA".equals(countryCode)
                    || occurredAt == null || occurredAt.isAfter(Instant.now())
                    || simulatedAvailableMinorUnits < 0)
                throw new IllegalArgumentException("Invalid trusted synthetic ATM context");
        }
    }

    /** Lookup must use authenticated server-side fixtures, never account data inferred from ISO fields. */
    interface TrustedContextResolver {
        TrustedSimulationContext resolve(String terminalId);
    }

    enum DecisionStatus { APPROVED, DECLINED, UNKNOWN }

    record Decision(DecisionStatus status, String authorizationReference) {
        public Decision {
            Objects.requireNonNull(status);
            if (authorizationReference != null && authorizationReference.isBlank())
                throw new IllegalArgumentException("Invalid authorization reference");
        }
    }

    Decision authorize(AtmFinancialAuthorizationBoundary.AuthorizationIntent intent,
                       TrustedSimulationContext context);
}

package com.fraudengine.authorization;

import com.fraudengine.domain.model.FraudDecision;

import java.util.Objects;

/**
 * Deterministic policy for synthetic ATM scenarios only. Never use as an issuer or funds ledger.
 * 00=approved, 05=fraud/risk decline, 51=insufficient simulated funds.
 */
public final class SimulatedAuthorizationPolicy {
    private SimulatedAuthorizationPolicy() {}

    public static IsoAuthorizationResponse decide(IsoAuthorizationRequest request,
                                                     FraudDecision fraudDecision,
                                                     long simulatedAvailableMinorUnits) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(fraudDecision, "fraudDecision");
        if (simulatedAvailableMinorUnits < 0) {
            throw new IllegalArgumentException("Simulated available funds cannot be negative");
        }
        // Fail closed for FLAGGED and BLOCKED. Fraud decisions never establish available funds.
        String code = fraudDecision instanceof FraudDecision.Approved
                ? (request.amountInMinorUnits() <= simulatedAvailableMinorUnits ? "00" : "51")
                : "05";
        return IsoAuthorizationResponse.from(request, code);
    }
}

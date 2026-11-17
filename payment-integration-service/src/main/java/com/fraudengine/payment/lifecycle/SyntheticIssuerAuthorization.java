package com.fraudengine.payment.lifecycle;

import java.util.Objects;

/**
 * Independent deterministic simulated issuer/funds decision. No real accounts, issuer
 * connectivity, financial posting, cash dispense or merchant fraud assessment.
 * Codes align with existing Spec 06 synthetic policy: 00 / 51.
 */
public final class SyntheticIssuerAuthorization {
    private SyntheticIssuerAuthorization() {}

    public record TrustedFundsFixture(String fixtureVersion, long availableMinorUnits) {
        public TrustedFundsFixture {
            if (fixtureVersion == null || fixtureVersion.isBlank() || availableMinorUnits < 0)
                throw new IllegalArgumentException("Invalid trusted synthetic funds fixture");
        }
    }

    public record Decision(SyntheticPaymentLifecycle.Authorization authorization, String responseCode) {
        public Decision {
            if (authorization != SyntheticPaymentLifecycle.Authorization.APPROVED
                    && authorization != SyntheticPaymentLifecycle.Authorization.DECLINED)
                throw new IllegalArgumentException("Issuer simulator must return definitive decision");
            if (!("00".equals(responseCode) || "51".equals(responseCode))
                    || (authorization == SyntheticPaymentLifecycle.Authorization.APPROVED
                        && !"00".equals(responseCode))
                    || (authorization == SyntheticPaymentLifecycle.Authorization.DECLINED
                        && !"51".equals(responseCode)))
                throw new IllegalArgumentException("Invalid synthetic issuer response");
        }
    }

    /** Called only following a distinct, verified fraud gate CONTINUE outcome. */
    public static Decision decide(SyntheticPaymentCommand command, TrustedFundsFixture fixture) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(fixture, "trusted fixture");
        return command.amountMinorUnits() <= fixture.availableMinorUnits()
                ? new Decision(SyntheticPaymentLifecycle.Authorization.APPROVED, "00")
                : new Decision(SyntheticPaymentLifecycle.Authorization.DECLINED, "51");
    }
}

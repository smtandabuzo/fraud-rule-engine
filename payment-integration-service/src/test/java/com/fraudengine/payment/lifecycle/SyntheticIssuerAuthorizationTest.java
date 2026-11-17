package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SyntheticIssuerAuthorizationTest {
    private static SyntheticPaymentCommand command(long amount) {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001", 123456,
                "1115131025", amount, "710", "010000");
    }

    @Test void tc09003SufficientSyntheticFundsApprovesOnlyIssuerDecision() {
        var outcome = SyntheticIssuerAuthorization.decide(command(10000),
                new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1", 10000));
        assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED, outcome.authorization());
        assertEquals("00", outcome.responseCode());
    }

    @Test void tc09003InsufficientSyntheticFundsDeclinesIndependentlyOfFraud() {
        var outcome = SyntheticIssuerAuthorization.decide(command(10001),
                new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1", 10000));
        assertEquals(SyntheticPaymentLifecycle.Authorization.DECLINED, outcome.authorization());
        assertEquals("51", outcome.responseCode());
    }

    @Test void tc09003MissingOrInvalidTrustedFundsNeverApprove() {
        assertThrows(NullPointerException.class,
                () -> SyntheticIssuerAuthorization.decide(command(10000), null));
        assertThrows(IllegalArgumentException.class,
                () -> new SyntheticIssuerAuthorization.TrustedFundsFixture("", 10000));
        assertThrows(IllegalArgumentException.class,
                () -> new SyntheticIssuerAuthorization.TrustedFundsFixture("fixture-v1", -1));
    }
}

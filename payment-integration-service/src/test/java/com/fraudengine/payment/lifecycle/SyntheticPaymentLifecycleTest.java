package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SyntheticPaymentLifecycleTest {
    private static SyntheticPaymentLifecycle pending() {
        return SyntheticPaymentLifecycle.pending(
                UUID.fromString("a8f94012-1887-41bf-8841-000000000009"),
                "ATM00001", "SYN000000001", 123456, "1115131025", 10000);
    }

    @Test void tc09001ApprovedAuthorizationAllowsExactlyOneSuccessfulSimulatedDispense() {
        var initial = pending();
        var authorized = initial.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED);
        var dispensing = authorized.beginDispense();
        var completed = dispensing.resolveDispense(SyntheticPaymentLifecycle.Dispense.SUCCEEDED);
        assertEquals(SyntheticPaymentLifecycle.Authorization.APPROVED, completed.authorization());
        assertEquals(SyntheticPaymentLifecycle.Dispense.SUCCEEDED, completed.dispense());
        assertEquals(SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED, completed.reversal());
        assertEquals(3, completed.version());
        assertEquals(0, initial.version());
        assertThrows(IllegalStateException.class, completed::beginDispense);
        assertThrows(IllegalStateException.class, completed::beginReversal);
    }

    @Test void tc09001DeclinedOrUnknownAuthorizationCannotDispense() {
        for (var status : new SyntheticPaymentLifecycle.Authorization[]{
                SyntheticPaymentLifecycle.Authorization.DECLINED,
                SyntheticPaymentLifecycle.Authorization.UNKNOWN}) {
            var result = pending().resolveAuthorization(status);
            assertEquals(SyntheticPaymentLifecycle.Dispense.NOT_STARTED, result.dispense());
            assertThrows(IllegalStateException.class, result::beginDispense);
            assertThrows(IllegalStateException.class, result::beginReversal);
        }
        assertThrows(IllegalStateException.class, pending()::beginDispense);
    }

    @Test void tc09006FailedDispenseCanBeginOneReversalAndKeepsUnknownUnresolved() {
        var failed = pending()
                .resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED)
                .beginDispense()
                .resolveDispense(SyntheticPaymentLifecycle.Dispense.FAILED);
        assertEquals(SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED, failed.reversal());
        var pendingReversal = failed.beginReversal();
        var unknown = pendingReversal.resolveReversal(SyntheticPaymentLifecycle.Reversal.UNKNOWN);
        assertEquals(SyntheticPaymentLifecycle.Reversal.UNKNOWN, unknown.reversal());
        assertEquals(5, unknown.version());
        assertThrows(IllegalStateException.class, unknown::beginReversal);
        assertThrows(IllegalStateException.class, () ->
                unknown.resolveReversal(SyntheticPaymentLifecycle.Reversal.CONFIRMED));
        var confirmed = pendingReversal.resolveReversal(SyntheticPaymentLifecycle.Reversal.CONFIRMED);
        assertEquals(SyntheticPaymentLifecycle.Reversal.CONFIRMED, confirmed.reversal());
    }

    @Test void tc09013PendingReversalSurvivesModelReconstructionAndForbidsDoubleCompensationIntent() {
        var pendingReversal = pending()
                .resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED)
                .beginDispense()
                .resolveDispense(SyntheticPaymentLifecycle.Dispense.FAILED)
                .beginReversal();
        // Separate read/reconstruction is exercised against PostgreSQL by the
        // live smoke verifier; this checks the pure lifecycle's guards.
        var restored = new SyntheticPaymentLifecycle(
                pendingReversal.paymentId(), pendingReversal.terminalId(), pendingReversal.rrn(),
                pendingReversal.stan(), pendingReversal.originalTransmissionTimestamp(),
                pendingReversal.amountMinorUnits(), pendingReversal.currency(),
                pendingReversal.processingCode(), pendingReversal.version(),
                pendingReversal.authorization(), pendingReversal.dispense(),
                pendingReversal.reversal());
        assertEquals(pendingReversal, restored);
        assertEquals(SyntheticPaymentLifecycle.Reversal.PENDING, restored.reversal());
        assertThrows(IllegalStateException.class, restored::beginReversal);
        assertThrows(IllegalStateException.class, restored::beginDispense);
        // The pure domain permits a PENDING -> CONFIRMED transition, but only
        // a future verified reversal adapter may supply authoritative success.
        // Do not mistake this in-memory transition for financial compensation.
        var confirmed = restored.resolveReversal(SyntheticPaymentLifecycle.Reversal.CONFIRMED);
        assertEquals(SyntheticPaymentLifecycle.Reversal.CONFIRMED, confirmed.reversal());
        assertEquals(SyntheticPaymentLifecycle.Reversal.PENDING, restored.reversal());
        assertThrows(IllegalStateException.class, confirmed::beginReversal);
        assertThrows(IllegalStateException.class, () ->
                confirmed.resolveReversal(SyntheticPaymentLifecycle.Reversal.CONFIRMED));
    }

    @Test void tc09004UnknownAuthorizationCannotBeImplicitlyPromotedToApproved() {
        var unknown = pending().resolveAuthorization(SyntheticPaymentLifecycle.Authorization.UNKNOWN);
        assertThrows(IllegalStateException.class, () ->
                unknown.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED));
        assertEquals(SyntheticPaymentLifecycle.Authorization.UNKNOWN, unknown.authorization());
        assertEquals(SyntheticPaymentLifecycle.Authorization.DECLINED,
                unknown.resolveAuthorization(SyntheticPaymentLifecycle.Authorization.DECLINED).authorization());
    }

    @Test void tc09001RejectsInvalidIdentityAndIllegalTransitions() {
        assertThrows(IllegalArgumentException.class, () ->
                SyntheticPaymentLifecycle.pending(UUID.randomUUID(), "ATM00001",
                        "SYN000000001", 123456, "1115131025", 0));
        assertThrows(IllegalArgumentException.class, () ->
                SyntheticPaymentLifecycle.pending(UUID.randomUUID(), "ATM00001",
                        "SYN000000001", 123456, "invalid", 1000));
        assertThrows(IllegalArgumentException.class, () ->
                pending().resolveAuthorization(SyntheticPaymentLifecycle.Authorization.PENDING));
        assertThrows(IllegalStateException.class, () ->
                pending().resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED)
                        .beginDispense().resolveDispense(SyntheticPaymentLifecycle.Dispense.SUCCEEDED)
                        .beginReversal());
        assertThrows(IllegalArgumentException.class, () ->
                pending().resolveAuthorization(SyntheticPaymentLifecycle.Authorization.APPROVED)
                        .beginDispense().resolveDispense(SyntheticPaymentLifecycle.Dispense.NOT_STARTED));
    }
}

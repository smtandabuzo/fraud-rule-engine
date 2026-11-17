package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TC-09-012 guard: same immutable external identity with altered amount MUST
 * hash to the same payment ID but a different request fingerprint. The JDBC
 * repository must reject it rather than replay an existing approval.
 */
class SyntheticPaymentConflictIdentityTest {
    @Test
    void changedAmountPreservesOriginalPaymentIdButChangesRequestFingerprint() {
        var original = new SyntheticPaymentCommand("ATM00001", "SYN000000907", 123456,
                "1116123000", 10_000, "710", "010000");
        var conflict = new SyntheticPaymentCommand("ATM00001", "SYN000000907", 123456,
                "1116123000", 11_000, "710", "010000");
        assertEquals(original.paymentId(), conflict.paymentId());
        assertNotEquals(original.requestFingerprint(), conflict.requestFingerprint());
        assertEquals(original.paymentId(), original.paymentId());
        assertEquals(original.requestFingerprint(), new SyntheticPaymentCommand(
                "ATM00001", "SYN000000907", 123456, "1116123000",
                10_000, "710", "010000").requestFingerprint());
    }

    @Test
    void changedStableIdentityIsNotAnAmountConflictForExistingPayment() {
        var original = new SyntheticPaymentCommand("ATM00001", "SYN000000907", 123456,
                "1116123000", 10_000, "710", "010000");
        var changedRrn = new SyntheticPaymentCommand("ATM00001", "SYN000000908", 123456,
                "1116123000", 10_000, "710", "010000");
        assertNotEquals(original.paymentId(), changedRrn.paymentId());
    }
}

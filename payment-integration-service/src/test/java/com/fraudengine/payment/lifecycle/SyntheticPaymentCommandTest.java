package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SyntheticPaymentCommandTest {
    private static SyntheticPaymentCommand command(long amount) {
        return new SyntheticPaymentCommand("ATM00001", "SYN000000001", 123456,
                "1115131025", amount, "710", "010000");
    }

    @Test void tc09005CanonicalIdentityAndRequestFingerprintAreDeterministic() {
        var first = command(10000);
        var repeat = command(10000);
        assertEquals(first.paymentId(), repeat.paymentId());
        assertEquals(first.requestFingerprint(), repeat.requestFingerprint());
        assertTrue(first.requestFingerprint().matches("[0-9a-f]{64}"));
        assertEquals(first.paymentId(), first.pendingLifecycle().paymentId());
    }

    @Test void tc09005ChangedAmountKeepsExternalIdentityButChangesFingerprint() {
        var first = command(10000);
        var changed = command(11000);
        assertEquals(first.paymentId(), changed.paymentId());
        assertNotEquals(first.requestFingerprint(), changed.requestFingerprint());
        var changedStan = new SyntheticPaymentCommand("ATM00001", "SYN000000001",
                123457, "1115131025", 10000, "710", "010000");
        assertNotEquals(first.paymentId(), changedStan.paymentId());
    }

    @Test void tc09001InvalidCommandRejectedBeforePersistence() {
        assertThrows(IllegalArgumentException.class, () -> command(0));
        assertThrows(IllegalArgumentException.class, () -> new SyntheticPaymentCommand(
                "ATM00001", "SYN000000001", 123456, "1115131025", 10000, "840", "010000"));
        assertThrows(IllegalArgumentException.class, () -> new SyntheticPaymentCommand(
                "ATM00001", "SYN000000001", 123456, "1115131025", 10000, "710", "999999"));
        assertThrows(IllegalArgumentException.class, () -> new SyntheticPaymentCommand(
                "INVALID", "SYN000000001", 123456, "1115131025", 10000, "710", "010000"));
    }
}

package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.HeadlessAtmTcpClient;
import org.postgresql.ds.PGSimpleDataSource;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * TC-09-012: second synthetic ISO 0200 uses the SAME payment identity
 * (terminal, RRN, STAN, DE7) but different amount. It must be refused,
 * never replaying the first approval. No real customer/card data or money.
 *
 * The first APPROVED transaction must already be recorded by
 * SyntheticAtmLiveSmokeMain against the SAME running listener and database.
 */
public final class SyntheticAtmConflictSmokeMain {
    private SyntheticAtmConflictSmokeMain() {}

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank())
            throw new IllegalStateException("Missing required integration setting: " + key);
        return value;
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(required("SYNTHETIC_ATM_LOCAL_PORT"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid listener port");
        String rrn = required("SYNTHETIC_ATM_LIVE_RRN");
        if (!rrn.matches("[A-Z0-9]{12}")) throw new IllegalArgumentException("Invalid synthetic RRN");

        var ds = new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        var payments = new JdbcPaymentLifecycleRepository(ds);
        var original = new SyntheticPaymentCommand("ATM00001", rrn, 123456,
                "1116123000", 10_000L, "710", "010000");
        var conflicting = new SyntheticPaymentCommand("ATM00001", rrn, 123456,
                "1116123000", 11_000L, "710", "010000");

        if (!original.paymentId().equals(conflicting.paymentId())
                || original.requestFingerprint().equals(conflicting.requestFingerprint()))
            throw new IllegalStateException("Conflict fixture must retain identity and change fingerprint");

        var before = payments.findRecordedAuthorization(original.paymentId()).orElseThrow(
                () -> new IllegalStateException("Run original live smoke before conflict verifier"));
        if (before.payment().authorization() != SyntheticPaymentLifecycle.Authorization.APPROVED
                || !"00".equals(before.issuerResponseCode())
                || before.payment().amountMinorUnits() != 10_000L)
            throw new IllegalStateException("Original transaction must be approved and durable before conflict");

        var atm = new HeadlessAtmTcpClient(port, Duration.ofSeconds(2),
                Duration.ofSeconds(5));
        var attempt = new AtmSimulationRequestFactory.Scenario(
                "ATM00001", rrn, 123456, 11_000L, LocalDateTime.of(2026, 11, 16, 12, 30));
        var wire = atm.submit(attempt);
        // Loopback listener deliberately maps repository identity conflicts
        // to generic fail-closed DE39=91; a 91 alone is NOT proof of conflict.
        if (!"91".equals(wire.responseCode()))
            throw new IllegalStateException("Conflicting payment was not rejected: response="
                    + wire.responseCode());
        var after = payments.findRecordedAuthorization(original.paymentId()).orElseThrow(
                () -> new IllegalStateException("Original durable record vanished"));
        if (!before.equals(after))
            throw new IllegalStateException("Conflicting request changed the original payment record");
        if (after.payment().amountMinorUnits() != 10_000L
                || !Objects.equals("00", after.issuerResponseCode()))
            throw new IllegalStateException("Conflicting request replaced the original approval");

        System.out.println("mode=SEPARATE_ATM_CONFLICT"
                + " conflictResponse=91 originalAuthorization=APPROVED"
                + " originalIssuerCode=00 originalAmountMinor=10000"
                + " conflictingAmountMinor=11000 originalRecordUnchanged=true"
                + " reason=CONFLICT_INFERRED_FROM_PRESERVED_IDENTITY_AND_FINGERPRINT");
    }
}

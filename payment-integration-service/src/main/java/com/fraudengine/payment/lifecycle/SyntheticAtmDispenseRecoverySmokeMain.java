package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationRequestFactory;
import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory;
import org.postgresql.ds.PGSimpleDataSource;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * TC-09-013 PARTIAL: synthetic durable dispense-failure/reversal-intent state,
 * correlated 0420 FORMAT, and a separate-JVM read/replay check.
 *
 * Does not transmit a 0420, receive a 0430, compensate funds or reconcile
 * unknown reversal effects. No real cash dispensing or banking integration.
 */
public final class SyntheticAtmDispenseRecoverySmokeMain {
    private SyntheticAtmDispenseRecoverySmokeMain() {}

    private static String required(String name) {
        var value = System.getenv(name);
        if (value == null || value.isBlank())
            throw new IllegalStateException("Missing synthetic integration setting: " + name);
        return value;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !(args[0].equals("stage") || args[0].equals("verify")))
            throw new IllegalArgumentException("Usage: <stage|verify>");
        var rrn = required("SYNTHETIC_ATM_LIVE_RRN");
        if (!rrn.matches("[A-Z0-9]{12}"))
            throw new IllegalArgumentException("Expected synthetic 12-character RRN");
        var ds = new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        var service = new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        var command = new SyntheticPaymentCommand("ATM00001", rrn, 123456,
                "1116123000", 10_000L, "710", "010000");

        var recorded = service.findRecordedAuthorization(command.paymentId())
                .orElseThrow(() -> new IllegalStateException("Original payment must first be approved by live ATM smoke"));
        if (recorded.payment().authorization() != SyntheticPaymentLifecycle.Authorization.APPROVED
                || !"00".equals(recorded.issuerResponseCode())
                || recorded.payment().amountMinorUnits() != 10_000L)
            throw new IllegalStateException("Refusing to simulate dispense on an unapproved original");

        var original = AtmSimulationRequestFactory.withdrawal(
                new AtmSimulationRequestFactory.Scenario("ATM00001", rrn, 123456, 10_000,
                        LocalDateTime.of(2026, 11, 16, 12, 30)));
        var advice = AtmSimulationReversalFactory.reversalAdvice(original,
                new AtmSimulationReversalFactory.SyntheticInstitutionIds(
                        "00000000001", "00000000002"));
        String expectedDe90 = "0200" + original.fields().get(11) + original.fields().get(7)
                + "00000000001" + "00000000002";
        if (!"0420".equals(advice.mti())
                || !expectedDe90.equals(advice.fields().get(90))
                || !Objects.equals(original.fields().get(37), advice.fields().get(37))
                || !Objects.equals(original.fields().get(4), advice.fields().get(4))
                || !Objects.equals(original.fields().get(41), advice.fields().get(41)))
            throw new IllegalStateException("Synthetic reversal format lacks original-data correlation");

        if (args[0].equals("stage")) {
            var before = recorded.payment();
            if (before.dispense() != SyntheticPaymentLifecycle.Dispense.NOT_STARTED
                    || before.reversal() != SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED)
                throw new IllegalStateException("Refusing to repeat simulated dispense/reversal stages");
            var dispensing = service.beginDispense(command.paymentId(), before.version());
            var failed = service.resolveDispense(command.paymentId(), dispensing.version(),
                    SyntheticPaymentLifecycle.Dispense.FAILED);
            var pendingReversal = service.beginReversal(command.paymentId(), failed.version());
            if (pendingReversal.reversal() != SyntheticPaymentLifecycle.Reversal.PENDING)
                throw new IllegalStateException("Pending reversal intent was not persisted");
            // The next process verifies the committed state. No 0420 is sent.
            System.out.println("mode=DISPENSE_REVERSAL_STAGE"
                    + " authorization=APPROVED dispense=FAILED reversal=PENDING"
                    + " de90Correlation=VALID"
                    + " reversalAdvice=FORMAT_ONLY financialEffect=NONE");
        } else {
            var before = recorded.payment();
            if (before.dispense() != SyntheticPaymentLifecycle.Dispense.FAILED
                    || before.reversal() != SyntheticPaymentLifecycle.Reversal.PENDING)
                throw new IllegalStateException("Committed pending reversal state not recovered");
            // Read-only verification: never resend a reversal after process restart.
            var reopened = new SyntheticPaymentCommandService(
                    new JdbcPaymentLifecycleRepository(ds));
            var again = reopened.find(command.paymentId()).orElseThrow();
            if (!before.equals(again))
                throw new IllegalStateException("Reopened connection changed durable reversal state");
            try {
                reopened.beginReversal(command.paymentId(), before.version());
                throw new IllegalStateException("Duplicate pending reversal was incorrectly accepted");
            } catch (IllegalStateException expected) {
                // The domain rejects a repeated reversal after it is PENDING.
                if (!"Reversal requires failed dispense and no prior reversal".equals(expected.getMessage()))
                    throw expected;
            }
            var after = reopened.find(command.paymentId()).orElseThrow();
            if (!before.equals(after))
                throw new IllegalStateException("Duplicate reversal attempt altered persisted state");
            System.out.println("mode=DISPENSE_REVERSAL_RESTART_READ"
                    + " authorization=APPROVED dispense=FAILED reversal=PENDING"
                    + " originalStateUnchanged=true duplicateReversalRejected=true"
                    + " de90Correlation=VALID reversalAdvice=NOT_SENT"
                    + " compensation=NOT_EXECUTED");
        }
    }
}

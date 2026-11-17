package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;
import org.postgresql.ds.PGSimpleDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;

/**
 * Test-only child JVM for TC-09-013. The parent forcibly terminates the
 * "crash" JVM after a committed reversal attempt, then runs "restart" in
 * a fresh process connected to the SAME disposable PostgreSQL.
 * No real funds, dispense, issuer or compensation effect is performed.
 */
public final class PaymentReversalJvmCrashProbeMain {
    private PaymentReversalJvmCrashProbeMain() {}

    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                "1116123000",10000,"710","010000");
    }

    private static String de90() {
        return "0200" + "123456" + "1116123000" + "00000000001" + "00000000002";
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 5)
            throw new IllegalArgumentException("Expected mode, URL, user, password, marker");
        var ds=new PGSimpleDataSource();
        ds.setURL(args[1]);
        ds.setUser(args[2]);
        ds.setPassword(args[3]);
        var marker=Path.of(args[4]);
        var command=command();
        var lifecycle=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        var attempts=new JdbcPaymentReversalAttemptRepository(ds);

        if ("crash".equals(args[0])) {
            var submitted=lifecycle.submit(command);
            if (submitted.status()!=JdbcPaymentLifecycleRepository.CreateStatus.CREATED)
                throw new AssertionError("Original payment already existed");
            var approved=lifecycle.saveIssuerDecision(command.paymentId(),0,
                    new SyntheticIssuerAuthorization.Decision(
                            SyntheticPaymentLifecycle.Authorization.APPROVED,"00"));
            var dispensing=lifecycle.beginDispense(command.paymentId(),
                    approved.payment().version());
            var failed=lifecycle.resolveDispense(command.paymentId(),dispensing.version(),
                    SyntheticPaymentLifecycle.Dispense.FAILED);
            var pending=lifecycle.beginReversal(command.paymentId(),failed.version());
            var registered=attempts.register(command,de90(),
                    new SyntheticInstitutionIds("00000000001","00000000002"));
            if (!registered.created() || !"PENDING".equals(registered.attempt().status())
                    || pending.reversal()!=SyntheticPaymentLifecycle.Reversal.PENDING)
                throw new AssertionError("Durable reversal intent not established");
            Files.writeString(marker,"REVERSAL_INTENT_COMMITTED");
            // Parent process force-kills this JVM; it must never finish normally.
            Thread.sleep(60000);
            throw new AssertionError("Crash probe was not terminated");
        }

        if ("restart".equals(args[0])) {
            var recorded=lifecycle.findRecordedAuthorization(command.paymentId()).orElseThrow();
            if (recorded.payment().authorization()!=SyntheticPaymentLifecycle.Authorization.APPROVED
                    || recorded.payment().dispense()!=SyntheticPaymentLifecycle.Dispense.FAILED
                    || recorded.payment().reversal()!=SyntheticPaymentLifecycle.Reversal.PENDING
                    || !"00".equals(recorded.issuerResponseCode()))
                throw new AssertionError("Fresh JVM did not recover the original payment");
            var before=attempts.find(command.paymentId()).orElseThrow();
            if (!"PENDING".equals(before.status())
                    || !before.fingerprint().equals(command.requestFingerprint())
                    || !before.originalDe90().equals(de90()))
                throw new AssertionError("Original reversal attempt identity did not survive");
            // Reversal advice must NOT be re-sent; a new registration could only
            // replay the existing token and must not execute any outside effect.
            var replay=attempts.register(command,de90(),
                    new SyntheticInstitutionIds("00000000001","00000000002"));
            if (replay.created() || !replay.attempt().equals(before))
                throw new AssertionError("Restart created a competing reversal attempt");
            var unknown=attempts.markUnknown(command.paymentId(),before.token());
            if (!"UNKNOWN".equals(unknown.status()))
                throw new AssertionError("Uncertain reversal was not durably recorded");
            byte[] fixtureKey=new byte[32];
            Arrays.fill(fixtureKey,(byte)0x59);
            var observation=SyntheticReversalOutcomeEvidence.signFixture(
                    command.paymentId(),before.token(),before.fingerprint(),before.originalDe90(),
                    "SYNTH_RESTART_0001",SyntheticReversalOutcomeEvidence.Outcome.CONFIRMED,
                    Instant.parse("2026-11-17T12:00:00Z"),fixtureKey);
            var verified=new SyntheticReversalOutcomeEvidence.Verifier(fixtureKey)
                    .verify(observation);
            var confirmed=attempts.reconcile(verified);
            if (!"CONFIRMED".equals(confirmed.status())
                    || !confirmed.equals(attempts.reconcile(verified)))
                throw new AssertionError("Signed fixture reconciliation was not idempotent");
            var after=lifecycle.findRecordedAuthorization(command.paymentId()).orElseThrow();
            if (after.payment().reversal()!=SyntheticPaymentLifecycle.Reversal.CONFIRMED
                    || after.payment().authorization()!=SyntheticPaymentLifecycle.Authorization.APPROVED
                    || after.payment().dispense()!=SyntheticPaymentLifecycle.Dispense.FAILED
                    || !"00".equals(after.issuerResponseCode())
                    || after.payment().version()!=recorded.payment().version()+2)
                throw new AssertionError("Payment and attempt state diverged after reconciliation");
            Files.writeString(marker,"RESTART_RECONCILED_ONCE");
            return;
        }
        throw new IllegalArgumentException("Unsupported test mode");
    }
}

package com.fraudengine.payment.lifecycle;

import org.postgresql.ds.PGSimpleDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Test-only second JVM fixture: genuine forced process death during the owned fraud call.
 * No real payment, fraud or issuer networking is involved.
 */
public final class PaymentOwnedAuthorizationCrashProbeMain {
    private PaymentOwnedAuthorizationCrashProbeMain() {}

    private static SyntheticPaymentCommand command() {
        return new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                "1115131025",10000,"710","010000");
    }

    private static SyntheticAtmFraudGate.TrustedAtmContext trusted() {
        return new SyntheticAtmFraudGate.TrustedAtmContext(
                "synthetic-account-1","synthetic-customer-1","ZA","trusted-fixture-v1");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 5) throw new IllegalArgumentException("Expected mode, URL, user, password, marker");
        var ds=new PGSimpleDataSource();
        ds.setURL(args[1]);
        ds.setUser(args[2]);
        ds.setPassword(args[3]);
        var marker=Path.of(args[4]);
        var payments=new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds));
        var owners=new JdbcPaymentRecoveryRepository(ds);

        if ("crash".equals(args[0])) {
            var fraud=new SyntheticPaymentFraudAssessmentService(payments,(assessment,deadline)->{
                // Called only AFTER the initial payment + one-time claim are durable.
                if (owners.reserveOriginalProcessing(command().paymentId(),
                        Duration.ofSeconds(2)).isPresent())
                    throw new AssertionError("Original processing was not reserved");
                Files.writeString(marker,"OWNED_FRAUD_STARTED");
                // Parent force-kills the JVM here; no state resolution can be committed.
                Thread.sleep(60000);
                return SyntheticAtmFraudGate.Verdict.APPROVED;
            },Duration.ofSeconds(30));
            fraud.submitAndAssessOwned(command(),trusted(),owners,Duration.ofMillis(500));
            throw new AssertionError("Crash fixture must be terminated before completion");
        }
        if ("restart".equals(args[0])) {
            var recorded=payments.findRecordedAuthorization(command().paymentId()).orElseThrow();
            if (recorded.payment().authorization()!=SyntheticPaymentLifecycle.Authorization.PENDING
                    || recorded.payment().version()!=0 || recorded.issuerResponseCode()!=null)
                throw new AssertionError("Restart unexpectedly observed a completed authorization");
            // A fresh JVM must replay from PostgreSQL, never restart the crashed fraud attempt.
            var fraud=new SyntheticPaymentFraudAssessmentService(payments,
                    (assessment,deadline)->{throw new AssertionError("Fraud was automatically replayed");},
                    Duration.ofSeconds(1));
            var replay=fraud.submitAndAssessOwned(command(),trusted(),owners,Duration.ofSeconds(2));
            if (replay.assessment().submissionStatus()!=JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED
                    || replay.claim()!=null)
                throw new AssertionError("Restart re-acquired original processing");
            if (owners.reserveOriginalProcessing(command().paymentId(),Duration.ofSeconds(2)).isPresent())
                throw new AssertionError("Expired processing was retried");
            var inspection=owners.claimNext(Duration.ofSeconds(3)).orElseThrow(
                    ()->new AssertionError("No inspection work after process death and expiry"));
            if (!owners.flagForReview(inspection,"synthetic-process-death","OUTCOME_UNCONFIRMED"))
                throw new AssertionError("Cannot record inspection-only REVIEW");
            if (owners.status(command().paymentId()).orElseThrow()!=JdbcPaymentRecoveryRepository.Status.REVIEW)
                throw new AssertionError("Recovery inspection did not remain REVIEW");
            if (payments.findRecordedAuthorization(command().paymentId()).orElseThrow()
                    .issuerResponseCode()!=null)
                throw new AssertionError("Recovery invented issuer outcome");
            Files.writeString(marker,"RESTART_INSPECTED_NO_REPLAY");
            return;
        }
        throw new IllegalArgumentException("Unknown mode");
    }
}

package com.fraudengine.payment.lifecycle;

import org.postgresql.ds.PGSimpleDataSource;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;

/**
 * Loopback-only long-running diagnostic process, NOT a financial payment server.
 * Deliberately fails closed: live ATM fraud integration is not implemented, so
 * this process always returns UNKNOWN rather than inventing an approval.
 */
public final class SyntheticAtmLocalServerMain {
    private SyntheticAtmLocalServerMain() {}

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank())
            throw new IllegalStateException("Missing required setting: " + key);
        return value;
    }

    public static void main(String[] args) throws Exception {
        var ds = new PGSimpleDataSource();
        ds.setURL(required("SYNTHETIC_PAYMENT_JDBC_URL"));
        ds.setUser(required("SYNTHETIC_PAYMENT_DB_USER"));
        ds.setPassword(required("SYNTHETIC_PAYMENT_DB_PASSWORD"));
        try (var connection = ds.getConnection()) {
            if (!connection.isValid(3))
                throw new IllegalStateException("Payment database is unavailable");
        }

        var payments = new SyntheticPaymentCommandService(
                new JdbcPaymentLifecycleRepository(ds));
        var fraud = new SyntheticPaymentFraudAssessmentService(
                payments,
                (assessment, deadline) -> SyntheticAtmFraudGate.Verdict.UNAVAILABLE,
                Duration.ofMillis(250));
        var authorization = new SyntheticPaymentAuthorizationOrchestrator(
                fraud, payments,
                terminal -> null,
                Duration.ZERO, Duration.ofMillis(25),
                new JdbcPaymentRecoveryRepository(ds), Duration.ofSeconds(10));
        var adapter = new SyntheticAtmPaymentLoopbackListener(
                authorization,
                new JdbcOriginalPaymentRoutingRepository(ds),
                terminal -> null,
                Duration.ofSeconds(3));
        var done = new CountDownLatch(1);
        try (var server = SyntheticAtmPaymentLoopbackServer.start(0, 2, adapter)) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.close();
                done.countDown();
            }));
            System.out.println("syntheticPaymentMode=NO_LIVE_FRAUD_ADAPTER"
                    + " startup=READY_LOOPBACK_ONLY");
            done.await();
        }
    }
}

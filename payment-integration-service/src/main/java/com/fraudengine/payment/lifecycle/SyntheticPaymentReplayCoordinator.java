package com.fraudengine.payment.lifecycle;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Read-only, bounded coordination for an identical request arriving while the
 * original is still PENDING. Does not reacquire processing ownership, rerun
 * fraud/issuer effects, or interpret timeout/interruption as authorization.
 *
 * This is NOT crash recovery: a stuck PENDING request needs a separate durable
 * recovery lease/operator workflow.
 */
public final class SyntheticPaymentReplayCoordinator {
    private final SyntheticPaymentCommandService payments;
    private final Duration maxWait;
    private final Duration pollInterval;

    public SyntheticPaymentReplayCoordinator(SyntheticPaymentCommandService payments,
                                             Duration maxWait, Duration pollInterval) {
        this.payments = Objects.requireNonNull(payments);
        if (maxWait == null || maxWait.isNegative() || maxWait.compareTo(Duration.ofSeconds(5)) > 0)
            throw new IllegalArgumentException("Replay wait must be between zero and five seconds");
        if (pollInterval == null || pollInterval.isZero() || pollInterval.isNegative()
                || pollInterval.compareTo(Duration.ofSeconds(1)) > 0)
            throw new IllegalArgumentException("Replay poll interval must be within (0,1s]");
        this.maxWait = maxWait;
        this.pollInterval = pollInterval;
    }

    public JdbcPaymentLifecycleRepository.RecordedAuthorization awaitCommitted(UUID paymentId)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        long budget = maxWait.toNanos();
        long started = System.nanoTime();
        while (true) {
            var snapshot = payments.findRecordedAuthorization(paymentId)
                    .orElseThrow(JdbcPaymentLifecycleRepository.StalePaymentVersionException::new);
            if (snapshot.payment().authorization() != SyntheticPaymentLifecycle.Authorization.PENDING)
                return snapshot;

            // An already interrupted caller must not delay or create an approval.
            if (Thread.currentThread().isInterrupted()) return snapshot;
            long elapsed = System.nanoTime() - started;
            long remaining = budget - elapsed;
            if (remaining <= 0) return snapshot;
            try {
                TimeUnit.NANOSECONDS.sleep(Math.min(remaining, pollInterval.toNanos()));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return payments.findRecordedAuthorization(paymentId)
                        .orElseThrow(JdbcPaymentLifecycleRepository.StalePaymentVersionException::new);
            }
        }
    }
}

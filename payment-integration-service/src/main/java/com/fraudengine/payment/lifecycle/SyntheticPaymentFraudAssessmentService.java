package com.fraudengine.payment.lifecycle;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;

/**
 * First Spec 09 fraud-gate orchestration slice (not a live fraud API adapter).
 *
 * Creates durable PENDING state before consulting an injected ATM-specific fraud client.
 * A replay NEVER re-invokes the fraud client. Fraud APPROVED leaves authorization PENDING
 * for a separate simulated issuer decision; declines/unknown are committed before return.
 * Does not implement issuer authorization, money movement, retry scheduling or recovery.
 */
public final class SyntheticPaymentFraudAssessmentService {
    private final SyntheticPaymentCommandService payments;
    private final SyntheticAtmFraudGate.Client client;
    private final Duration deadline;

    public SyntheticPaymentFraudAssessmentService(
            SyntheticPaymentCommandService payments, SyntheticAtmFraudGate.Client client,
            Duration deadline) {
        this.payments = Objects.requireNonNull(payments);
        this.client = Objects.requireNonNull(client);
        if (deadline == null || deadline.isZero() || deadline.isNegative()
                || deadline.compareTo(Duration.ofSeconds(30)) > 0)
            throw new IllegalArgumentException("Invalid fraud assessment deadline");
        this.deadline = deadline;
    }

    public record AssessmentResult(
            JdbcPaymentLifecycleRepository.CreateStatus submissionStatus,
            SyntheticPaymentLifecycle payment,
            SyntheticAtmFraudGate.Outcome fraudOutcome) {
        public AssessmentResult {
            Objects.requireNonNull(submissionStatus);
            Objects.requireNonNull(payment);
        }
    }

    public AssessmentResult submitAndAssess(
            SyntheticPaymentCommand command, SyntheticAtmFraudGate.TrustedAtmContext context)
            throws SQLException {
        Objects.requireNonNull(command);
        // Never fabricate missing trusted context; persist an UNKNOWN state for investigation.
        var submission = payments.submit(command);
        var payment = submission.payment();
        if (submission.status() == JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED) {
            return new AssessmentResult(submission.status(), payment, null);
        }
        var assessment = context == null ? null : new SyntheticAtmFraudGate.Assessment(command, context);
        var outcome = SyntheticAtmFraudGate.evaluate(assessment, client, deadline);
        if (outcome == SyntheticAtmFraudGate.Outcome.DECLINED_BY_FRAUD) {
            payment = payments.resolveAuthorization(payment.paymentId(), payment.version(),
                    SyntheticPaymentLifecycle.Authorization.DECLINED);
        } else if (outcome == SyntheticAtmFraudGate.Outcome.UNKNOWN) {
            payment = payments.resolveAuthorization(payment.paymentId(), payment.version(),
                    SyntheticPaymentLifecycle.Authorization.UNKNOWN);
        }
        // APPROVED fraud assessment is NOT issuer approval, so retain PENDING.
        return new AssessmentResult(submission.status(), payment, outcome);
    }
}

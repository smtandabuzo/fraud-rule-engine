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
    private final JdbcAtmFraudEvidenceRepository evidenceRepository;

    public SyntheticPaymentFraudAssessmentService(
            SyntheticPaymentCommandService payments, SyntheticAtmFraudGate.Client client,
            Duration deadline) {
        this(payments, client, deadline, null);
    }

    public SyntheticPaymentFraudAssessmentService(
            SyntheticPaymentCommandService payments, SyntheticAtmFraudGate.Client client,
            Duration deadline, JdbcAtmFraudEvidenceRepository evidenceRepository) {
        this.payments = Objects.requireNonNull(payments);
        this.client = Objects.requireNonNull(client);
        if (deadline == null || deadline.isZero() || deadline.isNegative()
                || deadline.compareTo(Duration.ofSeconds(30)) > 0)
            throw new IllegalArgumentException("Invalid fraud assessment deadline");
        this.deadline = deadline;
        this.evidenceRepository = evidenceRepository;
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

    /** Processing ownership begins before the injected fraud client is invoked.
     * A replay is strictly read-only and does not acquire a new claim.
     * A CONTINUE result retains the same claim for the separate issuer stage.
     */
    public record OwnedAssessment(AssessmentResult assessment,
                                  JdbcPaymentRecoveryRepository.ProcessingClaim claim) {}

    /**
     * Strict opt-in route-aware path. The independent acquisition caller must
     * authenticate and supply the original route; no route means no fraud/issuer.
     * This does not alter legacy synthetic paths pending entrypoint migration.
     */
    public OwnedAssessment submitAndAssessOwnedWithRoute(
            SyntheticPaymentCommand command, SyntheticAtmFraudGate.TrustedAtmContext context,
            JdbcPaymentRecoveryRepository owners, Duration processingLease,
            JdbcOriginalPaymentRoutingRepository originalRoutes,
            SyntheticIso8583CorrelationVerifier.RoutingContext trustedRoute)
            throws SQLException {
        Objects.requireNonNull(originalRoutes);
        Objects.requireNonNull(trustedRoute);
        return assessOwned(command,context,owners,processingLease,originalRoutes,trustedRoute);
    }

    public OwnedAssessment submitAndAssessOwned(
            SyntheticPaymentCommand command, SyntheticAtmFraudGate.TrustedAtmContext context,
            JdbcPaymentRecoveryRepository owners, Duration processingLease) throws SQLException {
        return assessOwned(command,context,owners,processingLease,null,null);
    }

    private OwnedAssessment assessOwned(
            SyntheticPaymentCommand command, SyntheticAtmFraudGate.TrustedAtmContext context,
            JdbcPaymentRecoveryRepository owners, Duration processingLease,
            JdbcOriginalPaymentRoutingRepository originalRoutes,
            SyntheticIso8583CorrelationVerifier.RoutingContext trustedRoute) throws SQLException {
        Objects.requireNonNull(command);
        Objects.requireNonNull(owners);
        var submission=payments.submit(command);
        var payment=submission.payment();
        if(submission.status()==JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED) {
            if (originalRoutes != null
                    && !trustedRoute.equals(originalRoutes.find(payment.paymentId())
                            .orElseThrow(JdbcOriginalPaymentRoutingRepository
                                    .ConflictingOriginalRoutingException::new)))
                throw new JdbcOriginalPaymentRoutingRepository.ConflictingOriginalRoutingException();
            return new OwnedAssessment(new AssessmentResult(submission.status(),payment,null),null);
        }
        if (originalRoutes != null)
            originalRoutes.captureBeforeProcessing(payment.paymentId(),trustedRoute);
        var claim=owners.reserveOriginalProcessing(payment.paymentId(),processingLease)
                .orElseThrow(JdbcPaymentLifecycleRepository.StaleProcessingClaimException::new);
        var assessment=context==null?null:new SyntheticAtmFraudGate.Assessment(command,context);
        var evaluated = SyntheticAtmFraudGate.evaluateDetailed(assessment, client, deadline,
                evidenceRepository != null);
        var outcome = evaluated.outcome();
        // A live assessment may not continue to issuer processing without durable evidence.
        // On persistence failure the processing claim remains unresolved for inspection.
        if (evidenceRepository != null && evaluated.evidence() != null)
            evidenceRepository.record(payment.paymentId(), evaluated.evidence());
        if(outcome==SyntheticAtmFraudGate.Outcome.DECLINED_BY_FRAUD) {
            payment=payments.saveFraudOutcomeWithProcessingClaim(payment.paymentId(),payment.version(),
                    SyntheticPaymentLifecycle.Authorization.DECLINED,claim);
            return new OwnedAssessment(new AssessmentResult(submission.status(),payment,outcome),null);
        }
        if(outcome==SyntheticAtmFraudGate.Outcome.UNKNOWN) {
            payment=payments.saveFraudOutcomeWithProcessingClaim(payment.paymentId(),payment.version(),
                    SyntheticPaymentLifecycle.Authorization.UNKNOWN,claim);
            return new OwnedAssessment(new AssessmentResult(submission.status(),payment,outcome),null);
        }
        return new OwnedAssessment(new AssessmentResult(submission.status(),payment,outcome),claim);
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
        var evaluated = SyntheticAtmFraudGate.evaluateDetailed(assessment, client, deadline,
                evidenceRepository != null);
        var outcome = evaluated.outcome();
        if (evidenceRepository != null && evaluated.evidence() != null)
            evidenceRepository.record(payment.paymentId(), evaluated.evidence());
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

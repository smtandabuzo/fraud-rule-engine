package com.fraudengine.payment.lifecycle;

import java.sql.SQLException;
import java.util.Objects;

/**
 * Small, synchronous synthetic-only integration of a separate fraud gate and deterministic
 * issuer/funds policy. The final decision is committed before this method returns it.
 * This is NOT an externally exposed endpoint, a financial transaction or crash recovery.
 */
public final class SyntheticPaymentAuthorizationOrchestrator {
    private final SyntheticPaymentFraudAssessmentService fraud;
    private final SyntheticPaymentCommandService payments;
    private final TrustedFundsResolver fundsResolver;
    private final SyntheticPaymentReplayCoordinator replayCoordinator;
    private final JdbcPaymentRecoveryRepository processingOwners;
    private final java.time.Duration processingLease;

    /** Must use authenticated server-side synthetic fixtures, never ISO user-supplied balance. */
    public interface TrustedFundsResolver {
        SyntheticIssuerAuthorization.TrustedFundsFixture resolve(String terminalId);
    }

    public SyntheticPaymentAuthorizationOrchestrator(
            SyntheticPaymentFraudAssessmentService fraud,
            SyntheticPaymentCommandService payments,
            TrustedFundsResolver fundsResolver) {
        this.fraud = Objects.requireNonNull(fraud);
        this.payments = Objects.requireNonNull(payments);
        this.fundsResolver = Objects.requireNonNull(fundsResolver);
        this.replayCoordinator = new SyntheticPaymentReplayCoordinator(
                payments, java.time.Duration.ZERO, java.time.Duration.ofMillis(25));
        this.processingOwners = null;
        this.processingLease = java.time.Duration.ZERO;
    }

    /** Opt-in bounded wait for duplicate requests while the original attempt is PENDING. */
    public SyntheticPaymentAuthorizationOrchestrator(
            SyntheticPaymentFraudAssessmentService fraud,
            SyntheticPaymentCommandService payments,
            TrustedFundsResolver fundsResolver,
            java.time.Duration replayWait,
            java.time.Duration replayPollInterval) {
        this.fraud = Objects.requireNonNull(fraud);
        this.payments = Objects.requireNonNull(payments);
        this.fundsResolver = Objects.requireNonNull(fundsResolver);
        this.replayCoordinator = new SyntheticPaymentReplayCoordinator(
                payments, replayWait, replayPollInterval);
        this.processingOwners = null;
        this.processingLease = java.time.Duration.ZERO;
    }

    /**
     * Opt-in original authorization ownership, acquired before fraud assessment.
     * The same claim is retained through synthetic issuer completion.
     * Actual network effects and authoritative reconciliation remain out of scope.
     */
    public SyntheticPaymentAuthorizationOrchestrator(
            SyntheticPaymentFraudAssessmentService fraud,
            SyntheticPaymentCommandService payments,
            TrustedFundsResolver fundsResolver,
            java.time.Duration replayWait,
            java.time.Duration replayPollInterval,
            JdbcPaymentRecoveryRepository processingOwners,
            java.time.Duration processingLease) {
        this.fraud = Objects.requireNonNull(fraud);
        this.payments = Objects.requireNonNull(payments);
        this.fundsResolver = Objects.requireNonNull(fundsResolver);
        this.replayCoordinator = new SyntheticPaymentReplayCoordinator(
                payments, replayWait, replayPollInterval);
        this.processingOwners = Objects.requireNonNull(processingOwners);
        if (processingLease == null || processingLease.isZero() || processingLease.isNegative()
                || processingLease.compareTo(java.time.Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Invalid processing lease");
        this.processingLease = processingLease;
    }

    public record Result(JdbcPaymentLifecycleRepository.CreateStatus status,
                         SyntheticPaymentLifecycle payment,
                         String simulatedIssuerResponseCode) {
        public Result {
            Objects.requireNonNull(status);
            Objects.requireNonNull(payment);
            if (simulatedIssuerResponseCode != null
                    && !simulatedIssuerResponseCode.matches("00|51"))
                throw new IllegalArgumentException("Invalid synthetic issuer response");
        }
    }

    /**
     * Strict, opt-in route-aware synthetic authorization entrypoint. A verified
     * acquisition-side caller must provide original routing; this method captures
     * it before the fraud gate and single-use original processing reservation.
     * This is not live ISO 8583 network authorization or an issuer-status inquiry.
     */
    public Result authorizeWithRoute(SyntheticPaymentCommand command,
                            SyntheticAtmFraudGate.TrustedAtmContext trustedFraudContext,
                            JdbcOriginalPaymentRoutingRepository originalRoutes,
                            SyntheticIso8583CorrelationVerifier.RoutingContext trustedRoute)
            throws SQLException {
        if (processingOwners == null)
            throw new IllegalStateException("Route-aware authorization requires owned processing");
        Objects.requireNonNull(originalRoutes);
        Objects.requireNonNull(trustedRoute);
        return authorizeInternal(command,trustedFraudContext,originalRoutes,trustedRoute);
    }

    public Result authorize(SyntheticPaymentCommand command,
                            SyntheticAtmFraudGate.TrustedAtmContext trustedFraudContext)
            throws SQLException {
        return authorizeInternal(command,trustedFraudContext,null,null);
    }

    private Result authorizeInternal(SyntheticPaymentCommand command,
                            SyntheticAtmFraudGate.TrustedAtmContext trustedFraudContext,
                            JdbcOriginalPaymentRoutingRepository originalRoutes,
                            SyntheticIso8583CorrelationVerifier.RoutingContext trustedRoute)
            throws SQLException {
        Objects.requireNonNull(command);
        var owned = processingOwners == null ? null :
                originalRoutes == null
                        ? fraud.submitAndAssessOwned(command,trustedFraudContext,processingOwners,processingLease)
                        : fraud.submitAndAssessOwnedWithRoute(command,trustedFraudContext,
                                processingOwners,processingLease,originalRoutes,trustedRoute);
        var gate = owned == null
                ? fraud.submitAndAssess(command,trustedFraudContext) : owned.assessment();
        var current = gate.payment();

        // Replays must use persisted state and NEVER repeat external gate/funds work.
        // A PENDING replay might be an in-flight or crashed request; it is NOT approval.
        if (gate.submissionStatus() == JdbcPaymentLifecycleRepository.CreateStatus.REPLAYED) {
            var recorded = replayCoordinator.awaitCommitted(current.paymentId());
            // Never synthesize issuer DE39 from a decline that may have come from the fraud gate.
            return new Result(gate.submissionStatus(), recorded.payment(),
                    recorded.issuerResponseCode());
        }
        if (gate.fraudOutcome() != SyntheticAtmFraudGate.Outcome.CONTINUE_TO_SIMULATED_ISSUER)
            return new Result(gate.submissionStatus(), current, null);

        JdbcPaymentRecoveryRepository.ProcessingClaim claim = owned == null ? null : owned.claim();
        if (processingOwners != null && claim == null)
            throw new JdbcPaymentLifecycleRepository.StaleProcessingClaimException();

        SyntheticIssuerAuthorization.Decision decision;
        try {
            var fixture = fundsResolver.resolve(command.terminalId());
            if (fixture == null) {
                if (claim != null) return new Result(gate.submissionStatus(), current, null);
                current = payments.resolveAuthorization(current.paymentId(), current.version(),
                        SyntheticPaymentLifecycle.Authorization.UNKNOWN);
                return new Result(gate.submissionStatus(), current, null);
            }
            decision = SyntheticIssuerAuthorization.decide(command, fixture);
        } catch (RuntimeException error) {
            // On the ownership-aware path, leave PENDING and the single-use reservation
            // for inspection after expiry. Do not reissue issuer work.
            if (claim != null) return new Result(gate.submissionStatus(), current, null);
            current = payments.resolveAuthorization(current.paymentId(), current.version(),
                    SyntheticPaymentLifecycle.Authorization.UNKNOWN);
            return new Result(gate.submissionStatus(), current, null);
        }

        // Do not send response code 00/51 before the final state is committed.
        var recorded = claim == null
                ? payments.saveIssuerDecision(current.paymentId(), current.version(), decision)
                : payments.saveIssuerDecisionWithProcessingClaim(current.paymentId(), current.version(),
                        decision, claim);
        return new Result(gate.submissionStatus(), recorded.payment(), recorded.issuerResponseCode());
    }
}

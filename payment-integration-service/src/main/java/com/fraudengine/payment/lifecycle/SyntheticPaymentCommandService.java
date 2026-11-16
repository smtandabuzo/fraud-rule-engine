package com.fraudengine.payment.lifecycle;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Narrow application boundary for synthetic payment command recording and lifecycle transitions.
 * The repository is the transaction boundary; this service does not contact fraud/issuer services,
 * move money, dispense cash or reconcile unknown outcomes.
 */
public final class SyntheticPaymentCommandService {
    private final JdbcPaymentLifecycleRepository repository;

    public SyntheticPaymentCommandService(JdbcPaymentLifecycleRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public JdbcPaymentLifecycleRepository.CreateResult submit(SyntheticPaymentCommand command)
            throws SQLException {
        Objects.requireNonNull(command, "command");
        return repository.createOrReplay(command.pendingLifecycle(), command.requestFingerprint());
    }

    public Optional<JdbcPaymentLifecycleRepository.RecordedAuthorization> findRecordedAuthorization(UUID paymentId)
            throws SQLException {
        return repository.findRecordedAuthorization(paymentId);
    }

    public JdbcPaymentLifecycleRepository.RecordedAuthorization saveIssuerDecision(
            UUID paymentId, long expectedVersion, SyntheticIssuerAuthorization.Decision decision)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(decision);
        var prior = repository.findById(paymentId)
                .orElseThrow(JdbcPaymentLifecycleRepository.StalePaymentVersionException::new);
        if (prior.version() != expectedVersion)
            throw new JdbcPaymentLifecycleRepository.StalePaymentVersionException();
        return repository.saveIssuerDecision(prior, decision);
    }

    public JdbcPaymentLifecycleRepository.RecordedAuthorization saveIssuerDecisionWithProcessingClaim(
            UUID paymentId, long expectedVersion, SyntheticIssuerAuthorization.Decision decision,
            JdbcPaymentRecoveryRepository.ProcessingClaim claim) throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(decision);
        Objects.requireNonNull(claim);
        var prior = repository.findById(paymentId)
                .orElseThrow(JdbcPaymentLifecycleRepository.StalePaymentVersionException::new);
        if (prior.version() != expectedVersion)
            throw new JdbcPaymentLifecycleRepository.StalePaymentVersionException();
        return repository.saveIssuerDecisionWithProcessingClaim(prior,decision,claim);
    }

    public SyntheticPaymentLifecycle saveFraudOutcomeWithProcessingClaim(
            UUID paymentId, long expectedVersion, SyntheticPaymentLifecycle.Authorization outcome,
            JdbcPaymentRecoveryRepository.ProcessingClaim claim) throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(outcome);
        Objects.requireNonNull(claim);
        var before=repository.findById(paymentId)
                .orElseThrow(JdbcPaymentLifecycleRepository.StalePaymentVersionException::new);
        if(before.version()!=expectedVersion)
            throw new JdbcPaymentLifecycleRepository.StalePaymentVersionException();
        return repository.saveFraudOutcomeWithProcessingClaim(before,outcome,claim);
    }

    public Optional<SyntheticPaymentLifecycle> find(UUID paymentId) throws SQLException {
        return repository.findById(paymentId);
    }

    public SyntheticPaymentLifecycle resolveAuthorization(UUID paymentId, long expectedVersion,
                                                          SyntheticPaymentLifecycle.Authorization status)
            throws SQLException {
        return transition(paymentId, expectedVersion, current -> current.resolveAuthorization(status));
    }

    public SyntheticPaymentLifecycle beginDispense(UUID paymentId, long expectedVersion)
            throws SQLException {
        return transition(paymentId, expectedVersion, SyntheticPaymentLifecycle::beginDispense);
    }

    public SyntheticPaymentLifecycle resolveDispense(UUID paymentId, long expectedVersion,
                                                    SyntheticPaymentLifecycle.Dispense status)
            throws SQLException {
        return transition(paymentId, expectedVersion, current -> current.resolveDispense(status));
    }

    public SyntheticPaymentLifecycle beginReversal(UUID paymentId, long expectedVersion)
            throws SQLException {
        return transition(paymentId, expectedVersion, SyntheticPaymentLifecycle::beginReversal);
    }

    public SyntheticPaymentLifecycle resolveReversal(UUID paymentId, long expectedVersion,
                                                    SyntheticPaymentLifecycle.Reversal status)
            throws SQLException {
        return transition(paymentId, expectedVersion, current -> current.resolveReversal(status));
    }

    private SyntheticPaymentLifecycle transition(
            UUID paymentId, long expectedVersion,
            java.util.function.UnaryOperator<SyntheticPaymentLifecycle> transition)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(transition);
        var prior = repository.findById(paymentId)
                .orElseThrow(JdbcPaymentLifecycleRepository.StalePaymentVersionException::new);
        if (prior.version() != expectedVersion)
            throw new JdbcPaymentLifecycleRepository.StalePaymentVersionException();
        return repository.saveTransition(prior, transition.apply(prior));
    }
}

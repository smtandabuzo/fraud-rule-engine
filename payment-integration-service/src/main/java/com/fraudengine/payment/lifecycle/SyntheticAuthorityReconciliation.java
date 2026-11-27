package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;
import java.sql.SQLException;
import java.util.Objects;

/** Explicit opt-in orchestration. No database transaction spans a remote call. */
public final class SyntheticAuthorityReconciliation {
    private final PaymentIsoMetrics metrics;
    private final JdbcPaymentReversalAttemptRepository repository;
    private final SyntheticAuthorityClient client;
    private final SyntheticReversalOutcomeEvidence.AuthorityVerifier verifier;
    public SyntheticAuthorityReconciliation(JdbcPaymentReversalAttemptRepository repository,
            SyntheticAuthorityClient client,SyntheticReversalOutcomeEvidence.AuthorityVerifier verifier){
        this(repository,client,verifier,PaymentIsoMetrics.disabled());
    }
    SyntheticAuthorityReconciliation(JdbcPaymentReversalAttemptRepository repository,
            SyntheticAuthorityClient client,SyntheticReversalOutcomeEvidence.AuthorityVerifier verifier,PaymentIsoMetrics metrics){
        this.metrics=Objects.requireNonNull(metrics);
        this.repository=Objects.requireNonNull(repository);this.client=Objects.requireNonNull(client);
        this.verifier=Objects.requireNonNull(verifier);
    }
    public JdbcPaymentReversalAttemptRepository.Attempt submitOrInquire(SyntheticPaymentCommand command,
            String de90,SyntheticInstitutionIds institutions)throws SQLException{
        try { return reconcileCommand(command,de90,institutions); }
        catch(SQLException e){metrics.reconciliation(PaymentIsoMetrics.Reconciliation.DATABASE);throw e;}
        catch(JdbcPaymentReversalAttemptRepository.ReversalMismatchException e){metrics.reconciliation(PaymentIsoMetrics.Reconciliation.CONFLICT);throw e;}
    }
    private JdbcPaymentReversalAttemptRepository.Attempt reconcileCommand(SyntheticPaymentCommand command,
            String de90,SyntheticInstitutionIds institutions)throws SQLException{
        if(de90==null || !de90.matches("[0-9]{42}") || !de90.startsWith("0200")
                || !de90.substring(4,10).equals("%06d".formatted(command.stan()))
                || !de90.substring(10,20).equals(command.de7())
                || !de90.substring(20,31).equals(institutions.acquiringId())
                || !de90.substring(31,42).equals(institutions.forwardingId()))
            throw new JdbcPaymentReversalAttemptRepository.ReversalMismatchException();
        var existing=repository.find(command.paymentId());
        if(existing.isPresent()){
            var a=existing.orElseThrow();
            if(!a.fingerprint().equals(command.requestFingerprint()) || !a.originalDe90().equals(de90))
                throw new JdbcPaymentReversalAttemptRepository.ReversalMismatchException();
            return observe(a,command,false);
        }
        var registration=repository.register(command,de90,institutions);
        return observe(registration.attempt(),command,registration.created());
    }
    private JdbcPaymentReversalAttemptRepository.Attempt observe(
            JdbcPaymentReversalAttemptRepository.Attempt a,SyntheticPaymentCommand command,boolean submit)throws SQLException{
        var receipt=client.observe(a,command,submit);
        if(receipt.isPresent()){
            try {
                var result=repository.reconcile(verifier.verify(a,command,receipt.orElseThrow()));
                metrics.reconciliation(PaymentIsoMetrics.Reconciliation.valueOf(result.status()));
                return result;
            } catch(SyntheticReversalOutcomeEvidence.InvalidEvidenceException e){ metrics.reconciliation(PaymentIsoMetrics.Reconciliation.INVALID_EVIDENCE); /* fail closed */ }
        }
        if("PENDING".equals(a.status()) || "UNKNOWN".equals(a.status())){
            try{var result=repository.markUnknown(a.paymentId(),a.token());
                metrics.reconciliation(PaymentIsoMetrics.Reconciliation.UNRESOLVED);return result;}
            catch(JdbcPaymentReversalAttemptRepository.ReversalMismatchException e){
                // A concurrent verified reconciliation may have won; do not overwrite it.
                throw e;
            }
        }
        // No new confirmation on an unavailable or unverifiable terminal inquiry.
        metrics.reconciliation(PaymentIsoMetrics.Reconciliation.UNRESOLVED);
        throw new SyntheticReversalOutcomeEvidence.InvalidEvidenceException();
    }
}

package com.fraudengine.payment.lifecycle;

import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;
import java.sql.SQLException;
import java.util.Objects;

/** Explicit opt-in orchestration. No database transaction spans a remote call. */
public final class SyntheticAuthorityReconciliation {
    private final JdbcPaymentReversalAttemptRepository repository;
    private final SyntheticAuthorityClient client;
    private final SyntheticReversalOutcomeEvidence.AuthorityVerifier verifier;
    public SyntheticAuthorityReconciliation(JdbcPaymentReversalAttemptRepository repository,
            SyntheticAuthorityClient client,SyntheticReversalOutcomeEvidence.AuthorityVerifier verifier){
        this.repository=Objects.requireNonNull(repository);this.client=Objects.requireNonNull(client);
        this.verifier=Objects.requireNonNull(verifier);
    }
    public JdbcPaymentReversalAttemptRepository.Attempt submitOrInquire(SyntheticPaymentCommand command,
            String de90,SyntheticInstitutionIds institutions)throws SQLException{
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
                return repository.reconcile(verifier.verify(a,command,receipt.orElseThrow()));
            } catch(SyntheticReversalOutcomeEvidence.InvalidEvidenceException e){ /* fail closed */ }
        }
        if("PENDING".equals(a.status()) || "UNKNOWN".equals(a.status())){
            try{return repository.markUnknown(a.paymentId(),a.token());}
            catch(JdbcPaymentReversalAttemptRepository.ReversalMismatchException e){
                // A concurrent verified reconciliation may have won; do not overwrite it.
                throw e;
            }
        }
        // No new confirmation on an unavailable or unverifiable terminal inquiry.
        throw new SyntheticReversalOutcomeEvidence.InvalidEvidenceException();
    }
}

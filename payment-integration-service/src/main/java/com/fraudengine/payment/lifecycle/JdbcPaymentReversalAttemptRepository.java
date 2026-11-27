package com.fraudengine.payment.lifecycle;

import javax.sql.DataSource;
import com.fraudengine.transaction.iso8583.AtmSimulationReversalFactory.SyntheticInstitutionIds;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment-owned, durable synthetic reversal-intent identity.
 * Inserts a single attempt for a failed-dispense payment with reversal PENDING.
 * Does not transmit 0420, confirm compensation, or authorize retry on expiry.
 */
public final class JdbcPaymentReversalAttemptRepository {
    private final DataSource dataSource;
    private final PaymentIsoMetrics metrics;
    public JdbcPaymentReversalAttemptRepository(DataSource dataSource) {
        this(dataSource,PaymentIsoMetrics.disabled());
    }
    JdbcPaymentReversalAttemptRepository(DataSource dataSource,PaymentIsoMetrics metrics) {
        this.metrics=Objects.requireNonNull(metrics);
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public record Attempt(UUID paymentId, UUID token, String fingerprint,
                          String originalDe90, String status) {}
    public record Registration(Attempt attempt, boolean created) {}

    public static final class ReversalMismatchException extends RuntimeException {
        public ReversalMismatchException() { super("Unmatched synthetic reversal attempt"); }
    }

    /**
     * Commit verified synthetic fixture evidence and a terminal reversal state
     * together. The caller cannot forge Verified without a configured HMAC key,
     * but this is NOT evidence of real issuer posting or physical cash movement.
     * Exact duplicate evidence is read-only; disagreement is always rejected.
     */
    public Attempt reconcile(SyntheticReversalOutcomeEvidence.Verified verified)
            throws SQLException {
        Objects.requireNonNull(verified);
        var observation = verified.observation();
        UUID paymentId = observation.paymentId();
        UUID attemptToken = observation.attemptToken();
        String terminal = observation.outcome().name();
        try (var c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                String paymentStatus;
                try (var lock = c.prepareStatement("""
                        SELECT reversal_status FROM payment_lifecycle
                         WHERE payment_id=? AND authorization_status='APPROVED'
                           AND dispense_status='FAILED' FOR UPDATE
                        """)) {
                    lock.setObject(1, paymentId);
                    try (var rs = lock.executeQuery()) {
                        if (!rs.next()) throw new ReversalMismatchException();
                        paymentStatus = rs.getString(1);
                    }
                }
                Attempt before;
                try (var lock = c.prepareStatement("""
                        SELECT attempt_token,request_fingerprint,original_de90,status
                          FROM payment_reversal_attempt
                         WHERE payment_id=? FOR UPDATE
                        """)) {
                    lock.setObject(1, paymentId);
                    try (var rs = lock.executeQuery()) {
                        if (!rs.next()) throw new ReversalMismatchException();
                        before = new Attempt(paymentId, (UUID)rs.getObject(1),
                                rs.getString(2),rs.getString(3).trim(),rs.getString(4));
                    }
                }
                if (!before.token().equals(attemptToken)
                        || !before.fingerprint().equals(observation.fingerprint())
                        || !before.originalDe90().equals(observation.originalDe90()))
                    throw new ReversalMismatchException();
                if (terminal.equals(before.status())) {
                    if (!terminal.equals(paymentStatus)
                            || !sameEvidence(c, verified)
                            || (verified.authorityReceipt()!=null && !sameAuthorityReceipt(c,verified)))
                        throw new ReversalMismatchException();
                    c.commit();
                    metrics.replay(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.valueOf(before.status()));
                    return before;
                }
                if (!(before.status().equals("PENDING") || before.status().equals("UNKNOWN"))
                        || !paymentStatus.equals(before.status()))
                    throw new ReversalMismatchException();
                // A single source reference may not certify two payments.
                try (var insert = c.prepareStatement("""
                        INSERT INTO payment_reversal_outcome_evidence
                            (payment_id,attempt_token,source_reference,outcome,
                             evidence_mac,observed_at)
                        VALUES (?,?,?,?,?,?)
                        """)) {
                    insert.setObject(1,paymentId);
                    insert.setObject(2,attemptToken);
                    insert.setString(3,observation.sourceReference());
                    insert.setString(4,terminal);
                    insert.setString(5,verified.digest());
                    insert.setObject(6,java.time.OffsetDateTime.ofInstant(
                            observation.observedAt(),java.time.ZoneOffset.UTC));
                    if (insert.executeUpdate()!=1) throw new ReversalMismatchException();
                }
                if(verified.authorityReceipt()!=null) insertAuthorityReceipt(c,verified);
                try (var update = c.prepareStatement("""
                        UPDATE payment_lifecycle
                           SET reversal_status=?,version=version+1,updated_at=now()
                         WHERE payment_id=? AND reversal_status=?
                           AND authorization_status='APPROVED'
                           AND dispense_status='FAILED'
                        """)) {
                    update.setString(1,terminal);
                    update.setObject(2,paymentId);
                    update.setString(3,paymentStatus);
                    if (update.executeUpdate()!=1) throw new ReversalMismatchException();
                }
                try (var update = c.prepareStatement("""
                        UPDATE payment_reversal_attempt
                           SET status=?,updated_at=now()
                         WHERE payment_id=? AND attempt_token=? AND status=?
                        """)) {
                    update.setString(1,terminal);
                    update.setObject(2,paymentId);
                    update.setObject(3,attemptToken);
                    update.setString(4,before.status());
                    if (update.executeUpdate()!=1) throw new ReversalMismatchException();
                }
                c.commit();
                metrics.transition(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.valueOf(terminal));
                return new Attempt(paymentId,attemptToken,before.fingerprint(),
                        before.originalDe90(),terminal);
            } catch(SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    private static void bindAuthorityReceipt(java.sql.PreparedStatement ps,
            SyntheticReversalOutcomeEvidence.AuthorityReceipt r) throws SQLException {
        ps.setObject(1,r.paymentId());ps.setObject(2,r.operationId());
        ps.setString(3,r.digest());ps.setString(4,r.source());
        ps.setString(5,r.observedAt().toString());ps.setString(6,r.signature());
        ps.setString(7,r.outcome().name());
    }
    private static void insertAuthorityReceipt(java.sql.Connection c,
            SyntheticReversalOutcomeEvidence.Verified v) throws SQLException {
        try(var ps=c.prepareStatement("""
                INSERT INTO payment_reversal_authority_receipt
                (payment_id,operation_id,command_digest,source_reference,observed_at_text,signature_base64,outcome)
                VALUES (?,?,?,?,?,?,?)
                """)){
            bindAuthorityReceipt(ps,v.authorityReceipt());
            if(ps.executeUpdate()!=1)throw new ReversalMismatchException();
        }
    }
    private static boolean sameAuthorityReceipt(java.sql.Connection c,
            SyntheticReversalOutcomeEvidence.Verified v) throws SQLException {
        try(var ps=c.prepareStatement("""
                SELECT 1 FROM payment_reversal_authority_receipt
                WHERE payment_id=? AND operation_id=? AND command_digest=? AND source_reference=?
                AND observed_at_text=? AND signature_base64=? AND outcome=?
                """)){
            bindAuthorityReceipt(ps,v.authorityReceipt());
            try(var rs=ps.executeQuery()){return rs.next();}
        }
    }

    private static boolean sameEvidence(java.sql.Connection c,
            SyntheticReversalOutcomeEvidence.Verified verified) throws SQLException {
        var observation=verified.observation();
        try(var ps=c.prepareStatement("""
                SELECT 1 FROM payment_reversal_outcome_evidence
                 WHERE payment_id=? AND attempt_token=? AND source_reference=?
                   AND outcome=? AND evidence_mac=? AND observed_at=?
                """)) {
            ps.setObject(1,observation.paymentId());
            ps.setObject(2,observation.attemptToken());
            ps.setString(3,observation.sourceReference());
            ps.setString(4,observation.outcome().name());
            ps.setString(5,verified.digest());
            ps.setObject(6,java.time.OffsetDateTime.ofInstant(
                    observation.observedAt(),java.time.ZoneOffset.UTC));
            try(var rs=ps.executeQuery()) { return rs.next(); }
        }
    }

    /**
     * Fail-closed synthetic recovery: persist unresolved reversal uncertainty in
     * BOTH tables atomically, guarded by the originally recorded attempt token.
     * Repeated calls with the same token are read-only; a stale/wrong token fails.
     * This NEVER creates permission to send another 0420 or confirm compensation.
     */
    public Attempt markUnknown(UUID paymentId, UUID attemptToken) throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(attemptToken);
        try (var c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                String lifecycleStatus;
                try (var lock = c.prepareStatement("""
                        SELECT reversal_status FROM payment_lifecycle
                         WHERE payment_id=? AND authorization_status='APPROVED'
                           AND dispense_status='FAILED' FOR UPDATE
                        """)) {
                    lock.setObject(1, paymentId);
                    try (var rs = lock.executeQuery()) {
                        if (!rs.next()) throw new ReversalMismatchException();
                        lifecycleStatus = rs.getString(1);
                    }
                }
                Attempt before;
                try (var lock = c.prepareStatement("""
                        SELECT attempt_token,request_fingerprint,original_de90,status
                          FROM payment_reversal_attempt WHERE payment_id=? FOR UPDATE
                        """)) {
                    lock.setObject(1, paymentId);
                    try (var rs = lock.executeQuery()) {
                        if (!rs.next()) throw new ReversalMismatchException();
                        before = new Attempt(paymentId, (UUID)rs.getObject(1),
                                rs.getString(2),rs.getString(3).trim(),rs.getString(4));
                    }
                }
                if (!before.token().equals(attemptToken))
                    throw new ReversalMismatchException();
                if ("UNKNOWN".equals(before.status()) && "UNKNOWN".equals(lifecycleStatus)) {
                    c.commit();
                    metrics.replay(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.valueOf(before.status()));
                    return before;
                }
                if (!"PENDING".equals(before.status()) || !"PENDING".equals(lifecycleStatus))
                    throw new ReversalMismatchException();
                try (var update = c.prepareStatement("""
                        UPDATE payment_lifecycle
                           SET reversal_status='UNKNOWN',version=version+1,updated_at=now()
                         WHERE payment_id=? AND reversal_status='PENDING'
                           AND authorization_status='APPROVED' AND dispense_status='FAILED'
                        """)) {
                    update.setObject(1,paymentId);
                    if (update.executeUpdate()!=1) throw new ReversalMismatchException();
                }
                try (var update = c.prepareStatement("""
                        UPDATE payment_reversal_attempt
                           SET status='UNKNOWN',updated_at=now()
                         WHERE payment_id=? AND attempt_token=? AND status='PENDING'
                        """)) {
                    update.setObject(1,paymentId);
                    update.setObject(2,attemptToken);
                    if (update.executeUpdate()!=1) throw new ReversalMismatchException();
                }
                c.commit();
                metrics.transition(PaymentIsoMetrics.Phase.REVERSAL,SyntheticPaymentLifecycle.Reversal.UNKNOWN);
                return new Attempt(paymentId,attemptToken,before.fingerprint(),
                        before.originalDe90(),"UNKNOWN");
            } catch(SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    /** Read-only inspection; never creates an attempt or changes a payment. */
    public Optional<Attempt> find(UUID paymentId) throws SQLException {
        Objects.requireNonNull(paymentId);
        try (var connection = dataSource.getConnection();
             var lookup = connection.prepareStatement("""
                     SELECT attempt_token,request_fingerprint,original_de90,status
                       FROM payment_reversal_attempt WHERE payment_id=?
                     """)) {
            lookup.setObject(1, paymentId);
            try (var rs=lookup.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Attempt(paymentId, (UUID)rs.getObject(1),
                        rs.getString(2), rs.getString(3).trim(), rs.getString(4)));
            }
        }
    }

    /**
     * Lock original payment before writing the once-only attempt.
     * A replay may read the same attempt; it can never create a second one.
     * All comparisons are against the committed original payment snapshot.
     */
    public Registration register(SyntheticPaymentCommand command, String de90,
                                 SyntheticInstitutionIds trustedInstitutions)
            throws SQLException {
        Objects.requireNonNull(command);
        Objects.requireNonNull(trustedInstitutions);
        if (de90 == null || !de90.matches("[0-9]{42}")
                || !de90.startsWith("0200")
                || !de90.substring(4, 10).equals("%06d".formatted(command.stan()))
                || !de90.substring(10, 20).equals(command.de7())
                || !de90.substring(20, 31).equals(trustedInstitutions.acquiringId())
                || !de90.substring(31, 42).equals(trustedInstitutions.forwardingId()))
            throw new ReversalMismatchException();
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var lock = connection.prepareStatement("""
                        SELECT 1 FROM payment_lifecycle
                         WHERE payment_id=? AND terminal_id=? AND rrn=? AND stan=?
                           AND original_de7=? AND amount_minor=? AND currency_code=?
                           AND processing_code=? AND request_fingerprint=?
                           AND authorization_status='APPROVED'
                           AND dispense_status='FAILED' AND reversal_status='PENDING'
                         FOR UPDATE
                        """)) {
                    lock.setObject(1, command.paymentId());
                    lock.setString(2, command.terminalId());
                    lock.setString(3, command.rrn());
                    lock.setInt(4, command.stan());
                    lock.setString(5, command.de7());
                    lock.setLong(6, command.amountMinorUnits());
                    lock.setString(7, command.currency());
                    lock.setString(8, command.processingCode());
                    lock.setString(9, command.requestFingerprint());
                    try (var rs = lock.executeQuery()) {
                        if (!rs.next()) throw new ReversalMismatchException();
                    }
                }
                UUID proposedToken = UUID.randomUUID();
                int inserted;
                try (var insert = connection.prepareStatement("""
                        INSERT INTO payment_reversal_attempt
                            (payment_id,attempt_token,request_fingerprint,original_de90,status)
                        VALUES (?,?,?,?,'PENDING')
                        ON CONFLICT (payment_id) DO NOTHING
                        """)) {
                    insert.setObject(1, command.paymentId());
                    insert.setObject(2, proposedToken);
                    insert.setString(3, command.requestFingerprint());
                    insert.setString(4, de90);
                    inserted = insert.executeUpdate();
                }
                Attempt saved;
                try (var lookup = connection.prepareStatement("""
                        SELECT attempt_token,request_fingerprint,original_de90,status
                          FROM payment_reversal_attempt WHERE payment_id=?
                        """)) {
                    lookup.setObject(1, command.paymentId());
                    try (var rs=lookup.executeQuery()) {
                        if (!rs.next()) throw new ReversalMismatchException();
                        saved = new Attempt(command.paymentId(),
                                (UUID)rs.getObject(1),rs.getString(2),
                                rs.getString(3).trim(),rs.getString(4));
                    }
                }
                if (!saved.fingerprint().equals(command.requestFingerprint())
                        || !saved.originalDe90().equals(de90))
                    throw new ReversalMismatchException();
                connection.commit();
                return new Registration(saved,inserted==1);
            } catch(SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}

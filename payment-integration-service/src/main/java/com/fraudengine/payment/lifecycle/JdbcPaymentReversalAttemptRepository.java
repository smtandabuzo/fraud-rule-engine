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
    public JdbcPaymentReversalAttemptRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public record Attempt(UUID paymentId, UUID token, String fingerprint,
                          String originalDe90, String status) {}
    public record Registration(Attempt attempt, boolean created) {}

    public static final class ReversalMismatchException extends RuntimeException {
        public ReversalMismatchException() { super("Unmatched synthetic reversal attempt"); }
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

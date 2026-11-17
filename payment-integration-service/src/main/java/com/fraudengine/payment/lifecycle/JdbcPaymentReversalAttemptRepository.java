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

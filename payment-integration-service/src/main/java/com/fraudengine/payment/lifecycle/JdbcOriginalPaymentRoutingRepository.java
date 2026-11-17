package com.fraudengine.payment.lifecycle;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Append-once synthetic original payment routing snapshot.
 *
 * Acquisition must independently validate route provenance BEFORE invoking this
 * registration method. Its public API is not authentication or issuer authority.
 * Recovery inspectors must never create or replace the original routing snapshot.
 */
public final class JdbcOriginalPaymentRoutingRepository {
    private final DataSource dataSource;

    public JdbcOriginalPaymentRoutingRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public enum Registration { CREATED, IDENTICAL_REPLAY }

    public static final class ConflictingOriginalRoutingException extends RuntimeException {
        public ConflictingOriginalRoutingException() {
            super("Original payment routing absent, already frozen, or conflicting");
        }
    }

    /**
     * Serialize against the one-time original processing reservation by locking the
     * work row first. Only an untouched PENDING version-zero original is eligible.
     * Later identical calls may read but cannot replace the captured route.
     */
    public Registration captureBeforeProcessing(UUID paymentId,
            SyntheticIso8583CorrelationVerifier.RoutingContext route) throws SQLException {
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(route);
        try(var c=dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                try(var ps=c.prepareStatement("""
                        SELECT 1 FROM payment_recovery_work w
                          JOIN payment_lifecycle p ON p.payment_id=w.payment_id
                         WHERE w.payment_id=? AND w.phase='AUTHORIZATION'
                           AND w.status='READY' AND w.processing_started=FALSE
                           AND w.processing_token IS NULL AND p.version=0
                           AND p.authorization_status='PENDING'
                           AND p.issuer_response_code IS NULL
                         FOR UPDATE OF w
                        """)) {
                    ps.setObject(1,paymentId);
                    try(var rows=ps.executeQuery()) {
                        if (!rows.next()) throw new ConflictingOriginalRoutingException();
                    }
                }
                int inserted;
                try(var ps=c.prepareStatement("""
                        INSERT INTO payment_original_routing
                            (payment_id,acquiring_institution,forwarding_institution,
                             source_node,original_mti)
                        VALUES (?,?,?,?,?)
                        ON CONFLICT (payment_id) DO NOTHING
                        """)) {
                    ps.setObject(1,paymentId);
                    ps.setString(2,route.acquiringInstitution());
                    ps.setString(3,route.forwardingInstitution());
                    ps.setString(4,route.sourceNode());
                    ps.setString(5,route.originalMti());
                    inserted=ps.executeUpdate();
                }
                if (inserted==0) {
                    var found=readOnConnection(c,paymentId);
                    if (found.isEmpty() || !route.equals(found.orElseThrow()))
                        throw new ConflictingOriginalRoutingException();
                }
                c.commit();
                return inserted==1 ? Registration.CREATED : Registration.IDENTICAL_REPLAY;
            } catch(SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public Optional<SyntheticIso8583CorrelationVerifier.RoutingContext> find(UUID paymentId)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        try(var c=dataSource.getConnection()) {
            return readOnConnection(c,paymentId);
        }
    }

    private static Optional<SyntheticIso8583CorrelationVerifier.RoutingContext> readOnConnection(
            java.sql.Connection c, UUID paymentId) throws SQLException {
        try(var ps=c.prepareStatement("""
                SELECT acquiring_institution,forwarding_institution,source_node,original_mti
                  FROM payment_original_routing WHERE payment_id=?
                """)) {
            ps.setObject(1,paymentId);
            try(var row=ps.executeQuery()) {
                if (!row.next()) return Optional.empty();
                return Optional.of(new SyntheticIso8583CorrelationVerifier.RoutingContext(
                        row.getString(1),row.getString(2),row.getString(3),row.getString(4)));
            }
        }
    }
}

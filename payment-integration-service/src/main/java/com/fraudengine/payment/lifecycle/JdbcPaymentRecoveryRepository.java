package com.fraudengine.payment.lifecycle;

import javax.sql.DataSource;
import java.sql.*;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment-owned, PostgreSQL-backed recovery inspection leases.
 * A lease grants permission to inspect and record reconciliation evidence only.
 * It does not authorize repeating any external fraud, issuer, cash or reversal effect.
 */
public final class JdbcPaymentRecoveryRepository {
    private final DataSource dataSource;

    public JdbcPaymentRecoveryRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public enum Phase { AUTHORIZATION, DISPENSE, REVERSAL }
    public enum Status { READY, LEASED, REVIEW, RESOLVED }

    public record Claim(UUID paymentId, UUID token, Phase phase, int attempts, Instant leaseUntil) {
        public Claim {
            Objects.requireNonNull(paymentId);
            Objects.requireNonNull(token);
            Objects.requireNonNull(phase);
            Objects.requireNonNull(leaseUntil);
            if (attempts < 1) throw new IllegalArgumentException("Invalid recovery attempt count");
        }
    }

    /**
     * Registration requires a payment already in the DB. Repeated registration does not
     * overwrite an active claim or reset existing audit information. It cannot create
     * recovery work for a final authorization decision.
     */
    public boolean registerAuthorization(UUID paymentId) throws SQLException {
        Objects.requireNonNull(paymentId);
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement("""
                     INSERT INTO payment_recovery_work(payment_id,phase)
                     SELECT payment_id,'AUTHORIZATION' FROM payment_lifecycle
                      WHERE payment_id=? AND authorization_status IN ('PENDING','UNKNOWN')
                        AND issuer_response_code IS NULL
                     ON CONFLICT (payment_id) DO NOTHING
                     """)) {
            ps.setObject(1, paymentId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Atomically claims one expired/ready row using database clock and row locks.
     * Previously leased claims that expire are fenced by replacing their token.
     * Never reissues any downstream request.
     */
    public Optional<Claim> claimNext(Duration leaseDuration) throws SQLException {
        if (leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()
                || leaseDuration.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Recovery lease must be within (0,5m]");
        UUID token = UUID.randomUUID();
        String sql = """
                WITH eligible AS (
                    SELECT w.payment_id
                      FROM payment_recovery_work w
                      JOIN payment_lifecycle p ON p.payment_id=w.payment_id
                     WHERE ((w.status='READY' AND w.next_check_at <= now())
                         OR (w.status='LEASED' AND w.lease_until <= now()))
                       AND p.authorization_status IN ('PENDING','UNKNOWN')
                       AND p.issuer_response_code IS NULL
                     ORDER BY w.next_check_at, w.payment_id
                     FOR UPDATE OF w SKIP LOCKED
                     LIMIT 1
                )
                UPDATE payment_recovery_work w SET
                    status='LEASED',lease_token=?,lease_until=now() + (? * INTERVAL '1 millisecond'),
                    attempts=attempts+1,updated_at=now()
                  FROM eligible e
                 WHERE w.payment_id=e.payment_id
                RETURNING w.payment_id,w.phase,w.attempts,w.lease_until
                """;
        try (var c=dataSource.getConnection(); var ps=c.prepareStatement(sql)) {
            ps.setObject(1,token);
            ps.setLong(2,leaseDuration.toMillis());
            try (var rs=ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Claim(rs.getObject("payment_id",UUID.class),
                        token,Phase.valueOf(rs.getString("phase")),
                        rs.getInt("attempts"),rs.getTimestamp("lease_until").toInstant()));
            }
        }
    }

    /**
     * A current and unexpired claim may mark a work item as needing review.
     * This is explicitly NOT payment authorization/reconciliation.
     * The token is a fencing capability, never a credential for other services.
     */
    public boolean flagForReview(Claim claim, String evidenceReference, String errorCategory)
            throws SQLException {
        Objects.requireNonNull(claim);
        if (evidenceReference != null && (evidenceReference.isBlank()
                || evidenceReference.length() > 128))
            throw new IllegalArgumentException("Invalid evidence reference");
        if (errorCategory == null || !errorCategory.matches("[A-Z_]{1,32}"))
            throw new IllegalArgumentException("Expected non-sensitive error category");
        try(var c=dataSource.getConnection();var ps=c.prepareStatement("""
                UPDATE payment_recovery_work w SET status='REVIEW',
                    lease_token=NULL,lease_until=NULL,evidence_reference=?,
                    last_error_category=?,updated_at=now()
                 WHERE w.payment_id=? AND w.status='LEASED'
                   AND w.lease_token=? AND w.lease_until>now()
                   AND EXISTS (SELECT 1 FROM payment_lifecycle p
                                WHERE p.payment_id=w.payment_id
                                  AND p.authorization_status IN ('PENDING','UNKNOWN')
                                  AND p.issuer_response_code IS NULL)
                """)) {
            ps.setString(1,evidenceReference);
            ps.setString(2,errorCategory);
            ps.setObject(3,claim.paymentId());
            ps.setObject(4,claim.token());
            return ps.executeUpdate()==1;
        }
    }

    /**
     * Inspect recovery work without exposing raw synthetic transaction attributes.
     */
    public Optional<Status> status(UUID paymentId) throws SQLException {
        Objects.requireNonNull(paymentId);
        try(var c=dataSource.getConnection();
            var ps=c.prepareStatement("SELECT status FROM payment_recovery_work WHERE payment_id=?")) {
            ps.setObject(1,paymentId);
            try(var rs=ps.executeQuery()) {
                return rs.next()?Optional.of(Status.valueOf(rs.getString(1))):Optional.empty();
            }
        }
    }
}

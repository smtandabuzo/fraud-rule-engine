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
     * A non-renewing processing reservation for the original synthetic authorization.
     * This is NOT a permit to invoke an issuer; the calling adapter must independently
     * uphold external idempotency. Expired reservations are NOT reassigned here.
     */
    public record ProcessingClaim(UUID paymentId, UUID token, Instant until) {
        public ProcessingClaim {
            Objects.requireNonNull(paymentId);
            Objects.requireNonNull(token);
            Objects.requireNonNull(until);
        }
    }

    public Optional<ProcessingClaim> reserveOriginalProcessing(UUID paymentId, Duration duration)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        if (duration == null || duration.isZero() || duration.isNegative()
                || duration.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Processing reservation must be within (0,5m]");
        UUID token = UUID.randomUUID();
        try (var c=dataSource.getConnection(); var ps=c.prepareStatement("""
                UPDATE payment_recovery_work w
                   SET processing_started=TRUE,processing_token=?,processing_until=clock_timestamp()
                       + (? * INTERVAL '1 millisecond'), updated_at=now()
                 WHERE w.payment_id=? AND w.phase='AUTHORIZATION' AND w.status='READY'
                   AND w.processing_started=FALSE AND w.processing_token IS NULL
                   AND EXISTS (SELECT 1 FROM payment_lifecycle p
                                WHERE p.payment_id=w.payment_id AND p.version=0
                                  AND p.authorization_status='PENDING'
                                  AND p.issuer_response_code IS NULL)
                RETURNING w.processing_until
                """)) {
            ps.setObject(1,token);
            ps.setLong(2,duration.toMillis());
            ps.setObject(3,paymentId);
            try(var rs=ps.executeQuery()) {
                return rs.next() ? Optional.of(new ProcessingClaim(
                        paymentId,token,rs.getTimestamp(1).toInstant())) : Optional.empty();
            }
        }
    }

    /**
     * Releasing a live reservation is allowed only for its current token; a
     * caller should do so only after durable resolution. No downstream effects.
     */
    public boolean releaseOriginalProcessing(ProcessingClaim claim) throws SQLException {
        Objects.requireNonNull(claim);
        try(var c=dataSource.getConnection();var ps=c.prepareStatement("""
                UPDATE payment_recovery_work SET processing_token=NULL,
                    processing_until=NULL,updated_at=now()
                 WHERE payment_id=? AND phase='AUTHORIZATION' AND processing_token=?
                """)) {
            ps.setObject(1,claim.paymentId());
            ps.setObject(2,claim.token());
            return ps.executeUpdate()==1;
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
     * Bounded repair for historical orphaned authorization records, never an
     * authorization retry. Only PENDING/UNKNOWN payments with no issuer response,
     * no recovery record, and an old enough updated_at can be registered.
     *
     * The database clock determines age and FOR UPDATE SKIP LOCKED prevents
     * competing scanners from selecting the same payment concurrently.
     * The unique payment_id key provides a second idempotency guard.
     */
    public int registerOrphanedAuthorizations(Duration minimumAge, int maxBatch)
            throws SQLException {
        if (minimumAge == null || minimumAge.isNegative()
                || minimumAge.compareTo(Duration.ofDays(30)) > 0)
            throw new IllegalArgumentException("Orphan minimum age must be within [0,30d]");
        if (maxBatch < 1 || maxBatch > 500)
            throw new IllegalArgumentException("Recovery backfill batch must be within [1,500]");
        String sql = """
                WITH candidates AS (
                    SELECT p.payment_id
                      FROM payment_lifecycle p
                     WHERE p.authorization_status IN ('PENDING','UNKNOWN')
                       AND p.issuer_response_code IS NULL
                       AND p.updated_at <= now() - (? * INTERVAL '1 millisecond')
                       AND NOT EXISTS (SELECT 1 FROM payment_recovery_work w
                                        WHERE w.payment_id=p.payment_id)
                     ORDER BY p.updated_at,p.payment_id
                     LIMIT ?
                     FOR UPDATE OF p SKIP LOCKED
                )
                INSERT INTO payment_recovery_work(payment_id,phase,status)
                SELECT payment_id,'AUTHORIZATION','READY' FROM candidates
                ON CONFLICT (payment_id) DO NOTHING
                """;
        try(var c=dataSource.getConnection();var ps=c.prepareStatement(sql)) {
            ps.setLong(1,minimumAge.toMillis());
            ps.setInt(2,maxBatch);
            return ps.executeUpdate();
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
                       AND (w.processing_token IS NULL OR w.processing_until <= clock_timestamp())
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
     * An inspection observation provided by a trusted caller. This repository checks
     * correlation and lease ownership, NOT source authenticity: an authenticated
     * source adapter and a signed/verifiable evidence contract remain future work.
     * The digest is a reference to evidence provenance, not raw payment data.
     */
    public record ReconciliationEvidence(String sourceSystem, String sourceReference,
                                         String requestFingerprint, String evidenceDigest,
                                         SyntheticPaymentLifecycle.Authorization observedOutcome) {
        public ReconciliationEvidence {
            if (sourceSystem == null || !sourceSystem.matches("[A-Z][A-Z0-9_]{2,31}")
                    || sourceReference == null || sourceReference.isBlank()
                    || sourceReference.length() > 128
                    || requestFingerprint == null || !requestFingerprint.matches("[0-9a-f]{64}")
                    || evidenceDigest == null || !evidenceDigest.matches("[0-9a-f]{64}")
                    || observedOutcome == null
                    || observedOutcome == SyntheticPaymentLifecycle.Authorization.PENDING)
                throw new IllegalArgumentException("Invalid synthetic inspection evidence");
        }
    }

    public enum EvidenceWrite { RECORDED, IDENTICAL_REPLAY }

    public static final class ConflictingReconciliationEvidenceException extends RuntimeException {
        public ConflictingReconciliationEvidenceException() {
            super("Conflicting or uncorrelated reconciliation evidence");
        }
    }

    /**
     * Package-internal persistence primitive for VerifiedAuthorizationEvidenceGateway.
     * External adapters must use the verified gateway; this is deliberately NOT a
     * public evidence-ingestion API. Same-package code and database writers remain
     * trusted-code boundaries, not a cryptographically enforced sandbox.
     *
     * Append the first candidate observation, or accept only an exact replay.
     * Work lease row is locked across correlation, insert and comparison to prevent
     * stale/competing inspectors from writing. Does NOT update payment lifecycle.
     */
    EvidenceWrite recordAuthorizationEvidence(Claim claim, ReconciliationEvidence evidence)
            throws SQLException {
        Objects.requireNonNull(claim);
        Objects.requireNonNull(evidence);
        if (claim.phase()!=Phase.AUTHORIZATION)
            throw new IllegalArgumentException("Only authorization inspection is supported");
        try(var c=dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                try(var guard=c.prepareStatement("""
                        SELECT p.request_fingerprint
                          FROM payment_recovery_work w JOIN payment_lifecycle p
                            ON p.payment_id=w.payment_id
                         WHERE w.payment_id=? AND w.phase='AUTHORIZATION'
                           AND w.status='LEASED' AND w.lease_token=?
                           AND w.lease_until > clock_timestamp()
                           AND (w.processing_token IS NULL OR w.processing_until <= clock_timestamp())
                           AND p.authorization_status IN ('PENDING','UNKNOWN')
                           AND p.issuer_response_code IS NULL
                         FOR UPDATE OF w
                        """)) {
                    guard.setObject(1,claim.paymentId());
                    guard.setObject(2,claim.token());
                    try(var rs=guard.executeQuery()) {
                        if (!rs.next()) throw new StaleRecoveryEvidenceLeaseException();
                        if (!evidence.requestFingerprint().equals(rs.getString(1)))
                            throw new ConflictingReconciliationEvidenceException();
                    }
                }
                EvidenceWrite result=insertEvidenceOnConnection(c,claim,evidence);
                c.commit();
                return result;
            } catch(SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    /**
     * V2 atomic inspection: lock the active recovery claim, original transaction,
     * and captured original route together before correlation and evidence INSERT.
     * The lock order (work -> payment -> route) is consistent within this method.
     * Does not change payment status or invoke any external financial effect.
     *
     * This method accepts an already cryptographically verified caller observation;
     * only VerifiedAuthorizationEvidenceGateway may use it from the package.
     */
    /**
     * Exact bytes of the V2 domain-separated canonical envelope and its HMAC.
     * Caller must have already authenticated source/key, checked signature and
     * observation freshness. No raw ISO message or signing key is retained.
     */
    record SignedEvidenceAudit(String sourceSystem, String keyId, Instant observedAt,
                               byte[] canonicalPayload, byte[] signature) {
        SignedEvidenceAudit {
            Objects.requireNonNull(sourceSystem);
            Objects.requireNonNull(keyId);
            Objects.requireNonNull(observedAt);
            canonicalPayload = Objects.requireNonNull(canonicalPayload).clone();
            signature = Objects.requireNonNull(signature).clone();
            if (!sourceSystem.matches("[A-Z][A-Z0-9_]{2,31}")
                    || !keyId.matches("[A-Za-z0-9_-]{1,48}")
                    || canonicalPayload.length < 64 || canonicalPayload.length > 4096
                    || signature.length != 32)
                throw new IllegalArgumentException("Invalid V2 audit envelope");
        }
        @Override public byte[] canonicalPayload() { return canonicalPayload.clone(); }
        @Override public byte[] signature() { return signature.clone(); }
    }

    EvidenceWrite recordCorrelatedAuthorizationEvidence(Claim claim, ReconciliationEvidence evidence,
            SyntheticIso8583CorrelationVerifier.Observation original, SignedEvidenceAudit audit)
            throws SQLException {
        Objects.requireNonNull(claim);
        Objects.requireNonNull(evidence);
        Objects.requireNonNull(original);
        Objects.requireNonNull(audit);
        if (!evidence.sourceSystem().equals(audit.sourceSystem()))
            throw new ConflictingReconciliationEvidenceException();
        if (claim.phase()!=Phase.AUTHORIZATION
                || !claim.paymentId().equals(original.paymentId())
                || !evidence.requestFingerprint().equals(original.requestFingerprint()))
            throw new ConflictingReconciliationEvidenceException();
        try(var c=dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                try(var guard=c.prepareStatement("""
                        SELECT p.terminal_id,p.rrn,p.stan,p.original_de7,
                               p.amount_minor,p.currency_code,p.processing_code,
                               p.request_fingerprint,r.acquiring_institution,
                               r.forwarding_institution,r.source_node,r.original_mti
                          FROM payment_recovery_work w
                          JOIN payment_lifecycle p ON p.payment_id=w.payment_id
                          LEFT JOIN payment_original_routing r ON r.payment_id=w.payment_id
                         WHERE w.payment_id=? AND w.phase='AUTHORIZATION'
                           AND w.status='LEASED' AND w.lease_token=?
                           AND w.lease_until>clock_timestamp()
                           AND (w.processing_token IS NULL OR w.processing_until<=clock_timestamp())
                           AND p.authorization_status IN ('PENDING','UNKNOWN')
                           AND p.issuer_response_code IS NULL
                         FOR UPDATE OF w,p
                        """)) {
                    guard.setObject(1,claim.paymentId());
                    guard.setObject(2,claim.token());
                    try(var rs=guard.executeQuery()) {
                        if (!rs.next()) throw new StaleRecoveryEvidenceLeaseException();
                        var route=original.routing();
                        if (!original.terminalId().equals(rs.getString(1))
                                || !original.rrn().equals(rs.getString(2))
                                || original.stan()!=rs.getInt(3)
                                || !original.originalDe7().equals(rs.getString(4).trim())
                                || original.amountMinor()!=rs.getLong(5)
                                || !original.currency().equals(rs.getString(6).trim())
                                || !original.processingCode().equals(rs.getString(7).trim())
                                || !original.requestFingerprint().equals(rs.getString(8).trim())
                                || !route.acquiringInstitution().equals(rs.getString(9))
                                || !route.forwardingInstitution().equals(rs.getString(10))
                                || !route.sourceNode().equals(rs.getString(11))
                                || !route.originalMti().equals(rs.getString(12)))
                            throw new ConflictingReconciliationEvidenceException();
                    }
                }
                // Lock the independently captured route row; an absent row has
                // already failed closed above. Recheck under the row lock to avoid
                // concurrent route modifications between correlation and insertion.
                try(var lock=c.prepareStatement("""
                        SELECT acquiring_institution,forwarding_institution,source_node,original_mti
                          FROM payment_original_routing WHERE payment_id=?
                         FOR UPDATE
                        """)) {
                    lock.setObject(1,claim.paymentId());
                    try(var rs=lock.executeQuery()) {
                        if (!rs.next()) throw new ConflictingReconciliationEvidenceException();
                        var route=original.routing();
                        if (!route.acquiringInstitution().equals(rs.getString(1))
                                || !route.forwardingInstitution().equals(rs.getString(2))
                                || !route.sourceNode().equals(rs.getString(3))
                                || !route.originalMti().equals(rs.getString(4)))
                            throw new ConflictingReconciliationEvidenceException();
                    }
                }
                EvidenceWrite result=insertEvidenceOnConnection(c,claim,evidence);
                // Atomic with the V2 evidence insert. A legacy V1 record cannot
                // acquire an invented V2 audit through a later exact replay.
                insertOrVerifySignedAudit(c,claim.paymentId(),audit,
                        result==EvidenceWrite.RECORDED);
                c.commit();
                return result;
            } catch(SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    private static void insertOrVerifySignedAudit(
            Connection c, UUID paymentId, SignedEvidenceAudit audit,
            boolean isNewEvidence) throws SQLException {
        if (isNewEvidence) {
            try(var ps=c.prepareStatement("""
                    INSERT INTO payment_signed_evidence_v2
                       (payment_id,phase,source_system,key_id,observed_at,
                        canonical_payload,signature)
                    VALUES (?,'AUTHORIZATION',?,?,?,?,?)
                    """)) {
                ps.setObject(1,paymentId);
                ps.setString(2,audit.sourceSystem());
                ps.setString(3,audit.keyId());
                ps.setTimestamp(4,java.sql.Timestamp.from(audit.observedAt()));
                ps.setBytes(5,audit.canonicalPayload());
                ps.setBytes(6,audit.signature());
                ps.executeUpdate();
            }
        } else {
            // Existing legacy V1 evidence WITHOUT a V2 audit is not silently
            // upgraded on replay: historical authenticity cannot be invented.

            try(var ps=c.prepareStatement("""
                    SELECT source_system,key_id,observed_at,canonical_payload,signature
                      FROM payment_signed_evidence_v2
                     WHERE payment_id=? AND phase='AUTHORIZATION'
                    """)) {
                ps.setObject(1,paymentId);
                try(var rs=ps.executeQuery()) {
                    if (!rs.next()
                            || !audit.sourceSystem().equals(rs.getString(1))
                            || !audit.keyId().equals(rs.getString(2))
                            || !audit.observedAt().equals(rs.getTimestamp(3).toInstant())
                            || !java.security.MessageDigest.isEqual(
                                    audit.canonicalPayload(),rs.getBytes(4))
                            || !java.security.MessageDigest.isEqual(
                                    audit.signature(),rs.getBytes(5)))
                        throw new ConflictingReconciliationEvidenceException();
                }
            }
        }
    }

    /** Read-only data retrieval: caller must re-check cryptographic signature. */
    Optional<SignedEvidenceAudit> findSignedAuthorizationAudit(UUID paymentId)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        try(var c=dataSource.getConnection();
            var ps=c.prepareStatement("""
                    SELECT source_system,key_id,observed_at,canonical_payload,signature
                      FROM payment_signed_evidence_v2
                     WHERE payment_id=? AND phase='AUTHORIZATION'
                    """)) {
            ps.setObject(1,paymentId);
            try(var rs=ps.executeQuery()) {
                return rs.next() ? Optional.of(new SignedEvidenceAudit(
                        rs.getString(1),rs.getString(2),rs.getTimestamp(3).toInstant(),
                        rs.getBytes(4),rs.getBytes(5))) : Optional.empty();
            }
        }
    }

    /**
     * Read-only forensic consistency check. A signed envelope must match the
     * currently recorded evidence, original payment tuple and captured routing.
     * One SQL statement observes a consistent PostgreSQL statement snapshot.
     * This cannot establish external issuer authority or prevent a privileged
     * writer from replacing both database rows and retained HMAC material.
     */
    boolean matchesRetainedCorrelatedFields(UUID paymentId, String[] f) throws SQLException {
        if (f.length != 23) return false;
        try(var c=dataSource.getConnection();
            var ps=c.prepareStatement("""
                SELECT p.terminal_id,p.rrn,p.stan,p.original_de7,
                       p.amount_minor,p.currency_code,p.processing_code,p.request_fingerprint,
                       r.acquiring_institution,r.forwarding_institution,r.source_node,r.original_mti,
                       e.source_system,e.source_reference,e.request_fingerprint,
                       e.evidence_digest,e.observed_outcome
                  FROM payment_lifecycle p
                  JOIN payment_original_routing r ON r.payment_id=p.payment_id
                  JOIN payment_reconciliation_evidence e ON e.payment_id=p.payment_id
                   AND e.phase='AUTHORIZATION'
                 WHERE p.payment_id=?
                """)) {
            ps.setObject(1,paymentId);
            try(var rs=ps.executeQuery()) {
                return rs.next()
                    && paymentId.toString().equals(f[1])
                    && "AUTHORIZATION".equals(f[2])
                    && paymentId.toString().equals(f[10])
                    && f[11].equals(rs.getString(1))
                    && f[12].equals(rs.getString(2))
                    && f[13].equals(Integer.toString(rs.getInt(3)))
                    && f[14].equals(rs.getString(4).trim())
                    && f[15].equals(Long.toString(rs.getLong(5)))
                    && f[16].equals(rs.getString(6).trim())
                    && f[17].equals(rs.getString(7).trim())
                    && f[18].equals(rs.getString(8))
                    && f[19].equals(rs.getString(9))
                    && f[20].equals(rs.getString(10))
                    && f[21].equals(rs.getString(11))
                    && f[22].equals(rs.getString(12))
                    && f[3].equals(rs.getString(13))
                    && f[5].equals(rs.getString(14))
                    && f[6].equals(rs.getString(15))
                    && f[7].equals(rs.getString(16))
                    && f[8].equals(rs.getString(17))
                    && f[6].equals(f[18]);
            }
        }
    }

    /** Shared insert/replay logic, always called after lease and identity locking. */
    private static EvidenceWrite insertEvidenceOnConnection(
            Connection c, Claim claim, ReconciliationEvidence evidence) throws SQLException {
        int inserted;
        try(var ps=c.prepareStatement("""
                INSERT INTO payment_reconciliation_evidence
                    (payment_id,phase,source_system,source_reference,
                     request_fingerprint,evidence_digest,observed_outcome)
                VALUES (?,'AUTHORIZATION',?,?,?,?,?)
                ON CONFLICT (payment_id,phase) DO NOTHING
                """)) {
            ps.setObject(1,claim.paymentId());
            ps.setString(2,evidence.sourceSystem());
            ps.setString(3,evidence.sourceReference());
            ps.setString(4,evidence.requestFingerprint());
            ps.setString(5,evidence.evidenceDigest());
            ps.setString(6,evidence.observedOutcome().name());
            inserted=ps.executeUpdate();
        }
        if(inserted==0) {
            try(var ps=c.prepareStatement("""
                    SELECT source_system,source_reference,request_fingerprint,
                           evidence_digest,observed_outcome
                      FROM payment_reconciliation_evidence
                     WHERE payment_id=? AND phase='AUTHORIZATION'
                    """)) {
                ps.setObject(1,claim.paymentId());
                try(var rs=ps.executeQuery()) {
                    if (!rs.next()
                            || !evidence.sourceSystem().equals(rs.getString(1))
                            || !evidence.sourceReference().equals(rs.getString(2))
                            || !evidence.requestFingerprint().equals(rs.getString(3))
                            || !evidence.evidenceDigest().equals(rs.getString(4))
                            || !evidence.observedOutcome().name().equals(rs.getString(5)))
                        throw new ConflictingReconciliationEvidenceException();
                }
            }
        }

        return inserted==1 ? EvidenceWrite.RECORDED : EvidenceWrite.IDENTICAL_REPLAY;
    }

    public static final class StaleRecoveryEvidenceLeaseException extends RuntimeException {
        public StaleRecoveryEvidenceLeaseException() {
            super("Recovery evidence lease absent, expired, or payment resolved");
        }
    }

    /** Read the recorded candidate without exposing payment/customer attributes. */
    public Optional<ReconciliationEvidence> findAuthorizationEvidence(UUID paymentId)
            throws SQLException {
        Objects.requireNonNull(paymentId);
        try(var c=dataSource.getConnection();var ps=c.prepareStatement("""
                SELECT source_system,source_reference,request_fingerprint,
                       evidence_digest,observed_outcome
                  FROM payment_reconciliation_evidence
                 WHERE payment_id=? AND phase='AUTHORIZATION'
                """)) {
            ps.setObject(1,paymentId);
            try(var rs=ps.executeQuery()) {
                return rs.next() ? Optional.of(new ReconciliationEvidence(
                        rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),
                        SyntheticPaymentLifecycle.Authorization.valueOf(rs.getString(5))))
                        : Optional.empty();
            }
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

package com.fraudengine.payment.lifecycle;

import javax.sql.DataSource;
import java.sql.*;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Durable synthetic state only; no money movement, fraud calls, or physical dispense. */
public final class JdbcPaymentLifecycleRepository {
    private final DataSource dataSource;
    private final PaymentIsoMetrics metrics;
    public JdbcPaymentLifecycleRepository(DataSource dataSource) {
        this(dataSource,PaymentIsoMetrics.disabled());
    }
    JdbcPaymentLifecycleRepository(DataSource dataSource,PaymentIsoMetrics metrics) {
        this.metrics=Objects.requireNonNull(metrics);
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public enum CreateStatus { CREATED, REPLAYED }
    public record CreateResult(CreateStatus status, SyntheticPaymentLifecycle payment) {}
    public static final class ConflictingRequestException extends RuntimeException {
        public ConflictingRequestException() { super("Conflicting synthetic payment identity"); }
    }
    public static final class StalePaymentVersionException extends RuntimeException {
        public StalePaymentVersionException() { super("Stale or absent synthetic payment"); }
    }
    private static final String COLUMNS = "payment_id,terminal_id,rrn,stan,original_de7,amount_minor,"
            + "currency_code,processing_code,request_fingerprint,authorization_status,"
            + "dispense_status,reversal_status,version";
    private static final String INSERT = """
            INSERT INTO payment_lifecycle
            (payment_id,terminal_id,rrn,stan,original_de7,amount_minor,currency_code,
             processing_code,request_fingerprint,authorization_status,dispense_status,reversal_status,version)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
            """;
    private static final String UPDATE = """
            UPDATE payment_lifecycle SET authorization_status=?,dispense_status=?,
            reversal_status=?,version=?,updated_at=now()
            WHERE payment_id=? AND version=? AND terminal_id=? AND rrn=? AND stan=?
              AND original_de7=? AND amount_minor=? AND currency_code=? AND processing_code=?
              AND authorization_status=? AND dispense_status=? AND reversal_status=?
              AND (? = ? OR NOT EXISTS (
                    SELECT 1 FROM payment_recovery_work w
                     WHERE w.payment_id=payment_lifecycle.payment_id
                       AND w.processing_started=TRUE))
              -- Once a durable reversal attempt exists, generic lifecycle
              -- transitions cannot independently confirm, fail or alter it.
              AND (? = ? OR NOT EXISTS (
                    SELECT 1 FROM payment_reversal_attempt r
                     WHERE r.payment_id=payment_lifecycle.payment_id))
            """;
    private record Stored(SyntheticPaymentLifecycle payment, String fingerprint) {}
    public record RecordedAuthorization(SyntheticPaymentLifecycle payment, String issuerResponseCode) {
        public RecordedAuthorization {
            Objects.requireNonNull(payment);
            if (issuerResponseCode != null && !issuerResponseCode.matches("00|51"))
                throw new IllegalArgumentException("Invalid synthetic issuer response code");
        }
    }

    /**
     * Reads the response code only if it was committed by the issuer decision path.
     * Fraud declines have no issuer response code and must not be reconstructed as 51.
     */
    public Optional<RecordedAuthorization> findRecordedAuthorization(UUID paymentId) throws SQLException {
        Objects.requireNonNull(paymentId);
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT " + COLUMNS + ",issuer_response_code FROM payment_lifecycle WHERE payment_id=?")) {
            ps.setObject(1, paymentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new RecordedAuthorization(
                        read(rs).payment(), rs.getString("issuer_response_code"))) : Optional.empty();
            }
        }
    }

    /**
     * Single SQL atomic state transition + issuer response write. A stale writer cannot
     * change the persisted response, and no response is returned until commit succeeds.
     */
    public RecordedAuthorization saveIssuerDecision(SyntheticPaymentLifecycle before,
                                                    SyntheticIssuerAuthorization.Decision decision)
            throws SQLException {
        Objects.requireNonNull(before);
        Objects.requireNonNull(decision);
        var after = before.resolveAuthorization(decision.authorization());
        if (!permittedTransition(before, after).equals(after))
            throw new IllegalArgumentException("Illegal issuer transition");
        final String sql = """
                UPDATE payment_lifecycle SET authorization_status=?,issuer_response_code=?,
                version=?,updated_at=now()
                WHERE payment_id=? AND version=? AND terminal_id=? AND rrn=? AND stan=?
                  AND original_de7=? AND amount_minor=? AND currency_code=? AND processing_code=?
                  AND authorization_status=? AND dispense_status=? AND reversal_status=?
                  AND issuer_response_code IS NULL
                  AND NOT EXISTS (SELECT 1 FROM payment_recovery_work w
                                   WHERE w.payment_id=payment_lifecycle.payment_id
                                     AND w.processing_started=TRUE)
                """;
        try (Connection c=dataSource.getConnection();
             PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1, after.authorization().name());
            ps.setString(2, decision.responseCode());
            ps.setLong(3, after.version());
            ps.setObject(4, before.paymentId());
            ps.setLong(5, before.version());
            ps.setString(6, before.terminalId());
            ps.setString(7, before.rrn());
            ps.setInt(8, before.stan());
            ps.setString(9, before.originalTransmissionTimestamp());
            ps.setLong(10, before.amountMinorUnits());
            ps.setString(11, before.currency());
            ps.setString(12, before.processingCode());
            ps.setString(13, before.authorization().name());
            ps.setString(14, before.dispense().name());
            ps.setString(15, before.reversal().name());
            if (ps.executeUpdate()!=1) throw new StalePaymentVersionException();
            metrics.transition(PaymentIsoMetrics.Phase.AUTHORIZATION,after.authorization());
            return new RecordedAuthorization(after, decision.responseCode());
        }
    }


    /**
     * Fraud-only terminal decision from the original processing owner.
     * A fraud CONTINUE must retain PENDING and the claim for a separate issuer decision.
     * The recovery row is locked first to serialize against recovery claims and expiry.
     */
    public SyntheticPaymentLifecycle saveFraudOutcomeWithProcessingClaim(
            SyntheticPaymentLifecycle before,
            SyntheticPaymentLifecycle.Authorization outcome,
            JdbcPaymentRecoveryRepository.ProcessingClaim claim) throws SQLException {
        Objects.requireNonNull(before);
        Objects.requireNonNull(outcome);
        Objects.requireNonNull(claim);
        if (!before.paymentId().equals(claim.paymentId())
                || (outcome != SyntheticPaymentLifecycle.Authorization.DECLINED
                    && outcome != SyntheticPaymentLifecycle.Authorization.UNKNOWN))
            throw new IllegalArgumentException("Invalid owned fraud outcome or claim");
        var after = before.resolveAuthorization(outcome);
        try(Connection c=dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                try(PreparedStatement guard=c.prepareStatement("""
                        SELECT 1 FROM payment_recovery_work
                         WHERE payment_id=? AND phase='AUTHORIZATION' AND status='READY'
                           AND processing_started=TRUE AND processing_token=?
                           AND processing_until > clock_timestamp()
                         FOR UPDATE
                        """)) {
                    guard.setObject(1,claim.paymentId());
                    guard.setObject(2,claim.token());
                    try(ResultSet rs=guard.executeQuery()) {
                        if (!rs.next()) throw new StaleProcessingClaimException();
                    }
                }
                try(PreparedStatement ps=c.prepareStatement("""
                        UPDATE payment_lifecycle p SET authorization_status=?,version=?,
                            updated_at=now()
                         WHERE p.payment_id=? AND p.version=?
                           AND p.authorization_status='PENDING' AND p.issuer_response_code IS NULL
                           AND EXISTS (SELECT 1 FROM payment_recovery_work w
                                       WHERE w.payment_id=p.payment_id AND w.phase='AUTHORIZATION'
                                         AND w.status='READY' AND w.processing_started=TRUE
                                         AND w.processing_token=? AND w.processing_until > clock_timestamp())
                        """)) {
                    ps.setString(1,outcome.name());
                    ps.setLong(2,after.version());
                    ps.setObject(3,before.paymentId());
                    ps.setLong(4,before.version());
                    ps.setObject(5,claim.token());
                    if(ps.executeUpdate()!=1) throw new StaleProcessingClaimException();
                }
                try(PreparedStatement ps=c.prepareStatement("""
                        UPDATE payment_recovery_work
                           SET processing_token=NULL,processing_until=NULL,updated_at=now()
                         WHERE payment_id=? AND processing_token=?
                        """)) {
                    ps.setObject(1,claim.paymentId());
                    ps.setObject(2,claim.token());
                    if(ps.executeUpdate()!=1) throw new StaleProcessingClaimException();
                }
                c.commit();
                metrics.transition(PaymentIsoMetrics.Phase.AUTHORIZATION,after.authorization());
                return after;
            } catch(SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    /**
     * Original synthetic issuer completion guarded by an active single-use processing
     * token. Recovery and issuer completion serialize on the same work-row lock.
     * This method does not invoke an issuer or authorize retrying any external effect.
     */
    public RecordedAuthorization saveIssuerDecisionWithProcessingClaim(
            SyntheticPaymentLifecycle before,
            SyntheticIssuerAuthorization.Decision decision,
            JdbcPaymentRecoveryRepository.ProcessingClaim claim) throws SQLException {
        Objects.requireNonNull(before);
        Objects.requireNonNull(decision);
        Objects.requireNonNull(claim);
        if (!before.paymentId().equals(claim.paymentId()))
            throw new IllegalArgumentException("Processing claim belongs to another payment");
        var after = before.resolveAuthorization(decision.authorization());
        if (!permittedTransition(before, after).equals(after))
            throw new IllegalArgumentException("Illegal issuer transition");
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement guard = c.prepareStatement("""
                        SELECT 1 FROM payment_recovery_work
                         WHERE payment_id=? AND phase='AUTHORIZATION' AND status='READY'
                           AND processing_started=TRUE AND processing_token=?
                           AND processing_until > clock_timestamp()
                         FOR UPDATE
                        """)) {
                    guard.setObject(1, before.paymentId());
                    guard.setObject(2, claim.token());
                    try (ResultSet rs = guard.executeQuery()) {
                        if (!rs.next()) throw new StaleProcessingClaimException();
                    }
                }
                try (PreparedStatement ps = c.prepareStatement("""
                        UPDATE payment_lifecycle SET authorization_status=?,issuer_response_code=?,
                            version=?,updated_at=now()
                         WHERE payment_id=? AND version=? AND terminal_id=? AND rrn=? AND stan=?
                           AND original_de7=? AND amount_minor=? AND currency_code=? AND processing_code=?
                           AND authorization_status=? AND dispense_status=? AND reversal_status=?
                           AND issuer_response_code IS NULL
                           AND EXISTS (SELECT 1 FROM payment_recovery_work w
                                       WHERE w.payment_id=payment_lifecycle.payment_id
                                         AND w.phase='AUTHORIZATION' AND w.status='READY'
                                         AND w.processing_started=TRUE AND w.processing_token=?
                                         AND w.processing_until > clock_timestamp())
                        """)) {
                    ps.setString(1, after.authorization().name());
                    ps.setString(2, decision.responseCode());
                    ps.setLong(3, after.version());
                    ps.setObject(4, before.paymentId());
                    ps.setLong(5, before.version());
                    ps.setString(6, before.terminalId());
                    ps.setString(7, before.rrn());
                    ps.setInt(8, before.stan());
                    ps.setString(9, before.originalTransmissionTimestamp());
                    ps.setLong(10, before.amountMinorUnits());
                    ps.setString(11, before.currency());
                    ps.setString(12, before.processingCode());
                    ps.setString(13, before.authorization().name());
                    ps.setString(14, before.dispense().name());
                    ps.setString(15, before.reversal().name());
                    ps.setObject(16, claim.token());
                    if (ps.executeUpdate()!=1) throw new StaleProcessingClaimException();
                }
                // Clear lease only after the committed issuer record is ready,
                // in the same transaction, retaining processing_started=TRUE.
                try (PreparedStatement release = c.prepareStatement("""
                        UPDATE payment_recovery_work SET processing_token=NULL,
                            processing_until=NULL,updated_at=now()
                         WHERE payment_id=? AND processing_token=?
                        """)) {
                    release.setObject(1, claim.paymentId());
                    release.setObject(2, claim.token());
                    if (release.executeUpdate()!=1) throw new StaleProcessingClaimException();
                }
                c.commit();
                metrics.transition(PaymentIsoMetrics.Phase.AUTHORIZATION,after.authorization());
                return new RecordedAuthorization(after, decision.responseCode());
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    public static final class StaleProcessingClaimException extends RuntimeException {
        public StaleProcessingClaimException() {
            super("Original processing claim expired, replaced, or payment already resolved");
        }
    }

    /**
     * Recovery-only, fail-closed authorization uncertainty write. The recovery lease
     * authorizes inspection and marking uncertainty, never approval or retrying effects.
     * Lock the recovery row before the payment CAS so renewal/steal and this mutation
     * serialize across separate JDBC workers. An expired/replaced token cannot write.
     */
    public SyntheticPaymentLifecycle markAuthorizationUnknownWithRecoveryLease(
            JdbcPaymentRecoveryRepository.Claim claim, long expectedVersion) throws SQLException {
        Objects.requireNonNull(claim);
        if (claim.phase() != JdbcPaymentRecoveryRepository.Phase.AUTHORIZATION || expectedVersion < 0)
            throw new IllegalArgumentException("Expected authorization inspection claim and version");
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                // FOR UPDATE locks the lease against concurrent reclaim until commit.
                try (PreparedStatement guard = c.prepareStatement("""
                        SELECT 1 FROM payment_recovery_work
                         WHERE payment_id=? AND phase='AUTHORIZATION'
                           AND status='LEASED' AND lease_token=?
                           AND lease_until > clock_timestamp()
                           AND (processing_token IS NULL OR processing_until <= clock_timestamp())
                         FOR UPDATE
                        """)) {
                    guard.setObject(1, claim.paymentId());
                    guard.setObject(2, claim.token());
                    try (ResultSet rs = guard.executeQuery()) {
                        if (!rs.next()) throw new StaleRecoveryLeaseException();
                    }
                }
                try (PreparedStatement update = c.prepareStatement("""
                        UPDATE payment_lifecycle p
                           SET authorization_status='UNKNOWN',version=version+1,updated_at=now()
                         WHERE p.payment_id=? AND p.version=?
                           AND p.authorization_status='PENDING'
                           AND p.issuer_response_code IS NULL
                           AND EXISTS (
                               SELECT 1 FROM payment_recovery_work w
                                WHERE w.payment_id=p.payment_id AND w.phase='AUTHORIZATION'
                                  AND w.status='LEASED' AND w.lease_token=?
                                  AND w.lease_until > clock_timestamp()
                                  AND (w.processing_token IS NULL OR w.processing_until <= clock_timestamp())
                           )
                        """)) {
                    update.setObject(1, claim.paymentId());
                    update.setLong(2, expectedVersion);
                    update.setObject(3, claim.token());
                    if (update.executeUpdate()!=1) throw new StaleRecoveryLeaseException();
                }
                SyntheticPaymentLifecycle changed;
                try (PreparedStatement select = c.prepareStatement(
                        "SELECT " + COLUMNS + " FROM payment_lifecycle WHERE payment_id=?")) {
                    select.setObject(1, claim.paymentId());
                    try (ResultSet rs = select.executeQuery()) {
                        if (!rs.next()) throw new StaleRecoveryLeaseException();
                        changed = read(rs).payment();
                    }
                }
                c.commit();
                metrics.transition(PaymentIsoMetrics.Phase.AUTHORIZATION,changed.authorization());
                return changed;
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    public static final class StaleRecoveryLeaseException extends RuntimeException {
        public StaleRecoveryLeaseException() { super("Recovery lease absent, expired, or payment no longer pending"); }
    }

    private static void fingerprint(String value) {
        if (value == null || !value.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Expected canonical SHA-256 request fingerprint");
    }

    public CreateResult createOrReplay(SyntheticPaymentLifecycle pending, String digest) throws SQLException {
        Objects.requireNonNull(pending);
        fingerprint(digest);
        if (pending.version()!=0 || pending.authorization()!=SyntheticPaymentLifecycle.Authorization.PENDING
                || pending.dispense()!=SyntheticPaymentLifecycle.Dispense.NOT_STARTED
                || pending.reversal()!=SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED)
            throw new IllegalArgumentException("Expected initial pending lifecycle");
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int count;
                try (PreparedStatement ps = connection.prepareStatement(INSERT)) {
                    ps.setObject(1,pending.paymentId());
                    ps.setString(2,pending.terminalId());
                    ps.setString(3,pending.rrn());
                    ps.setInt(4,pending.stan());
                    ps.setString(5,pending.originalTransmissionTimestamp());
                    ps.setLong(6,pending.amountMinorUnits());
                    ps.setString(7,pending.currency());
                    ps.setString(8,pending.processingCode());
                    ps.setString(9,digest);
                    ps.setString(10,pending.authorization().name());
                    ps.setString(11,pending.dispense().name());
                    ps.setString(12,pending.reversal().name());
                    ps.setLong(13,pending.version());
                    count=ps.executeUpdate();
                }
                if(count==1){
                    // Register inspection work in the SAME transaction as payment creation.
                    // An exception (missing recovery schema, constraint failure, etc.)
                    // rolls back the payment INSERT as well; no orphaned PENDING payment.
                    // This registration never grants permission to repeat downstream effects.
                    try (PreparedStatement recovery = connection.prepareStatement("""
                            INSERT INTO payment_recovery_work(payment_id,phase,status)
                            VALUES (?,'AUTHORIZATION','READY')
                            """)) {
                        recovery.setObject(1, pending.paymentId());
                        if (recovery.executeUpdate()!=1)
                            throw new SQLException("Recovery work registration failed");
                    }
                    connection.commit();
                    return new CreateResult(CreateStatus.CREATED,pending);
                }
                if(count!=0) throw new SQLException("Unexpected insert result");
                Optional<Stored> prior = selectIdentity(connection,pending);
                if(prior.isEmpty() || !prior.get().fingerprint().equals(digest)
                        || !prior.get().payment().paymentId().equals(pending.paymentId()))
                    throw new ConflictingRequestException();
                connection.commit();
                metrics.replay(PaymentIsoMetrics.Phase.AUTHORIZATION,prior.get().payment().authorization());
                return new CreateResult(CreateStatus.REPLAYED,prior.get().payment());
            } catch(SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public Optional<SyntheticPaymentLifecycle> findById(UUID id) throws SQLException {
        Objects.requireNonNull(id);
        try(Connection connection=dataSource.getConnection();
            PreparedStatement ps=connection.prepareStatement(
                    "SELECT "+COLUMNS+" FROM payment_lifecycle WHERE payment_id=?")) {
            ps.setObject(1,id);
            try(ResultSet rs=ps.executeQuery()){
                return rs.next() ? Optional.of(read(rs).payment()) : Optional.empty();
            }
        }
    }

    /** Compare-and-swap against the previous persisted snapshot and immutable identity. */
    public SyntheticPaymentLifecycle saveTransition(SyntheticPaymentLifecycle before,
                                                    SyntheticPaymentLifecycle after) throws SQLException {
        Objects.requireNonNull(before);
        Objects.requireNonNull(after);
        if(!before.paymentId().equals(after.paymentId())
                || !before.terminalId().equals(after.terminalId())
                || !before.rrn().equals(after.rrn())
                || before.stan()!=after.stan()
                || !before.originalTransmissionTimestamp().equals(after.originalTransmissionTimestamp())
                || before.amountMinorUnits()!=after.amountMinorUnits()
                || !before.currency().equals(after.currency())
                || !before.processingCode().equals(after.processingCode())
                || after.version()!=before.version()+1)
            throw new IllegalArgumentException("Immutable payment identity or transition version changed");
        // Do not accept a caller-constructed jump around the domain state machine.
        // The repository must only commit a single legal transition.
        SyntheticPaymentLifecycle expected = permittedTransition(before, after);
        if (!expected.equals(after))
            throw new IllegalArgumentException("Illegal lifecycle transition");
        try(Connection connection=dataSource.getConnection();
            PreparedStatement ps=connection.prepareStatement(UPDATE)){
            ps.setString(1,after.authorization().name());
            ps.setString(2,after.dispense().name());
            ps.setString(3,after.reversal().name());
            ps.setLong(4,after.version());
            ps.setObject(5,before.paymentId());
            ps.setLong(6,before.version());
            ps.setString(7,before.terminalId());
            ps.setString(8,before.rrn());
            ps.setInt(9,before.stan());
            ps.setString(10,before.originalTransmissionTimestamp());
            ps.setLong(11,before.amountMinorUnits());
            ps.setString(12,before.currency());
            ps.setString(13,before.processingCode());
            ps.setString(14,before.authorization().name());
            ps.setString(15,before.dispense().name());
            ps.setString(16,before.reversal().name());
            ps.setString(17,before.authorization().name());
            ps.setString(18,after.authorization().name());
            ps.setString(19,before.reversal().name());
            ps.setString(20,after.reversal().name());
            if(ps.executeUpdate()!=1) throw new StalePaymentVersionException();
            if(before.authorization()!=after.authorization()) metrics.transition(PaymentIsoMetrics.Phase.AUTHORIZATION,after.authorization());
            else if(before.dispense()!=after.dispense()) metrics.transition(PaymentIsoMetrics.Phase.DISPENSE,after.dispense());
            else metrics.transition(PaymentIsoMetrics.Phase.REVERSAL,after.reversal());
            return after;
        }
    }


    private static SyntheticPaymentLifecycle permittedTransition(
            SyntheticPaymentLifecycle before, SyntheticPaymentLifecycle after) {
        if (before.authorization() != after.authorization()) {
            if (before.dispense() != after.dispense()
                    || before.reversal() != after.reversal())
                throw new IllegalArgumentException("Authorization transition cannot change other dimensions");
            return before.resolveAuthorization(after.authorization());
        }
        if (before.dispense() != after.dispense()) {
            if (before.reversal() != after.reversal())
                throw new IllegalArgumentException("Dispense transition cannot also change reversal");
            if (before.dispense() == SyntheticPaymentLifecycle.Dispense.NOT_STARTED
                    && after.dispense() == SyntheticPaymentLifecycle.Dispense.PENDING)
                return before.beginDispense();
            return before.resolveDispense(after.dispense());
        }
        if (before.reversal() != after.reversal()) {
            if (before.reversal() == SyntheticPaymentLifecycle.Reversal.NOT_REQUIRED
                    && after.reversal() == SyntheticPaymentLifecycle.Reversal.PENDING)
                return before.beginReversal();
            return before.resolveReversal(after.reversal());
        }
        throw new IllegalArgumentException("No lifecycle state transition");
    }

    private static Optional<Stored> selectIdentity(Connection c, SyntheticPaymentLifecycle value)
            throws SQLException {
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+
                " FROM payment_lifecycle WHERE terminal_id=? AND rrn=? AND stan=? AND original_de7=?")){
            ps.setString(1,value.terminalId());
            ps.setString(2,value.rrn());
            ps.setInt(3,value.stan());
            ps.setString(4,value.originalTransmissionTimestamp());
            try(ResultSet rs=ps.executeQuery()){
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        }
    }

    private static Stored read(ResultSet rs) throws SQLException {
        return new Stored(new SyntheticPaymentLifecycle(
                rs.getObject("payment_id",UUID.class),
                rs.getString("terminal_id"),rs.getString("rrn"),rs.getInt("stan"),
                rs.getString("original_de7"),rs.getLong("amount_minor"),
                rs.getString("currency_code"),rs.getString("processing_code"),
                rs.getLong("version"),
                SyntheticPaymentLifecycle.Authorization.valueOf(rs.getString("authorization_status")),
                SyntheticPaymentLifecycle.Dispense.valueOf(rs.getString("dispense_status")),
                SyntheticPaymentLifecycle.Reversal.valueOf(rs.getString("reversal_status"))),
                rs.getString("request_fingerprint"));
    }
}

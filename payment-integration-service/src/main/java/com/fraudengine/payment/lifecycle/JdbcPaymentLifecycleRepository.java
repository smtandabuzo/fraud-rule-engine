package com.fraudengine.payment.lifecycle;

import javax.sql.DataSource;
import java.sql.*;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Durable synthetic state only; no money movement, fraud calls, or physical dispense. */
public final class JdbcPaymentLifecycleRepository {
    private final DataSource dataSource;
    public JdbcPaymentLifecycleRepository(DataSource dataSource) {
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
            """;
    private record Stored(SyntheticPaymentLifecycle payment, String fingerprint) {}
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
                    connection.commit();
                    return new CreateResult(CreateStatus.CREATED,pending);
                }
                if(count!=0) throw new SQLException("Unexpected insert result");
                Optional<Stored> prior = selectIdentity(connection,pending);
                if(prior.isEmpty() || !prior.get().fingerprint().equals(digest)
                        || !prior.get().payment().paymentId().equals(pending.paymentId()))
                    throw new ConflictingRequestException();
                connection.commit();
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
            if(ps.executeUpdate()!=1) throw new StalePaymentVersionException();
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

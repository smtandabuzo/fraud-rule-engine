package com.fraudengine.payment.authority;

import javax.sql.DataSource;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Isolated synthetic fixture authority. Never wired into the payment runtime. */
final class SyntheticCompensationAuthority {
    record Command(UUID operationId, UUID paymentId, String fingerprint,
                   String de90, long amount, String currency) {
        Command {
            Objects.requireNonNull(operationId);
            Objects.requireNonNull(paymentId);
            if (fingerprint == null || !fingerprint.matches("[0-9a-f]{64}")
                    || de90 == null || !de90.matches("[0-9]{42}")
                    || amount <= 0 || currency == null || !currency.matches("[0-9]{3}"))
                throw new IllegalArgumentException("Invalid synthetic command");
        }
        String digest() {
            return HexFormat.of().formatHex(hash(bytes("spec09:compensation-command:v2",
                    operationId.toString(), paymentId.toString(), fingerprint, de90,
                    Long.toString(amount), currency)));
        }
    }
    record Receipt(UUID operationId, UUID paymentId, String digest, String source,
                   Instant observedAt, String signature, String outcome) {
        Receipt(UUID operationId, UUID paymentId, String digest, String source, Instant observedAt, String signature) {
            this(operationId,paymentId,digest,source,observedAt,signature,"CONFIRMED");
        }
        byte[] payload() {
            return bytes("spec09:compensation-receipt:v2", operationId.toString(),
                    paymentId.toString(), digest, source, outcome, observedAt.toString());
        }
    }
    static final class Conflict extends RuntimeException {
        Conflict() { super("Conflicting synthetic compensation"); }
    }
    static final class Unavailable extends RuntimeException {
        Unavailable() { super("Synthetic authority unavailable"); }
    }
    private final DataSource store;
    private final PrivateKey signingKey;
    SyntheticCompensationAuthority(DataSource store, PrivateKey signingKey) {
        this.store = Objects.requireNonNull(store);
        this.signingKey = Objects.requireNonNull(signingKey);
    }
    // Schema is provisioned exclusively in a disposable authority database.
    static final String SCHEMA = """
        CREATE TABLE synthetic_compensation (
          operation_id uuid PRIMARY KEY, payment_id uuid NOT NULL UNIQUE,
          command_digest char(64) NOT NULL, source_ref text NOT NULL UNIQUE,
          observed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
          outcome text NOT NULL CHECK (outcome IN ('CONFIRMED','FAILED')),
          effect_count integer GENERATED ALWAYS AS (CASE WHEN outcome = 'CONFIRMED' THEN 1 ELSE 0 END) STORED
        )
        """;
    Receipt submit(Command command) {
        Objects.requireNonNull(command);
        try (var c = store.getConnection()) {
            c.setAutoCommit(false);
            try {
                try (var s = c.prepareStatement("""
                    INSERT INTO synthetic_compensation(operation_id,payment_id,command_digest,source_ref,outcome)
                    VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING
                    """)) {
                    s.setObject(1, command.operationId()); s.setObject(2, command.paymentId());
                    s.setString(3, command.digest()); s.setString(4, "SYN-" + command.operationId());
                    // Fixed synthetic policy: currency 999 is a terminal rejection, not a transport error.
                    s.setString(5, command.currency().equals("999") ? "FAILED" : "CONFIRMED");
                    s.setQueryTimeout(2); s.executeUpdate();
                }
                var row = read(c, command.operationId()).orElseThrow(Conflict::new);
                if (!row.paymentId().equals(command.paymentId()) || !row.digest().equals(command.digest()))
                    throw new Conflict();
                c.commit();
            } catch (SQLException | RuntimeException ex) {
                c.rollback(); throw ex;
            }
        } catch (SQLException ex) { throw new Unavailable(); }
        // Sign only a fresh read of committed state, never caller-supplied outcome.
        return inquire(command.operationId()).orElseThrow(Unavailable::new);
    }
    Optional<Receipt> inquire(UUID operationId) {
        try (var c = store.getConnection()) {
            return read(c, operationId).map(this::sign);
        } catch (SQLException ex) { throw new Unavailable(); }
    }
    private static Optional<Receipt> read(Connection c, UUID id) throws SQLException {
        try (var s = c.prepareStatement("""
            SELECT operation_id,payment_id,command_digest,source_ref,observed_at,outcome
            FROM synthetic_compensation WHERE operation_id=?
            """)) {
            s.setObject(1,id); s.setQueryTimeout(2);
            try (var r = s.executeQuery()) {
                if (!r.next()) return Optional.empty();
                return Optional.of(new Receipt(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
                        r.getString(3),r.getString(4),r.getTimestamp(5).toInstant(),"",r.getString(6)));
            }
        }
    }
    private Receipt sign(Receipt r) {
        try {
            var s = Signature.getInstance("Ed25519");
            s.initSign(signingKey); s.update(r.payload());
            return new Receipt(r.operationId(),r.paymentId(),r.digest(),r.source(),r.observedAt(),
                    Base64.getEncoder().encodeToString(s.sign()),r.outcome());
        } catch (GeneralSecurityException ex) { throw new Unavailable(); }
    }
    static boolean verify(Command expected, Receipt receipt, PublicKey pinnedKey) {
        if (receipt == null || !Set.of("CONFIRMED","FAILED").contains(receipt.outcome()) || !expected.operationId().equals(receipt.operationId())
                || !expected.paymentId().equals(receipt.paymentId())
                || !expected.digest().equals(receipt.digest())) return false;
        try {
            var s = Signature.getInstance("Ed25519");
            s.initVerify(pinnedKey); s.update(receipt.payload());
            return s.verify(Base64.getDecoder().decode(receipt.signature()));
        } catch (GeneralSecurityException | IllegalArgumentException | NullPointerException ex) { return false; }
    }
    private static byte[] bytes(String... fields) {
        try {
            var out = new ByteArrayOutputStream();
            var data = new DataOutputStream(out);
            for (String field : fields) {
                byte[] b = field.getBytes(StandardCharsets.US_ASCII);
                data.writeInt(b.length); data.write(b);
            }
            return out.toByteArray();
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }
    private static byte[] hash(byte[] b) {
        try { return MessageDigest.getInstance("SHA-256").digest(b); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
}

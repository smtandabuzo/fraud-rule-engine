package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LIFE-09-09: demonstration of PostgreSQL ACLs, NOT signature verification.
 * A database writer can still insert forged evidence if gateway credentials leak;
 * production must isolate credentials, authenticate transport and key custody.
 */
class PaymentReconciliationEvidencePrivilegesIntegrationTest {
    @Test void tc09009ReaderCannotForgeEvidenceAndWriterCannotMutateRecordedEvidence() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try(var pg=new PostgreSQLContainer<>("postgres:16-alpine")) {
            pg.start();
            try(var owner=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var statement=owner.createStatement()) {
                statement.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
                statement.execute("CREATE ROLE payment_recovery_reader NOLOGIN");
                statement.execute("CREATE ROLE payment_evidence_writer NOLOGIN");
                statement.execute(Files.readString(Path.of(
                        "../docs/sql/09-payment-reconciliation-evidence-privileges.sql")));
            }
            var cmd=new SyntheticPaymentCommand("ATM00001","SYN000000001",123456,
                    "1115131025",10000,"710","010000");
            var ds=new org.postgresql.ds.PGSimpleDataSource();
            ds.setURL(pg.getJdbcUrl());
            ds.setUser(pg.getUsername());
            ds.setPassword(pg.getPassword());
            new SyntheticPaymentCommandService(new JdbcPaymentLifecycleRepository(ds)).submit(cmd);

            try(var conn=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var statement=conn.createStatement()) {
                statement.execute("SET ROLE payment_recovery_reader");
                assertFalse(canInsert(conn,cmd.paymentId(),cmd.requestFingerprint()),
                        "Unverified inspection reader must not INSERT evidence");
                statement.execute("RESET ROLE");
                statement.execute("SET ROLE payment_evidence_writer");
                assertTrue(canInsert(conn,cmd.paymentId(),cmd.requestFingerprint()),
                        "Dedicated writer can INSERT; SQL ACLs do not verify signatures");
                try(var update=conn.prepareStatement("""
                        UPDATE payment_reconciliation_evidence SET source_reference='tampered'
                         WHERE payment_id=?
                        """)) {
                    update.setObject(1,cmd.paymentId());
                    assertThrows(SQLException.class,update::executeUpdate);
                }
                try(var delete=conn.prepareStatement("""
                        DELETE FROM payment_reconciliation_evidence WHERE payment_id=?
                        """)) {
                    delete.setObject(1,cmd.paymentId());
                    assertThrows(SQLException.class,delete::executeUpdate);
                }
                statement.execute("RESET ROLE");
            }

            try(var owner=DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                var stmt=owner.prepareStatement("""
                        SELECT source_reference FROM payment_reconciliation_evidence
                         WHERE payment_id=?
                        """)) {
                stmt.setObject(1,cmd.paymentId());
                try(var rows=stmt.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals("source-provided-value",rows.getString(1));
                    assertFalse(rows.next());
                }
            }
        }
    }

    private static boolean canInsert(java.sql.Connection connection,java.util.UUID paymentId,
                                     String fingerprint) throws SQLException {
        try(var insert=connection.prepareStatement("""
                INSERT INTO payment_reconciliation_evidence
                    (payment_id,phase,source_system,source_reference,request_fingerprint,
                     evidence_digest,observed_outcome)
                VALUES (?,'AUTHORIZATION','SYNTHETIC_SOURCE','source-provided-value',?,
                        ?,'UNKNOWN')
                """)) {
            insert.setObject(1,paymentId);
            insert.setString(2,fingerprint);
            insert.setString(3,"a".repeat(64));
            try {
                return insert.executeUpdate()==1;
            } catch(PSQLException ex) {
                if("42501".equals(ex.getSQLState())) return false; // insufficient_privilege
                throw ex;
            }
        }
    }
}

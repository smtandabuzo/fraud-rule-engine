package com.fraudengine.payment.lifecycle;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Real PostgreSQL constraint and version-CAS verification; not a running service. */
class PaymentLifecycleSchemaIntegrationTest {
    private static final String INSERT = """
            INSERT INTO payment_lifecycle
            (payment_id, terminal_id, rrn, stan, original_de7, amount_minor,
             currency_code, processing_code, request_fingerprint)
            VALUES (?, 'ATM00001', 'SYN000000001', 123456, '1115131025', 10000,
                    '710', '010000', repeat('a', 64))
            """;

    @Test void tc09001SqlUniquenessRollbackAndRestartDurability() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "PostgreSQL Testcontainers needs Docker");
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var ddl = connection.createStatement()) {
                ddl.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
            }
            var paymentId = UUID.randomUUID();
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
                connection.setAutoCommit(false);
                try (var insert = connection.prepareStatement(INSERT)) {
                    insert.setObject(1, UUID.randomUUID());
                    assertEquals(1, insert.executeUpdate());
                }
                connection.rollback();
            }
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var insert = connection.prepareStatement(INSERT)) {
                insert.setObject(1, paymentId);
                assertEquals(1, insert.executeUpdate());
                insert.setObject(1, UUID.randomUUID());
                assertThrows(SQLException.class, insert::executeUpdate,
                        "Unique terminal/RRN/STAN/DE7 identity must reject duplicate");
            }
            // Close all prior connections: committed state is retrieved by a new connection.
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var query = connection.prepareStatement(
                         "SELECT authorization_status, version, request_fingerprint FROM payment_lifecycle WHERE payment_id = ?")) {
                query.setObject(1, paymentId);
                try (var rows = query.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals("PENDING", rows.getString(1));
                    assertEquals(0, rows.getLong(2));
                    assertEquals("a".repeat(64), rows.getString(3));
                    assertFalse(rows.next());
                }
            }
        }
    }

    @Test void tc09001OptimisticVersionPreventsStaleTransitionAndStateConstraintsHold() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "PostgreSQL Testcontainers needs Docker");
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            var id = UUID.randomUUID();
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var ddl = connection.createStatement()) {
                ddl.execute(Files.readString(Path.of("../docs/sql/09-payment-lifecycle-postgresql.sql")));
                try (var insert = connection.prepareStatement(INSERT)) {
                    insert.setObject(1, id);
                    assertEquals(1, insert.executeUpdate());
                }
                // Database CHECK must reject dispense without approval.
                assertThrows(SQLException.class, () -> ddl.executeUpdate(
                        "UPDATE payment_lifecycle SET dispense_status = 'PENDING' WHERE payment_id = '" + id + "'"));
            }
            final String cas = """
                    UPDATE payment_lifecycle SET authorization_status = 'APPROVED',
                    version = version + 1, updated_at = now()
                    WHERE payment_id = ? AND version = ?
                    """;
            try (var c1 = DriverManager.getConnection(postgres.getJdbcUrl(),
                         postgres.getUsername(), postgres.getPassword());
                 var c2 = DriverManager.getConnection(postgres.getJdbcUrl(),
                         postgres.getUsername(), postgres.getPassword());
                 var first = c1.prepareStatement(cas);
                 var stale = c2.prepareStatement(cas)) {
                first.setObject(1, id);
                first.setLong(2, 0);
                assertEquals(1, first.executeUpdate());
                stale.setObject(1, id);
                stale.setLong(2, 0);
                assertEquals(0, stale.executeUpdate(), "Stale version must never overwrite");
            }
            try (var c = DriverManager.getConnection(postgres.getJdbcUrl(),
                         postgres.getUsername(), postgres.getPassword());
                 var q = c.prepareStatement("SELECT version, authorization_status FROM payment_lifecycle WHERE payment_id = ?")) {
                q.setObject(1, id);
                try (var rows = q.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals(1, rows.getLong(1));
                    assertEquals("APPROVED", rows.getString(2));
                }
            }
        }
    }
}

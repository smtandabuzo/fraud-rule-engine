package com.fraudengine.authorization;

import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TC-06-023 prerequisite: execute the reviewed SQL directly against a clean
 * PostgreSQL database without Hibernate creating the replay table.
 * This does not yet validate the complete service schema or application startup.
 */
class AuthorizationReplayDdlIntegrationTest {

    @Test
    void reviewedReplayDdlEnforcesIdentityAndFingerprintConstraints() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker is required for independent PostgreSQL DDL verification");
        Path ddl = Path.of("..", "docs", "sql", "06-simulated-authorization-replays.sql");
        assertThat(Files.isRegularFile(ddl)).as("Reviewed Spec 06 SQL must exist").isTrue();
        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass")) {
            postgres.start();
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var statement = connection.createStatement()) {
                statement.execute(Files.readString(ddl));
                try (var rs = statement.executeQuery(
                        "SELECT count(*) FROM information_schema.tables " +
                        "WHERE table_schema = 'public' AND table_name = 'simulated_authorization_replays'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(1);
                }
                String valid = "INSERT INTO simulated_authorization_replays " +
                        "(replay_key,request_fingerprint,context_fingerprint,response_code,created_at) " +
                        "VALUES ('ATM00005:567890:ABCDEF123456', repeat('a',64), repeat('b',64), '00', now())";
                statement.executeUpdate(valid);
                assertThatThrownBy(() -> statement.executeUpdate(valid))
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("23505"));
                assertThatThrownBy(() -> statement.executeUpdate(
                        "INSERT INTO simulated_authorization_replays " +
                        "(replay_key,request_fingerprint,context_fingerprint,response_code,created_at) " +
                        "VALUES ('ATM00005:567890:ABCDEF123457', 'not-a-sha256', repeat('b',64), '00', now())"))
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("23514"));
                assertThatThrownBy(() -> statement.executeUpdate(
                        "INSERT INTO simulated_authorization_replays " +
                        "(replay_key,request_fingerprint,context_fingerprint,response_code,created_at) " +
                        "VALUES ('ATM00005:567890:ABCDEF123458', repeat('a',64), repeat('b',64), 'BAD', now())"))
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("22001"));
            }
        }
    }
}

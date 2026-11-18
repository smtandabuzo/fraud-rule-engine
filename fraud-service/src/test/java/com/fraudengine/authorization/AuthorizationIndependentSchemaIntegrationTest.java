package com.fraudengine.authorization;

import com.fraudengine.FraudServiceApplication;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-06-023: no Hibernate schema creation. SQL is applied independently,
 * then Hibernate validates the whole mapped schema before a real HTTP replay.
 */
class AuthorizationIndependentSchemaIntegrationTest {
    @Test
    void independentlyAppliedSchemaSupportsValidationAndDurableAuthorizationReplay() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass");
             GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)) {
            postgres.start();
            redis.start();
            String ddl = Files.readString(Path.of("../docs/sql/06-independent-test-schema.sql"));
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var statement = connection.createStatement()) {
                statement.execute(ddl);
            }
            // Keep the independently applied schema aligned with the nullable ATM
            // proposal baseline. Existing pre-change proposals have NULL here and
            // must be rejected/resubmitted by the ATM approval guard.
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var check = connection.prepareStatement("""
                         SELECT data_type, character_maximum_length, is_nullable
                         FROM information_schema.columns
                         WHERE table_schema = 'public'
                           AND table_name = 'system_change_proposals'
                           AND column_name = 'atm_config_baseline'
                         """);
                 var rows = check.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("data_type")).isEqualTo("character varying");
                assertThat(rows.getInt("character_maximum_length")).isEqualTo(64);
                assertThat(rows.getString("is_nullable")).isEqualTo("YES");
            }
            // Independently verify the replay table is transactional: an uncommitted
            // response snapshot must not survive rollback or affect a later retry.
            String rolledBackKey = "ATM00005:000000:ROLLBACK0001";
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
                connection.setAutoCommit(false);
                try (var insert = connection.prepareStatement(
                        "INSERT INTO simulated_authorization_replays " +
                        "(replay_key,request_fingerprint,context_fingerprint,response_code,created_at) " +
                        "VALUES (?, repeat('a',64), repeat('b',64), '00', now())")) {
                    insert.setString(1, rolledBackKey);
                    assertThat(insert.executeUpdate()).isEqualTo(1);
                }
                connection.rollback();
            }
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var lookup = connection.prepareStatement(
                         "SELECT count(*) FROM simulated_authorization_replays WHERE replay_key = ?")) {
                lookup.setString(1, rolledBackKey);
                try (var rows = lookup.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getLong(1)).isZero();
                }
            }
            String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            String key = "ATM00005:567895:" + rrn;
            String payload = """
                    {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
                    "stan":"567895","retrievalReferenceNumber":"%s","terminalId":"ATM00005","currencyCode":"710"},
                    "context":{"syntheticCustomerId":"synthetic-schema-customer",
                    "syntheticAccountId":"synthetic-schema-account","currencyAlpha":"ZAR",
                    "countryCode":"ZA","occurredAt":"%s","simulatedAvailableMinorUnits":20000}}
                    """.formatted(rrn, Instant.now());
            Map<String, Object> settings = Map.ofEntries(
                    Map.entry("server.port", "0"),
                    Map.entry("spring.datasource.url", postgres.getJdbcUrl()),
                    Map.entry("spring.datasource.username", postgres.getUsername()),
                    Map.entry("spring.datasource.password", postgres.getPassword()),
                    Map.entry("spring.jpa.hibernate.ddl-auto", "validate"),
                    Map.entry("fraud.outbox.enabled", "false"),
                    Map.entry("spring.data.redis.host", redis.getHost()),
                    Map.entry("spring.data.redis.port", redis.getMappedPort(6379).toString()),
                    Map.entry("spring.kafka.bootstrap-servers", "localhost:9999"),
                    Map.entry("spring.kafka.properties.security.protocol", "PLAINTEXT"),
                    Map.entry("API_KEY_PAYMENT_GATEWAY", "spec06-independent-schema-key"));
            try (var context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(FraudServiceApplication.class)
                    .run(settings.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue())
                            .toArray(String[]::new))) {
                var headers = new HttpHeaders();
                headers.set("X-API-Key", "spec06-independent-schema-key");
                headers.setContentType(MediaType.APPLICATION_JSON);
                var client = new RestTemplate();
                String url = "http://localhost:" + context.getWebServer().getPort()
                        + "/api/v1/simulated-authorizations";
                var request = new HttpEntity<>(payload, headers);
                var first = client.exchange(url, HttpMethod.POST, request, IsoAuthorizationResponse.class);
                var retry = client.exchange(url, HttpMethod.POST, request, IsoAuthorizationResponse.class);
                assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(retry.getBody()).isEqualTo(first.getBody());
                assertThat(context.getBean(AuthorizationReplayRepository.class).findById(key)).isPresent();
                assertThat(context.getBean(FraudEvaluationRepository.class).findAll().stream()
                        .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
                assertThat(context.getBean(FraudEvaluationOutboxRepository.class).findAll().stream()
                        .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
            }
        }
    }
}

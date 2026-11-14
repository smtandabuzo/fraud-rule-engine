package com.fraudengine.authorization;

import com.fraudengine.FraudServiceApplication;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two independent application-context lifecycles against one retained PostgreSQL
 * database. This verifies context-restart replay, not a JVM/process crash.
 */
class SimulatedAuthorizationContextRestartIntegrationTest {
    private static final String TEST_KEY = "spec06-restart-integration-key";

    @Test
    void committedReplaySurvivesClosingAndReopeningApplicationContext() {
        org.junit.jupiter.api.Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker is required for the restart integration test");
        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass");
             GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)) {
            postgres.start();
            redis.start();
            String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            String key = "ATM00005:567893:" + rrn;
            String payload = """
                    {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
                    "stan":"567893","retrievalReferenceNumber":"%s","terminalId":"ATM00005","currencyCode":"710"},
                    "context":{"syntheticCustomerId":"synthetic-context-restart-customer",
                    "syntheticAccountId":"synthetic-context-restart-account","currencyAlpha":"ZAR",
                    "countryCode":"ZA","occurredAt":"%s","simulatedAvailableMinorUnits":20000}}
                    """.formatted(rrn, Instant.now());
            IsoAuthorizationResponse original;
            try (var first = startContext(postgres, redis, "create")) {
                var result = send(first, payload);
                assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
                original = result.getBody();
                assertThat(original).isNotNull();
                assertCounts(first, key);
            }
            // The first context is closed. Hibernate 'create' does not drop the
            // schema at shutdown; the second context validates the existing schema.
            try (var second = startContext(postgres, redis, "validate")) {
                var replay = send(second, payload);
                assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(replay.getBody()).isEqualTo(original);
                assertCounts(second, key);
            }
        }
    }

    private ServletWebServerApplicationContext startContext(
            PostgreSQLContainer<?> postgres, GenericContainer<?> redis, String ddlMode) {
        Map<String, Object> settings = Map.ofEntries(
                Map.entry("server.port", "0"),
                Map.entry("spring.datasource.url", postgres.getJdbcUrl()),
                Map.entry("spring.datasource.username", postgres.getUsername()),
                Map.entry("spring.datasource.password", postgres.getPassword()),
                Map.entry("spring.jpa.hibernate.ddl-auto", ddlMode),
                Map.entry("fraud.outbox.enabled", "false"),
                Map.entry("spring.data.redis.host", redis.getHost()),
                Map.entry("spring.data.redis.port", redis.getMappedPort(6379).toString()),
                Map.entry("spring.kafka.bootstrap-servers", "localhost:9999"),
                Map.entry("spring.kafka.properties.security.protocol", "PLAINTEXT"),
                Map.entry("API_KEY_PAYMENT_GATEWAY", TEST_KEY));
        return (ServletWebServerApplicationContext) new SpringApplicationBuilder(FraudServiceApplication.class)
                .run(settings.entrySet().stream()
                        .map(entry -> "--" + entry.getKey() + "=" + entry.getValue())
                        .toArray(String[]::new));
    }

    private org.springframework.http.ResponseEntity<IsoAuthorizationResponse> send(
            ServletWebServerApplicationContext context, String payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", TEST_KEY);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new RestTemplate().exchange(
                "http://localhost:" + context.getWebServer().getPort() + "/api/v1/simulated-authorizations",
                HttpMethod.POST, new HttpEntity<>(payload, headers), IsoAuthorizationResponse.class);
    }

    private void assertCounts(ServletWebServerApplicationContext context, String key) {
        assertThat(context.getBean(AuthorizationReplayRepository.class).findById(key)).isPresent();
        assertThat(context.getBean(FraudEvaluationRepository.class).findAll().stream()
                .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
        assertThat(context.getBean(FraudEvaluationOutboxRepository.class).findAll().stream()
                .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
    }
}

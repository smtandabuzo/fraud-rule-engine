package com.fraudengine.authorization;

import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP authentication -> authorization service -> PostgreSQL evaluation and outbox. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class SimulatedAuthorizationHttpIntegrationTest {
    private static final String TEST_KEY = "spec06-http-integration-test-key";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass");
    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired TestRestTemplate rest;
    @Autowired AuthorizationReplayRepository replays;
    @Autowired FraudEvaluationRepository evaluations;
    @Autowired FraudEvaluationOutboxRepository outbox;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("fraud.outbox.enabled", () -> "false");
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9999");
        registry.add("spring.kafka.properties.security.protocol", () -> "PLAINTEXT");
        registry.add("API_KEY_PAYMENT_GATEWAY", () -> TEST_KEY);
    }

    @Test
    void authenticatedHttpReplayAndCollisionPersistOneEvaluationAndOutbox() {
        String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String payload = """
                {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
                "stan":"567890","retrievalReferenceNumber":"%s","terminalId":"ATM00005","currencyCode":"710"},
                "context":{"syntheticCustomerId":"synthetic-http-customer",
                "syntheticAccountId":"synthetic-http-account","currencyAlpha":"ZAR",
                "countryCode":"ZA","occurredAt":"%s","simulatedAvailableMinorUnits":20000}}
                """.formatted(rrn, Instant.now());
        var first = rest.exchange("/api/v1/simulated-authorizations", HttpMethod.POST,
                withKey(payload), IsoAuthorizationResponse.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody()).isNotNull();
        assertThat(first.getBody().mti()).isEqualTo("0110");
        assertThat(first.getBody().retrievalReferenceNumber()).isEqualTo(rrn);

        var replay = rest.exchange("/api/v1/simulated-authorizations", HttpMethod.POST,
                withKey(payload), IsoAuthorizationResponse.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody()).isEqualTo(first.getBody());

        var conflict = rest.exchange("/api/v1/simulated-authorizations", HttpMethod.POST,
                withKey(payload.replace("20000", "100")), Map.class);
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // A changed DE4 amount under the same terminal/STAN/RRN must also
        // fail closed rather than return the previously committed decision.
        var amountConflict = rest.exchange("/api/v1/simulated-authorizations", HttpMethod.POST,
                withKey(payload.replace("000000012500", "000000013500")), Map.class);
        assertThat(amountConflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        String key = "ATM00005:567890:" + rrn;
        assertThat(replays.findById(key)).isPresent();
        assertThat(evaluations.findAll().stream()
                .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
        assertThat(outbox.findAll().stream()
                .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
    }


    @Test
    void committedAuthorizationCanBeRecoveredWhenCallerDiscardsFirstResponse() {
        String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String payload = """
                {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
                "stan":"567891","retrievalReferenceNumber":"%s","terminalId":"ATM00005","currencyCode":"710"},
                "context":{"syntheticCustomerId":"synthetic-recovery-customer",
                "syntheticAccountId":"synthetic-recovery-account","currencyAlpha":"ZAR",
                "countryCode":"ZA","occurredAt":"%s","simulatedAvailableMinorUnits":20000}}
                """.formatted(rrn, Instant.now());

        // The client receives no usable response: discard it after the server commits.
        // This is an application-level lost-response simulation, not a JVM crash.
        var ignored = rest.exchange("/api/v1/simulated-authorizations", HttpMethod.POST,
                withKey(payload), String.class);
        assertThat(ignored.getStatusCode()).isEqualTo(HttpStatus.OK);

        String key = "ATM00005:567891:" + rrn;
        var committed = replays.findById(key);
        assertThat(committed).isPresent();

        // A new HTTP client retries the identical request against the same service.
        var retryClient = new TestRestTemplate();
        retryClient.setUriTemplateHandler(rest.getRestTemplate().getUriTemplateHandler());
        var recovered = retryClient.exchange("/api/v1/simulated-authorizations", HttpMethod.POST,
                withKey(payload), IsoAuthorizationResponse.class);

        assertThat(recovered.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(recovered.getBody()).isEqualTo(
                IsoAuthorizationResponse.from(
                        new IsoAuthorizationRequest("0100", "010000", "000000012500",
                                "567891", rrn, "ATM00005", "710"),
                        committed.orElseThrow().getResponseCode()));
        assertThat(evaluations.findAll().stream()
                .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
        assertThat(outbox.findAll().stream()
                .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
    }

    private HttpEntity<String> withKey(String payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", TEST_KEY);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(payload, headers);
    }
}

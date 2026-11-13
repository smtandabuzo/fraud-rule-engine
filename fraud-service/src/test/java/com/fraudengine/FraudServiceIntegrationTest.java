package com.fraudengine;

import org.junit.jupiter.api.Test;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Full-context integration test.
 *
 * Verifies that all Spring beans wire up correctly (context loads) and that the
 * primary REST path works end-to-end: security filter → controller → rule engine
 * → PostgreSQL → response. The scheduled outbox worker is disabled for this test;
 * publication is verified in dedicated outbox tests.
 *
 * Skips automatically when Docker is unavailable (@Testcontainers disabledWithoutDocker).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class FraudServiceIntegrationTest {

    private static final String TEST_API_KEY = "integration-test-key-abc123xyz456";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("testdb")
            .withUsername("testuser")
            .withPassword("testpass");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @Autowired TestRestTemplate restTemplate;
    @Autowired FraudEvaluationRepository evaluationRepository;
    @Autowired FraudEvaluationOutboxRepository outboxRepository;
    @Autowired TransactionTemplate transactionTemplate;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        // Disposable Testcontainers database: generate the schema only for this test context.
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        // Outbox persistence remains real, but scheduled Kafka publication is isolated.
        registry.add("fraud.outbox.enabled", () -> "false");

        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));

        // Kafka: unreachable bootstrap + PLAINTEXT prevents SSL truststore loading.
        // Listener containers start but immediately get connection-refused without
        // blocking context startup.
        registry.add("spring.kafka.bootstrap-servers",            () -> "localhost:9999");
        registry.add("spring.kafka.properties.security.protocol", () -> "PLAINTEXT");

        // Provide a raw key so ApiKeyDataSeeder creates a SYSTEM client on startup.
        registry.add("API_KEY_PAYMENT_GATEWAY", () -> TEST_API_KEY);
    }

    @Test
    void contextLoads() {
        // Passes if and only if the full Spring context assembles without error:
        // security filter chain, rule engine, all services, JPA repositories,
        // Redis circuit breaker facade, Kafka factories, and observability config.
    }

    @Test
    void assess_validLowRiskRequest_returns200WithDecision() {
        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/evaluations/assess",
                HttpMethod.POST,
                requestWithKey(assessmentBody("itg-txn-001")),
                Map.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsKey("decision");
        assertThat((String) response.getBody().get("decision"))
                .isIn("APPROVED", "FLAGGED", "BLOCKED");
        assertThat(response.getBody().get("transactionId")).isEqualTo("itg-txn-001");
    }

    @Test
    void assess_committedEvaluationCreatesMatchingPendingOutboxRow() {
        String transactionId = "itg-outbox-001";
        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/evaluations/assess", HttpMethod.POST,
                requestWithKey(assessmentBody(transactionId)), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var evaluation = evaluationRepository.findAll().stream()
                .filter(row -> transactionId.equals(row.getTransactionId()))
                .findFirst().orElseThrow();
        var outboxRows = outboxRepository.findAll().stream()
                .filter(row -> transactionId.equals(row.getTransactionId()))
                .toList();

        assertThat(outboxRows).hasSize(1);
        var outbox = outboxRows.getFirst();
        assertThat(outbox.getEvaluationId()).isEqualTo(evaluation.getId());
        assertThat(outbox.getTransactionId()).isEqualTo(evaluation.getTransactionId());
        assertThat(outbox.getCustomerId()).isEqualTo(evaluation.getCustomerId());
        assertThat(outbox.getDecision()).isEqualTo(evaluation.getDecision());
        assertThat(outbox.getRiskScore()).isEqualTo(evaluation.getRiskScore());
        assertThat(outbox.getEvaluatedAt()).isEqualTo(evaluation.getEvaluatedAt());
        assertThat(outbox.getStatus()).isEqualTo("PENDING");
        assertThat(outbox.getAttempts()).isZero();
    }

    @Test
    void assess_missingApiKey_returns401() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> response = restTemplate.exchange(
                "/api/v1/evaluations/assess",
                HttpMethod.POST,
                new HttpEntity<>(assessmentBody("itg-noauth-001"), headers),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void assess_duplicateTransactionId_returns409() {
        restTemplate.exchange("/api/v1/evaluations/assess", HttpMethod.POST,
                requestWithKey(assessmentBody("itg-dup-001")), Map.class);

        ResponseEntity<Map> second = restTemplate.exchange(
                "/api/v1/evaluations/assess", HttpMethod.POST,
                requestWithKey(assessmentBody("itg-dup-001")), Map.class);

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(outboxRepository.findAll().stream()
                .filter(row -> "itg-dup-001".equals(row.getTransactionId()))
                .toList()).hasSize(1);
    }


    @Test
    void rolledBackEvaluationAndOutboxAreBothAbsent() {
        String transactionId = "itg-rollback-" + UUID.randomUUID();
        UUID evaluationId = UUID.randomUUID();
        Instant evaluatedAt = Instant.now();
        transactionTemplate.executeWithoutResult(status -> {
            evaluationRepository.saveAndFlush(FraudEvaluationEntity.builder()
                    .id(evaluationId)
                    .transactionId(transactionId)
                    .externalRef("EXT-" + transactionId)
                    .customerId("synthetic-customer")
                    .accountId("synthetic-account")
                    .merchantId("synthetic-merchant")
                    .amount(new BigDecimal("150.00"))
                    .currency("ZAR")
                    .decision("APPROVED")
                    .riskScore(10)
                    .evaluatedAt(evaluatedAt)
                    .build());
            outboxRepository.saveAndFlush(new FraudEvaluationOutboxEntity(
                    UUID.randomUUID(), evaluationId, transactionId, "synthetic-customer",
                    "APPROVED", 10, evaluatedAt, evaluatedAt));
            status.setRollbackOnly();
        });

        assertThat(evaluationRepository.findAll().stream()
                .noneMatch(row -> transactionId.equals(row.getTransactionId()))).isTrue();
        assertThat(outboxRepository.findAll().stream()
                .noneMatch(row -> transactionId.equals(row.getTransactionId()))).isTrue();
    }


    @Test
    void concurrentOutboxClaimsSkipRowsLockedByAnotherTransaction() throws Exception {
        String transactionId = "itg-lock-" + UUID.randomUUID();
        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/evaluations/assess", HttpMethod.POST,
                requestWithKey(assessmentBody(transactionId)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstClaim = executor.submit(() -> transactionTemplate.execute(status -> {
                var claimed = outboxRepository.lockDue(Instant.now().plusSeconds(5), 100);
                boolean containsTarget = claimed.stream()
                        .anyMatch(row -> transactionId.equals(row.getTransactionId()));
                lockAcquired.countDown();
                try {
                    if (!releaseLock.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release first claim");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                return containsTarget;
            }));
            try {
                assertThat(lockAcquired.await(15, TimeUnit.SECONDS)).isTrue();
                var competingClaim = executor.submit(() -> transactionTemplate.execute(status ->
                        outboxRepository.lockDue(Instant.now().plusSeconds(5), 100).stream()
                                .noneMatch(row -> transactionId.equals(row.getTransactionId()))));
                assertThat(competingClaim.get(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                releaseLock.countDown();
            }
            assertThat(firstClaim.get(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private HttpEntity<String> requestWithKey(String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", TEST_API_KEY);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(body, headers);
    }

    private String assessmentBody(String transactionId) {
        return """
                {
                    "transactionId":    "%s",
                    "externalRef":      "EXT-%s",
                    "customerId":       "9901015001234",
                    "accountId":        "ACC-ITG-001",
                    "merchantId":       "MERCH-ITG-001",
                    "merchantCategory": "5411",
                    "amount":           150.00,
                    "currency":         "ZAR",
                    "countryCode":      "ZA",
                    "ipAddress":        "196.1.1.1",
                    "occurredAt":       "2026-07-29T10:00:00Z"
                }
                """.formatted(transactionId, transactionId);
    }
}

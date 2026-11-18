package com.fraudengine;

import org.junit.jupiter.api.Test;
import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.kafka.consumer.TransactionEventConsumer;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.kafka.producer.FraudEvaluationOutboxWorker;
import com.fraudengine.kafka.producer.FraudEvaluationOutboxMetrics;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import io.confluent.kafka.serializers.KafkaAvroSerializer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.kafka.listener.AcknowledgingMessageListener;
import org.springframework.kafka.listener.ContainerProperties.AckMode;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.utility.DockerImageName;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Properties;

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
    @Autowired TransactionEventConsumer transactionEventConsumer;
    @Autowired FraudEvaluationRepository evaluationRepository;
    @Autowired FraudEvaluationOutboxRepository outboxRepository;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired FraudEvaluationOutboxMetrics outboxMetrics;
    @Autowired com.fraudengine.authorization.DurableSimulatedAuthorizationService authorizationService;
    @Autowired com.fraudengine.authorization.AuthorizationReplayRepository authorizationReplayRepository;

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
        registry.add("API_KEY_RISK_MANAGEMENT", () -> "atm-v2-risk-role-rejected-test-key");
    }


    @Test
    void simulatedAuthorizationIdenticalReplayUsesCommittedResponseWithoutDuplicateOutbox() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        var request = new com.fraudengine.authorization.IsoAuthorizationRequest(
                "0100", "010000", "000000012500", "123456", suffix, "ATM00001", "710");
        var context = new com.fraudengine.authorization.SimulatedAuthorizationWorkflow.SimulationContext(
                "synthetic-customer", "synthetic-account", "ZAR", "ZA", Instant.now(), 20000L);

        var first = authorizationService.authorize(request, context);
        var replay = authorizationService.authorize(request, context);
        assertThat(replay).isEqualTo(first);
        assertThat(authorizationReplayRepository.findById(request.replayKey())).isPresent();
        assertThat(evaluationRepository.findAll().stream()
                .filter(row -> request.replayKey().equals(row.getTransactionId())).toList()).hasSize(1);
        assertThat(outboxRepository.findAll().stream()
                .filter(row -> request.replayKey().equals(row.getTransactionId())).toList()).hasSize(1);

        var altered = new com.fraudengine.authorization.SimulatedAuthorizationWorkflow.SimulationContext(
                context.syntheticCustomerId(), context.syntheticAccountId(), "ZAR", "ZA",
                context.occurredAt(), 100L);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> authorizationService.authorize(request, altered))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void simultaneousIdenticalAuthorizationsSerializeAndCreateOneEvaluation() throws Exception {
        String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        var request = new com.fraudengine.authorization.IsoAuthorizationRequest(
                "0100", "010000", "000000012500", "234567", rrn, "ATM00003", "710");
        var context = new com.fraudengine.authorization.SimulatedAuthorizationWorkflow.SimulationContext(
                "synthetic-customer", "synthetic-account", "ZAR", "ZA", Instant.now(), 20000L);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent start timed out");
                }
                return authorizationService.authorize(request, context);
            });
            var second = executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent start timed out");
                }
                return authorizationService.authorize(request, context);
            });
            start.countDown();
            var firstResponse = first.get(45, TimeUnit.SECONDS);
            var secondResponse = second.get(45, TimeUnit.SECONDS);
            assertThat(secondResponse).isEqualTo(firstResponse);
        }
        assertThat(authorizationReplayRepository.findById(request.replayKey())).isPresent();
        assertThat(evaluationRepository.findAll().stream()
                .filter(row -> request.replayKey().equals(row.getTransactionId())).toList()).hasSize(1);
        assertThat(outboxRepository.findAll().stream()
                .filter(row -> request.replayKey().equals(row.getTransactionId())).toList()).hasSize(1);
    }

    @Test
    void simultaneousConflictingAuthorizationsRejectCollisionWithoutDuplicateEffects() throws Exception {
        String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        var request = new com.fraudengine.authorization.IsoAuthorizationRequest(
                "0100", "010000", "000000012500", "345678", rrn, "ATM00004", "710");
        Instant occurredAt = Instant.now();
        var firstContext = new com.fraudengine.authorization.SimulatedAuthorizationWorkflow.SimulationContext(
                "synthetic-customer", "synthetic-account", "ZAR", "ZA", occurredAt, 20000L);
        var conflictingContext = new com.fraudengine.authorization.SimulatedAuthorizationWorkflow.SimulationContext(
                "synthetic-customer", "synthetic-account", "ZAR", "ZA", occurredAt, 100L);

        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent start timed out");
                }
                try {
                    return authorizationService.authorize(request, firstContext);
                } catch (IllegalStateException collision) {
                    return collision;
                }
            });
            var second = executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent start timed out");
                }
                try {
                    return authorizationService.authorize(request, conflictingContext);
                } catch (IllegalStateException collision) {
                    return collision;
                }
            });
            start.countDown();
            Object firstResult = first.get(45, TimeUnit.SECONDS);
            Object secondResult = second.get(45, TimeUnit.SECONDS);
            assertThat(java.util.List.of(firstResult, secondResult).stream()
                    .filter(com.fraudengine.authorization.IsoAuthorizationResponse.class::isInstance))
                    .hasSize(1);
            assertThat(java.util.List.of(firstResult, secondResult).stream()
                    .filter(IllegalStateException.class::isInstance))
                    .hasSize(1);
        }
        assertThat(authorizationReplayRepository.findById(request.replayKey())).isPresent();
        assertThat(evaluationRepository.findAll().stream()
                .filter(row -> request.replayKey().equals(row.getTransactionId())).toList()).hasSize(1);
        assertThat(outboxRepository.findAll().stream()
                .filter(row -> request.replayKey().equals(row.getTransactionId())).toList()).hasSize(1);
    }

    @Test
    void simulatedAuthorizationOuterRollbackRemovesReplayEvaluationAndOutbox() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        var request = new com.fraudengine.authorization.IsoAuthorizationRequest(
                "0100", "010000", "000000012500", "654321", suffix, "ATM00002", "710");
        var context = new com.fraudengine.authorization.SimulatedAuthorizationWorkflow.SimulationContext(
                "synthetic-customer", "synthetic-account", "ZAR", "ZA", Instant.now(), 20000L);

        transactionTemplate.executeWithoutResult(status -> {
            authorizationService.authorize(request, context);
            assertThat(authorizationReplayRepository.findById(request.replayKey())).isPresent();
            status.setRollbackOnly();
        });

        assertThat(authorizationReplayRepository.findById(request.replayKey())).isEmpty();
        assertThat(evaluationRepository.findAll().stream()
                .noneMatch(row -> request.replayKey().equals(row.getTransactionId()))).isTrue();
        assertThat(outboxRepository.findAll().stream()
                .noneMatch(row -> request.replayKey().equals(row.getTransactionId()))).isTrue();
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
    void categorizedAssessmentCanBeRetrievedByAuthorizedRoleFromPostgres() {
        // The selected Software Engineer III brief requires a complete
        // categorized transaction -> evaluated rules -> persisted GET flow.
        String transactionId = "submission-post-get-" + UUID.randomUUID();
        HttpHeaders writer = new HttpHeaders();
        writer.set("X-API-Key", "atm-v2-risk-role-rejected-test-key");
        writer.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<Map> created = restTemplate.exchange(
                "/api/v1/evaluations/assess", HttpMethod.POST,
                new HttpEntity<>(assessmentBody(transactionId), writer), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).containsEntry("transactionId", transactionId)
                .containsKey("decision")
                .containsKey("ruleResults")
                .containsKey("evaluationId");
        String evaluationId = (String) created.getBody().get("evaluationId");
        assertThat(evaluationId).isNotBlank();
        assertThat(evaluationRepository.findById(UUID.fromString(evaluationId))).isPresent();

        HttpEntity<Void> reader = new HttpEntity<>(writer);
        ResponseEntity<Map> retrieved = restTemplate.exchange(
                "/api/v1/evaluations/" + evaluationId, HttpMethod.GET, reader, Map.class);
        assertThat(retrieved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(retrieved.getBody()).containsEntry("transactionId", transactionId)
                .containsEntry("evaluationId", evaluationId)
                .containsEntry("decision", created.getBody().get("decision"))
                .containsEntry("riskScore", created.getBody().get("riskScore"))
                .containsEntry("ruleResults", created.getBody().get("ruleResults"));

        ResponseEntity<Map> listed = restTemplate.exchange(
                "/api/v1/evaluations?customerId=9901015001234&size=100",
                HttpMethod.GET, reader, Map.class);
        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) listed.getBody().get("content"))
                .anySatisfy(item -> assertThat(((Map<?, ?>) item).get("evaluationId"))
                        .isEqualTo(evaluationId));

        ResponseEntity<String> unauthenticated = restTemplate.getForEntity(
                "/api/v1/evaluations/" + evaluationId, String.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // SYSTEM identity can submit trusted events but cannot read risk case files.
        ResponseEntity<String> forbidden = restTemplate.exchange(
                "/api/v1/evaluations/" + evaluationId, HttpMethod.GET,
                new HttpEntity<Void>(requestWithKey("{}").getHeaders()), String.class);
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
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


    @Test
    void pendingOutboxEventPublishesToRealKafkaAfterUnavailableBroker() {
        String transactionId = "itg-kafka-recovery-" + UUID.randomUUID();
        var response = restTemplate.exchange("/api/v1/evaluations/assess",
                HttpMethod.POST, requestWithKey(assessmentBody(transactionId)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var original = outboxRepository.findAll().stream()
                .filter(row -> transactionId.equals(row.getTransactionId())).findFirst().orElseThrow();

        // The first publisher targets an unavailable endpoint; the committed DB row must survive.
        var unavailableProps = new HashMap<String, Object>();
        unavailableProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "127.0.0.1:1");
        unavailableProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        unavailableProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
        unavailableProps.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 1000);
        unavailableProps.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 1000);
        unavailableProps.put("schema.registry.url", "mock://outbox-recovery-" + transactionId);
        {
            var unavailableProducer = new DefaultKafkaProducerFactory<String, FraudEvaluationCompleted>(unavailableProps);
            var worker = new FraudEvaluationOutboxWorker(outboxRepository,
                    new KafkaTemplate<>(unavailableProducer), transactionTemplate, outboxMetrics);
            ReflectionTestUtils.setField(worker, "batchSize", 100);
            ReflectionTestUtils.setField(worker, "ackTimeoutSeconds", 1);
            worker.publishDue();
            unavailableProducer.destroy();
        }
        var failed = outboxRepository.findById(original.getId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo("PENDING");
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(failed.getPublishedAt()).isNull();

        try (var kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1"))) {
            kafka.start();
            var producerProps = new HashMap<String, Object>();
            producerProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
            producerProps.put("schema.registry.url", "mock://outbox-recovery-" + transactionId);
            {
                var producerFactory = new DefaultKafkaProducerFactory<String, FraudEvaluationCompleted>(producerProps);
                var worker = new FraudEvaluationOutboxWorker(outboxRepository,
                        new KafkaTemplate<>(producerFactory), transactionTemplate, outboxMetrics);
                ReflectionTestUtils.setField(worker, "batchSize", 100);
                ReflectionTestUtils.setField(worker, "ackTimeoutSeconds", 10);
                // Move the retry time forward through the entity's existing retry API;
                // the first failure must have persisted before we can reclaim it.
                transactionTemplate.executeWithoutResult(status -> {
                    var row = outboxRepository.findById(original.getId()).orElseThrow();
                    row.scheduleRetry(Instant.now().minusSeconds(1), "synthetic recovery test");
                });
                worker.publishDue();
                producerFactory.destroy();
            }
            var published = outboxRepository.findById(original.getId()).orElseThrow();
            assertThat(published.getStatus()).isEqualTo("PUBLISHED");
            assertThat(published.getPublishedAt()).isNotNull();

            var consumerProps = new Properties();
            consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-recovery-" + UUID.randomUUID());
            consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
            consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
            consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer.class);
            consumerProps.put("schema.registry.url", "mock://outbox-recovery-" + transactionId);
            consumerProps.put("specific.avro.reader", true);
            try (var consumer = new KafkaConsumer<String, FraudEvaluationCompleted>(consumerProps)) {
                consumer.subscribe(List.of(Topics.FRAUD_EVALUATION_COMPLETED));
                boolean matched = false;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                while (System.nanoTime() < deadline && !matched) {
                    for (var record : consumer.poll(Duration.ofMillis(500))) {
                        if (transactionId.equals(record.key())) {
                            assertThat(record.value().getTransactionId().toString()).isEqualTo(transactionId);
                            assertThat(record.value().getEvaluationId().toString())
                                    .isEqualTo(original.getEvaluationId().toString());
                            assertThat(record.value().getDecision().toString()).isEqualTo(original.getDecision());
                            assertThat(record.value().getRiskScore()).isEqualTo(original.getRiskScore());
                            matched = true;
                        }
                    }
                }
                assertThat(matched).as("Expected recovered event on actual Kafka broker").isTrue();
            }
        }
    }


    @Test
    void acknowledgedKafkaEventIsReplayedWhenDatabaseCommitRollsBack() {
        String transactionId = "itg-replay-" + UUID.randomUUID();
        var response = restTemplate.exchange("/api/v1/evaluations/assess",
                HttpMethod.POST, requestWithKey(assessmentBody(transactionId)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var row = outboxRepository.findAll().stream()
                .filter(event -> transactionId.equals(event.getTransactionId())).findFirst().orElseThrow();

        try (var kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1"))) {
            kafka.start();
            var props = new HashMap<String, Object>();
            props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
            props.put("schema.registry.url", "mock://outbox-replay-" + transactionId);
            var factory = new DefaultKafkaProducerFactory<String, FraudEvaluationCompleted>(props);
            try {
                var worker = new FraudEvaluationOutboxWorker(outboxRepository,
                        new KafkaTemplate<>(factory), transactionTemplate, outboxMetrics);
                ReflectionTestUtils.setField(worker, "batchSize", 100);
                ReflectionTestUtils.setField(worker, "ackTimeoutSeconds", 10);

                // Simulate the crash window: Kafka acknowledges the event, but the
                // surrounding PostgreSQL transaction never commits its PUBLISHED status.
                transactionTemplate.executeWithoutResult(status -> {
                    worker.publishDue();
                    status.setRollbackOnly();
                });
                assertThat(outboxRepository.findById(row.getId()).orElseThrow().getStatus())
                        .isEqualTo("PENDING");

                // A later worker pass must republish the still-pending event.
                worker.publishDue();
                assertThat(outboxRepository.findById(row.getId()).orElseThrow().getStatus())
                        .isEqualTo("PUBLISHED");

                var consumerProps = new Properties();
                consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
                consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-replay-" + UUID.randomUUID());
                consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
                consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
                consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer.class);
                consumerProps.put("schema.registry.url", "mock://outbox-replay-" + transactionId);
                consumerProps.put("specific.avro.reader", true);
                try (var consumer = new KafkaConsumer<String, FraudEvaluationCompleted>(consumerProps)) {
                    consumer.subscribe(List.of(Topics.FRAUD_EVALUATION_COMPLETED));
                    int copies = 0;
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                    while (System.nanoTime() < deadline && copies < 2) {
                        for (var record : consumer.poll(Duration.ofMillis(500))) {
                            if (transactionId.equals(record.key())) {
                                assertThat(record.value().getEvaluationId().toString())
                                        .isEqualTo(row.getEvaluationId().toString());
                                copies++;
                            }
                        }
                    }
                    assertThat(copies).as("At-least-once replay after DB rollback").isEqualTo(2);
                }
            } finally {
                factory.destroy();
            }
        }
    }


    @Test
    void replayedTransactionReceivedCreatesOnlyOneEvaluationAndOneOutboxRow() {
        String transactionId = "itg-duplicate-consumer-" + UUID.randomUUID();
        var event = TransactionReceived.newBuilder()
                .setTransactionId(transactionId)
                .setExternalRef("EXT-" + transactionId)
                .setCustomerId("synthetic-customer")
                .setAccountId("synthetic-account")
                .setMerchantId("synthetic-merchant")
                .setMerchantCategory("5411")
                .setAmount("150.00")
                .setCurrency("ZAR")
                .setCountryCode("ZA")
                .setIpAddress(null)
                .setOccurredAt(Instant.parse("2026-07-29T10:00:00Z"))
                .build();

        // Exercise the actual Kafka listener method and transactional evaluation
        // service twice, against PostgreSQL, rather than mocking duplicate handling.
        transactionEventConsumer.onTransactionReceived(event, 0, 100L);
        transactionEventConsumer.onTransactionReceived(event, 0, 101L);

        var evaluations = evaluationRepository.findAll().stream()
                .filter(row -> transactionId.equals(row.getTransactionId())).toList();
        var outboxRows = outboxRepository.findAll().stream()
                .filter(row -> transactionId.equals(row.getTransactionId())).toList();
        assertThat(evaluations).hasSize(1);
        assertThat(outboxRows).hasSize(1);
        assertThat(outboxRows.getFirst().getEvaluationId()).isEqualTo(evaluations.getFirst().getId());
        assertThat(outboxRows.getFirst().getStatus()).isEqualTo("PENDING");
    }


    @Test
    void duplicateKafkaRecordsThroughLiveListenerPersistOnlyOneEvaluation() throws Exception {
        String transactionId = "itg-live-kafka-duplicate-" + UUID.randomUUID();
        var event = TransactionReceived.newBuilder()
                .setTransactionId(transactionId)
                .setExternalRef("EXT-" + transactionId)
                .setCustomerId("synthetic-customer")
                .setAccountId("synthetic-account")
                .setMerchantId("synthetic-merchant")
                .setMerchantCategory("5411")
                .setAmount("150.00")
                .setCurrency("ZAR")
                .setCountryCode("ZA")
                .setIpAddress(null)
                .setOccurredAt(Instant.parse("2026-07-29T10:00:00Z"))
                .build();

        try (var kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1"))) {
            kafka.start();
            String registry = "mock://live-duplicate-" + transactionId;
            var producerProps = new HashMap<String, Object>();
            producerProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
            producerProps.put("schema.registry.url", registry);
            var producerFactory = new DefaultKafkaProducerFactory<String, TransactionReceived>(producerProps);

            var consumerProps = new HashMap<String, Object>();
            consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "live-duplicate-" + UUID.randomUUID());
            consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
            consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
            consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer.class);
            consumerProps.put("schema.registry.url", registry);
            consumerProps.put("specific.avro.reader", true);
            var containerProps = new ContainerProperties(Topics.TRANSACTION_RECEIVED);
            var received = new CountDownLatch(2);
            containerProps.setMessageListener((MessageListener<String, TransactionReceived>) record -> {
                transactionEventConsumer.onTransactionReceived(
                        record.value(), record.partition(), record.offset());
                received.countDown();
            });
            var listener = new KafkaMessageListenerContainer<>(
                    new DefaultKafkaConsumerFactory<String, TransactionReceived>(consumerProps),
                    containerProps);
            try {
                listener.start();
                var producer = new KafkaTemplate<>(producerFactory);
                producer.send(new ProducerRecord<>(Topics.TRANSACTION_RECEIVED, transactionId, event))
                        .get(15, TimeUnit.SECONDS);
                producer.send(new ProducerRecord<>(Topics.TRANSACTION_RECEIVED, transactionId, event))
                        .get(15, TimeUnit.SECONDS);
                assertThat(received.await(25, TimeUnit.SECONDS))
                        .as("Both Kafka records should be processed by the running listener")
                        .isTrue();
                var evaluations = evaluationRepository.findAll().stream()
                        .filter(row -> transactionId.equals(row.getTransactionId())).toList();
                var outboxRows = outboxRepository.findAll().stream()
                        .filter(row -> transactionId.equals(row.getTransactionId())).toList();
                assertThat(evaluations).hasSize(1);
                assertThat(outboxRows).hasSize(1);
                assertThat(outboxRows.getFirst().getEvaluationId())
                        .isEqualTo(evaluations.getFirst().getId());
            } finally {
                listener.stop();
                producerFactory.destroy();
            }
        }
    }


    @Test
    void uncommittedKafkaOffsetIsRedeliveredAfterListenerContainerRestart() throws Exception {
        String transactionId = "itg-offset-replay-" + UUID.randomUUID();
        var event = TransactionReceived.newBuilder()
                .setTransactionId(transactionId)
                .setExternalRef("EXT-" + transactionId)
                .setCustomerId("synthetic-customer")
                .setAccountId("synthetic-account")
                .setMerchantId("synthetic-merchant")
                .setMerchantCategory("5411")
                .setAmount("150.00")
                .setCurrency("ZAR")
                .setCountryCode("ZA")
                .setIpAddress(null)
                .setOccurredAt(Instant.parse("2026-07-29T10:00:00Z"))
                .build();
        try (var kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1"))) {
            kafka.start();
            String registry = "mock://offset-replay-" + transactionId;
            String groupId = "offset-replay-" + UUID.randomUUID();
            var producerProps = new HashMap<String, Object>();
            producerProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
            producerProps.put("schema.registry.url", registry);
            var producerFactory = new DefaultKafkaProducerFactory<String, TransactionReceived>(producerProps);
            var consumerProps = new HashMap<String, Object>();
            consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
            consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
            consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
            consumerProps.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
            consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
            consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer.class);
            consumerProps.put("schema.registry.url", registry);
            consumerProps.put("specific.avro.reader", true);
            var consumerFactory = new DefaultKafkaConsumerFactory<String, TransactionReceived>(consumerProps);
            var firstDelivery = new CountDownLatch(1);
            var firstProps = new ContainerProperties(Topics.TRANSACTION_RECEIVED);
            firstProps.setAckMode(AckMode.MANUAL_IMMEDIATE);
            firstProps.setMessageListener((AcknowledgingMessageListener<String, TransactionReceived>) (record, ack) -> {
                transactionEventConsumer.onTransactionReceived(record.value(), record.partition(), record.offset());
                // Simulate a listener stopping after DB commit, before offset acknowledgement.
                firstDelivery.countDown();
            });
            var first = new KafkaMessageListenerContainer<>(consumerFactory, firstProps);
            var secondDelivery = new CountDownLatch(1);
            var secondProps = new ContainerProperties(Topics.TRANSACTION_RECEIVED);
            secondProps.setAckMode(AckMode.MANUAL_IMMEDIATE);
            secondProps.setMessageListener((AcknowledgingMessageListener<String, TransactionReceived>) (record, ack) -> {
                transactionEventConsumer.onTransactionReceived(record.value(), record.partition(), record.offset());
                ack.acknowledge();
                secondDelivery.countDown();
            });
            var second = new KafkaMessageListenerContainer<>(consumerFactory, secondProps);
            try {
                first.start();
                new KafkaTemplate<>(producerFactory)
                        .send(new ProducerRecord<>(Topics.TRANSACTION_RECEIVED, transactionId, event))
                        .get(15, TimeUnit.SECONDS);
                assertThat(firstDelivery.await(25, TimeUnit.SECONDS)).isTrue();
                first.stop();
                assertThat(evaluationRepository.findAll().stream()
                        .filter(row -> transactionId.equals(row.getTransactionId()))).hasSize(1);
                second.start();
                assertThat(secondDelivery.await(25, TimeUnit.SECONDS))
                        .as("Uncommitted offset must replay after consumer container restart").isTrue();
                assertThat(evaluationRepository.findAll().stream()
                        .filter(row -> transactionId.equals(row.getTransactionId()))).hasSize(1);
                assertThat(outboxRepository.findAll().stream()
                        .filter(row -> transactionId.equals(row.getTransactionId()))).hasSize(1);
            } finally {
                second.stop();
                first.stop();
                producerFactory.destroy();
            }
        }
    }

    @Test
    void atmV2RealSpringControllerEnforcesSystemKeyAndNoMerchantFields() {
        // Exercises actual Spring method security, API-key seeding, controller and
        // the three ATM-specific rule implementations against Redis/PostgreSQL.
        // The separate payment runtime and ISO socket are NOT started here.
        String payload = """
                {"terminalId":"ATM00001","accountId":"synthetic-atm-account",
                 "customerId":"synthetic-atm-customer","terminalCountryCode":"ZA",
                 "amountMinor":10000,"occurredAt":"2026-11-16T12:00:00Z"}
                """;
        String endpoint="/api/v2/atm/assessments";
        var withoutKey=restTemplate.exchange(endpoint,HttpMethod.POST,
                new HttpEntity<>(payload),String.class);
        assertThat(withoutKey.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        var invalidKeyHeaders=new HttpHeaders();
        invalidKeyHeaders.set("X-API-Key","wrong-synthetic-key");
        invalidKeyHeaders.setContentType(MediaType.APPLICATION_JSON);
        var invalidKey=restTemplate.exchange(endpoint,HttpMethod.POST,
                new HttpEntity<>(payload,invalidKeyHeaders),String.class);
        assertThat(invalidKey.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        var riskHeaders=new HttpHeaders();
        riskHeaders.set("X-API-Key","atm-v2-risk-role-rejected-test-key");
        riskHeaders.setContentType(MediaType.APPLICATION_JSON);
        var nonSystem=restTemplate.exchange(endpoint,HttpMethod.POST,
                new HttpEntity<>(payload,riskHeaders),String.class);
        assertThat(nonSystem.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        var authenticated=restTemplate.exchange(endpoint,HttpMethod.POST,
                requestWithKey(payload),Map.class);
        assertThat(authenticated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(authenticated.getBody()).isNotNull();
        assertThat(authenticated.getBody().get("policyVersion")).isEqualTo("ATM-V1");
        assertThat(authenticated.getBody().get("verdict"))
                .isIn("APPROVED","BLOCKED","UNAVAILABLE");

        // Merchant context is not a compatible substitute for trusted ATM data.
        var invalid=restTemplate.exchange(endpoint,HttpMethod.POST,
                requestWithKey(payload.replace("\"terminalCountryCode\":\"ZA\"",
                        "\"terminalCountryCode\":\"INVALID\"")),String.class);
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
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

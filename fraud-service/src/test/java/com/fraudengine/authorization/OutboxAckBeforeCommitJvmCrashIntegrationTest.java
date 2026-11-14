package com.fraudengine.authorization;

import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.kafka.Topics;
import org.apache.avro.io.DecoderFactory;
import org.apache.avro.specific.SpecificDatumReader;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** TC-05-013: committed PENDING outbox survives full JVM death and publishes on restart. */
class OutboxAckBeforeCommitJvmCrashIntegrationTest {
    @Test
    void kafkaAcknowledgedEventIsRepublishedAfterJvmDeathBeforeDbCommit() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass");
             var redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
             var kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1"))) {
            postgres.start();
            redis.start();
            kafka.start();
            Path directory = Files.createTempDirectory("spec05-ack-crash-");
            String transactionId = "spec05-ack-" + UUID.randomUUID();
            String apiKey = "spec05-process-recovery-key";
            Process first = null;
            Process second = null;
            try {
                Path firstReady = directory.resolve("first.port");
                first = start(postgres, redis, kafka, apiKey, true, "create",
                        firstReady, directory.resolve("first.log"), directory.resolve("ack.marker"));
                int port = awaitPort(first, firstReady);
                var headers = new HttpHeaders();
                headers.set("X-API-Key", apiKey);
                headers.setContentType(MediaType.APPLICATION_JSON);
                String body = """
                        {"transactionId":"%s","externalRef":"EXT-%s",
                        "customerId":"synthetic-spec05-customer","accountId":"ACC-SPEC05",
                        "merchantId":"MERCH-SPEC05","merchantCategory":"5411",
                        "amount":150.00,"currency":"ZAR","countryCode":"ZA",
                        "ipAddress":"196.1.1.1","occurredAt":"2026-07-29T10:00:00Z"}
                        """.formatted(transactionId, transactionId);
                var response = new RestTemplate().exchange(
                        "http://localhost:" + port + "/api/v1/evaluations/assess",
                        HttpMethod.POST, new HttpEntity<>(body, headers), java.util.Map.class);
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                var original = snapshot(postgres, transactionId);
                assertThat(original.evaluationCount()).isEqualTo(1);
                assertThat(original.outboxCount()).isEqualTo(1);
                assertThat(original.status()).isEqualTo("PENDING");

                awaitAckMarker(first, directory.resolve("ack.marker"));
                assertThat(snapshot(postgres, transactionId).status()).isEqualTo("PENDING");
                first.destroyForcibly();
                assertThat(first.waitFor(20, TimeUnit.SECONDS)).isTrue();
                assertThat(first.isAlive()).isFalse();

                Path secondReady = directory.resolve("second.port");
                second = start(postgres, redis, kafka, apiKey, true, "validate",
                        secondReady, directory.resolve("second.log"), null);
                awaitPort(second, secondReady);

                Properties props = new Properties();
                props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
                props.put(ConsumerConfig.GROUP_ID_CONFIG, "spec05-recovery-" + UUID.randomUUID());
                props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
                props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
                props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
                try (var consumer = new KafkaConsumer<String, byte[]>(props)) {
                    consumer.subscribe(List.of(Topics.FRAUD_EVALUATION_COMPLETED));
                    int received = 0;
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
                    while (System.nanoTime() < deadline && received < 2) {
                        for (var record : consumer.poll(Duration.ofMillis(500))) {
                            if (!transactionId.equals(record.key())) continue;
                            byte[] bytes = record.value();
                            assertThat(bytes.length).isGreaterThan(5);
                            assertThat(bytes[0]).isZero(); // Confluent Avro framing
                            var reader = new SpecificDatumReader<FraudEvaluationCompleted>(
                                    FraudEvaluationCompleted.getClassSchema());
                            var event = reader.read(null,
                                    DecoderFactory.get().binaryDecoder(bytes, 5, bytes.length - 5, null));
                            assertThat(event.getTransactionId().toString()).isEqualTo(transactionId);
                            assertThat(event.getEvaluationId().toString()).isEqualTo(original.evaluationId());
                            assertThat(event.getDecision().toString()).isEqualTo(original.decision());
                            assertThat(event.getRiskScore()).isEqualTo(original.riskScore());
                            received++;
                        }
                    }
                    assertThat(received).as("Same authentic event must be delivered at least twice after ack-before-commit crash").isGreaterThanOrEqualTo(2);
                }
                Snapshot published = null;
                for (int attempt = 0; attempt < 60; attempt++) {
                    published = snapshot(postgres, transactionId);
                    if ("PUBLISHED".equals(published.status())) break;
                    TimeUnit.MILLISECONDS.sleep(250);
                }
                assertThat(published).isNotNull();
                assertThat(published.status()).isEqualTo("PUBLISHED");
                assertThat(published.evaluationCount()).isEqualTo(1);
                assertThat(published.outboxCount()).isEqualTo(1);
                assertThat(published.evaluationId()).isEqualTo(original.evaluationId());
            } finally {
                if (first != null && first.isAlive()) first.destroyForcibly().waitFor(20, TimeUnit.SECONDS);
                if (second != null && second.isAlive()) second.destroyForcibly().waitFor(20, TimeUnit.SECONDS);
            }
        }
    }

    private record Snapshot(long evaluationCount, long outboxCount, String evaluationId,
                            String decision, int riskScore, String status) {}

    private Snapshot snapshot(PostgreSQLContainer<?> postgres, String transactionId) throws Exception {
        try (var connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            long count;
            try (var statement = connection.prepareStatement(
                    "SELECT count(*) FROM fraud_evaluations WHERE transaction_id = ?")) {
                statement.setString(1, transactionId);
                try (var rows = statement.executeQuery()) { rows.next(); count = rows.getLong(1); }
            }
            try (var statement = connection.prepareStatement(
                    "SELECT evaluation_id, decision, risk_score, status FROM fraud_evaluation_outbox WHERE transaction_id = ?")) {
                statement.setString(1, transactionId);
                try (var rows = statement.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    String id = rows.getString(1), decision = rows.getString(2);
                    int risk = rows.getInt(3);
                    String status = rows.getString(4);
                    assertThat(rows.next()).isFalse();
                    return new Snapshot(count, 1, id, decision, risk, status);
                }
            }
        }
    }

    private Process start(PostgreSQLContainer<?> postgres, GenericContainer<?> redis,
            KafkaContainer kafka, String apiKey, boolean enabled, String ddl,
            Path ready, Path log, Path ackMarker) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-Dspec06.server.ready=" + ready);
        if (ackMarker != null) command.add("-Dspec05.ack.pause.marker=" + ackMarker);
        command.add("-cp");
        command.add(System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        command.add(AuthorizationCrashTestServer.class.getName());
        command.add("--server.port=0");
        command.add("--spring.datasource.url=" + postgres.getJdbcUrl());
        command.add("--spring.datasource.username=" + postgres.getUsername());
        command.add("--spring.datasource.password=" + postgres.getPassword());
        command.add("--spring.jpa.hibernate.ddl-auto=" + ddl);
        command.add("--fraud.outbox.enabled=" + enabled);
        command.add("--fraud.outbox.poll-ms=1000");
        command.add("--spring.data.redis.host=" + redis.getHost());
        command.add("--spring.data.redis.port=" + redis.getMappedPort(6379));
        command.add("--spring.kafka.bootstrap-servers=" + kafka.getBootstrapServers());
        command.add("--spring.kafka.properties.security.protocol=PLAINTEXT");
        command.add("--spring.kafka.properties.schema.registry.url=mock://spec05-child");
        command.add("--API_KEY_PAYMENT_GATEWAY=" + apiKey);
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private int awaitPort(Process process, Path ready) throws Exception {
        for (int attempt = 0; attempt < 120; attempt++) {
            if (Files.exists(ready)) return Integer.parseInt(Files.readString(ready).trim());
            if (!process.isAlive()) throw new AssertionError("Spec 05 child exited before readiness");
            TimeUnit.MILLISECONDS.sleep(500);
        }
        throw new AssertionError("Spec 05 child did not start within 60 seconds");
    }
    private void awaitAckMarker(Process child, Path marker) throws Exception {
        for (int attempt = 0; attempt < 120; attempt++) {
            if (Files.exists(marker)) return;
            if (!child.isAlive()) throw new AssertionError("Child exited before Kafka ack marker");
            TimeUnit.MILLISECONDS.sleep(500);
        }
        throw new AssertionError("Kafka-ack-before-DB-commit marker not reached");
    }

}

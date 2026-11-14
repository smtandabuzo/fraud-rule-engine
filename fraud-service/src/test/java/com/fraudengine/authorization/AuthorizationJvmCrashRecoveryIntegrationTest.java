package com.fraudengine.authorization;

import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** TC-06-022: real JVM SIGKILL-equivalent after DB commit, before HTTP response. */
class AuthorizationJvmCrashRecoveryIntegrationTest {
    private static final String API_KEY = "spec06-child-jvm-crash-key";

    @Test
    void committedAuthorizationSurvivesForcedJvmDeathBeforeResponse() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable());
        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass");
             GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)) {
            postgres.start();
            redis.start();
            Path directory = Files.createTempDirectory("spec06-crash-");
            String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            String key = "ATM00005:567896:" + rrn;
            String payload = """
                    {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
                    "stan":"567896","retrievalReferenceNumber":"%s","terminalId":"ATM00005","currencyCode":"710"},
                    "context":{"syntheticCustomerId":"synthetic-crash-customer",
                    "syntheticAccountId":"synthetic-crash-account","currencyAlpha":"ZAR",
                    "countryCode":"ZA","occurredAt":"%s","simulatedAvailableMinorUnits":20000}}
                    """.formatted(rrn, Instant.now());
            Process first = null;
            Process second = null;
            try {
                Path marker = directory.resolve("committed.marker");
                Path ready = directory.resolve("first.port");
                first = startChild(postgres, redis, directory.resolve("first.log"), ready, marker, "create");
                int port = awaitPort(first, ready);
                var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
                var pending = client.sendAsync(HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/api/v1/simulated-authorizations"))
                        .header("X-API-Key", API_KEY)
                        .header("X-Spec06-Test-Pause", "true")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload)).build(),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                awaitMarker(first, marker);
                assertThat(pending.isDone()).isFalse();
                assertCounts(postgres, key, 1);
                first.destroyForcibly();
                assertThat(first.waitFor(20, TimeUnit.SECONDS)).isTrue();
                assertThat(first.isAlive()).isFalse();
                // The connection may complete exceptionally immediately on process death.\n                // The pre-kill assertion above proves no response was delivered before SIGKILL.
                Path secondReady = directory.resolve("second.port");
                second = startChild(postgres, redis, directory.resolve("second.log"),
                        secondReady, directory.resolve("unused.marker"), "validate");
                int secondPort = awaitPort(second, secondReady);
                HttpHeaders headers = new HttpHeaders();
                headers.set("X-API-Key", API_KEY);
                headers.setContentType(MediaType.APPLICATION_JSON);
                var response = new RestTemplate().exchange(
                        "http://localhost:" + secondPort + "/api/v1/simulated-authorizations",
                        HttpMethod.POST, new HttpEntity<>(payload, headers), IsoAuthorizationResponse.class);
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().retrievalReferenceNumber()).isEqualTo(rrn);
                assertCounts(postgres, key, 1);
            } finally {
                if (first != null && first.isAlive()) first.destroyForcibly().waitFor(20, TimeUnit.SECONDS);
                if (second != null && second.isAlive()) second.destroyForcibly().waitFor(20, TimeUnit.SECONDS);
            }
        }
    }

    private Process startChild(PostgreSQLContainer<?> postgres, GenericContainer<?> redis,
            Path log, Path ready, Path marker, String ddlMode) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-Dspec06.server.ready=" + ready);
        command.add("-Dspec06.crash.marker=" + marker);
        command.add("-cp");
        command.add(System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        command.add(AuthorizationCrashTestServer.class.getName());
        command.add("--server.port=0");
        command.add("--spring.datasource.url=" + postgres.getJdbcUrl());
        command.add("--spring.datasource.username=" + postgres.getUsername());
        command.add("--spring.datasource.password=" + postgres.getPassword());
        command.add("--spring.jpa.hibernate.ddl-auto=" + ddlMode);
        command.add("--fraud.outbox.enabled=false");
        command.add("--spring.data.redis.host=" + redis.getHost());
        command.add("--spring.data.redis.port=" + redis.getMappedPort(6379));
        command.add("--spring.kafka.bootstrap-servers=localhost:9999");
        command.add("--spring.kafka.properties.security.protocol=PLAINTEXT");
        command.add("--API_KEY_PAYMENT_GATEWAY=" + API_KEY);
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private int awaitPort(Process process, Path ready) throws Exception {
        for (int attempt = 0; attempt < 120; attempt++) {
            if (Files.exists(ready)) return Integer.parseInt(Files.readString(ready).trim());
            if (!process.isAlive()) throw new AssertionError("Child JVM exited before HTTP readiness");
            TimeUnit.MILLISECONDS.sleep(500);
        }
        throw new AssertionError("Child JVM did not start within 60 seconds");
    }

    private void awaitMarker(Process process, Path marker) throws Exception {
        for (int attempt = 0; attempt < 80; attempt++) {
            if (Files.exists(marker)) return;
            if (!process.isAlive()) throw new AssertionError("Child JVM exited before commit marker");
            TimeUnit.MILLISECONDS.sleep(500);
        }
        throw new AssertionError("Child JVM never reached post-commit response boundary");
    }

    private void assertCounts(PostgreSQLContainer<?> postgres, String key, long expected) throws Exception {
        try (var connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            for (String sql : List.of(
                    "SELECT count(*) FROM simulated_authorization_replays WHERE replay_key = ?",
                    "SELECT count(*) FROM fraud_evaluations WHERE transaction_id = ?",
                    "SELECT count(*) FROM fraud_evaluation_outbox WHERE transaction_id = ?")) {
                try (var statement = connection.prepareStatement(sql)) {
                    statement.setString(1, key);
                    try (var rows = statement.executeQuery()) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getLong(1)).isEqualTo(expected);
                    }
                }
            }
        }
    }
}

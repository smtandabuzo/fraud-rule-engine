package com.fraudengine.authorization;

import com.fraudengine.persistence.repository.FraudEvaluationRepository;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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
@Import(SimulatedAuthorizationHttpIntegrationTest.AfterCommitPauseConfiguration.class)
class SimulatedAuthorizationHttpIntegrationTest {
    private static final String TEST_KEY = "spec06-http-integration-test-key";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("testdb").withUsername("testuser").withPassword("testpass");
    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired TestRestTemplate rest;
    @Autowired AfterCommitResponsePause afterCommitPause;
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


    /**
     * TC-06-022 prerequisite only: the response-writing boundary occurs after
     * the transactional authorization service has returned and committed.
     * This does NOT terminate a JVM or prove crash recovery.
     */
    @Test
    void committedRowsAreVisibleWhileHttpResponseIsWithheld() throws Exception {
        String rrn = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String key = "ATM00005:567894:" + rrn;
        String payload = """
                {"request":{"mti":"0100","processingCode":"010000","amountMinorUnits":"000000012500",
                "stan":"567894","retrievalReferenceNumber":"%s","terminalId":"ATM00005","currencyCode":"710"},
                "context":{"syntheticCustomerId":"synthetic-paused-customer",
                "syntheticAccountId":"synthetic-paused-account","currencyAlpha":"ZAR",
                "countryCode":"ZA","occurredAt":"%s","simulatedAvailableMinorUnits":20000}}
                """.formatted(rrn, Instant.now());
        afterCommitPause.arm();
        try {
            CompletableFuture<org.springframework.http.ResponseEntity<IsoAuthorizationResponse>> pending =
                    CompletableFuture.supplyAsync(() -> rest.exchange(
                            "/api/v1/simulated-authorizations", HttpMethod.POST,
                            withPauseKey(payload), IsoAuthorizationResponse.class));
            assertThat(afterCommitPause.awaitReached()).isTrue();
            assertThat(pending.isDone()).isFalse();
            // Separate test thread/transaction reads committed data before the response is released.
            assertThat(replays.findById(key)).isPresent();
            assertThat(evaluations.findAll().stream()
                    .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
            assertThat(outbox.findAll().stream()
                    .filter(e -> key.equals(e.getTransactionId())).toList()).hasSize(1);
            afterCommitPause.release();
            assertThat(pending.get(20, TimeUnit.SECONDS).getStatusCode()).isEqualTo(HttpStatus.OK);
        } finally {
            afterCommitPause.release();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class AfterCommitPauseConfiguration {
        @Bean
        AfterCommitResponsePause afterCommitResponsePause() {
            return new AfterCommitResponsePause();
        }
    }

    @ControllerAdvice
    static class AfterCommitResponsePause implements ResponseBodyAdvice<Object> {
        private volatile CountDownLatch reached;
        private volatile CountDownLatch released;

        void arm() {
            reached = new CountDownLatch(1);
            released = new CountDownLatch(1);
        }

        boolean awaitReached() throws InterruptedException {
            return reached != null && reached.await(20, TimeUnit.SECONDS);
        }

        void release() {
            CountDownLatch latch = released;
            if (latch != null) latch.countDown();
        }

        @Override
        public boolean supports(MethodParameter returnType,
                Class<? extends HttpMessageConverter<?>> converterType) {
            return true;
        }

        @Override
        public Object beforeBodyWrite(Object body, MethodParameter returnType,
                MediaType selectedContentType,
                Class<? extends HttpMessageConverter<?>> selectedConverterType,
                ServerHttpRequest request, ServerHttpResponse response) {
            CountDownLatch entered = reached;
            CountDownLatch gate = released;
            if (entered != null && gate != null
                    && request.getHeaders().getFirst("X-Spec06-Test-Pause") != null) {
                entered.countDown();
                try {
                    if (!gate.await(20, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Synthetic test response pause timed out");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Synthetic test response pause interrupted");
                }
            }
            return body;
        }
    }

    private HttpEntity<String> withPauseKey(String payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", TEST_KEY);
        headers.set("X-Spec06-Test-Pause", "true");
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(payload, headers);
    }

    private HttpEntity<String> withKey(String payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-Key", TEST_KEY);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(payload, headers);
    }
}

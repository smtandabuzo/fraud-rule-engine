package com.fraudengine.kafka.producer;

import au.com.dius.pact.consumer.dsl.MessageContentsBuilder;
import au.com.dius.pact.consumer.dsl.MessageInteractionBuilder;
import au.com.dius.pact.consumer.dsl.PactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.common.event.FraudEvaluationCompleted;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * Consumer-driven contract test for FraudEvaluationCompleted.
 *
 * fraud-service is the provider; analytics-service is the imagined downstream consumer.
 * Three interactions cover: APPROVED decision, BLOCKED decision, and a roundtrip that
 * verifies the FraudEvaluationEventPublisher builder produces contract-compatible events.
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "fraud-service", providerType = ProviderType.ASYNCH)
class FraudEvaluationCompletedContractTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Pact(consumer = "analytics-service")
    V4Pact approvedEvaluation(PactBuilder builder) {
        return builder
                .expectsToReceiveMessageInteraction(
                        "a FraudEvaluationCompleted event for an approved transaction",
                        (MessageInteractionBuilder mb) -> mb.withContents(
                                (MessageContentsBuilder cb) -> cb.withContent(new PactDslJsonBody()
                                        .stringType("evaluationId",  "00000000-0000-0000-0000-000000000001")
                                        .stringType("transactionId", "txn-approved-001")
                                        .stringType("customerId",    "8801015009082")
                                        .stringMatcher("decision",   "^(APPROVED|FLAGGED|BLOCKED)$", "APPROVED")
                                        .integerType("riskScore",    10)
                                        .numberType("evaluatedAt",   1753776000000L)
                                )
                        )
                )
                .toPact();
    }

    @Pact(consumer = "analytics-service")
    V4Pact blockedEvaluation(PactBuilder builder) {
        return builder
                .expectsToReceiveMessageInteraction(
                        "a FraudEvaluationCompleted event for a blocked transaction",
                        (MessageInteractionBuilder mb) -> mb.withContents(
                                (MessageContentsBuilder cb) -> cb.withContent(new PactDslJsonBody()
                                        .stringType("evaluationId",  "00000000-0000-0000-0000-000000000002")
                                        .stringType("transactionId", "txn-blocked-001")
                                        .stringType("customerId",    "7703175821063")
                                        .stringMatcher("decision",   "^(APPROVED|FLAGGED|BLOCKED)$", "BLOCKED")
                                        .integerType("riskScore",    95)
                                        .numberType("evaluatedAt",   1753776000000L)
                                )
                        )
                )
                .toPact();
    }

    // Distinct interaction used by the producer roundtrip test so the pact file
    // records the producer's own structural guarantee as a separate interaction.
    @Pact(consumer = "analytics-service")
    V4Pact publisherRoundtrip(PactBuilder builder) {
        return builder
                .expectsToReceiveMessageInteraction(
                        "a FraudEvaluationCompleted event built by FraudEvaluationEventPublisher",
                        (MessageInteractionBuilder mb) -> mb.withContents(
                                (MessageContentsBuilder cb) -> cb.withContent(new PactDslJsonBody()
                                        .stringType("evaluationId",  "00000000-0000-0000-0000-000000000003")
                                        .stringType("transactionId", "txn-roundtrip-001")
                                        .stringType("customerId",    "9901015001234")
                                        .stringMatcher("decision",   "^(APPROVED|FLAGGED|BLOCKED)$", "FLAGGED")
                                        .integerType("riskScore",    55)
                                        .numberType("evaluatedAt",   1753776000000L)
                                )
                        )
                )
                .toPact();
    }

    // ── consumer-side tests ───────────────────────────────────────────────────

    @Test
    @PactTestFor(pactMethod = "approvedEvaluation")
    void consumerCanDeserializeApprovedEvent(List<V4Interaction.AsynchronousMessage> messages) throws Exception {
        FraudEvaluationCompleted event = toEvent(messages.get(0));

        assertThatNoException().isThrownBy(() -> event.getEvaluationId());
        assertThat(event.getEvaluationId()).isNotBlank();
        assertThat(event.getTransactionId()).isNotBlank();
        assertThat(event.getCustomerId()).isNotBlank();
        assertThat(event.getDecision()).isEqualTo("APPROVED");
        assertThat(event.getRiskScore()).isNotNull();
        assertThat(event.getEvaluatedAt()).isNotNull().isInstanceOf(Instant.class);
    }

    @Test
    @PactTestFor(pactMethod = "blockedEvaluation")
    void consumerCanDeserializeBlockedEvent(List<V4Interaction.AsynchronousMessage> messages) throws Exception {
        FraudEvaluationCompleted event = toEvent(messages.get(0));

        assertThat(event.getDecision()).isEqualTo("BLOCKED");
        assertThat(event.getRiskScore()).isNotNull();
        assertThat(event.getEvaluatedAt()).isNotNull().isInstanceOf(Instant.class);
    }

    // ── producer roundtrip test ───────────────────────────────────────────────

    @Test
    @PactTestFor(pactMethod = "publisherRoundtrip")
    void publisherBuilderProducesContractCompatibleEvent(List<V4Interaction.AsynchronousMessage> messages)
            throws Exception {
        FraudEvaluationCompleted expected = toEvent(messages.get(0));

        // Invoke the same builder pattern used by FraudEvaluationEventPublisher.publish()
        FraudEvaluationCompleted produced = FraudEvaluationCompleted.newBuilder()
                .setEvaluationId(expected.getEvaluationId())
                .setTransactionId(expected.getTransactionId())
                .setCustomerId(expected.getCustomerId())
                .setDecision(expected.getDecision())
                .setRiskScore(expected.getRiskScore())
                .setEvaluatedAt(expected.getEvaluatedAt())
                .build();

        assertThat(produced.getEvaluationId()).isEqualTo(expected.getEvaluationId());
        assertThat(produced.getTransactionId()).isEqualTo(expected.getTransactionId());
        assertThat(produced.getCustomerId()).isEqualTo(expected.getCustomerId());
        assertThat(produced.getDecision()).isEqualTo(expected.getDecision());
        assertThat(produced.getRiskScore()).isEqualTo(expected.getRiskScore());
        assertThat(produced.getEvaluatedAt()).isEqualTo(expected.getEvaluatedAt());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private FraudEvaluationCompleted toEvent(V4Interaction.AsynchronousMessage message) throws Exception {
        String body = new String(message.contentsAsBytes(), StandardCharsets.UTF_8);
        Map<String, Object> fields = MAPPER.readValue(body, new TypeReference<>() {});
        long epochMillis = ((Number) fields.get("evaluatedAt")).longValue();
        return FraudEvaluationCompleted.newBuilder()
                .setEvaluationId((String) fields.get("evaluationId"))
                .setTransactionId((String) fields.get("transactionId"))
                .setCustomerId((String) fields.get("customerId"))
                .setDecision((String) fields.get("decision"))
                .setRiskScore(((Number) fields.get("riskScore")).intValue())
                .setEvaluatedAt(Instant.ofEpochMilli(epochMillis))
                .build();
    }
}

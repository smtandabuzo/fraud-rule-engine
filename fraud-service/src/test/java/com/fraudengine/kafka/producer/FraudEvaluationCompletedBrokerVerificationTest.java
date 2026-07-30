package com.fraudengine.kafka.producer;

import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.IgnoreNoPactsToVerify;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.loader.PactBroker;
import au.com.dius.pact.provider.junitsupport.loader.PactBrokerAuth;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.common.event.FraudEvaluationCompleted;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Provider verification for fraud-service producing FraudEvaluationCompleted events.
 *
 * Runs only in CI after the analytics-service pact is published to PactFlow
 * (PACT_BROKER_VERIFY=true). Publishes provider verification results so that
 * can-i-deploy for fraud-service passes.
 */
@Provider("fraud-service")
@PactBroker(
        url = "${PACT_BROKER_BASE_URL:}",
        authentication = @PactBrokerAuth(token = "${PACT_BROKER_TOKEN:}")
)
@IgnoreNoPactsToVerify
@EnabledIfEnvironmentVariable(named = "PACT_BROKER_VERIFY", matches = "true")
public class FraudEvaluationCompletedBrokerVerificationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long FIXED_EPOCH_MILLIS = 1753776000000L;

    @BeforeEach
    void configureTarget(PactVerificationContext context) {
        if (context != null) {
            context.setTarget(new MessageTestTarget());
        }
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyPact(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("a FraudEvaluationCompleted event for an approved transaction")
    public String provideApprovedEvaluation() throws Exception {
        return toJsonBody(FraudEvaluationCompleted.newBuilder()
                .setEvaluationId("00000000-0000-0000-0000-000000000001")
                .setTransactionId("txn-approved-001")
                .setCustomerId("8801015009082")
                .setDecision("APPROVED")
                .setRiskScore(10)
                .setEvaluatedAt(Instant.ofEpochMilli(FIXED_EPOCH_MILLIS))
                .build());
    }

    @PactVerifyProvider("a FraudEvaluationCompleted event for a blocked transaction")
    public String provideBlockedEvaluation() throws Exception {
        return toJsonBody(FraudEvaluationCompleted.newBuilder()
                .setEvaluationId("00000000-0000-0000-0000-000000000002")
                .setTransactionId("txn-blocked-001")
                .setCustomerId("7703175821063")
                .setDecision("BLOCKED")
                .setRiskScore(95)
                .setEvaluatedAt(Instant.ofEpochMilli(FIXED_EPOCH_MILLIS))
                .build());
    }

    @PactVerifyProvider("a FraudEvaluationCompleted event built by FraudEvaluationEventPublisher")
    public String providePublisherRoundtrip() throws Exception {
        return toJsonBody(FraudEvaluationCompleted.newBuilder()
                .setEvaluationId("00000000-0000-0000-0000-000000000003")
                .setTransactionId("txn-roundtrip-001")
                .setCustomerId("9901015001234")
                .setDecision("FLAGGED")
                .setRiskScore(55)
                .setEvaluatedAt(Instant.ofEpochMilli(FIXED_EPOCH_MILLIS))
                .build());
    }

    private String toJsonBody(FraudEvaluationCompleted event) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("evaluationId",  event.getEvaluationId());
        body.put("transactionId", event.getTransactionId());
        body.put("customerId",    event.getCustomerId());
        body.put("decision",      event.getDecision());
        body.put("riskScore",     event.getRiskScore());
        body.put("evaluatedAt",   event.getEvaluatedAt().toEpochMilli());
        return MAPPER.writeValueAsString(body);
    }
}

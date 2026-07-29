package com.fraudengine.transaction;

import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.IgnoreNoPactsToVerify;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.loader.PactBroker;
import au.com.dius.pact.provider.junitsupport.loader.PactBrokerAuth;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.common.event.TransactionReceived;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Runs only in CI after the pact is published to PactFlow (PACT_BROKER_VERIFY=true).
 * Publishes provider verification results when PACT_VERIFIER_PUBLISH_RESULTS=true.
 */
@Provider("transaction-service")
@PactBroker(
        url = "${PACT_BROKER_BASE_URL:}",
        authentication = @PactBrokerAuth(token = "${PACT_BROKER_TOKEN:}")
)
@IgnoreNoPactsToVerify
@EnabledIfEnvironmentVariable(named = "PACT_BROKER_VERIFY", matches = "true")
public class TransactionReceivedBrokerVerificationTest {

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

    @PactVerifyProvider("a TransactionReceived event with an IP address")
    public String provideTransactionWithIpAddress() throws Exception {
        return toJsonBody(
                TransactionReceived.newBuilder()
                        .setTransactionId(UUID.randomUUID().toString())
                        .setExternalRef("POS-20260729-091842")
                        .setCustomerId("8801015009082")
                        .setAccountId("4072882345671")
                        .setMerchantId("SHOPRITE-SANDTON-0042")
                        .setMerchantCategory("5411")
                        .setAmount("250.00")
                        .setCurrency("ZAR")
                        .setCountryCode("ZA")
                        .setIpAddress("196.21.45.123")
                        .setOccurredAt(Instant.ofEpochMilli(FIXED_EPOCH_MILLIS))
                        .build()
        );
    }

    @PactVerifyProvider("a TransactionReceived event with a null IP address")
    public String provideTransactionWithNullIpAddress() throws Exception {
        return toJsonBody(
                TransactionReceived.newBuilder()
                        .setTransactionId(UUID.randomUUID().toString())
                        .setExternalRef("BATCH-20260729-003391")
                        .setCustomerId("7703175821063")
                        .setAccountId("6283748291045")
                        .setMerchantId("WOOLWORTHS-FOOD-0291")
                        .setMerchantCategory("5812")
                        .setAmount("1000.00")
                        .setCurrency("ZAR")
                        .setCountryCode("ZA")
                        .setIpAddress(null)
                        .setOccurredAt(Instant.ofEpochMilli(FIXED_EPOCH_MILLIS))
                        .build()
        );
    }

    private String toJsonBody(TransactionReceived event) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transactionId", event.getTransactionId());
        body.put("externalRef", event.getExternalRef());
        body.put("customerId", event.getCustomerId());
        body.put("accountId", event.getAccountId());
        body.put("merchantId", event.getMerchantId());
        body.put("merchantCategory", event.getMerchantCategory());
        body.put("amount", event.getAmount());
        body.put("currency", event.getCurrency());
        body.put("countryCode", event.getCountryCode());
        body.put("ipAddress", event.getIpAddress());
        body.put("occurredAt", event.getOccurredAt().toEpochMilli());
        return MAPPER.writeValueAsString(body);
    }
}

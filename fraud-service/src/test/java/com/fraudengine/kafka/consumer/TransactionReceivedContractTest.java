package com.fraudengine.kafka.consumer;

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
import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.domain.model.Transaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "transaction-service", providerType = ProviderType.ASYNCH)
class TransactionReceivedContractTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Pact(consumer = "fraud-service")
    V4Pact transactionWithIpAddress(PactBuilder builder) {
        return builder
                .expectsToReceiveMessageInteraction(
                        "a TransactionReceived event with an IP address",
                        (MessageInteractionBuilder mb) -> mb.withContents(
                                (MessageContentsBuilder cb) -> cb.withContent(new PactDslJsonBody()
                                        .stringType("transactionId", "3fa85f64-5717-4562-b3fc-2c963f66afa6")
                                        .stringType("externalRef", "POS-20260729-084521")
                                        .stringType("customerId", "8801015009082")
                                        .stringType("accountId", "4072882345671")
                                        .stringType("merchantId", "SHOPRITE-SANDTON-0042")
                                        .stringType("merchantCategory", "5411")
                                        .stringMatcher("amount", "^[0-9]+(\\.[0-9]+)?$", "250.00")
                                        .stringType("currency", "ZAR")
                                        .stringType("countryCode", "ZA")
                                        .stringType("ipAddress", "196.21.45.123")
                                        .numberType("occurredAt", 1753776000000L)
                                )
                        )
                )
                .toPact();
    }

    @Pact(consumer = "fraud-service")
    V4Pact transactionWithNullIpAddress(PactBuilder builder) {
        return builder
                .expectsToReceiveMessageInteraction(
                        "a TransactionReceived event with a null IP address",
                        (MessageInteractionBuilder mb) -> mb.withContents(
                                (MessageContentsBuilder cb) -> cb.withContent(new PactDslJsonBody()
                                        .stringType("transactionId", "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
                                        .stringType("externalRef", "BATCH-20260729-003391")
                                        .stringType("customerId", "7703175821063")
                                        .stringType("accountId", "6283748291045")
                                        .stringType("merchantId", "WOOLWORTHS-FOOD-0291")
                                        .stringType("merchantCategory", "5812")
                                        .stringMatcher("amount", "^[0-9]+(\\.[0-9]+)?$", "1000.00")
                                        .stringType("currency", "ZAR")
                                        .stringType("countryCode", "ZA")
                                        .nullValue("ipAddress")
                                        .numberType("occurredAt", 1753776000000L)
                                )
                        )
                )
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "transactionWithIpAddress")
    void consumerMapsTransactionWithIpAddress(List<V4Interaction.AsynchronousMessage> messages) throws Exception {
        TransactionReceived event = toTransactionReceived(messages.get(0));

        assertThatNoException().isThrownBy(() -> Transaction.from(event));
        Transaction tx = Transaction.from(event);

        assertThat(tx.transactionId()).isNotBlank();
        assertThat(tx.amount()).isInstanceOf(BigDecimal.class).isPositive();
        assertThat(tx.occurredAt()).isNotNull().isInstanceOf(Instant.class);
        assertThat(tx.ipAddress()).isNotNull();
    }

    @Test
    @PactTestFor(pactMethod = "transactionWithNullIpAddress")
    void consumerHandlesNullIpAddress(List<V4Interaction.AsynchronousMessage> messages) throws Exception {
        TransactionReceived event = toTransactionReceived(messages.get(0));

        assertThatNoException().isThrownBy(() -> Transaction.from(event));
        Transaction tx = Transaction.from(event);

        assertThat(tx.ipAddress()).isNull();
        assertThat(tx.amount()).isPositive();
    }

    private TransactionReceived toTransactionReceived(V4Interaction.AsynchronousMessage message) throws Exception {
        String body = new String(message.contentsAsBytes(), StandardCharsets.UTF_8);
        Map<String, Object> fields = MAPPER.readValue(body, new TypeReference<>() {});
        long epochMillis = ((Number) fields.get("occurredAt")).longValue();
        Object ip = fields.get("ipAddress");
        return TransactionReceived.newBuilder()
                .setTransactionId((String) fields.get("transactionId"))
                .setExternalRef((String) fields.get("externalRef"))
                .setCustomerId((String) fields.get("customerId"))
                .setAccountId((String) fields.get("accountId"))
                .setMerchantId((String) fields.get("merchantId"))
                .setMerchantCategory((String) fields.get("merchantCategory"))
                .setAmount((String) fields.get("amount"))
                .setCurrency((String) fields.get("currency"))
                .setCountryCode((String) fields.get("countryCode"))
                .setIpAddress(ip instanceof String s ? s : null)
                .setOccurredAt(Instant.ofEpochMilli(epochMillis))
                .build();
    }
}

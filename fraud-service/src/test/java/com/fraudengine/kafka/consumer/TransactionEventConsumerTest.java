package com.fraudengine.kafka.consumer;

import com.fraudengine.common.event.TransactionReceived;
import com.fraudengine.domain.service.FraudEvaluationService;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TransactionEventConsumerTest {

    @Mock
    FraudEvaluationService fraudEvaluationService;

    TransactionEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new TransactionEventConsumer(fraudEvaluationService);
    }

    @Test
    void onTransactionReceived_validEvent_delegatesToEvaluationService() {
        consumer.onTransactionReceived(buildEvent("txn-001"), 0, 1L);

        verify(fraudEvaluationService).evaluate(any());
    }

    // TransactionAlreadyProcessedException is caught — the consumer acks the message
    // and does NOT re-throw, so it is never delivered to the DLT.
    @Test
    void onTransactionReceived_duplicateEvent_silentlyAcknowledged() {
        doThrow(new TransactionAlreadyProcessedException("txn-dup-001"))
                .when(fraudEvaluationService).evaluate(any());

        assertThatNoException()
                .isThrownBy(() -> consumer.onTransactionReceived(buildEvent("txn-dup-001"), 0, 2L));
    }

    // A transient RuntimeException propagates to DefaultErrorHandler, which retries 3×
    // with 1 s, 2 s, and 4 s back-off before publishing to transaction.received.DLT.
    @Test
    void onTransactionReceived_transientRuntimeException_propagatesToErrorHandler() {
        doThrow(new RuntimeException("downstream failure"))
                .when(fraudEvaluationService).evaluate(any());

        assertThatThrownBy(() -> consumer.onTransactionReceived(buildEvent("txn-err-001"), 0, 3L))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("downstream failure");
    }

    // IllegalArgumentException is registered as non-retryable in DefaultErrorHandler —
    // it bypasses the retry loop and goes straight to the DLT on the first failure.
    @Test
    void onTransactionReceived_illegalArgumentException_propagatesWithoutBeingSwallowed() {
        doThrow(new IllegalArgumentException("bad payload"))
                .when(fraudEvaluationService).evaluate(any());

        assertThatThrownBy(() -> consumer.onTransactionReceived(buildEvent("txn-bad-001"), 0, 4L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("bad payload");
    }

    private static TransactionReceived buildEvent(String transactionId) {
        return TransactionReceived.newBuilder()
                .setTransactionId(transactionId)
                .setExternalRef("EXT-001")
                .setCustomerId("CUST-001")
                .setAccountId("ACC-001")
                .setMerchantId("MERCH-001")
                .setMerchantCategory("5411")
                .setAmount("1000.00")
                .setCurrency("ZAR")
                .setCountryCode("ZA")
                .setIpAddress(null)
                .setOccurredAt(Instant.parse("2024-01-15T10:00:00Z"))
                .build();
    }
}

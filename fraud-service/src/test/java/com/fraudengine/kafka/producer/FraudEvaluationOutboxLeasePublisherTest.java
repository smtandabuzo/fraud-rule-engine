package com.fraudengine.kafka.producer;

import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FraudEvaluationOutboxLeasePublisherTest {
    private final FraudEvaluationOutboxRepository repository = mock(FraudEvaluationOutboxRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, FraudEvaluationCompleted> kafka = mock(KafkaTemplate.class);
    private final FraudEvaluationOutboxMetrics metrics = mock(FraudEvaluationOutboxMetrics.class);
    private final TransactionTemplate transactions = new TransactionTemplate() {
        @Override
        public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> callback) {
            return callback.doInTransaction(mock(TransactionStatus.class));
        }
        @Override
        public void executeWithoutResult(Consumer<TransactionStatus> action) {
            action.accept(mock(TransactionStatus.class));
        }
    };

    private FraudEvaluationOutboxLeasePublisher publisher() {
        var publisher = new FraudEvaluationOutboxLeasePublisher(repository, kafka, transactions, metrics);
        ReflectionTestUtils.setField(publisher, "batchSize", 10);
        ReflectionTestUtils.setField(publisher, "ackTimeoutSeconds", 1);
        ReflectionTestUtils.setField(publisher, "maxAttempts", 2);
        ReflectionTestUtils.setField(publisher, "leaseSeconds", 180);
        return publisher;
    }

    private FraudEvaluationOutboxEntity row() {
        Instant now = Instant.now();
        return new FraudEvaluationOutboxEntity(UUID.randomUUID(), UUID.randomUUID(),
                "synthetic-lease-txn", "synthetic-customer", "APPROVED", 12, now, now);
    }


    @Test
    void rejectsLeaseShorterThanMaximumSequentialBatchAckBudgetBeforeClaiming() {
        var publisher = publisher();
        ReflectionTestUtils.setField(publisher, "leaseSeconds", 15);
        org.assertj.core.api.Assertions.assertThatThrownBy(publisher::publishDue)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("required=40");
        verifyNoInteractions(repository, kafka);
    }

    @Test
    void acknowledgedClaimFinalizesWithSameTokenAndClearsLease() {
        var row = row();
        when(repository.lockDue(any(Instant.class), eq(10))).thenReturn(List.of(row));
        when(repository.lockById(row.getId())).thenReturn(Optional.of(row));
        when(kafka.send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq(row.getTransactionId()),
                any(FraudEvaluationCompleted.class))).thenReturn(CompletableFuture.completedFuture(null));

        publisher().publishDue();

        assertThat(row.getStatus()).isEqualTo("PUBLISHED");
        assertThat(row.getClaimToken()).isNull();
        assertThat(row.getLeaseExpiresAt()).isNull();
        verify(metrics).acknowledged();
        verify(metrics).published();
        verify(metrics, never()).failed();
    }

    @Test
    void staleTokenCannotFinalizeReclaimedRow() {
        var row = row();
        when(repository.lockDue(any(Instant.class), eq(10))).thenReturn(List.of(row));
        when(repository.lockById(row.getId())).thenAnswer(invocation -> {
            ReflectionTestUtils.setField(row, "claimToken", UUID.randomUUID());
            return Optional.of(row);
        });
        when(kafka.send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq(row.getTransactionId()),
                any(FraudEvaluationCompleted.class))).thenReturn(CompletableFuture.completedFuture(null));

        publisher().publishDue();

        assertThat(row.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(row.getPublishedAt()).isNull();
        verify(metrics).acknowledged();
        verify(metrics, never()).published();
    }

    @Test
    void failedSendReturnsClaimToPendingAndSchedulesRetry() {
        var row = row();
        when(repository.lockDue(any(Instant.class), eq(10))).thenReturn(List.of(row));
        when(repository.lockById(row.getId())).thenReturn(Optional.of(row));
        var failed = new CompletableFuture<org.springframework.kafka.support.SendResult<String, FraudEvaluationCompleted>>();
        failed.completeExceptionally(new IllegalStateException("synthetic broker failure"));
        when(kafka.send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq(row.getTransactionId()),
                any(FraudEvaluationCompleted.class))).thenReturn(failed);

        publisher().publishDue();

        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getClaimToken()).isNull();
        assertThat(row.getNextAttemptAt()).isAfter(Instant.now());
        verify(metrics).failed();
        verify(metrics, never()).published();
    }
}

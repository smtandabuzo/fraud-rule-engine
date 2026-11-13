package com.fraudengine.kafka.producer;

import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FraudEvaluationOutboxWorkerTest {
    @Test
    void acknowledgedEventIsMarkedPublished() {
        var repository = mock(FraudEvaluationOutboxRepository.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, FraudEvaluationCompleted> kafka = mock(KafkaTemplate.class);
        var transactions = new TransactionTemplate() {
            @Override
            public void executeWithoutResult(java.util.function.Consumer<org.springframework.transaction.TransactionStatus> action) {
                action.accept(mock(org.springframework.transaction.TransactionStatus.class));
            }
        };
        var worker = new FraudEvaluationOutboxWorker(repository, kafka, transactions, mock(FraudEvaluationOutboxMetrics.class));
        ReflectionTestUtils.setField(worker, "batchSize", 10);
        ReflectionTestUtils.setField(worker, "ackTimeoutSeconds", 1);
        var at = Instant.parse("2026-11-13T08:00:00Z");
        var row = new FraudEvaluationOutboxEntity(UUID.randomUUID(), UUID.randomUUID(),
                "synthetic-txn", "synthetic-customer", "APPROVED", 10, at, at);
        when(repository.lockDue(any(Instant.class), eq(10))).thenReturn(List.of(row));
        when(kafka.send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq("synthetic-txn"),
                any(FraudEvaluationCompleted.class))).thenReturn(CompletableFuture.completedFuture(null));

        worker.publishDue();

        assertThat(row.getStatus()).isEqualTo("PUBLISHED");
        verify(kafka).send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq("synthetic-txn"),
                argThat(event -> event.getEvaluationId().toString().equals(row.getEvaluationId().toString())
                        && event.getTransactionId().toString().equals(row.getTransactionId())
                        && event.getRiskScore() == row.getRiskScore()));
    }
    @Test
    void failedKafkaAcknowledgementRetainsPendingRowForRetry() {
        var repository = mock(FraudEvaluationOutboxRepository.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, FraudEvaluationCompleted> kafka = mock(KafkaTemplate.class);
        var transactions = new TransactionTemplate() {
            @Override
            public void executeWithoutResult(java.util.function.Consumer<org.springframework.transaction.TransactionStatus> action) {
                action.accept(mock(org.springframework.transaction.TransactionStatus.class));
            }
        };
        var worker = new FraudEvaluationOutboxWorker(repository, kafka, transactions, mock(FraudEvaluationOutboxMetrics.class));
        ReflectionTestUtils.setField(worker, "batchSize", 10);
        ReflectionTestUtils.setField(worker, "ackTimeoutSeconds", 1);
        var at = Instant.parse("2026-11-13T08:00:00Z");
        var row = new FraudEvaluationOutboxEntity(UUID.randomUUID(), UUID.randomUUID(),
                "synthetic-retry-txn", "synthetic-customer", "FLAGGED", 60, at, at);
        when(repository.lockDue(any(Instant.class), eq(10))).thenReturn(List.of(row));
        var failure = new CompletableFuture<org.springframework.kafka.support.SendResult<String, FraudEvaluationCompleted>>();
        failure.completeExceptionally(new IllegalStateException("synthetic broker outage"));
        when(kafka.send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq("synthetic-retry-txn"),
                any(FraudEvaluationCompleted.class))).thenReturn(failure);

        worker.publishDue();

        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getPublishedAt()).isNull();
        assertThat(row.getNextAttemptAt()).isAfter(Instant.now());
    }

    @Test
    void pendingEventPublishesAfterBrokerRecovers() {
        var repository = mock(FraudEvaluationOutboxRepository.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, FraudEvaluationCompleted> kafka = mock(KafkaTemplate.class);
        var transactions = new TransactionTemplate() {
            @Override
            public void executeWithoutResult(java.util.function.Consumer<org.springframework.transaction.TransactionStatus> action) {
                action.accept(mock(org.springframework.transaction.TransactionStatus.class));
            }
        };
        var worker = new FraudEvaluationOutboxWorker(repository, kafka, transactions, mock(FraudEvaluationOutboxMetrics.class));
        ReflectionTestUtils.setField(worker, "batchSize", 10);
        ReflectionTestUtils.setField(worker, "ackTimeoutSeconds", 1);
        var at = Instant.parse("2026-11-13T08:00:00Z");
        var row = new FraudEvaluationOutboxEntity(UUID.randomUUID(), UUID.randomUUID(),
                "synthetic-recovery-txn", "synthetic-customer", "APPROVED", 10, at, at);
        when(repository.lockDue(any(Instant.class), eq(10))).thenReturn(List.of(row));
        var failure = new CompletableFuture<org.springframework.kafka.support.SendResult<String, FraudEvaluationCompleted>>();
        failure.completeExceptionally(new IllegalStateException("synthetic broker outage"));
        when(kafka.send(eq(Topics.FRAUD_EVALUATION_COMPLETED), eq("synthetic-recovery-txn"),
                any(FraudEvaluationCompleted.class)))
                .thenReturn(failure, CompletableFuture.completedFuture(null));

        worker.publishDue();
        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAttempts()).isEqualTo(1);

        // Simulate the repository returning this row once its persisted retry time is due.
        worker.publishDue();

        assertThat(row.getStatus()).isEqualTo("PUBLISHED");
        assertThat(row.getPublishedAt()).isNotNull();
        assertThat(row.getAttempts()).isEqualTo(1);
        verify(kafka, times(2)).send(eq(Topics.FRAUD_EVALUATION_COMPLETED),
                eq("synthetic-recovery-txn"), any(FraudEvaluationCompleted.class));
    }

}

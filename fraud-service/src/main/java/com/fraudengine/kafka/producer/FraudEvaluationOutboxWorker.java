package com.fraudengine.kafka.producer;

import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Publishes committed business outcomes, never generated placeholder events.
 * A PostgreSQL row lock prevents simultaneous claims. Kafka acknowledgement is
 * obtained before marking a row published; a crash can cause at-least-once replay.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "fraud.outbox", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnProperty(prefix = "fraud.outbox", name = "lease-enabled", havingValue = "false", matchIfMissing = true)
@RequiredArgsConstructor
public class FraudEvaluationOutboxWorker {
    private final FraudEvaluationOutboxRepository repository;
    private final KafkaTemplate<String, FraudEvaluationCompleted> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;
    private final FraudEvaluationOutboxMetrics metrics;

    @Value("${fraud.outbox.batch-size:10}")
    private int batchSize;

    @Value("${fraud.outbox.ack-timeout-seconds:10}")
    private int ackTimeoutSeconds;

    @Value("${fraud.outbox.max-attempts:20}")
    private int maxAttempts = 20;

    @Scheduled(fixedDelayString = "${fraud.outbox.poll-ms:1000}")
    public void publishDue() {
        // Each batch is bounded. The database lock is held through broker acknowledgement,
        // and is automatically released on rollback or process termination.
        transactionTemplate.executeWithoutResult(status -> {
            for (FraudEvaluationOutboxEntity row : repository.lockDue(Instant.now(), Math.max(1, Math.min(batchSize, 100)))) {
                try {
                    FraudEvaluationCompleted event = FraudEvaluationCompleted.newBuilder()
                            .setEvaluationId(row.getEvaluationId().toString())
                            .setTransactionId(row.getTransactionId())
                            .setCustomerId(row.getCustomerId())
                            .setDecision(row.getDecision())
                            .setRiskScore(row.getRiskScore())
                            .setEvaluatedAt(row.getEvaluatedAt())
                            .build();
                    kafkaTemplate.send(Topics.FRAUD_EVALUATION_COMPLETED, row.getTransactionId(), event)
                            .get(Math.max(1, ackTimeoutSeconds), TimeUnit.SECONDS);
                    row.markPublished(Instant.now());
                    metrics.acknowledged();
                    if (TransactionSynchronizationManager.isSynchronizationActive()) {
                        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                metrics.published();
                            }
                        });
                    } else {
                        // Unit-test transaction stubs have no Spring synchronization.
                        metrics.published();
                    }
                } catch (Exception ex) {
                    int attempt = row.getAttempts() + 1;
                    long capSeconds = Math.min(300L, 1L << Math.min(attempt, 8));
                    long jitterMs = ThreadLocalRandom.current().nextLong(250, 1000);
                    metrics.failed();
                    if (attempt >= Math.max(1, maxAttempts)) {
                        row.markDeadLetter(ex.getClass().getSimpleName());
                        if (TransactionSynchronizationManager.isSynchronizationActive()) {
                            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                                @Override
                                public void afterCommit() {
                                    metrics.exhausted();
                                }
                            });
                        } else {
                            metrics.exhausted();
                        }
                    } else {
                        row.scheduleRetry(Instant.now().plusMillis(capSeconds * 1000 + jitterMs),
                                ex.getClass().getSimpleName());
                    }
                    log.warn("Outbox publication deferred evaluationId={} attempt={}", row.getEvaluationId(), attempt);
                    if (ex instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        });
    }
}

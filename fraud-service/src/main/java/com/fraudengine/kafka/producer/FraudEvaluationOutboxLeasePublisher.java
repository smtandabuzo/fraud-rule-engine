package com.fraudengine.kafka.producer;

import com.fraudengine.common.event.FraudEvaluationCompleted;
import com.fraudengine.common.kafka.Topics;
import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import com.fraudengine.persistence.repository.FraudEvaluationOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Opt-in short-transaction outbox publisher. Keep disabled until lease crash tests,
 * schema migration and operational review are complete.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnExpression("${fraud.outbox.lease-enabled:false} && ${fraud.outbox.enabled:true}")
public class FraudEvaluationOutboxLeasePublisher {
    private final FraudEvaluationOutboxRepository repository;
    private final KafkaTemplate<String, FraudEvaluationCompleted> kafka;
    private final TransactionTemplate transactions;
    private final FraudEvaluationOutboxMetrics metrics;

    @Value("${fraud.outbox.batch-size:10}")
    private int batchSize;
    @Value("${fraud.outbox.ack-timeout-seconds:10}")
    private int ackTimeoutSeconds;
    @Value("${fraud.outbox.max-attempts:20}")
    private int maxAttempts;
    @Value("${fraud.outbox.lease-seconds:180}")
    private int leaseSeconds;

    record Claimed(UUID id, UUID token, UUID evaluationId, String transactionId,
                   String customerId, String decision, int riskScore, Instant evaluatedAt) {
        static Claimed from(FraudEvaluationOutboxEntity row, UUID token) {
            return new Claimed(row.getId(), token, row.getEvaluationId(), row.getTransactionId(),
                    row.getCustomerId(), row.getDecision(), row.getRiskScore(), row.getEvaluatedAt());
        }
    }

    @Scheduled(fixedDelayString = "${fraud.outbox.poll-ms:1000}")
    public void publishDue() {
        int effectiveBatchSize = Math.max(1, Math.min(batchSize, 100));
        long requiredLeaseSeconds = (long) effectiveBatchSize * Math.max(1, ackTimeoutSeconds) + 30L;
        if (leaseSeconds < requiredLeaseSeconds) {
            throw new IllegalStateException("Outbox lease-seconds must be >= batch-size * ack-timeout-seconds + 30; required="
                    + requiredLeaseSeconds + ", configured=" + leaseSeconds);
        }
        List<Claimed> claims = transactions.execute(status -> {
            List<FraudEvaluationOutboxEntity> rows = repository.lockDue(Instant.now(),
                    effectiveBatchSize);
            return rows.stream().map(row -> {
                UUID token = UUID.randomUUID();
                row.claim(token, Instant.now().plusSeconds(leaseSeconds));
                return Claimed.from(row, token);
            }).toList();
        });
        if (claims == null) return;
        for (Claimed claim : claims) {
            try {
                FraudEvaluationCompleted event = FraudEvaluationCompleted.newBuilder()
                        .setEvaluationId(claim.evaluationId().toString())
                        .setTransactionId(claim.transactionId())
                        .setCustomerId(claim.customerId())
                        .setDecision(claim.decision())
                        .setRiskScore(claim.riskScore())
                        .setEvaluatedAt(claim.evaluatedAt())
                        .build();
                kafka.send(Topics.FRAUD_EVALUATION_COMPLETED, claim.transactionId(), event)
                        .get(Math.max(1, ackTimeoutSeconds), TimeUnit.SECONDS);
                metrics.acknowledged();
                transactions.executeWithoutResult(status -> {
                    FraudEvaluationOutboxEntity row = repository.lockById(claim.id()).orElse(null);
                    if (row == null || !"IN_FLIGHT".equals(row.getStatus())
                            || !claim.token().equals(row.getClaimToken())) return;
                    row.markPublished(Instant.now());
                    afterCommit(metrics::published);
                });
            } catch (Exception error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                transactions.executeWithoutResult(status -> {
                    FraudEvaluationOutboxEntity row = repository.lockById(claim.id()).orElse(null);
                    if (row == null || !"IN_FLIGHT".equals(row.getStatus())
                            || !claim.token().equals(row.getClaimToken())) return;
                    int attempt = row.getAttempts() + 1;
                    metrics.failed();
                    if (attempt >= Math.max(1, maxAttempts)) {
                        row.markDeadLetter(error.getClass().getSimpleName());
                        afterCommit(metrics::exhausted);
                    } else {
                        long seconds = Math.min(300L, 1L << Math.min(attempt, 8));
                        row.scheduleRetry(Instant.now().plusMillis(seconds * 1000
                                + ThreadLocalRandom.current().nextLong(250, 1000)),
                                error.getClass().getSimpleName());
                    }
                });
                if (error instanceof InterruptedException) break;
            }
        }
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { action.run(); }
            });
        } else {
            action.run();
        }
    }
}

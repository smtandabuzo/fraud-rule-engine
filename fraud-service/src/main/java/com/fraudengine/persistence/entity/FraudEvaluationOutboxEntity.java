package com.fraudengine.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Durable publication intent. Created in the same transaction as a fraud evaluation.
 * This entity intentionally contains only fields required by the existing Avro event.
 */
@Getter
@Entity
@Table(name = "fraud_evaluation_outbox",
        uniqueConstraints = @UniqueConstraint(name = "uk_fraud_outbox_evaluation", columnNames = "evaluation_id"),
        indexes = @Index(name = "idx_fraud_outbox_due", columnList = "status,next_attempt_at"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FraudEvaluationOutboxEntity {

    @Id
    @Column(nullable = false, updatable = false, columnDefinition = "uuid")
    private UUID id;

    @Column(name = "evaluation_id", nullable = false, updatable = false, columnDefinition = "uuid")
    private UUID evaluationId;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private String transactionId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private String customerId;

    @Column(nullable = false, updatable = false, length = 20)
    private String decision;

    @Column(name = "risk_score", nullable = false, updatable = false)
    private int riskScore;

    @Column(name = "evaluated_at", nullable = false, updatable = false)
    private Instant evaluatedAt;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "claim_token", columnDefinition = "uuid")
    private UUID claimToken;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    public void claim(UUID token, Instant expiresAt) {
        if (!"PENDING".equals(status) && !("IN_FLIGHT".equals(status) && leaseExpiresAt != null && !leaseExpiresAt.isAfter(Instant.now()))) {
            throw new IllegalStateException("Only pending or expired claims can be leased");
        }
        this.status = "IN_FLIGHT";
        this.claimToken = token;
        this.leaseExpiresAt = expiresAt;
    }

    public void clearClaim() {
        this.claimToken = null;
        this.leaseExpiresAt = null;
    }

    public void markPublished(Instant at) {
        this.status = "PUBLISHED";
        clearClaim();
        this.publishedAt = at;
        this.lastError = null;
    }

    public void markDeadLetter(String error) {
        this.attempts++;
        this.status = "DEAD_LETTER";
        clearClaim();
        this.lastError = error == null ? "Publication exhausted" : error.substring(0, Math.min(error.length(), 500));
    }

    public void scheduleRetry(Instant at, String error) {
        this.attempts++;
        this.status = "PENDING";
        clearClaim();
        this.nextAttemptAt = at;
        this.lastError = error == null ? "Publication failed" : error.substring(0, Math.min(error.length(), 500));
    }

    public FraudEvaluationOutboxEntity(UUID id, UUID evaluationId, String transactionId,
                                       String customerId, String decision, int riskScore,
                                       Instant evaluatedAt, Instant createdAt) {
        this.id = id;
        this.evaluationId = evaluationId;
        this.transactionId = transactionId;
        this.customerId = customerId;
        this.decision = decision;
        this.riskScore = riskScore;
        this.evaluatedAt = evaluatedAt;
        this.status = "PENDING";
        this.attempts = 0;
        this.nextAttemptAt = createdAt;
        this.createdAt = createdAt;
    }
}

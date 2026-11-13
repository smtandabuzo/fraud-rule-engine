package com.fraudengine.persistence.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FraudEvaluationOutboxEntityTest {

    @Test
    void newOutboxRowIsPendingAndImmediatelyDue() {
        Instant createdAt = Instant.parse("2026-11-13T08:00:00Z");
        FraudEvaluationOutboxEntity row = newRow(createdAt);

        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAttempts()).isZero();
        assertThat(row.getNextAttemptAt()).isEqualTo(createdAt);
        assertThat(row.getPublishedAt()).isNull();
    }

    @Test
    void failedPublicationIncrementsAttemptsAndStoresNextRetry() {
        Instant createdAt = Instant.parse("2026-11-13T08:00:00Z");
        Instant retryAt = createdAt.plusSeconds(5);
        FraudEvaluationOutboxEntity row = newRow(createdAt);

        row.scheduleRetry(retryAt, "TimeoutException");

        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getNextAttemptAt()).isEqualTo(retryAt);
        assertThat(row.getLastError()).isEqualTo("TimeoutException");
    }

    @Test
    void acknowledgedPublicationMarksRowPublished() {
        Instant createdAt = Instant.parse("2026-11-13T08:00:00Z");
        Instant publishedAt = createdAt.plusSeconds(2);
        FraudEvaluationOutboxEntity row = newRow(createdAt);
        row.scheduleRetry(createdAt.plusSeconds(1), "TimeoutException");

        row.markPublished(publishedAt);

        assertThat(row.getStatus()).isEqualTo("PUBLISHED");
        assertThat(row.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(row.getLastError()).isNull();
    }

    private static FraudEvaluationOutboxEntity newRow(Instant createdAt) {
        return new FraudEvaluationOutboxEntity(
                UUID.randomUUID(), UUID.randomUUID(), "txn-001", "customer-001",
                "APPROVED", 10, createdAt, createdAt);
    }
}

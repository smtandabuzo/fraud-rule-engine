package com.fraudengine.kafka.producer;

import com.fraudengine.persistence.entity.FraudEvaluationOutboxEntity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FraudEvaluationOutboxLeaseStateTest {
    private FraudEvaluationOutboxEntity row() {
        Instant now = Instant.now();
        return new FraudEvaluationOutboxEntity(UUID.randomUUID(), UUID.randomUUID(),
                "synthetic-lease", "synthetic-customer", "APPROVED", 10, now, now);
    }

    @Test
    void claimSetsDurableInFlightTokenAndExpiry() {
        var row = row();
        UUID token = UUID.randomUUID();
        Instant expiry = Instant.now().plusSeconds(30);
        row.claim(token, expiry);
        assertThat(row.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(row.getClaimToken()).isEqualTo(token);
        assertThat(row.getLeaseExpiresAt()).isEqualTo(expiry);
        assertThatThrownBy(() -> row.claim(UUID.randomUUID(), expiry.plusSeconds(30)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(row.getClaimToken()).isEqualTo(token);
    }

    @Test
    void expiredLeaseCanBeReclaimedWithNewToken() {
        var row = row();
        UUID original = UUID.randomUUID();
        UUID replacement = UUID.randomUUID();
        row.claim(original, Instant.now().minusSeconds(1));
        row.claim(replacement, Instant.now().plusSeconds(30));
        assertThat(row.getClaimToken()).isEqualTo(replacement);
    }

    @Test
    void completedAndDeadLetterRowsClearClaimMetadata() {
        var published = row();
        published.claim(UUID.randomUUID(), Instant.now().plusSeconds(30));
        published.markPublished(Instant.now());
        assertThat(published.getStatus()).isEqualTo("PUBLISHED");
        assertThat(published.getClaimToken()).isNull();
        assertThat(published.getLeaseExpiresAt()).isNull();
        assertThatThrownBy(() -> published.claim(UUID.randomUUID(), Instant.now().plusSeconds(30)))
                .isInstanceOf(IllegalStateException.class);

        var deadLetter = row();
        deadLetter.claim(UUID.randomUUID(), Instant.now().plusSeconds(30));
        deadLetter.markDeadLetter("synthetic");
        assertThat(deadLetter.getStatus()).isEqualTo("DEAD_LETTER");
        assertThat(deadLetter.getClaimToken()).isNull();
        assertThat(deadLetter.getLeaseExpiresAt()).isNull();
    }
}

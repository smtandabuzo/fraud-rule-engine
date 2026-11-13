package com.fraudengine.authorization;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;

class AuthorizationReplayEntityTest {
    @Test
    void retainsImmutableResponseSnapshotFields() {
        var now = Instant.parse("2026-11-13T00:00:00Z");
        var entity = new AuthorizationReplayEntity("ATM00001:123456:ABC123456789",
                "a".repeat(64), "b".repeat(64), "51", now);
        assertThat(entity.getReplayKey()).isEqualTo("ATM00001:123456:ABC123456789");
        assertThat(entity.getRequestFingerprint()).hasSize(64);
        assertThat(entity.getContextFingerprint()).hasSize(64);
        assertThat(entity.getResponseCode()).isEqualTo("51");
        assertThat(entity.getCreatedAt()).isEqualTo(now);
    }
}

package com.fraudengine.authorization;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthorizationReplayIdentityTest {
    private static IsoAuthorizationRequest request(String amount) {
        return new IsoAuthorizationRequest("0100", "010000", amount,
                "123456", "ABC123456789", "ATM00001", "710");
    }

    @Test
    void identicalRequestsHaveSameKeyAndFingerprint() {
        var first = request("000000012500");
        var replay = request("000000012500");
        assertThat(AuthorizationReplayIdentity.key(first)).isEqualTo(AuthorizationReplayIdentity.key(replay));
        assertThat(AuthorizationReplayIdentity.fingerprint(first))
                .isEqualTo(AuthorizationReplayIdentity.fingerprint(replay))
                .matches("[0-9a-f]{64}");
        AuthorizationReplayIdentity.requireSameRequest(first, replay);
    }

    @Test
    void sameKeyWithDifferentAmountIsRejected() {
        var first = request("000000012500");
        var changed = request("000000015000");
        assertThat(AuthorizationReplayIdentity.key(first)).isEqualTo(AuthorizationReplayIdentity.key(changed));
        assertThat(AuthorizationReplayIdentity.fingerprint(first))
                .isNotEqualTo(AuthorizationReplayIdentity.fingerprint(changed));
        assertThatThrownBy(() -> AuthorizationReplayIdentity.requireSameRequest(first, changed))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void differentReplayKeyIsRejected() {
        var first = request("000000012500");
        var second = new IsoAuthorizationRequest("0100", "010000", "000000012500",
                "654321", "ABC123456789", "ATM00001", "710");
        assertThatThrownBy(() -> AuthorizationReplayIdentity.requireSameRequest(first, second))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

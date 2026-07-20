package com.fraudengine.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class FraudDecisionTest {

    @ParameterizedTest(name = "score={0} → {1}")
    @CsvSource({
            "0,  APPROVED",
            "29, APPROVED",
            "30, FLAGGED",
            "69, FLAGGED",
            "70, BLOCKED",
            "100,BLOCKED"
    })
    void fromScore_returnsCorrectDecision(int score, String expectedName) {
        FraudDecision decision = FraudDecision.fromScore(score, "reason");
        assertThat(decision.decisionName()).isEqualTo(expectedName);
        assertThat(decision.score()).isEqualTo(score);
        assertThat(decision.reason()).isEqualTo("reason");
    }

    @Test
    void fromScore_approved_isApprovedInstance() {
        assertThat(FraudDecision.fromScore(15, "ok")).isInstanceOf(FraudDecision.Approved.class);
    }

    @Test
    void fromScore_flagged_isFlaggedInstance() {
        assertThat(FraudDecision.fromScore(50, "suspicious")).isInstanceOf(FraudDecision.Flagged.class);
    }

    @Test
    void fromScore_blocked_isBlockedInstance() {
        assertThat(FraudDecision.fromScore(80, "fraud")).isInstanceOf(FraudDecision.Blocked.class);
    }
}

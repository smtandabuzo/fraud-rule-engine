package com.fraudengine.domain.model;

public sealed interface FraudDecision permits FraudDecision.Approved, FraudDecision.Flagged, FraudDecision.Blocked {

    int score();
    String reason();

    record Approved(int score, String reason) implements FraudDecision {}
    record Flagged(int score, String reason)  implements FraudDecision {}
    record Blocked(int score, String reason)  implements FraudDecision {}

    static FraudDecision fromScore(int score, String reason) {
        if (score < 30) return new Approved(score, reason);
        if (score < 70) return new Flagged(score, reason);
        return new Blocked(score, reason);
    }

    default String decisionName() {
        return switch (this) {
            case Approved ignored -> "APPROVED";
            case Flagged  ignored -> "FLAGGED";
            case Blocked  ignored -> "BLOCKED";
        };
    }
}

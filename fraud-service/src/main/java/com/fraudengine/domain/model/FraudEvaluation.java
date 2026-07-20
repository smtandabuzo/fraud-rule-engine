package com.fraudengine.domain.model;

import java.time.Instant;
import java.util.List;

public record FraudEvaluation(
        String evaluationId,
        Transaction transaction,
        List<RuleResult> ruleResults,
        int riskScore,
        FraudDecision decision,
        Instant evaluatedAt
) {}

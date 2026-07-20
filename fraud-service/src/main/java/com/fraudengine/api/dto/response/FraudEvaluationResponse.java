package com.fraudengine.api.dto.response;

import java.time.Instant;
import java.util.List;

public record FraudEvaluationResponse(
        String evaluationId,
        String transactionId,
        String customerId,
        String decision,
        int riskScore,
        Instant evaluatedAt,
        List<RuleResultResponse> ruleResults
) {}

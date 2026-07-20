package com.fraudengine.common.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record FraudEvaluationCompleted(
        String evaluationId,
        String transactionId,
        String customerId,
        String decision,
        int riskScore,
        Instant evaluatedAt
) {}

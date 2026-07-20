package com.fraudengine.api.dto.response;

public record EvaluationStatsResponse(
        long totalEvaluations,
        long approved,
        long flagged,
        long blocked,
        double averageRiskScore
) {}

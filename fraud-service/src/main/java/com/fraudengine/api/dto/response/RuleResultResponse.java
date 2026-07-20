package com.fraudengine.api.dto.response;

public record RuleResultResponse(
        String ruleName,
        boolean triggered,
        int score,
        String reason
) {}

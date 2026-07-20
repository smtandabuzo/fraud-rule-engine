package com.fraudengine.domain.model;

public record RuleResult(
        String ruleName,
        boolean triggered,
        int score,
        String reason
) {}

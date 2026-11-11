package com.fraudengine.api.dto.response;

import java.util.Map;

public record RuleStatsResponse(
        int totalRules,
        int activeRules,
        Map<String, Long> rulesByCategory,
        Map<String, Long> activeRulesByCategory
) {}

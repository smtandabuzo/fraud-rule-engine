package com.fraudengine.api.dto.response;

import java.time.Instant;
import java.util.Map;

public record RuleConfigResponse(
        String ruleName,
        int weight,
        boolean enabled,
        Map<String, String> parameters,
        Instant updatedAt) {}

package com.fraudengine.api.dto.response;

public record RuleMetadataResponse(
        String name,
        String description,
        String category,
        int maxScore
) {}

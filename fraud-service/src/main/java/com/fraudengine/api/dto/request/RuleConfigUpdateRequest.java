package com.fraudengine.api.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record RuleConfigUpdateRequest(
        @Min(0) @Max(100) int weight,
        boolean enabled,
        @NotNull Map<@Size(max = 64) String, @Size(max = 255) String> parameters) {}

package com.fraudengine.api.dto.response;

import java.time.Instant;

public record ApiKeyRotationResponse(
        String clientName,
        String newKey,
        Instant rotatedAt) {}

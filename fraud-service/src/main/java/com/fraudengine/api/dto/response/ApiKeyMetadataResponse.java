package com.fraudengine.api.dto.response;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record ApiKeyMetadataResponse(
        UUID id,
        String clientName,
        String role,
        boolean active,
        Set<String> allowedCustomerIds,
        Instant createdAt,
        Instant lastUsedAt) {}

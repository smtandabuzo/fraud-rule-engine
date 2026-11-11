package com.fraudengine.api.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SystemAuditEventResponse(
        UUID eventId,
        String actorId,
        List<String> actorRoles,
        String actionType,
        String targetResourceId,
        Map<String, Object> beforeState,
        Map<String, Object> afterState,
        String correlationId,
        Instant occurredAt) {
}

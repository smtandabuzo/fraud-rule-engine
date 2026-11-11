package com.fraudengine.api.dto.response;

import com.fraudengine.persistence.entity.ProposalStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SystemChangeProposalResponse(
        UUID proposalId,
        String ruleName,
        String proposerId,
        List<String> proposerRoles,
        int weight,
        boolean enabled,
        Map<String, String> parameters,
        ProposalStatus status,
        String approverId,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt) {
}

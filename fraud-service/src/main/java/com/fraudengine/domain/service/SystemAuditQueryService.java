package com.fraudengine.domain.service;

import com.fraudengine.api.dto.response.SystemAuditEventResponse;
import com.fraudengine.persistence.entity.SystemAuditEventEntity;
import com.fraudengine.persistence.repository.SystemAuditEventRepository;
import com.fraudengine.security.CurrentActorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SystemAuditQueryService {

    private final SystemAuditEventRepository repository;
    private final CurrentActorContext actorContext;

    @Transactional(readOnly = true)
    public Page<SystemAuditEventResponse> findEvents(int page, int size) {
        actorContext.requireAnyRole("AUDITOR", "RISK_MANAGER", "ADMIN");
        return repository.findAllByOrderByOccurredAtDesc(
                        PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "occurredAt")))
                .map(this::toResponse);
    }

    private SystemAuditEventResponse toResponse(SystemAuditEventEntity event) {
        return new SystemAuditEventResponse(
                event.getId(), event.getActorId(), event.getActorRoles(), event.getActionType(),
                event.getTargetResourceId(), event.getBeforeState(), event.getAfterState(),
                event.getCorrelationId(), event.getOccurredAt());
    }
}

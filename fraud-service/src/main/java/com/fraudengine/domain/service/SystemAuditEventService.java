package com.fraudengine.domain.service;

import com.fraudengine.persistence.entity.SystemAuditEventEntity;
import com.fraudengine.persistence.repository.SystemAuditEventRepository;
import com.fraudengine.security.CurrentActorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SystemAuditEventService {

    private static final Set<String> USER_ACTIVITY_TYPES = Set.of("USER_SIGNED_IN", "USER_SIGNED_OUT");

    private final SystemAuditEventRepository repository;
    private final CurrentActorContext actorContext;

    @Transactional
    public void record(String actionType, String targetResourceId,
                       Map<String, Object> beforeState, Map<String, Object> afterState) {
        repository.save(SystemAuditEventEntity.create(
                actorContext.currentActor(), actionType, targetResourceId, beforeState, afterState));
    }

    @Transactional
    public void recordUserActivity(String actionType) {
        if (actionType == null || !USER_ACTIVITY_TYPES.contains(actionType)) {
            throw new IllegalArgumentException("Unsupported user activity audit type");
        }
        CurrentActorContext.Actor actor = actorContext.currentActor();
        repository.save(SystemAuditEventEntity.create(
                actor,
                actionType,
                actor.id(),
                Map.of(),
                Map.of("roles", actor.roles())));
    }
}

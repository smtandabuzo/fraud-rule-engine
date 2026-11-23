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

    private static final Set<String> USER_ACTIVITY_TYPES = Set.of("USER_SIGNED_IN", "USER_SIGNED_OUT",
            "ATM_PAYMENT_DETAILS_VIEWED", "RULE_ACTION_DENIED");
    private static final Set<String> DENIED_TARGETS = Set.of(
            "RULE_PROPOSAL_CREATE", "RULE_PROPOSAL_APPROVE", "RULE_PROPOSAL_REJECT");

    private final SystemAuditEventRepository repository;
    private final CurrentActorContext actorContext;

    @Transactional
    public void record(String actionType, String targetResourceId,
                       Map<String, Object> beforeState, Map<String, Object> afterState) {
        repository.save(SystemAuditEventEntity.create(
                actorContext.currentActor(), actionType, targetResourceId, beforeState, afterState));
    }

    public void recordUserActivity(String actionType) {
        recordUserActivity(actionType, null);
    }

    @Transactional
    public void recordUserActivity(String actionType, String targetResourceId) {
        if (actionType == null || !USER_ACTIVITY_TYPES.contains(actionType)) {
            throw new IllegalArgumentException("Unsupported user activity audit type");
        }
        CurrentActorContext.Actor actor = actorContext.currentActor();
        String target;
        switch (actionType) {
            case "USER_SIGNED_IN", "USER_SIGNED_OUT" -> {
                if (targetResourceId != null) throw new IllegalArgumentException("SSO activity target cannot be supplied");
                target = actor.id();
            }
            case "ATM_PAYMENT_DETAILS_VIEWED" -> {
                if (targetResourceId == null || !targetResourceId.matches(
                        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
                    throw new IllegalArgumentException("Invalid payment audit target");
                }
                target = java.util.UUID.fromString(targetResourceId).toString();
            }
            case "RULE_ACTION_DENIED" -> {
                if (targetResourceId == null || !DENIED_TARGETS.contains(targetResourceId)) {
                    throw new IllegalArgumentException("Invalid denied-action audit target");
                }
                target = targetResourceId;
            }
            default -> throw new IllegalArgumentException("Unsupported user activity audit type");
        }
        repository.save(SystemAuditEventEntity.create(actor, actionType, target,
                Map.of(), Map.of("roles", actor.roles())));
    }
}

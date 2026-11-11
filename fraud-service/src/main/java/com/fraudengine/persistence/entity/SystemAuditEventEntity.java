package com.fraudengine.persistence.entity;

import com.fraudengine.security.CurrentActorContext;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Getter
@Entity
@Immutable
@Table(name = "system_audit_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SystemAuditEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(columnDefinition = "uuid", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "actor_id", nullable = false, updatable = false, length = 200)
    private String actorId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actor_roles", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<String> actorRoles;

    @Column(name = "action_type", nullable = false, updatable = false, length = 32)
    private String actionType;

    @Column(name = "target_resource_id", nullable = false, updatable = false, length = 200)
    private String targetResourceId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_state", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> beforeState;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_state", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> afterState;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 200)
    private String correlationId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    private SystemAuditEventEntity(CurrentActorContext.Actor actor, String actionType,
                                   String targetResourceId, Map<String, Object> beforeState,
                                   Map<String, Object> afterState) {
        this.actorId = actor.id();
        this.actorRoles = List.copyOf(actor.roles());
        this.actionType = actionType;
        this.targetResourceId = targetResourceId;
        this.beforeState = immutableState(beforeState);
        this.afterState = immutableState(afterState);
        this.correlationId = actor.correlationId();
    }

    public static SystemAuditEventEntity create(CurrentActorContext.Actor actor, String actionType,
                                                String targetResourceId, Map<String, Object> beforeState,
                                                Map<String, Object> afterState) {
        return new SystemAuditEventEntity(actor, actionType, targetResourceId, beforeState, afterState);
    }

    private static Map<String, Object> immutableState(Map<String, Object> state) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        state.forEach((key, value) -> snapshot.put(key, immutableValue(value)));
        return Map.copyOf(snapshot);
    }

    private static Object immutableValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            map.forEach((key, nestedValue) -> {
                if (!(key instanceof String stringKey)) {
                    throw new IllegalArgumentException("Audit state object keys must be strings");
                }
                snapshot.put(stringKey, immutableValue(nestedValue));
            });
            return Map.copyOf(snapshot);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(SystemAuditEventEntity::immutableValue).toList();
        }
        return value;
    }

    @PostLoad
    void protectLoadedState() {
        actorRoles = List.copyOf(actorRoles);
        beforeState = immutableState(beforeState);
        afterState = immutableState(afterState);
    }

    @PrePersist
    void setOccurredAt() {
        if (occurredAt == null) occurredAt = Instant.now();
    }
}

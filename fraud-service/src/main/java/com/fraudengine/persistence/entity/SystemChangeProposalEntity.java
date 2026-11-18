package com.fraudengine.persistence.entity;

import com.fraudengine.security.CurrentActorContext;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Getter
@Entity
@Table(name = "system_change_proposals")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SystemChangeProposalEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(columnDefinition = "uuid", nullable = false)
    private UUID id;

    @Column(name = "rule_name", nullable = false, length = 64, updatable = false)
    private String ruleName;

    @Column(name = "proposer_id", nullable = false, length = 200, updatable = false)
    private String proposerId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "proposer_roles", nullable = false, columnDefinition = "jsonb", updatable = false)
    private List<String> proposerRoles;

    @Column(nullable = false, updatable = false)
    private int weight;

    @Column(nullable = false, updatable = false)
    private boolean enabled;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, String> parameters;

    // Nullable for pre-existing proposals. Legacy ATM proposals without a
    // captured baseline cannot be approved and must be resubmitted.
    @Column(name = "atm_config_baseline", length = 64, updatable = false)
    private String atmConfigBaseline;

    public void recordAtmConfigBaseline(String baseline) {
        if (atmConfigBaseline != null) throw new IllegalStateException("ATM baseline already captured");
        this.atmConfigBaseline = java.util.Objects.requireNonNull(baseline);
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ProposalStatus status = ProposalStatus.PENDING;

    @Column(name = "approver_id", length = 200)
    private String approverId;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public SystemChangeProposalEntity(String ruleName, CurrentActorContext.Actor proposer,
                                      int weight, boolean enabled, Map<String, String> parameters) {
        this.ruleName = ruleName;
        this.proposerId = proposer.id();
        this.proposerRoles = List.copyOf(proposer.roles());
        this.weight = weight;
        this.enabled = enabled;
        this.parameters = Map.copyOf(parameters);
    }

    public void approve(String actorId) {
        requirePending();
        this.status = ProposalStatus.APPROVED;
        this.approverId = actorId;
        this.updatedAt = Instant.now();
    }

    public void reject(String actorId, String reason) {
        requirePending();
        this.status = ProposalStatus.REJECTED;
        this.approverId = actorId;
        this.rejectionReason = reason;
        this.updatedAt = Instant.now();
    }

    private void requirePending() {
        if (status != ProposalStatus.PENDING) {
            throw new IllegalArgumentException("Only pending proposals can be transitioned");
        }
    }

    @PrePersist
    void setTimestamps() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }
}

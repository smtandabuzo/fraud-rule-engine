package com.fraudengine.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "api_keys", indexes = {
        @Index(name = "idx_ak_active", columnList = "active"),
        @Index(name = "idx_ak_role",   columnList = "role")
})
public class ApiKeyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "client_name", unique = true, nullable = false, length = 100)
    private String clientName;

    @Column(name = "key_hash", nullable = false)
    private String keyHash;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "role", nullable = false, length = 50)
    private String role;

    // Empty set = unrestricted (ADMIN, RISK_MANAGER). Non-empty = client may only read
    // evaluations for the listed customer IDs (FRAUD_ANALYST, AUDITOR, SYSTEM).
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "api_key_customer_scope",
            joinColumns = @JoinColumn(name = "api_key_id"))
    @Column(name = "customer_id", length = 64)
    private Set<String> allowedCustomerIds = new HashSet<>();

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}

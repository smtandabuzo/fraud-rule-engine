package com.fraudengine.authorization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Durable synthetic authorization response snapshot. Only committed decisions may be replayed.
 * The unique replay key must be protected by the database primary key, not a read-then-write check.
 */
@Entity
@Table(name = "simulated_authorization_replays")
public class AuthorizationReplayEntity {
    @Id
    @Column(name = "replay_key", nullable = false, length = 64)
    private String replayKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Column(name = "context_fingerprint", nullable = false, length = 64)
    private String contextFingerprint;

    @Column(name = "response_code", nullable = false, length = 2)
    private String responseCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AuthorizationReplayEntity() {}

    public AuthorizationReplayEntity(String replayKey, String requestFingerprint,
                                     String contextFingerprint, String responseCode, Instant createdAt) {
        this.replayKey = replayKey;
        this.requestFingerprint = requestFingerprint;
        this.contextFingerprint = contextFingerprint;
        this.responseCode = responseCode;
        this.createdAt = createdAt;
    }

    public String getReplayKey() { return replayKey; }
    public String getRequestFingerprint() { return requestFingerprint; }
    public String getContextFingerprint() { return contextFingerprint; }
    public String getResponseCode() { return responseCode; }
    public Instant getCreatedAt() { return createdAt; }
}

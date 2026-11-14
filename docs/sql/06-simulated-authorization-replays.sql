-- Spec 06: PostgreSQL schema prerequisite for simulated authorization response replay.
-- Review and apply through an approved database change process before deploying
-- a service with spring.jpa.hibernate.ddl-auto=validate.
-- This script has NOT been executed by the assistant.
CREATE TABLE IF NOT EXISTS simulated_authorization_replays (
    replay_key VARCHAR(64) PRIMARY KEY,
    request_fingerprint VARCHAR(64) NOT NULL,
    context_fingerprint VARCHAR(64) NOT NULL,
    response_code VARCHAR(2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_auth_replay_request_fingerprint CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT chk_auth_replay_context_fingerprint CHECK (context_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT chk_auth_replay_response_code CHECK (response_code ~ '^[0-9]{2}$')
);

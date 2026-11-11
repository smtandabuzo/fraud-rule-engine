CREATE TABLE system_change_proposals (
    id uuid PRIMARY KEY,
    rule_name varchar(64) NOT NULL,
    proposer_id varchar(200) NOT NULL,
    proposer_roles jsonb NOT NULL,
    weight integer NOT NULL CHECK (weight BETWEEN 0 AND 100),
    enabled boolean NOT NULL,
    parameters jsonb NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    approver_id varchar(200),
    rejection_reason varchar(500),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0
);

CREATE INDEX idx_system_change_proposals_status_created
    ON system_change_proposals (status, created_at DESC);

CREATE TABLE system_audit_events (
    id uuid PRIMARY KEY,
    actor_id varchar(200) NOT NULL,
    actor_roles jsonb NOT NULL,
    action_type varchar(32) NOT NULL CHECK (action_type IN (
        'RULE_PROPOSED', 'RULE_APPROVED', 'RULE_REJECTED',
        'KEY_PROVISIONED', 'KEY_ROTATED', 'KEY_STATUS_CHANGED'
    )),
    target_resource_id varchar(200) NOT NULL,
    before_state jsonb NOT NULL,
    after_state jsonb NOT NULL,
    correlation_id varchar(200) NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX idx_system_audit_events_occurred_at
    ON system_audit_events (occurred_at DESC);
CREATE INDEX idx_system_audit_events_action_type
    ON system_audit_events (action_type);
CREATE INDEX idx_system_audit_events_target
    ON system_audit_events (target_resource_id);

CREATE FUNCTION prevent_system_audit_event_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'system_audit_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER system_audit_events_append_only
    BEFORE UPDATE OR DELETE ON system_audit_events
    FOR EACH ROW EXECUTE FUNCTION prevent_system_audit_event_mutation();

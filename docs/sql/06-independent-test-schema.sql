-- TC-06-023: independently applied PostgreSQL 16 schema for integration validation.
-- Test fixture, NOT an approved production migration. Review naming, rollback,
-- operational migration sequencing and pre-existing data before deployment.
CREATE TABLE fraud_evaluations (
 id uuid PRIMARY KEY, transaction_id varchar(255) NOT NULL UNIQUE,
 external_ref varchar(255) NOT NULL, customer_id varchar(255) NOT NULL,
 account_id varchar(255) NOT NULL, merchant_id varchar(255) NOT NULL,
 amount numeric(19,4) NOT NULL, currency varchar(3) NOT NULL,
 decision varchar(20) NOT NULL, risk_score integer NOT NULL,
 evaluated_at timestamptz NOT NULL, created_at timestamptz NOT NULL
);
CREATE INDEX idx_fe_customer_id ON fraud_evaluations(customer_id);
CREATE INDEX idx_fe_decision ON fraud_evaluations(decision);
CREATE INDEX idx_fe_evaluated_at ON fraud_evaluations(evaluated_at);

CREATE TABLE rule_results (
 id uuid PRIMARY KEY, evaluation_id uuid NOT NULL REFERENCES fraud_evaluations(id),
 rule_name varchar(100) NOT NULL, triggered boolean NOT NULL,
 score integer NOT NULL, reason text, evaluated_at timestamptz NOT NULL
);
CREATE INDEX idx_rr_evaluation_id ON rule_results(evaluation_id);

CREATE TABLE fraud_evaluation_outbox (
 id uuid PRIMARY KEY, evaluation_id uuid NOT NULL,
 transaction_id varchar(255) NOT NULL, customer_id varchar(255) NOT NULL,
 decision varchar(20) NOT NULL, risk_score integer NOT NULL,
 evaluated_at timestamptz NOT NULL, status varchar(16) NOT NULL,
 attempts integer NOT NULL, next_attempt_at timestamptz NOT NULL,
 created_at timestamptz NOT NULL, published_at timestamptz,
 last_error varchar(500), claim_token uuid, lease_expires_at timestamptz, CONSTRAINT uk_fraud_outbox_evaluation UNIQUE(evaluation_id)
);
CREATE INDEX idx_fraud_outbox_due ON fraud_evaluation_outbox(status,next_attempt_at);

CREATE TABLE rule_config (
 rule_name varchar(64) PRIMARY KEY, weight integer NOT NULL,
 enabled boolean NOT NULL, updated_at timestamptz NOT NULL
);
CREATE TABLE rule_config_parameters (
 rule_name varchar(64) NOT NULL REFERENCES rule_config(rule_name),
 param_key varchar(64) NOT NULL, param_value varchar(255),
 PRIMARY KEY(rule_name,param_key)
);
CREATE TABLE api_keys (
 id uuid PRIMARY KEY, client_name varchar(100) NOT NULL UNIQUE,
 key_hash varchar(255) NOT NULL, active boolean NOT NULL,
 created_at timestamptz NOT NULL, last_used_at timestamptz,
 role varchar(50) NOT NULL
);
CREATE INDEX idx_ak_active ON api_keys(active);
CREATE INDEX idx_ak_role ON api_keys(role);
CREATE TABLE api_key_customer_scope (
 api_key_id uuid NOT NULL REFERENCES api_keys(id), customer_id varchar(64)
);
CREATE TABLE system_change_proposals (
 id uuid PRIMARY KEY, rule_name varchar(64) NOT NULL,
 proposer_id varchar(200) NOT NULL, proposer_roles jsonb NOT NULL,
 weight integer NOT NULL, enabled boolean NOT NULL,
 parameters jsonb NOT NULL, status varchar(16) NOT NULL,
 atm_config_baseline varchar(64), -- nullable legacy ATM proposals require resubmission
 approver_id varchar(200), rejection_reason varchar(500),
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL
);
CREATE TABLE system_audit_events (
 id uuid PRIMARY KEY, actor_id varchar(200) NOT NULL,
 actor_roles jsonb NOT NULL, action_type varchar(32) NOT NULL,
 target_resource_id varchar(200) NOT NULL, before_state jsonb NOT NULL,
 after_state jsonb NOT NULL, correlation_id varchar(200) NOT NULL,
 occurred_at timestamptz NOT NULL
);
CREATE TABLE simulated_authorization_replays (
 replay_key varchar(64) PRIMARY KEY, request_fingerprint varchar(64) NOT NULL,
 context_fingerprint varchar(64) NOT NULL, response_code varchar(2) NOT NULL,
 created_at timestamptz NOT NULL,
 CONSTRAINT chk_auth_replay_request_fingerprint CHECK(request_fingerprint ~ '^[0-9a-f]{64}$'),
 CONSTRAINT chk_auth_replay_context_fingerprint CHECK(context_fingerprint ~ '^[0-9a-f]{64}$'),
 CONSTRAINT chk_auth_replay_response_code CHECK(response_code ~ '^[0-9]{2}$')
);

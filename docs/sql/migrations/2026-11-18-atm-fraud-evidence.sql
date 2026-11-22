-- Forward-only synthetic ATM evaluation evidence. Apply to retained payment_demo DB.
-- No DROP/TRUNCATE or modifications to payment_lifecycle records.
CREATE TABLE IF NOT EXISTS payment_atm_fraud_evidence (
    payment_id UUID PRIMARY KEY REFERENCES payment_lifecycle(payment_id),
    correlation_id UUID NOT NULL UNIQUE,
    evaluated_at TIMESTAMPTZ NOT NULL,
    policy_version VARCHAR(16) NOT NULL CHECK (policy_version = 'ATM-V1'),
    final_verdict VARCHAR(16) NOT NULL CHECK (final_verdict IN ('APPROVED','BLOCKED','UNAVAILABLE')),
    rule_outcomes JSONB NOT NULL CHECK (jsonb_typeof(rule_outcomes) = 'array'),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
-- Insert-only application path; production-like deployments need DB-enforced INSERT/SELECT grants
-- without UPDATE/DELETE and separate schema owner. No sensitive ATM/account/ISO data stored.

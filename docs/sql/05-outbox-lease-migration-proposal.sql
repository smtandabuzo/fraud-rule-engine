-- SPEC 05: REVIEW-ONLY PostgreSQL migration proposal.
-- NOT APPROVED FOR PRODUCTION. Requires DBA review, backups, rollout plan,
-- migration framework/versioning and verification on a copy of real schema.
-- Intended for an existing fraud_evaluation_outbox table; do NOT run against
-- docs/sql/06-independent-test-schema.sql which already defines these columns.
BEGIN;
ALTER TABLE fraud_evaluation_outbox
    ADD COLUMN IF NOT EXISTS claim_token uuid,
    ADD COLUMN IF NOT EXISTS lease_expires_at timestamptz;
CREATE INDEX IF NOT EXISTS idx_fraud_outbox_expired_claim
    ON fraud_evaluation_outbox (lease_expires_at, created_at)
    WHERE status = 'IN_FLIGHT';
COMMIT;

-- Preflight checks (read-only):
-- SELECT status, count(*) FROM fraud_evaluation_outbox GROUP BY status;
-- SELECT count(*) FROM fraud_evaluation_outbox WHERE status = 'IN_FLIGHT';
-- SELECT count(*) FROM fraud_evaluation_outbox
--   WHERE status = 'IN_FLIGHT' AND (claim_token IS NULL OR lease_expires_at IS NULL);
--
-- Rollback proposal ONLY after disabling lease publisher and confirming
-- no IN_FLIGHT rows remain, including expired claims:
-- BEGIN;
-- DROP INDEX IF EXISTS idx_fraud_outbox_expired_claim;
-- ALTER TABLE fraud_evaluation_outbox DROP COLUMN IF EXISTS lease_expires_at;
-- ALTER TABLE fraud_evaluation_outbox DROP COLUMN IF EXISTS claim_token;
-- COMMIT;
--
-- DO NOT apply rollback while a lease publisher is running or IN_FLIGHT rows exist.
-- Rollback deletes lease metadata and is not safe during active publication.

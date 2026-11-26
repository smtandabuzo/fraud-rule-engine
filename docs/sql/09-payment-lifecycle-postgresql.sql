-- Spec 09, LIFE-09-01/04/05/06/07/09: proposed PostgreSQL persistence contract.
-- REVIEW-ONLY DDL: NOT APPLIED to any database, not a migration rollout, and not
-- evidence of transactional implementation, restart recovery or financial effect.
-- Separate from the fraud-service database/outbox; payment integration owns this schema.
-- All identities below refer to synthetic transactions only.

CREATE TABLE IF NOT EXISTS payment_lifecycle (
    payment_id UUID PRIMARY KEY,
    terminal_id VARCHAR(8) NOT NULL CHECK (terminal_id ~ '^[A-Z0-9]{8}$'),
    rrn VARCHAR(12) NOT NULL CHECK (rrn ~ '^[A-Z0-9]{12}$'),
    stan INTEGER NOT NULL CHECK (stan BETWEEN 0 AND 999999),
    original_de7 CHAR(10) NOT NULL CHECK (original_de7 ~ '^[0-9]{10}$'),
    amount_minor BIGINT NOT NULL CHECK (amount_minor BETWEEN 1 AND 999999999999),
    currency_code CHAR(3) NOT NULL CHECK (currency_code = '710'),
    processing_code CHAR(6) NOT NULL CHECK (processing_code = '010000'),
    -- SHA-256 of canonically encoded trusted command data, NOT raw ISO/card/customer fields.
    request_fingerprint CHAR(64) NOT NULL CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    authorization_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (authorization_status IN ('PENDING', 'APPROVED', 'DECLINED', 'UNKNOWN')),
    dispense_status VARCHAR(16) NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (dispense_status IN ('NOT_STARTED', 'PENDING', 'SUCCEEDED', 'FAILED', 'UNKNOWN')),
    reversal_status VARCHAR(16) NOT NULL DEFAULT 'NOT_REQUIRED'
        CHECK (reversal_status IN ('NOT_REQUIRED', 'PENDING', 'CONFIRMED', 'FAILED', 'UNKNOWN')),
    -- Only a definitively completed synthetic issuer decision receives a replayable DE39.
    -- Never infer a code solely from the aggregate state (fraud declines share DECLINED).
    issuer_response_code CHAR(2) NULL CHECK (issuer_response_code IN ('00', '51')),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT payment_lifecycle_identity_unique
        UNIQUE (terminal_id, rrn, stan, original_de7),
    CONSTRAINT payment_lifecycle_issuer_response_matches_status
        CHECK (issuer_response_code IS NULL
               OR (issuer_response_code = '00' AND authorization_status = 'APPROVED')
               OR (issuer_response_code = '51' AND authorization_status = 'DECLINED')),
    CONSTRAINT payment_lifecycle_dispense_requires_approval
        CHECK (authorization_status = 'APPROVED' OR dispense_status = 'NOT_STARTED'),
    CONSTRAINT payment_lifecycle_reversal_requires_failed_dispense
        CHECK (dispense_status = 'FAILED' OR reversal_status = 'NOT_REQUIRED')
);

CREATE INDEX IF NOT EXISTS payment_lifecycle_unresolved_idx
    ON payment_lifecycle (updated_at, payment_id)
    WHERE authorization_status = 'UNKNOWN'
       OR dispense_status = 'UNKNOWN'
       OR reversal_status = 'UNKNOWN';

-- Example compare-and-swap persistence operation; implement within one database
-- transaction with current-state transition validation, status/event persistence,
-- and exact-one-row update outcome checking. This statement is not executed here:
--
-- UPDATE payment_lifecycle
--    SET authorization_status = :new_authorization,
--        dispense_status = :new_dispense,
--        reversal_status = :new_reversal,
--        version = version + 1,
--        updated_at = now()
--  WHERE payment_id = :payment_id AND version = :expected_version;
--
-- 0 updated rows => stale writer, absent payment or competing update. Re-read
-- and compare complete immutable request fingerprint; never silently overwrite.
-- The unique key is scoped to the synthetic integration profile, not a universal
-- ISO 8583 idempotency scheme. Define retention/window and institution context
-- before exposing it to real networking.
--
-- Future expansion: separate durable reversal-attempt/correlation ledger with
-- DE90/trusted acquiring-forwarding context, recovery scheduling/leases and
-- payment-owned transactional outbox. Do not infer these from this table.

-- LIFE-09-09: payment-owned recovery work queue; review/test DDL, not deployed.
-- A lease grants exclusive permission to inspect/reconcile, NOT permission to repeat
-- any external authorization, debit, reversal or dispense effect.
CREATE TABLE IF NOT EXISTS payment_recovery_work (
    payment_id UUID PRIMARY KEY REFERENCES payment_lifecycle(payment_id),
    phase VARCHAR(16) NOT NULL CHECK (phase IN ('AUTHORIZATION','DISPENSE','REVERSAL')),
    status VARCHAR(16) NOT NULL DEFAULT 'READY'
        CHECK (status IN ('READY','LEASED','REVIEW','RESOLVED')),
    lease_token UUID NULL,
    lease_until TIMESTAMPTZ NULL,
    -- Separate live processing claim: expiry permits inspection, never automatic replay.
    processing_started BOOLEAN NOT NULL DEFAULT FALSE,
    processing_token UUID NULL,
    processing_until TIMESTAMPTZ NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_check_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    evidence_reference VARCHAR(128) NULL,
    last_error_category VARCHAR(32) NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT payment_processing_lease_consistency
        CHECK ((processing_token IS NULL AND processing_until IS NULL)
            OR (processing_started AND processing_token IS NOT NULL AND processing_until IS NOT NULL)),
    CONSTRAINT payment_recovery_lease_consistency
        CHECK ((status = 'LEASED' AND lease_token IS NOT NULL AND lease_until IS NOT NULL)
            OR (status <> 'LEASED' AND lease_token IS NULL AND lease_until IS NULL))
);
CREATE INDEX IF NOT EXISTS payment_recovery_claim_idx
    ON payment_recovery_work(status, next_check_at, lease_until)
    WHERE status IN ('READY','LEASED');


-- LIFE-09-09: inspection evidence, deliberately NOT an authorization decision ledger.
-- Source trust/authenticity must be established by a future authenticated adapter.
-- request_fingerprint correlates an observation to the exact stored synthetic command.
-- One authoritative candidate per payment+phase; conflicting candidates require review.
-- Review/test DDL only; not deployed.
CREATE TABLE IF NOT EXISTS payment_reconciliation_evidence (
    payment_id UUID NOT NULL REFERENCES payment_lifecycle(payment_id),
    phase VARCHAR(16) NOT NULL CHECK (phase = 'AUTHORIZATION'),
    source_system VARCHAR(32) NOT NULL
        CHECK (source_system ~ '^[A-Z][A-Z0-9_]{2,31}$'),
    source_reference VARCHAR(128) NOT NULL
        CHECK (length(trim(source_reference)) > 0),
    request_fingerprint CHAR(64) NOT NULL
        CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    evidence_digest CHAR(64) NOT NULL
        CHECK (evidence_digest ~ '^[0-9a-f]{64}$'),
    observed_outcome VARCHAR(16) NOT NULL
        CHECK (observed_outcome IN ('APPROVED','DECLINED','UNKNOWN')),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (payment_id, phase)
);


-- LIFE-09-09: once-only ORIGINAL synthetic routing snapshot for authorization.
-- It is created from an independently validated acquisition context BEFORE
-- original processing is reserved. Recovery workers must not backfill or alter it.
-- REVIEW/TEST DDL only: no production migration or privileged writer deployed.
CREATE TABLE IF NOT EXISTS payment_original_routing (
    payment_id UUID PRIMARY KEY REFERENCES payment_lifecycle(payment_id),
    acquiring_institution VARCHAR(16) NOT NULL
        CHECK (acquiring_institution ~ '^[A-Z0-9]{1,16}$'),
    forwarding_institution VARCHAR(16) NOT NULL
        CHECK (forwarding_institution ~ '^[A-Z0-9]{1,16}$'),
    source_node VARCHAR(32) NOT NULL
        CHECK (source_node ~ '^[A-Z0-9_-]{1,32}$'),
    original_mti CHAR(4) NOT NULL CHECK (original_mti = '0100'),
    captured_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
-- Deliberately no UPDATE or upsert-overwrite path in the Java domain.
-- Enforce append-only database permissions and source authenticity before rollout.


-- LIFE-09-09 V2: audit the exact authenticated synthetic evidence bytes and HMAC
-- in the SAME transaction as payment_reconciliation_evidence. No raw ISO messages,
-- PAN, PIN, track data, account numbers or signing secrets belong in this table.
-- Historical verification requires retained key versions / explicit key retirement.
-- REVIEW/TEST ONLY: independent migration, grants, retention and security review pending.
CREATE TABLE IF NOT EXISTS payment_signed_evidence_v2 (
    payment_id UUID NOT NULL,
    phase VARCHAR(16) NOT NULL DEFAULT 'AUTHORIZATION'
        CHECK (phase = 'AUTHORIZATION'),
    protocol_version VARCHAR(8) NOT NULL DEFAULT 'V2' CHECK (protocol_version='V2'),
    source_system VARCHAR(32) NOT NULL CHECK (source_system ~ '^[A-Z][A-Z0-9_]{2,31}$'),
    key_id VARCHAR(48) NOT NULL CHECK (key_id ~ '^[A-Za-z0-9_-]{1,48}$'),
    observed_at TIMESTAMPTZ NOT NULL,
    canonical_payload BYTEA NOT NULL CHECK (octet_length(canonical_payload) BETWEEN 64 AND 4096),
    signature BYTEA NOT NULL CHECK (octet_length(signature)=32),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (payment_id, phase),
    FOREIGN KEY (payment_id,phase)
        REFERENCES payment_reconciliation_evidence(payment_id,phase)
);
-- No UPDATE/DELETE in the application path. Production must deny UPDATE/DELETE
-- and table ownership to all runtime accounts and audit privileged operations.


-- LIFE-09-07: one durable, payment-owned synthetic reversal attempt.
-- TEST/REVIEW DDL ONLY. No financial effect and no automatic retry following a
-- process crash. A row records intent, NOT successful issuer compensation.
-- Unique payment_id prevents concurrent competing reversal initiations.
CREATE TABLE IF NOT EXISTS payment_reversal_attempt (
    payment_id UUID PRIMARY KEY REFERENCES payment_lifecycle(payment_id),
    attempt_token UUID NOT NULL UNIQUE,
    request_fingerprint CHAR(64) NOT NULL CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    original_de90 CHAR(42) NOT NULL CHECK (original_de90 ~ '^[0-9]{42}$'),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','UNKNOWN','CONFIRMED','FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
-- There is deliberately no application path that writes CONFIRMED in this
-- initial slice: only authenticated, authoritative compensation evidence
-- may authorize a later guarded confirmation transition.


-- LIFE-09-07 synthetic-only authoritative observation receipt, one per attempt.
-- A MAC check establishes local fixture provenance, NOT a real issuer effect.
-- Same transaction as the attempt and payment status finalization.
-- No raw ISO/card data or signing secret is stored here.
CREATE TABLE IF NOT EXISTS payment_reversal_outcome_evidence (
    payment_id UUID PRIMARY KEY REFERENCES payment_reversal_attempt(payment_id),
    attempt_token UUID NOT NULL,
    source_reference VARCHAR(64) NOT NULL UNIQUE
        CHECK (source_reference ~ '^[A-Z0-9_-]{8,64}$'),
    outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('CONFIRMED','FAILED')),
    evidence_mac CHAR(64) NOT NULL CHECK (evidence_mac ~ '^[0-9a-f]{64}$'),
    observed_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    FOREIGN KEY (attempt_token) REFERENCES payment_reversal_attempt(attempt_token)
);
-- Require migration/grants and append-only privileges before any non-demo use.

-- Opt-in v2 receipt extension, applied only to disposable B1 fixtures.
-- Existing assessor databases must not be migrated automatically.
CREATE TABLE IF NOT EXISTS payment_reversal_authority_receipt (
    payment_id UUID PRIMARY KEY REFERENCES payment_reversal_outcome_evidence(payment_id),
    operation_id UUID NOT NULL UNIQUE REFERENCES payment_reversal_attempt(attempt_token),
    command_digest CHAR(64) NOT NULL CHECK (command_digest ~ '^[0-9a-f]{64}$'),
    source_reference VARCHAR(64) NOT NULL UNIQUE CHECK (source_reference ~ '^[A-Za-z0-9_-]{8,64}$'),
    observed_at_text TEXT NOT NULL,
    signature_base64 VARCHAR(88) NOT NULL,
    outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('CONFIRMED','FAILED'))
);

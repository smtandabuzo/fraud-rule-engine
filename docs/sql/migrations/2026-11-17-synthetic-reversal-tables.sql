-- Spec 09 LIFE-09-07: forward-only, NON-DESTRUCTIVE LOCAL DEMO MIGRATION.
-- Intended for existing payment_demo DB volumes initialized before the
-- payment_reversal_attempt / payment_reversal_outcome_evidence definitions.
-- Never DROP/TRUNCATE payment_lifecycle, original routing or existing data.
-- Synthetic-only; review privileges/retention before use outside disposable demo.
-- Run through psql -X -v ON_ERROR_STOP=1 -f - to abort on a failed statement.
BEGIN;

DO $readiness$
BEGIN
    IF to_regclass('public.payment_lifecycle') IS NULL
       OR to_regclass('public.payment_original_routing') IS NULL THEN
        RAISE EXCEPTION 'Base payment schema absent; refusing incremental reversal migration';
    END IF;
    IF to_regclass('public.payment_reversal_attempt') IS NOT NULL
       OR to_regclass('public.payment_reversal_outcome_evidence') IS NOT NULL THEN
        RAISE EXCEPTION 'Reversal table already exists; inspect schema before rerunning migration';
    END IF;
END
$readiness$;

CREATE TABLE public.payment_reversal_attempt (
    payment_id UUID PRIMARY KEY REFERENCES public.payment_lifecycle(payment_id),
    attempt_token UUID NOT NULL UNIQUE,
    request_fingerprint CHAR(64) NOT NULL CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    original_de90 CHAR(42) NOT NULL CHECK (original_de90 ~ '^[0-9]{42}$'),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','UNKNOWN','CONFIRMED','FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE TABLE public.payment_reversal_outcome_evidence (
    payment_id UUID PRIMARY KEY REFERENCES public.payment_reversal_attempt(payment_id),
    attempt_token UUID NOT NULL,
    source_reference VARCHAR(64) NOT NULL UNIQUE
        CHECK (source_reference ~ '^[A-Z0-9_-]{8,64}$'),
    outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('CONFIRMED','FAILED')),
    evidence_mac CHAR(64) NOT NULL CHECK (evidence_mac ~ '^[0-9a-f]{64}$'),
    observed_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    FOREIGN KEY (attempt_token) REFERENCES public.payment_reversal_attempt(attempt_token)
);

DO $verify$
BEGIN
    IF to_regclass('public.payment_reversal_attempt') IS NULL
       OR to_regclass('public.payment_reversal_outcome_evidence') IS NULL THEN
        RAISE EXCEPTION 'Reversal schema creation incomplete';
    END IF;
END
$verify$;

COMMIT;

-- Read-only local demonstration readiness result; expected t|t|t|t.
SELECT
    to_regclass('public.payment_lifecycle') IS NOT NULL AS lifecycle,
    to_regclass('public.payment_reversal_attempt') IS NOT NULL AS reversal_attempt,
    to_regclass('public.payment_reversal_outcome_evidence') IS NOT NULL AS reversal_evidence,
    to_regclass('public.payment_original_routing') IS NOT NULL AS original_routing;

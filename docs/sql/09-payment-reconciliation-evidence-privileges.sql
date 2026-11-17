-- LIFE-09-09 REVIEW/TEST-ONLY PostgreSQL least-privilege evidence policy.
-- NOT a production migration. Apply only after vetted environment-specific role
-- provisioning, security review, and rehearsal. Never grant table ownership or
-- membership in payment_evidence_writer to the unverified integration runtime.
--
-- Prerequisites (provisioned by a DBA/IaC outside this script):
--   NOLOGIN roles payment_recovery_reader, payment_evidence_writer.
--   Runtime login for inspection-only code is a member of recovery_reader ONLY.
--   Dedicated authenticated evidence gateway login is a member of writer ONLY.
--   Neither login may SET ROLE to the table owner, superuser, or each other.
--   Connection pools and network policies must enforce this separation.
--   Table/schema ownership must belong to a separate non-runtime migration role.
--   Verify PUBLIC/schema/default privileges for the real deployment.
--
-- This file explicitly scopes only the evidence table; it does not authorize
-- issuer or payment mutations, and does not establish external issuer authority.
REVOKE ALL ON TABLE payment_reconciliation_evidence FROM PUBLIC;
REVOKE ALL ON TABLE payment_reconciliation_evidence FROM payment_recovery_reader;
REVOKE ALL ON TABLE payment_reconciliation_evidence FROM payment_evidence_writer;

GRANT USAGE ON SCHEMA public TO payment_recovery_reader, payment_evidence_writer;
GRANT SELECT ON TABLE payment_reconciliation_evidence TO payment_recovery_reader;
GRANT SELECT, INSERT ON TABLE payment_reconciliation_evidence TO payment_evidence_writer;

-- Deliberately no UPDATE, DELETE or TRUNCATE grant: evidence is append-only.
-- PostgreSQL superusers, table owners and members of owning roles can bypass;
-- also check owner, default privileges, inherited memberships and SECURITY
-- DEFINER functions in the final migration. Database grants alone cannot
-- verify evidence HMAC or prevent the writer login from inserting bad evidence.

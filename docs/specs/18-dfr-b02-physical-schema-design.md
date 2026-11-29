# DFR-B02 — Physical schema and migration design
Status: OPEN, documentation-only design; dependent on B01 PR #148. No implementation or execution claimed.
Parent: [B01 contract](18-dfr-b01-policy-versioning-contract.md).
## Deliverables and gates
- Inventory actual PostgreSQL catalog against all eight JPA entities and two collection tables; compare columns, constraints, indexes, sequences, ownership, defaults and external objects. Use disposable fresh and representative legacy databases; no retained assessor database.
- Inventory external SQL/configuration writers and deployment entry points; identify a write fence that covers non-cooperating writers.
- Specify physical tables, column types, composite keys, channel/instance integrity, ordered membership, sealing and staged pointer constraints. Distinguish staged pointer from future effective head; no runtime switch.
- Define Flyway compatible versions, explicit verified baseline and additive migration order, controlled seed/bootstrap, failure recovery and old-binary compatibility.
- Specify distinct PostgreSQL 16 logins and negative privilege tests, including sealed membership append denial.
- Capture actual evaluator order across at least five independent starts and boundary/multi-trigger evidence before assigning ordinals.
- Map design to TC-18-B-001–019; all NOT RUN, activation cases deferred.
## Scope control
No SQL migrations, Java, dependency, workflow, deployment, cache, UI or activation changes in this PR. No claim of verified catalog, grants or ordering. B01 merged and this branch targets main; verify mergeability before B02 merge. Physical design review and empirical gates precede implementation.

## B02-01 — Catalogue verification protocol and source findings
Source baseline cf5cd63ff65f2d8dc882a72af7041c851a989deb. B01 merged at 257f0833c9e01739158817f2ce9faeb751de9881. Status: source findings recorded; actual catalogue capture NOT RUN.
### Corrected inventory
B01's seven-entity inventory omitted authorization/AuthorizationReplayEntity. Eight mapped entities plus two collection tables: api_keys, api_key_customer_scope, fraud_evaluations, fraud_evaluation_outbox, rule_results, rule_config, rule_config_parameters, system_audit_events, system_change_proposals, simulated_authorization_replays. Replay table has replay_key varchar(64) PK, request/context fingerprints varchar(64) not null, response_code varchar(2) not null, created_at Instant not null; confirm physical timestamp type. Preserve replay data and constraints.
SystemAuditEventSchemaInitializer @PostConstruct depends on entityManagerFactory and executes CREATE OR REPLACE FUNCTION prevent_system_audit_event_mutation(), plus conditional CREATE TRIGGER system_audit_events_append_only (UPDATE/DELETE) and system_audit_events_no_truncate (TRUNCATE). This runtime DDL persists even with Hibernate validate. Restricted runtime startup requires moving schema ownership to migration lifecycle and reconciling initializer in a later implementation increment. Preserve trigger definitions and behavior; verify negative audit mutation tests. ApiKeyDataSeeder is an additional startup data writer (not rule config writer); preserve credential seeding without capturing hashes or secrets.
### Isolation and capture
Compose fixes subnet 10.89.0.0/24 and host ports; project name alone is insufficient. Prefer existing Testcontainers pattern in FraudServiceIntegrationTest and AtmStaleProposalConcurrencyIntegrationTest (PostgreSQL 16, random ports, explicit dynamic datasource, Redis isolated, outbox disabled). Existing create-drop context requires capture before shutdown; do not use it on retained DB. A future separately authorized test harness may capture while context is alive; no test code in this PR. Use independent disposable fresh and representative legacy fixtures, with provenance of legacy version/schema, not a fresh clone mislabeled legacy. No actual database access available through repository connector.
Capture server version/image digest, source SHA, database/schema identity, Hibernate mode, startup success and schema-only pg_dump (retain ownership/ACL in private evidence; redact sensitive identifiers before distribution). Capture catalog in a read-only repeatable-read transaction after startup DDL settles. Record table/column types/defaults/nullability, constraints and validation state, indexes, sequences, triggers/functions, extensions, owners/ACLs and role memberships. Compare normalized structural manifests separately from ownership/grants; ignore only documented environment-specific differences. Never dump row data, credential hashes or passwords. Verify all ten expected tables and investigate every additional/missing object; do not assume ten is exhaustive. Confirm audit trigger definitions and replay PK. Preserve raw evidence privately, hashes and sanitized summary in acceptance record.
### Read-only query set (operator executes only against verified disposable database)
```sql
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT current_database(), current_user, current_schema(), version();
SELECT table_schema, table_name, column_name, ordinal_position, data_type,
       udt_name, character_maximum_length, numeric_precision, numeric_scale,
       is_nullable, column_default, is_identity
FROM information_schema.columns WHERE table_schema NOT IN ('pg_catalog','information_schema')
ORDER BY 1,2,4;
SELECT n.nspname,c.relname,c.relkind,pg_get_userbyid(c.relowner),c.relacl
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg_toast%'
AND n.nspname NOT LIKE 'pg_temp_%' ORDER BY 1,2;
SELECT n.nspname,c.relname,k.conname,k.convalidated,pg_get_constraintdef(k.oid)
FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid
JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname NOT IN ('pg_catalog','information_schema') ORDER BY 1,2,3;
SELECT schemaname,tablename,indexname,indexdef FROM pg_indexes
WHERE schemaname NOT IN ('pg_catalog','information_schema') ORDER BY 1,2,3;
SELECT * FROM pg_sequences WHERE schemaname NOT IN ('pg_catalog','information_schema') ORDER BY 1,2;
SELECT n.nspname,c.relname,t.tgname,t.tgenabled,pg_get_triggerdef(t.oid)
FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE NOT t.tgisinternal AND n.nspname NOT IN ('pg_catalog','information_schema') ORDER BY 1,2,3;
SELECT n.nspname,p.proname,pg_get_function_identity_arguments(p.oid),pg_get_userbyid(p.proowner),p.proacl,p.prosecdef
FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
WHERE n.nspname NOT IN ('pg_catalog','information_schema') ORDER BY 1,2,3;
SELECT pg_get_functiondef(p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
WHERE p.proname='prevent_system_audit_event_mutation' AND p.prokind='f';
SELECT extname,extversion FROM pg_extension ORDER BY 1;
SELECT nspname,pg_get_userbyid(nspowner),nspacl FROM pg_namespace ORDER BY 1;
SELECT rolname,rolsuper,rolinherit,rolcreaterole,rolcreatedb,rolcanlogin,rolbypassrls FROM pg_roles ORDER BY 1;
SELECT pg_get_userbyid(roleid),pg_get_userbyid(member),admin_option,inherit_option,set_option FROM pg_auth_members ORDER BY 1,2;
SELECT pg_get_userbyid(defaclrole),defaclnamespace,defaclobjtype,defaclacl FROM pg_default_acl;
COMMIT;
```
Use PostgreSQL 16 for membership columns. Catalog output can contain sensitive defaults/identifiers; inspect privately before sharing. Query visibility depends on login; capture with authorized disposable inspection identity. This is a protocol, not executed SQL or migration.
### Acceptance
B02-01 remains OPEN until fresh and representative legacy captures are compared and discrepancies resolved. TC-18-B-018 and TC-18-B-015 NOT RUN. No physical schema baseline approved yet. External writer inventory, ordering and effective privilege tests remain open. No runtime or migration changes.

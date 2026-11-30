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

## B02-01A fresh catalogue evidence — 2026-11-30
PR #150 head 37a75a7844469fee1326877b45491dce94984bba; CI 46363964334 job 141665271925 success. Actual execution revision 1756988e62bfa14ef5e6dd2d0fd49a322da07e75 (CI merge revision; parents 257f0833c9e01739158817f2ce9faeb751de9881, 37a75a7844469fee1326877b45491dce94984bba). Individual test: 2026-11-30T06:08:44.5722706Z [INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 5.663 s -- in com.fraudengine.persistence.PostgreSqlCatalogueCaptureTest. BEGIN/END present, PostgreSQL 16.16, read-only on, disposable catalogue_test superuser. Fresh public schema: ten tables, 16 constraints (all validated), 19 indexes, zero sequences, two enabled audit triggers and one invoker audit function. rule_config_parameters PK (param_key,rule_name), FK rule_name, nullable param_value; api_key_customer_scope has FK only, nullable customer_id; outbox unique evaluation_id but no FK observed; proposal status CHECK PENDING/APPROVED/REJECTED. Preserve these observed distinctions; do not silently strengthen legacy schema. All public relations and function owned by catalogue_test; null object ACLs mean defaults, not no privileges. Not evidence of deployed or restricted runtime grants. Fresh catalogue capture accepted as observed evidence only; legacy comparison, schema-only pg_dump, image digest, ordering, external writers and effective privilege tests remain open. No migration baseline approval.

### Extracted catalogue (CI stdout, timestamps removed; unrelated Kafka log lines omitted)
```text
DFR-B02-01A BEGIN fresh catalogue; image=postgres:16-alpine; revision=1756988e62bfa14ef5e6dd2d0fd49a322da07e75
DFR-CATALOGUE identity
current_database=dfr_catalogue_test | current_user=catalogue_test | current_schema=public | version=PostgreSQL 16.16 on x86_64-pc-linux-musl, compiled by gcc (Alpine 15.2.0) 15.2.0, 64-bit | current_setting=on
DFR-CATALOGUE tables
tablename=api_key_customer_scope
tablename=api_keys
tablename=fraud_evaluation_outbox
tablename=fraud_evaluations
tablename=rule_config
tablename=rule_config_parameters
tablename=rule_results
tablename=simulated_authorization_replays
tablename=system_audit_events
tablename=system_change_proposals
DFR-CATALOGUE columns
table_name=api_key_customer_scope | column_name=api_key_id | ordinal_position=1 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=api_key_customer_scope | column_name=customer_id | ordinal_position=2 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=api_keys | column_name=active | ordinal_position=1 | data_type=boolean | udt_name=bool | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=api_keys | column_name=created_at | ordinal_position=2 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=api_keys | column_name=last_used_at | ordinal_position=3 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=api_keys | column_name=id | ordinal_position=4 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=api_keys | column_name=role | ordinal_position=5 | data_type=character varying | udt_name=varchar | character_maximum_length=50 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=api_keys | column_name=client_name | ordinal_position=6 | data_type=character varying | udt_name=varchar | character_maximum_length=100 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=api_keys | column_name=key_hash | ordinal_position=7 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=attempts | ordinal_position=1 | data_type=integer | udt_name=int4 | character_maximum_length=null | numeric_precision=32 | numeric_scale=0 | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=risk_score | ordinal_position=2 | data_type=integer | udt_name=int4 | character_maximum_length=null | numeric_precision=32 | numeric_scale=0 | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=created_at | ordinal_position=3 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=evaluated_at | ordinal_position=4 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=lease_expires_at | ordinal_position=5 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=next_attempt_at | ordinal_position=6 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=published_at | ordinal_position=7 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=claim_token | ordinal_position=8 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=evaluation_id | ordinal_position=9 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=id | ordinal_position=10 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=status | ordinal_position=11 | data_type=character varying | udt_name=varchar | character_maximum_length=16 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=decision | ordinal_position=12 | data_type=character varying | udt_name=varchar | character_maximum_length=20 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=last_error | ordinal_position=13 | data_type=character varying | udt_name=varchar | character_maximum_length=500 | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=customer_id | ordinal_position=14 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluation_outbox | column_name=transaction_id | ordinal_position=15 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=amount | ordinal_position=1 | data_type=numeric | udt_name=numeric | character_maximum_length=null | numeric_precision=19 | numeric_scale=4 | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=currency | ordinal_position=2 | data_type=character varying | udt_name=varchar | character_maximum_length=3 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=risk_score | ordinal_position=3 | data_type=integer | udt_name=int4 | character_maximum_length=null | numeric_precision=32 | numeric_scale=0 | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=created_at | ordinal_position=4 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=evaluated_at | ordinal_position=5 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=id | ordinal_position=6 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=decision | ordinal_position=7 | data_type=character varying | udt_name=varchar | character_maximum_length=20 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=account_id | ordinal_position=8 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=customer_id | ordinal_position=9 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=external_ref | ordinal_position=10 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=merchant_id | ordinal_position=11 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=fraud_evaluations | column_name=transaction_id | ordinal_position=12 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config | column_name=enabled | ordinal_position=1 | data_type=boolean | udt_name=bool | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config | column_name=weight | ordinal_position=2 | data_type=integer | udt_name=int4 | character_maximum_length=null | numeric_precision=32 | numeric_scale=0 | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config | column_name=updated_at | ordinal_position=3 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config | column_name=rule_name | ordinal_position=4 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config_parameters | column_name=param_key | ordinal_position=1 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config_parameters | column_name=rule_name | ordinal_position=2 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_config_parameters | column_name=param_value | ordinal_position=3 | data_type=character varying | udt_name=varchar | character_maximum_length=255 | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=rule_results | column_name=score | ordinal_position=1 | data_type=integer | udt_name=int4 | character_maximum_length=null | numeric_precision=32 | numeric_scale=0 | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_results | column_name=triggered | ordinal_position=2 | data_type=boolean | udt_name=bool | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_results | column_name=evaluated_at | ordinal_position=3 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_results | column_name=evaluation_id | ordinal_position=4 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_results | column_name=id | ordinal_position=5 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_results | column_name=rule_name | ordinal_position=6 | data_type=character varying | udt_name=varchar | character_maximum_length=100 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=rule_results | column_name=reason | ordinal_position=7 | data_type=text | udt_name=text | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=simulated_authorization_replays | column_name=response_code | ordinal_position=1 | data_type=character varying | udt_name=varchar | character_maximum_length=2 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=simulated_authorization_replays | column_name=created_at | ordinal_position=2 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=simulated_authorization_replays | column_name=context_fingerprint | ordinal_position=3 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=simulated_authorization_replays | column_name=replay_key | ordinal_position=4 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=simulated_authorization_replays | column_name=request_fingerprint | ordinal_position=5 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=occurred_at | ordinal_position=1 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=id | ordinal_position=2 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=action_type | ordinal_position=3 | data_type=character varying | udt_name=varchar | character_maximum_length=32 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=actor_id | ordinal_position=4 | data_type=character varying | udt_name=varchar | character_maximum_length=200 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=correlation_id | ordinal_position=5 | data_type=character varying | udt_name=varchar | character_maximum_length=200 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=target_resource_id | ordinal_position=6 | data_type=character varying | udt_name=varchar | character_maximum_length=200 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=actor_roles | ordinal_position=7 | data_type=jsonb | udt_name=jsonb | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=after_state | ordinal_position=8 | data_type=jsonb | udt_name=jsonb | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_audit_events | column_name=before_state | ordinal_position=9 | data_type=jsonb | udt_name=jsonb | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=enabled | ordinal_position=1 | data_type=boolean | udt_name=bool | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=weight | ordinal_position=2 | data_type=integer | udt_name=int4 | character_maximum_length=null | numeric_precision=32 | numeric_scale=0 | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=created_at | ordinal_position=3 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=updated_at | ordinal_position=4 | data_type=timestamp with time zone | udt_name=timestamptz | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=id | ordinal_position=5 | data_type=uuid | udt_name=uuid | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=status | ordinal_position=6 | data_type=character varying | udt_name=varchar | character_maximum_length=16 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=atm_config_baseline | ordinal_position=7 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=rule_name | ordinal_position=8 | data_type=character varying | udt_name=varchar | character_maximum_length=64 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=approver_id | ordinal_position=9 | data_type=character varying | udt_name=varchar | character_maximum_length=200 | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=proposer_id | ordinal_position=10 | data_type=character varying | udt_name=varchar | character_maximum_length=200 | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=rejection_reason | ordinal_position=11 | data_type=character varying | udt_name=varchar | character_maximum_length=500 | numeric_precision=null | numeric_scale=null | is_nullable=YES | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=parameters | ordinal_position=12 | data_type=jsonb | udt_name=jsonb | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
table_name=system_change_proposals | column_name=proposer_roles | ordinal_position=13 | data_type=jsonb | udt_name=jsonb | character_maximum_length=null | numeric_precision=null | numeric_scale=null | is_nullable=NO | column_default=null | is_identity=NO
DFR-CATALOGUE constraints
relname=api_key_customer_scope | conname=fk8g9nb53e7fwyctlqyrcd5tksc | convalidated=t | pg_get_constraintdef=FOREIGN KEY (api_key_id) REFERENCES api_keys(id)
relname=api_keys | conname=api_keys_client_name_key | convalidated=t | pg_get_constraintdef=UNIQUE (client_name)
relname=api_keys | conname=api_keys_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (id)
relname=fraud_evaluation_outbox | conname=fraud_evaluation_outbox_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (id)
relname=fraud_evaluation_outbox | conname=uk_fraud_outbox_evaluation | convalidated=t | pg_get_constraintdef=UNIQUE (evaluation_id)
relname=fraud_evaluations | conname=fraud_evaluations_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (id)
relname=fraud_evaluations | conname=fraud_evaluations_transaction_id_key | convalidated=t | pg_get_constraintdef=UNIQUE (transaction_id)
relname=rule_config | conname=rule_config_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (rule_name)
relname=rule_config_parameters | conname=fkh2hcuh8dxw0t8xwiqcfprob3o | convalidated=t | pg_get_constraintdef=FOREIGN KEY (rule_name) REFERENCES rule_config(rule_name)
relname=rule_config_parameters | conname=rule_config_parameters_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (param_key, rule_name)
relname=rule_results | conname=fkn8rsnd2s85m3a76milkodoj8h | convalidated=t | pg_get_constraintdef=FOREIGN KEY (evaluation_id) REFERENCES fraud_evaluations(id)
relname=rule_results | conname=rule_results_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (id)
relname=simulated_authorization_replays | conname=simulated_authorization_replays_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (replay_key)
relname=system_audit_events | conname=system_audit_events_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (id)
relname=system_change_proposals | conname=system_change_proposals_pkey | convalidated=t | pg_get_constraintdef=PRIMARY KEY (id)
relname=system_change_proposals | conname=system_change_proposals_status_check | convalidated=t | pg_get_constraintdef=CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying])::text[])))
DFR-CATALOGUE indexes
tablename=api_keys | indexname=api_keys_client_name_key | indexdef=CREATE UNIQUE INDEX api_keys_client_name_key ON public.api_keys USING btree (client_name)
tablename=api_keys | indexname=api_keys_pkey | indexdef=CREATE UNIQUE INDEX api_keys_pkey ON public.api_keys USING btree (id)
tablename=api_keys | indexname=idx_ak_active | indexdef=CREATE INDEX idx_ak_active ON public.api_keys USING btree (active)
tablename=api_keys | indexname=idx_ak_role | indexdef=CREATE INDEX idx_ak_role ON public.api_keys USING btree (role)
tablename=fraud_evaluation_outbox | indexname=fraud_evaluation_outbox_pkey | indexdef=CREATE UNIQUE INDEX fraud_evaluation_outbox_pkey ON public.fraud_evaluation_outbox USING btree (id)
tablename=fraud_evaluation_outbox | indexname=idx_fraud_outbox_due | indexdef=CREATE INDEX idx_fraud_outbox_due ON public.fraud_evaluation_outbox USING btree (status, next_attempt_at)
tablename=fraud_evaluation_outbox | indexname=uk_fraud_outbox_evaluation | indexdef=CREATE UNIQUE INDEX uk_fraud_outbox_evaluation ON public.fraud_evaluation_outbox USING btree (evaluation_id)
tablename=fraud_evaluations | indexname=fraud_evaluations_pkey | indexdef=CREATE UNIQUE INDEX fraud_evaluations_pkey ON public.fraud_evaluations USING btree (id)
tablename=fraud_evaluations | indexname=fraud_evaluations_transaction_id_key | indexdef=CREATE UNIQUE INDEX fraud_evaluations_transaction_id_key ON public.fraud_evaluations USING btree (transaction_id)
tablename=fraud_evaluations | indexname=idx_fe_customer_id | indexdef=CREATE INDEX idx_fe_customer_id ON public.fraud_evaluations USING btree (customer_id)
tablename=fraud_evaluations | indexname=idx_fe_decision | indexdef=CREATE INDEX idx_fe_decision ON public.fraud_evaluations USING btree (decision)
tablename=fraud_evaluations | indexname=idx_fe_evaluated_at | indexdef=CREATE INDEX idx_fe_evaluated_at ON public.fraud_evaluations USING btree (evaluated_at)
tablename=rule_config | indexname=rule_config_pkey | indexdef=CREATE UNIQUE INDEX rule_config_pkey ON public.rule_config USING btree (rule_name)
tablename=rule_config_parameters | indexname=rule_config_parameters_pkey | indexdef=CREATE UNIQUE INDEX rule_config_parameters_pkey ON public.rule_config_parameters USING btree (param_key, rule_name)
tablename=rule_results | indexname=idx_rr_evaluation_id | indexdef=CREATE INDEX idx_rr_evaluation_id ON public.rule_results USING btree (evaluation_id)
tablename=rule_results | indexname=rule_results_pkey | indexdef=CREATE UNIQUE INDEX rule_results_pkey ON public.rule_results USING btree (id)
tablename=simulated_authorization_replays | indexname=simulated_authorization_replays_pkey | indexdef=CREATE UNIQUE INDEX simulated_authorization_replays_pkey ON public.simulated_authorization_replays USING btree (replay_key)
tablename=system_audit_events | indexname=system_audit_events_pkey | indexdef=CREATE UNIQUE INDEX system_audit_events_pkey ON public.system_audit_events USING btree (id)
tablename=system_change_proposals | indexname=system_change_proposals_pkey | indexdef=CREATE UNIQUE INDEX system_change_proposals_pkey ON public.system_change_proposals USING btree (id)
DFR-CATALOGUE sequences
DFR-CATALOGUE triggers
tgname=system_audit_events_append_only | relname=system_audit_events | tgenabled=O | pg_get_triggerdef=CREATE TRIGGER system_audit_events_append_only BEFORE DELETE OR UPDATE ON public.system_audit_events FOR EACH ROW EXECUTE FUNCTION prevent_system_audit_event_mutation()
tgname=system_audit_events_no_truncate | relname=system_audit_events | tgenabled=O | pg_get_triggerdef=CREATE TRIGGER system_audit_events_no_truncate BEFORE TRUNCATE ON public.system_audit_events FOR EACH STATEMENT EXECUTE FUNCTION prevent_system_audit_event_mutation()
DFR-CATALOGUE functions
proname=prevent_system_audit_event_mutation | pg_get_function_identity_arguments= | pg_get_functiondef=CREATE OR REPLACE FUNCTION public.prevent_system_audit_event_mutation()
 RETURNS trigger
 LANGUAGE plpgsql
AS $function$
BEGIN
    RAISE EXCEPTION 'system_audit_events is append-only';
END;
$function$
 | pg_get_userbyid=catalogue_test | proacl=null | prosecdef=f
DFR-CATALOGUE ownership
relname=api_key_customer_scope | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=api_keys | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=api_keys_client_name_key | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=api_keys_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=fraud_evaluation_outbox | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=fraud_evaluation_outbox_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=fraud_evaluations | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=fraud_evaluations_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=fraud_evaluations_transaction_id_key | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_ak_active | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_ak_role | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_fe_customer_id | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_fe_decision | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_fe_evaluated_at | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_fraud_outbox_due | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=idx_rr_evaluation_id | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=rule_config | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=rule_config_parameters | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=rule_config_parameters_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=rule_config_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=rule_results | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=rule_results_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=simulated_authorization_replays | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=simulated_authorization_replays_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=system_audit_events | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=system_audit_events_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=system_change_proposals | relkind=r | pg_get_userbyid=catalogue_test | relacl=null
relname=system_change_proposals_pkey | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
relname=uk_fraud_outbox_evaluation | relkind=i | pg_get_userbyid=catalogue_test | relacl=null
DFR-CATALOGUE schemas
nspname=information_schema | pg_get_userbyid=catalogue_test | nspacl={catalogue_test=UC/catalogue_test,=U/catalogue_test}
nspname=pg_catalog | pg_get_userbyid=catalogue_test | nspacl={catalogue_test=UC/catalogue_test,=U/catalogue_test}
nspname=pg_toast | pg_get_userbyid=catalogue_test | nspacl=null
nspname=public | pg_get_userbyid=pg_database_owner | nspacl={pg_database_owner=UC/pg_database_owner,=U/pg_database_owner}
DFR-CATALOGUE extensions
extname=plpgsql | extversion=1.0
DFR-CATALOGUE roles
rolname=catalogue_test | rolsuper=t | rolinherit=t | rolcreaterole=t | rolcreatedb=t | rolcanlogin=t | rolbypassrls=t
rolname=pg_checkpoint | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_create_subscription | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_database_owner | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_execute_server_program | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_monitor | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_read_all_data | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_read_all_settings | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_read_all_stats | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_read_server_files | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_signal_backend | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_stat_scan_tables | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_use_reserved_connections | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_write_all_data | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
rolname=pg_write_server_files | rolsuper=f | rolinherit=t | rolcreaterole=f | rolcreatedb=f | rolcanlogin=f | rolbypassrls=f
DFR-CATALOGUE memberships
pg_get_userbyid=pg_read_all_settings | pg_get_userbyid=pg_monitor | admin_option=f | inherit_option=t | set_option=t
pg_get_userbyid=pg_read_all_stats | pg_get_userbyid=pg_monitor | admin_option=f | inherit_option=t | set_option=t
pg_get_userbyid=pg_stat_scan_tables | pg_get_userbyid=pg_monitor | admin_option=f | inherit_option=t | set_option=t
DFR-CATALOGUE default-acl
DFR-B02-01A END fresh catalogue
```

## B02-01B — Historical fixture execution plan
PR #150 merged at 43f19c2295f2942abb84b027415a8d33391e7cf2; fresh capture accepted. Separate test/evidence PR #151 head a0406aaf52365dd30bc2da5f2f82abb14318a143 introduces a portable probe and matrix workflow. Historical candidate c61ba533b59c2db4d0c8f733c209e983cadd6cd4 is the parent of authorization replay entity introduction fa7535dba706bfed7939c548476e1177dc7c8d95; historical test source confirms Java 25 and PostgreSQL Testcontainers patterns. Current comparison revision 43f19c2295f2942abb84b027415a8d33391e7cf2. Both are independently checked out; only test probe injected. Capture catalogue, schema-only dump without owner/ACL statements, separate catalogue ownership/ACL, image ID and revisions. Require one executed non-skipped test per side. Textual diff requires manual semantic review; no upgrade execution or deployed legacy equivalence claimed. Historical fixture execution and discrepancies NOT YET VERIFIED. B02-01 remains OPEN.

## B02-01B — Executed historical comparison, 2026-11-30
PR #151 head 6ec299fe6bdf93148aa00bf77c91f9e0993dfe08: standard CI 46372019376 and dedicated run 46372019378 SUCCESS. Previous runs 46369534812 and 46370323496 rejected skipped tests; Docker API 1.41 settings copied from existing CI resolved execution. Checkout logs confirm legacy c61ba533b59c2db4d0c8f733c209e983cadd6cd4 and fresh 43f19c2295f2942abb84b027415a8d33391e7cf2. Harness marker revision 5ee1c294d09d68e4c8a38f7da9e915a3d1e023c7 is workflow merge SHA, not application SHA. Legacy job 141690813705: 1 test, 0 failures/errors/skips, 41.23s; fresh job 141690813159: same counters, 40.45s. Both BEGIN/END markers and nonempty dump/image-ID gates passed. Comparison job 141691761470 passed. Artifact IDs/digests: legacy 15355525188 sha256:733b8620d5cdb9b68f5f76e656fb9ec81e520d0b03d07367600afea57decce75; fresh 15355061788 sha256:64c81306c01b2ce1ab40ee4dc81799bf75b88426edd2dea223a37472f16effe0; comparison 15355455447 sha256:24effa16c0e8bd5a2e41b82dcafd84776186cd5a8f1c4c2068296e0e5b546b96. Artifact metadata and complete diff inspected via CI logs, not archive contents. Digests are ZIP digests, not registry image digests.

Observed normalized DDL changes: nullable outbox lease_expires_at timestamptz(6) and claim_token uuid; new simulated_authorization_replays table with five NOT NULL columns and replay_key PK; nullable system_change_proposals.atm_config_baseline varchar(64). No other textual differences reported (including standalone indexes, functions, triggers); ownership/ACL excluded from dumps, separate catalogue comparison not yet inspected. Rule config tables unchanged in diff. Migration must distinguish old/current catalogs, preserve existing rows, add lease columns without inventing claims, create replay table without fabricating history, preserve null legacy proposal baseline and require explicit governance for pending proposals. Do not baseline old schema as current; validate upgrade paths and Hibernate validate after migration. Historical fixture is source-derived, not deployed DB proof. No actual upgrade run, data parity or restricted privilege proof. B02-01B execution/diff accepted; full catalogue/ACL comparison and registry digest provenance remain open. PR #151 not merged.

### Actual normalized schema diff from CI
```diff
--- comparison/legacy.sql	2026-11-30 07:15:28.518595411 +0000
+++ comparison/fresh.sql	2026-11-30 07:15:28.519595411 +0000
@@ -35,8 +35,10 @@
     risk_score integer NOT NULL,
     created_at timestamp(6) with time zone NOT NULL,
     evaluated_at timestamp(6) with time zone NOT NULL,
+    lease_expires_at timestamp(6) with time zone,
     next_attempt_at timestamp(6) with time zone NOT NULL,
     published_at timestamp(6) with time zone,
+    claim_token uuid,
     evaluation_id uuid NOT NULL,
     id uuid NOT NULL,
     status character varying(16) NOT NULL,
@@ -79,6 +81,13 @@
     rule_name character varying(100) NOT NULL,
     reason text
 );
+CREATE TABLE public.simulated_authorization_replays (
+    response_code character varying(2) NOT NULL,
+    created_at timestamp(6) with time zone NOT NULL,
+    context_fingerprint character varying(64) NOT NULL,
+    replay_key character varying(64) NOT NULL,
+    request_fingerprint character varying(64) NOT NULL
+);
 CREATE TABLE public.system_audit_events (
     occurred_at timestamp(6) with time zone NOT NULL,
     id uuid NOT NULL,
@@ -97,6 +106,7 @@
     updated_at timestamp(6) with time zone NOT NULL,
     id uuid NOT NULL,
     status character varying(16) NOT NULL,
+    atm_config_baseline character varying(64),
     rule_name character varying(64) NOT NULL,
     approver_id character varying(200),
     proposer_id character varying(200) NOT NULL,
@@ -121,6 +131,8 @@
     ADD CONSTRAINT rule_config_pkey PRIMARY KEY (rule_name);
 ALTER TABLE ONLY public.rule_results
     ADD CONSTRAINT rule_results_pkey PRIMARY KEY (id);
+ALTER TABLE ONLY public.simulated_authorization_replays
+    ADD CONSTRAINT simulated_authorization_replays_pkey PRIMARY KEY (replay_key);
 ALTER TABLE ONLY public.system_audit_events
     ADD CONSTRAINT system_audit_events_pkey PRIMARY KEY (id);
 ALTER TABLE ONLY public.system_change_proposals
```

## B02-01 final archive review
Independently downloaded all three ZIPs from run 46372019378; SHA256 matches recorded artifact digests and ZIP CRC checks passed. Both XML reports show 1 test, 0 failures/errors/skips (legacy 41.233s, fresh 40.448s). Application and harness revision manifests match checkout logs. Both catalogues report PostgreSQL 16.16, read-only on, same image ID sha256:f2f98726820d0342055351c6e9d36e705f5bfffb3dd53ff556325114b08afb6d; registry manifest digest not captured and cannot be inferred. Legacy/fresh counts: tables 9/10, columns 69/77, constraints 15/16, indexes 18/19, triggers 2/2, public relations 27/29. Catalogue comparison confirms only added replay PK/index in constraint/index sections, identical function and trigger sections, identical schemas/roles/memberships/extensions/default ACL sections. Ownership delta only replay table and PK index, both catalogue_test with null ACL. Both fixtures use catalogue_test superuser with create role/database and bypass RLS; public schema owned by pg_database_owner with owner UC and PUBLIC U. No custom default ACL entries. No effective restricted-runtime privilege claim. Prior documentation head c86f9bdd1d50897af0b68865e1f4b3ca81709bb2 CI 46372601434 SUCCESS. Archive review accepted for bounded source-derived fixture scope; registry manifest digest remains a provenance gap, not silently waived. No deployed legacy equivalence, upgrade execution or data preservation demonstrated. PR #151 remains open pending disposition of provenance gap. B02-01 remains open until that disposition.

## B02-01 Option A — final digest-pinned execution
PR #151 head 21c4e09b440158948240b6ba6545165bcc494ac7: standard CI 46374323669 success; dedicated run 46374323672 all four jobs success (resolve 141698162501, legacy 141698225834, fresh 141698225736, compare 141699352794). Registry reference postgres@sha256:f2f98726820d0342055351c6e9d36e705f5bfffb3dd53ff556325114b08afb6d; expected and actual image IDs reported as the same SHA256 value. These are separately captured Docker-reported fields, not a claim that registry and configuration digests are generally interchangeable. Both fixtures PostgreSQL 16.16; XML independently inspected: legacy 33.896s, fresh 33.041s, each 1 test, zero failures/errors/skips. Application revisions unchanged; harness merge revision ae3b09da31f45480b076f4ef47fa8b23ee53bfbf. Downloaded archives verified CRC and SHA256: legacy 15356500210 7bb590f21fc0418b790e1756d4870c04de47808926b05f291b85a97186c733c3; fresh 15355996782 aa1b088bff3ef9beda56adff8cfb38f51267523875493a521b510d2a7290ff9a; comparison 15355961783 b3b985cf49608b92d59a1eab818519c3d5b7fd9921ff956cc1d20bc145b7a155. All three archives contain matching registry and expected/actual image identities. Independently normalized both original dumps and matched comparison SQL byte-for-byte; diff reproduces F08–F10. Prior documentation CI 46373815503 passed at b07b0fff2716160f2f6031d2de299a32f62d3fab. Option A evidence accepted for bounded source-derived catalogue scope; final documentation CI and PR151 merge pending. No deployed legacy equivalence, upgrade/data preservation or restricted privilege execution claimed. DFR-B02-02 begins only after closure.

## B02-01 formal closure and B02-02 commencement
B02-01 CLOSED for bounded source-derived catalogue verification. PR149 evidence head 6bd593266fe29040f73ea0ec2900484fe6434c06 CI 46374889015 SUCCESS. PR151 accepted head 21c4e09b440158948240b6ba6545165bcc494ac7 merged as 49c838ccd0ad8cc59383af03ba7561648f443bb6. Future mandatory gates remain NOT RUN: TC-18-B-001–009, 015, 018, 019 and other previously defined cases. Actual populated disposable legacy upgrade, data preservation, rollback/retry, and restricted runtime positive/negative tests required before implementation acceptance. Authorized deployed schema-only export comparison if available; otherwise explicit source-derived limitation. Exact reproduction must reuse recorded registry digest; current workflow resolves once per run, future replay input remains to be implemented/verified.

## B02-02 — Configuration writer inventory (STARTED)
Inventory reference main merge 49c838ccd0ad8cc59383af03ba7561648f443bb6. Initial source findings from B01: RuleConfigSeeder ApplicationRunner existsById/save; RuleConfigService.update save and cache eviction; SystemChangeProposalService approval locks proposal and config and invokes update; FraudRuleController PUT/POST propose only. Revalidate exact revision and enumerate all callers, repository inherited save/delete, native SQL/JDBC, scripts, CI, Compose, Helm, Terraform, operational/manual and external access. Initial exact-tree inventory identifies RuleConfigRepository, RuleConfigSeeder, RuleConfigService, SystemChangeProposalService, FraudRuleController, SystemChangeProposalController, seven docs/sql files. Tree filenames alone do not prove absence of writers. Record each writer identity, operation, transaction/lock, entry point, lifecycle, authorization, fence and verification. External operational writer completeness requires authorized owner confirmation or explicit unresolved risk. Proposed cutover fence must prevent old binaries, startup seeders, manual SQL and privileged automation from changing legacy policy after authoritative head activation; advisory lock alone insufficient. No fence implemented or tested. B02-02 OPEN; no physical schema changes.

## B02-02A repository writer discovery — partial evidence
Exact source ref 49c838ccd0ad8cc59383af03ba7561648f443bb6. WR01 RuleConfigService.update transactional, no actor check or explicit lock in method, findById or new entity, replaces parameters, save, cache eviction; caller must enforce governance. WR02 RuleConfigSeeder ApplicationRunner Order(2), eight defaults, existsById/save, no enclosing transaction or explicit lock; concurrent startup risk untested. WR03 approval transactional, RISK_MANAGER/ADMIN, independent actor, proposal lock then ATM config pessimistic lock, validates persisted parameters and baseline, 409 stale/null, update and audit; non-ATM does not have same baseline/lock. WR04/05 PUT/POST propose only, approve indirect, reject proposal/audit only, role guards. WR06 JpaRepository inherited mutation capabilities, explicit pessimistic JPQL read only. All use configured application datasource, not distinct actor DB logins. WR07 seven SQL files inspected for config references: independent test schema creates config tables; no direct config DML identified in inspected results. WR09 Compose POSTGRES_USER and DB_USER default frauduser, DDL_AUTO update; app default validate. WR10 Kubernetes configmap and Helm postgres username frauduser; WR11 RDS username frauduser and first deploy update comment. Actual deployed privileges unknown. Indexed search rule_config 8, rule_config_parameters 8, RuleConfigRepository 7, ruleConfigService.update 5; corroborates two direct Java writers and one production update caller; index not exact revision proof. Broad file fetch exceeded connector call limit; exhaustive exact-tree source/scripts/workflow scan not completed. WR08 CI and WR12 external writers remain open. Proposed fences: restrict both legacy tables including parameter DML, disable legacy seeding, prevent old binaries from writing, controlled publisher only, preserve non-ATM behavior via explicit scope decision; test direct SQL insert/update/delete/truncate, old binary and seeder, concurrent bootstrap, approved publication and history parity. Do not revoke shared-table writes blindly before non-ATM compatibility design. External owner confirmation or explicit residual risk required. No tests executed. B02-02A remains OPEN.

### B02-02A additional exact-revision batches
At 49c838ccd0ad8cc59383af03ba7561648f443bb6 tree nontruncated. All 12 workflow files and all 39 shell/Python files (8+15+16) fetched and targeted pattern inspected. No direct legacy configuration SQL identified in those patterns. Playwright workflow explicit POST /api/v1/rules/AMOUNT_THRESHOLD/proposals at line 326 is a forged-actor negative test expecting 403, NOT a successful writer; successful maker/checker browser journey is indirect API consumer, inspect frontend test source separately. Payment workflow psql and snapshot export target payment_demo; local ATM scripts JDBC port 5434 payment_demo. Payment Compose initdb mounts only payment lifecycle and ATM evidence SQL. Kubernetes deploy script describes RDS rather than in-cluster DB. Bootstrap workflows indirectly start seeder. Indexed searches EntityManager 2, JdbcTemplate 5, nativeQuery 1, DriverManager 25 (all returned paths tests), createNativeQuery 0, @Modifying 0, psycopg 0, initdb 1; not exhaustive exact-ref evidence. Exact source confirms DurableSimulatedAuthorizationService JDBC only transaction advisory lock for replay, repository saveAndFlush replay entity; outbox native queries read/lock outbox; audit initializer startup DDL creates/replaces function and conditionally triggers, must migrate to owner-controlled DDL; API key seeder writes keys not config; RuleConfigCache reads findAll. Stale proposal integration test JDBC reads parameters/audit. No additional direct config writer found. Remaining exact scan of all Java files and other executable types (frontend JS/TS, Dockerfiles, build/config files) not completed; targeted pattern scan not semantic proof. External operational identities unverified. B02-02A remains open; no tests run. 

### B02-02A executable discovery continuation and consolidated writer register
Pinned source 49c838ccd0ad8cc59383af03ba7561648f443bb6. React App.tsx proposal/decision handlers -> api.ts -> BFF index.js lines 507–524 permission-gated propose/approve/reject -> signed actor assertion -> Java governance. No direct DB write in inspected path. maker-checker.spec.ts lines 110–164 confirms actual intended independent approval, reject, self 403, stale 409, audit; lines 170–209 fresh ISO regression. Source inspection not new execution. All five Dockerfiles, six Maven POMs and frontend package.json targeted inspection: no identified config DML/build migration hook; fraud runtime starts seeder/audit initializer; npm build/start ordinary. Engine rules and engine read config weights/parameters/enabled; evaluation service writes evaluation/outbox; analytics reads; outbox worker/lease publisher mutate outbox only. No additional direct config writer identified. Connector call limit interrupted engine/kafka/security batch; remaining security and other Java files and frontend auxiliary executable files not exhaustively scanned. 
Consolidated register (provisional): WR01 RuleConfigService direct config/parameter DML, application datasource, transactional, no local actor guard or explicit lock; fence legacy mutation, test direct DML and old binary. WR02 RuleConfigSeeder direct missing-row insert, same datasource, separate exists/save, startup authorization; disable after cutover, test concurrent starts. WR03 approval indirect, role/independent actor, transaction proposal then ATM config lock, audit; controlled publisher, stale/rollback tests. WR04/05 REST and WR13 React/BFF indirect, role/permission and signed assertion, downstream transaction/lock, preserve governed endpoints, test forged/self/rejected/approved. WR06 repository capability, same datasource, inherited DML, caller transaction, explicit pessimistic read; restrict DB grants and test delete/truncate/parameter writes. WR07 SQL test schema DDL only, executing identity, migration owner only. WR08 CI indirect bootstrap and governed test changes, disposable DB, retain isolation and regression. WR09–11 Docker/K8s/Terraform configured shared identity and provisioning/startup capability, actual grants unknown; separate identities and validate-only startup. WR12 external operator unknown, require owner confirmation or residual risk. WR14 audit initializer DDL not config writer, application datasource at startup, move DDL to migration and test audit immutability/restricted startup. Shared ATM/non-ATM config boundary remains unresolved; no blanket revoke until compatibility decision. Register provisional, B02-02A OPEN, no new tests or implementation. 

### B02-02A bounded writer-register acceptance
Prior documentation head 99d3e84c0b037d7bac3fa79498ab71a269f5b057 CI 46380146745 SUCCESS. Pinned source 49c838ccd0ad8cc59383af03ba7561648f443bb6. Security classes and SecurityConfig targeted inspection: API key validator reads active keys; CurrentActorContext verifies asserted actor and restricts rule management to SSO_Admin/SSO_RiskManager; verifier validates signed actor; API key admin writes keys, audit service writes audit only. ATM baseline hashes configuration, assessment reads configuration. Remaining 18 frontend JS/TS files targeted scan: mocks, fixtures, proxy, test configuration; fixture contract spawns Vite only. Additional 22 controller/config/query/repository/authorization files targeted scan found no config writer. Nine payment JDBC/client/bootstrap/schema files inspected: JDBC mutations target payment lifecycle/routing/recovery/reversal/evidence, not legacy config. Register WR01–14 accepted as bounded repository-level identified mutation-path inventory, not exhaustive semantic proof: DTOs/models, remaining gateway/transaction/payment Java and other generic or dynamically constructed paths not individually semantically reviewed. External operational writers and actual deployed privileges unknown; residual risk must be resolved or explicitly accepted before cutover. B02-02A bounded discovery CLOSED; B02-02B STARTED (design only). No tests run.
### B02-02B candidate cutover fencing design
Prefer ATM-only versioned authority with controlled non-ATM legacy compatibility, subject to design review. Critical shared evaluator issue: ATM mandatory rule names also used by general FraudRuleEngine; do not assume separate config semantics or freeze general updates silently. Explicitly decide whether shared rule changes publish one revision consumed by both channels or maintain separate channel-specific configuration with approved compatibility semantics; verify general evaluation parity. Candidate DB fence: runtime non-owner/non-superuser, revoke unrestricted legacy DML including parameter table and TRUNCATE, grant only controlled non-ATM mutation capability with explicit allowlist and parent/parameter checks, no direct bypass, no owner/SET ROLE inheritance. Protect INSERT/UPDATE/DELETE including key renames and collection replacement; serialize cutover with real writer exclusion, not advisory lock alone; drain old binaries and disable seeder; verify drift under fence before atomic authority activation. Audit initializer DDL moves to migration. No chosen physical mechanism yet (restricted procedure vs row-aware trigger/RLS with privilege constraints); no implementation. Tests map to TC-18-B-008/009/013/014/015/019 plus explicit shared evaluator/non-ATM parity and restricted startup. External privileged identities cannot be fenced by ordinary grants alone; operational controls required. 

### B02-02B decision — shared configuration compatibility and database fence
Prior head 53f44313457c51761e43470242cbb491dea0b7dc CI 46381469553 SUCCESS. Design recommendation selected for review: Option A shared immutable configuration revisions, separate ATM/general policy memberships and evaluation semantics. Option B independent channel configuration rejected for current scope because it changes existing shared amount/country/time update semantics; future explicit business requirement only. Existing general evaluator behaviour (including weights, enabled flags, ordering, scoring and fallback semantics) must be preserved; no new general rule creation capability implied. Shared change publishes both affected complete policy revisions and heads in one DB transaction with proposal/audit; general-only change affects general head only. Lock affected heads in deterministic channel order, compare expected heads/baselines, reject stale proposal without partial publication; pin each evaluation to one complete revision, fresh admission after commit resolves primary head. ATM mandatory controls remain mandatory; do not silently change existing general semantics. Shared rule disable/invalid legacy state requires explicit compatibility decision, no silent repair. Dynamic creation limited to supported executable templates; membership/channel assignment explicit, no arbitrary code. General read-path adaptation is a necessary compatibility dependency, not authorization for broader feature expansion.
Selected fencing design: revoke unrestricted legacy config and parameter DML (including TRUNCATE) from runtime and publisher after coordinated cutover; no dual authority or dual write. Runtime non-owner/non-superuser/no inherited owner or bypass privileges, read published revisions and permitted unrelated business DML. Dedicated publisher capability via narrowly scoped database publication procedure(s), EXECUTE only, no direct protected table DML; procedure owner NOLOGIN least privilege distinct from schema owner, fixed trusted search_path, qualified objects, revoke PUBLIC execute, no dynamic SQL or arbitrary target, validate proposal status/expected heads/membership/seal, atomic audit and proposal transition; application verified actor and independent checker remain required, database caller is not proof of human identity. Physical connection/transaction integration and procedure security review pending B02-04/05/07. Sealed membership requires DB enforcement against append as well as update/delete. Table privileges primary fence; triggers/constraints enforce immutability/sealing; RLS not selected as primary fence; feature flags/advisory locks coordination only. Drain old binaries and in-flight legacy transactions, disable seeder and runtime audit DDL, establish actual DB writer exclusion on both tables, re-read drift under fence, atomic activation or abort; verify no inherited/PUBLIC/default grants, old credentials, privileged automation. External operator confirmation or explicit residual risk required before cutover; superusers/owners not constrained by ordinary grants. No physical SQL or implementation yet.
Acceptance reconciliation: TC-18-B-002 parity both engines; B-003 invalid/missing shared config fail closed ATM, preserve documented general semantics; B-004 rollback of both heads/proposal/audit on injected failure; B-005 cross-instance/channel membership and key integrity; B-006 sealed append/update/delete rejection; B-008 old binary and general parity; B-009 concurrent legacy writer exclusion and drift; B-010 atomic shared publication and general-only publication; B-011 in-flight pinned revision and post-commit primary read; B-012 historical evidence unchanged; B-013/014 controlled bootstrap and concurrent restart; B-015 distinct login negative DML/DDL/TRUNCATE/SET ROLE and positive permitted reads/business writes/publisher execution, restricted startup; B-016/017 units/order/scoring parity; B-018 clean and populated legacy migration; B-019 stale/pending proposals reject/resubmit. All NOT RUN. Add explicit subscenarios for shared threshold/country/time changes across channels, general-only change leaves ATM head unchanged, concurrent shared vs general proposal stale handling, failure between head updates, unauthorized procedure call and direct legacy parameter mutation. B02-02B design decision recorded for review; not implementation acceptance. External risk and physical mechanism verification remain open.

### B02-02B approval and B02-03 commencement
User approved Option A and implementation through agreed design gates. Prior head 65b11c86200e771c3403465da1727339e6afd302 CI 46382596224 SUCCESS. B02-02B CLOSED for design scope only. B02-03 STARTED. Exact source 49c838ccd0ad8cc59383af03ba7561648f443bb6: ATM constructor copies injected list; filters mandatory names preserving encounter order, checks all mandatory configs enabled/present before evaluation, uses thread-local snapshot and stops at first triggered result. General engine filters enabled rules, submits virtual-thread tasks in list order, collects Future.get in submission order, sums triggered scores capped at 100 and joins triggered names in result order. Execution completion order is not result order. General snapshot propagation cannot be assumed from ATM thread-local scope or Micrometer context capture; verify explicitly in future implementation. Empirical gate TC-18-B-017: five independent full Spring application JVM starts with disposable PostgreSQL/Redis, same pinned source/config; capture actual injected order and ATM filtered order, general allRules/activeRules/result order, no-trigger ATM complete sequence, multi-trigger ATM prefix, missing/disabled mandatory unavailable; record general score/decision and ordered triggered names on controlled synthetic inputs, distinguish completion order. Compare runs without sorting; variation blocks ordinal assignment pending explicit compatibility decision. No production ordering annotations or ordinals yet. Separate test-only harness PR next, zero skips required, retain raw results and provenance. No empirical execution yet; external privileged writers and all physical implementation gates remain open.

### B02-03A empirical ordering acceptance — 2026-11-30
PR #152 exact head 51ac5b4650c0adfcac07fecb725d6a3e4159dfa1; standard CI 46385773195 SUCCESS; dedicated run 46385773290 SUCCESS. Pinned application 49c838ccd0ad8cc59383af03ba7561648f443bb6. Individual jobs 01=141735601178, 02=141735600768, 03=141735601296, 04=141735601075, 05=141735601144: each Surefire tests=1 failures=0 errors=0 skipped=0 and 19 evidence markers. All injected/general all/active sequences: AMOUNT_THRESHOLD, COUNTRY_BLOCKLIST, DUPLICATE_DETECTION, GEOGRAPHIC_ANOMALY, IDEMPOTENCY_CHECK, NEW_ACCOUNT_HIGH_VALUE, TIME_OF_DAY, VELOCITY_CHECK. ATM filtered sequence AMOUNT_THRESHOLD, COUNTRY_BLOCKLIST, TIME_OF_DAY. Normal APPROVED with all three false; multi BLOCKED with only AMOUNT_THRESHOLD true; disabled and missing UNAVAILABLE empty outcomes. General ordered results scores 50,80,0,0,0,0,20,0; capped 100 BLOCKED; reason AMOUNT_THRESHOLD, COUNTRY_BLOCKLIST, TIME_OF_DAY. Compare job 141736872479 downloaded five archives with matching expected SHA256 digests; differences empty for application/harness revision, images, Java and ordering; stable=true. Artifact IDs 15360114025,15361120979,15359834939,15360671824,15361380095; comparison 15360344084. Review based on actual individual logs and CI artifact comparison, not independent ZIP extraction. Recorded image metadata equal, not centrally pinned or actual running image ID independently verified. TC-18-B-017 legacy empirical baseline PASSED bounded EO-01–12; future migrated policy ordering/scoring parity remains NOT RUN. Candidate one-based ordinals follow observed sequences (general 1–8, ATM 1–3); no persistent assignment yet. Five starts not universal Spring ordering guarantee; completion order and virtual-thread immutable snapshot propagation not measured. PR #152 remains open pending merge decision. B02-03A evidence accepted; B02-03 design baseline accepted, physical ordinal constraints and migration regression remain gated. No production changes.

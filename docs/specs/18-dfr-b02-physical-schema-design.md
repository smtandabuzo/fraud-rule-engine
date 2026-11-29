# DFR-B02 — Physical schema and migration design
Status: OPEN, documentation-only design; dependent on B01 PR #148. No implementation or execution claimed.
Parent: [B01 contract](18-dfr-b01-policy-versioning-contract.md).
## Deliverables and gates
- Inventory actual PostgreSQL catalog against all seven JPA entities and two collection tables; compare columns, constraints, indexes, sequences, ownership, defaults and external objects. Use disposable fresh and representative legacy databases; no retained assessor database.
- Inventory external SQL/configuration writers and deployment entry points; identify a write fence that covers non-cooperating writers.
- Specify physical tables, column types, composite keys, channel/instance integrity, ordered membership, sealing and staged pointer constraints. Distinguish staged pointer from future effective head; no runtime switch.
- Define Flyway compatible versions, explicit verified baseline and additive migration order, controlled seed/bootstrap, failure recovery and old-binary compatibility.
- Specify distinct PostgreSQL 16 logins and negative privilege tests, including sealed membership append denial.
- Capture actual evaluator order across at least five independent starts and boundary/multi-trigger evidence before assigning ordinals.
- Map design to TC-18-B-001–019; all NOT RUN, activation cases deferred.
## Scope control
No SQL migrations, Java, dependency, workflow, deployment, cache, UI or activation changes in this PR. No claim of verified catalog, grants or ordering. B01 must merge and this branch be reconciled with main before B02 merge. Physical design review and empirical gates precede implementation.

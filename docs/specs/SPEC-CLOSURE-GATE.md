# Mandatory specification closure gate

> **A specification cannot be marked complete unless its test-case catalogue, automated tests, verification evidence, and known limitations accurately reflect the implementation on the target branch.**

This rule applies to Spec 06 and every subsequent specification; use it when revisiting earlier specifications.

## Required evidence before closure

- [ ] Identify the target branch and exact commit SHA. Reconcile the specification against the actual source and tests at that SHA.
- [ ] Maintain a version-controlled test-case catalogue with stable IDs, requirements, preconditions, steps, expected outcomes, executable test class/method and boundaries.
- [ ] Ensure automated tests cover the accepted scope and relevant negative, replay, concurrency, rollback, recovery and security scenarios; record any excluded cases.
- [ ] Maintain a version-controlled verification evidence register listing exact CI run URL, tested commit SHA, job/test counts, failures, errors, skips, environment and scope. Historical CI success does not verify later commits.
- [ ] Verify through automated tests and review that sensitive payment and customer information is masked or omitted in structured logs, MDC/context fields, request/response logging, and exception/error paths (including stack traces). Record the test methods, CI evidence, and any residual exposure or exclusions; never log raw PAN, authentication secrets, or unmasked personal identifiers.
- [ ] Document known limitations and deferred tests with explicit risk/ownership and no unsupported PASS or production-readiness claims.
- [ ] Reconcile acceptance checkboxes, test catalogue, evidence register and implementation against the target branch; do not mark incomplete requirements complete.
- [ ] Obtain explicit review/approval before merging the specification PR; a green CI run alone is insufficient.

**Closure decision:** PASS only if all items above are satisfied. Otherwise mark OPEN/BLOCKED with the specific gap. If a gap is explicitly accepted and deferred, record its rationale and residual risk, and narrow the claimed scope rather than misrepresenting completion.

**Change discipline:** update tests, catalogue, evidence and limitations in the same PR as the relevant implementation; after a new commit, refresh evidence against the new head SHA.

# Pause checkpoint — PR #6 frontend audit investigation (17 November 2026, evening SAST)

**Owner instruction:** pause work and resume tomorrow. No background work is scheduled. Leave PR #6 OPEN, READY FOR REVIEW and UNMERGED. Do not change local dependencies without operator action.

## GitHub state at pause

- Repository: `smtandabuzo/fraud-rule-engine`
- PR: [#6](https://github.com/smtandabuzo/fraud-rule-engine/pull/6), `spec/09-payment-lifecycle-recovery` → `main`; **open, not draft, unmerged**.
- Verified branch head before this checkpoint: `46303cb1fe304670af4a230078029213d7c1cb1d`. This documentation commit advances the branch head; verify its new SHA on resume.
- [Full ready-for-review CI 44148699709](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/44148699709) at earlier source head `d43c9b3`: Java Build/Test/Coverage **SUCCESS**; Terraform **SUCCESS**; change detection **SUCCESS**; **Frontend Build & Tests FAILURE at `npm audit --audit-level=moderate`**. `npm ci` succeeded; frontend test/build jobs were not reached.
- Credential script lint separately succeeded. Prior ATM Java CI #752–755 passed; Compose fixture #45 passed.
- Branch-protection requirements inaccessible to GitHub integration (403), and reviewer approvals not yet established.
- Deferred Spec 09 requirements: [#9 TC-09-013](https://github.com/smtandabuzo/fraud-rule-engine/issues/9) partial reversal acceptance; [#10 TC-09-014](https://github.com/smtandabuzo/fraud-rule-engine/issues/10) open payment outbox/operability/performance. The 20 November milestone is a **local synthetic demonstration**; these limitations are not equivalent to complete Spec 09 acceptance.

## Frontend audit root cause

- Frontend package manifest and lockfile were confirmed **identical on main and PR #6**. No `frontend/**` files changed in the PR.
- GitHub lockfile included dev-only `picomatch@4.0.7`, `vite@6.4.6`, `vitest@4.1.12`, `tinyglobby@0.2.17`, `fdir@6.5.0`.
- [GHSA-fc5q-39xc-vjpf](https://github.com/advisories/GHSA-fc5q-39xc-vjpf) (picomatch ReDoS) caused **five HIGH findings** in npm audit. Tracked [issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11).
- Operator ran locally in `frontend/`: `npm ci` succeeded; `npm test -- --run` **30/30 PASS** across 3 files; `npm run build` **PASS**; `npm audit --audit-level=moderate` still reported five HIGH findings.
- Operator's `git status --short` before the forced update showed only *untracked root-level* `.venv/`, `node_modules/`, `package-lock.json`, `package.json`. No tracked frontend changes. Do not commit those root files as if they are frontend vulnerability fixes.

## Critical immediate local recovery item

The operator subsequently executed `npm audit fix --force` in `frontend/`. npm warned it **downgraded Vitest from 4.1.12 to 3.1.4** (SemVer major change) and audit became **7 findings: 1 MODERATE, 4 HIGH, 2 CRITICAL**. New findings included `tinypool` critical prototype pollution/RCE advisories and `@vitest/mocker` moderate findings; **picomatch vulnerability remained**. No evidence that this forced downgrade was committed or pushed; **do not assume local state has been restored yet**.

**Operator must first inspect locally from repo root:**

```bash
git status --short
git diff -- frontend/package.json frontend/package-lock.json
```

If and only if the tracked frontend changes are exclusively the accidental forced downgrade, restore:

```bash
git restore -- frontend/package.json frontend/package-lock.json
cd frontend
npm ci
npm ls vitest picomatch tinypool
npm test -- --run
npm run build
npm audit --audit-level=moderate
```

Expect Vitest `4.1.12` and tests/build to work. **Audit may still report the original five HIGH advisories**; do not claim fully remediated. No destructive reset or unreviewed `npm audit fix --force` retry. Do not wipe unrelated untracked root `.venv/` or `node_modules/` without owner permission.

## Next steps on resume

1. Ask operator for local `git status --short` and `npm ls vitest picomatch tinypool` after safe restoration; verify frontend tests/build and audit state.
2. Research compatible patched upstream `picomatch`/Vite/Vitest versions (or explicit time-limited owner-approved risk disposition) rather than disabling CI audit. Track [issue #11](https://github.com/smtandabuzo/fraud-rule-engine/issues/11).
3. If a verified fix exists, commit only reviewed `frontend/package.json`/`frontend/package-lock.json`, confirm `npm ci`, audit, 30 frontend tests and build, and run relevant CI. If not, leave the PR check red and report the blocker.
4. Recheck PR #6 state, exact head, required branch-protection checks and reviewer approval with owner access. **Do not merge without separate explicit authorization.**

**Resume phrase:** “Resume PR #6 — restore frontend dependencies and resolve picomatch audit.”

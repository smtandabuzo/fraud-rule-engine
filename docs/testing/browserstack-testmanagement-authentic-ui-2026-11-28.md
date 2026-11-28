# BrowserStack Test Management — authentic case-list evidence (28 November 2026)

> **Evidence kind:** nine **user-captured, unmodified BrowserStack UI screenshots**, supplied on 28 November 2026, with an accompanying locally prepared HTML review gallery, reading crops and a SHA-256 manifest. This page is the permanent **case-list provenance and index**, not an assertion that those binary screenshots are committed to this repository. The actual screenshot bundle must be attached to a controlled GitHub release or supplied separately to each assessor before marking it independently distributed.

## What an assessor can verify

The captures display the private **Fraud Rule Engine — ATM** BrowserStack Test Management project (`4364577`), on **Test Cases → Repository → All Test Cases**. The BrowserStack interface visibly reports **253 results**, and the provided views contain screenshots of **page 1**, **page 2 (31–60 of 253)** and **page 3 (61–90 of 253)**. Multiple scroll positions make the real case names legible, rather than reconstructing them from the source CSV.

This proves that the **case-list titles were visible in the BrowserStack UI at capture time**. It does **not** prove that all 253 records were exhaustively screenshotted, are unique, have been executed, are currently passing, or remain active now. The repository's separately verified historical inventory and six duplicate logical PW case IDs are documented in [the testing guide](README.md#test-management-case-catalogue) and [the duplicate reconciliation](../browserstack-import/SPEC16_DUPLICATE_RECONCILIATION.md).

| Capture | Page / case family | Representative visible source IDs or scenarios |
| :--- | :--- | :--- |
| 01 · 06:22:34 | Page 1 — browser / maker–checker | PW-009 forbidden self-approval, PW-008 signed maker–checker, PW-002 UUID, PW-001 real Keycloak; MC-011 through MC-007 |
| 02 · 06:22:47 | Page 1 — maker–checker / recovery | MC-007 through MC-001; TC-09-015, TC-09-014, TC-09-013 and TC-09-012 |
| 03 · 06:23:03 | Page 1 — signed evidence and tampering | TC-09-009-V2 timestamp precision, payment/route-state disagreement, retained-state, forensic, audit-tamper |
| 04 · 06:23:21 | Page 2 — authority and atomicity | TC-09-009-V2 audit malformed/legacy, atomic lease and concurrent cases; signed gateway boundary |
| 05 · 06:23:33 | Page 2 — signed ISO and routing | TC-09-009 signed ISO-V2 cases, route snapshots, original routing metadata |
| 06 · 06:23:48 | Page 2 — original-route integrity | TC-09-009 original capture, frozen route, conflict handling, recovery-first; 31–60 / 253 shown |
| 07 · 06:24:04 | Page 3 — processing ownership | TC-09-009 processing ownership, expiry, bypass, failure and recovery cases |
| 08 · 06:24:20 | Page 3 — synthetic fraud and crash | TC-09-009 fraud ownership, orphan recovery, JVM death and issuer race |
| 09 · 06:24:33 | Page 3 — ISO correlation and evidence | TC-09-009 ISO identity/correlation, fenced-write, evidence replay; 61–90 / 253 shown |

## All nine authentic screenshot previews

These **real BrowserStack interface captures**, cropped only to improve reading, are presented here rather than export-derived illustrations. Select an image to view the full-size readable crop in GitHub. The ZIP contains the original, unmodified full-screen screenshots, and the evidence manifest records their SHA-256 hashes.

| Authentic screenshot (click to enlarge) | Captured test-case topics |
| :--- | :--- |
| <a href="evidence/browserstack/bs-catalogue-readable-01.png"><img src="evidence/browserstack/bs-catalogue-readable-01.png" width="500" alt="Authentic BrowserStack Test Management capture 01: PW browser tests and maker–checker entries"></a> | **Capture 01** — PW browser tests and maker–checker entries. [Open readable crop](evidence/browserstack/bs-catalogue-readable-01.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-02.png"><img src="evidence/browserstack/bs-catalogue-readable-02.png" width="500" alt="Authentic BrowserStack Test Management capture 02: MC controls and TC-09 reversal cases"></a> | **Capture 02** — MC controls and TC-09 reversal cases. [Open readable crop](evidence/browserstack/bs-catalogue-readable-02.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-03.png"><img src="evidence/browserstack/bs-catalogue-readable-03.png" width="500" alt="Authentic BrowserStack Test Management capture 03: TC-09-009 signed evidence audit and tamper cases"></a> | **Capture 03** — TC-09-009 signed evidence audit and tamper cases. [Open readable crop](evidence/browserstack/bs-catalogue-readable-03.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-04.png"><img src="evidence/browserstack/bs-catalogue-readable-04.png" width="500" alt="Authentic BrowserStack Test Management capture 04: TC-09-009 atomic/lease and forged-evidence cases"></a> | **Capture 04** — TC-09-009 atomic/lease and forged-evidence cases. [Open readable crop](evidence/browserstack/bs-catalogue-readable-04.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-05.png"><img src="evidence/browserstack/bs-catalogue-readable-05.png" width="500" alt="Authentic BrowserStack Test Management capture 05: TC-09-009 ISO V2 signature checks and routing"></a> | **Capture 05** — TC-09-009 ISO V2 signature checks and routing. [Open readable crop](evidence/browserstack/bs-catalogue-readable-05.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-06.png"><img src="evidence/browserstack/bs-catalogue-readable-06.png" width="500" alt="Authentic BrowserStack Test Management capture 06: TC-09-009 original routing capture and conflicts"></a> | **Capture 06** — TC-09-009 original routing capture and conflicts. [Open readable crop](evidence/browserstack/bs-catalogue-readable-06.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-07.png"><img src="evidence/browserstack/bs-catalogue-readable-07.png" width="500" alt="Authentic BrowserStack Test Management capture 07: TC-09-009 processing ownership and recovery"></a> | **Capture 07** — TC-09-009 processing ownership and recovery. [Open readable crop](evidence/browserstack/bs-catalogue-readable-07.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-08.png"><img src="evidence/browserstack/bs-catalogue-readable-08.png" width="500" alt="Authentic BrowserStack Test Management capture 08: TC-09-009 orphan recovery and JVM termination"></a> | **Capture 08** — TC-09-009 orphan recovery and JVM termination. [Open readable crop](evidence/browserstack/bs-catalogue-readable-08.png) |
| <a href="evidence/browserstack/bs-catalogue-readable-09.png"><img src="evidence/browserstack/bs-catalogue-readable-09.png" width="500" alt="Authentic BrowserStack Test Management capture 09: TC-09-009 ISO identity and evidence replay"></a> | **Capture 09** — TC-09-009 ISO identity and evidence replay. [Open readable crop](evidence/browserstack/bs-catalogue-readable-09.png) |

[Download the original nine screenshots and offline HTML gallery](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-browserstack-catalogue-2026-11-28/BrowserStack_TestManagement_Catalogue_Evidence_2026-11-28.zip)

## Where the authentic images are

The **separate evidence package**, titled `BrowserStack_TestManagement_Catalogue_Evidence_2026-11-28.zip`, contains:

- `index.html`: readable, grouped screenshot gallery with navigation between captures.
- `originals/bs-catalogue-original-01.png` through `09.png`: original uploads preserved **byte-for-byte**.
- `readable_crops/bs-catalogue-readable-01.png` through `09.png`: page content cropped for easier reading, without replacing case text.
- `manifest.json`: capture captions, source filenames, original SHA-256 hashes and evidence limitations.
- `README.md`: archive review instructions.

**Package SHA-256:** `59235af3401ab80a87a71b02987065a4b9755639f0711971d4ce2a1c30edf420`

**Distribution status:** The exact archive is now published in the [GitHub evidence prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-browserstack-catalogue-2026-11-28). [Download the nine original screenshots, readable crops and HTML gallery](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-browserstack-catalogue-2026-11-28/BrowserStack_TestManagement_Catalogue_Evidence_2026-11-28.zip). The GitHub release asset reports SHA-256 `59235af3401ab80a87a71b02987065a4b9755639f0711971d4ce2a1c30edf420`. **Independent recipient download/access and checksum verification remain pending.** The nine readable PNGs are committed to the documentation branch for inline browsing; byte-preserved originals remain in the release ZIP.

## Interpretation boundaries

- BrowserStack **Test Management** records case definitions; BrowserStack **Automate**, JUnit, Playwright and GitHub Actions provide separate execution evidence.
- Titles containing `(CI PENDING)` are **the text of the catalogue title**, not an accepted, live or up-to-date CI status.
- A displayed total of 253 records on 28 November is a historical UI observation, **not** proof of six-case archive completion or all-case unique inventory.
- Project access is private; **assessors must receive the actual screenshot package** if they cannot enter BrowserStack.
- These new screenshots show *case catalogue visibility*. The [historical Spec 16 screenshot prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) contains different original Safari PW-003 execution evidence, and the [24/24 Spec 16 run](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573) is a distinct acceptance record.
- For historical source-case exports and the earlier authenticated inventory (rather than visual proof of the private UI), consult [BrowserStack import provenance](../browserstack-import/README.md), [testing strategy](README.md) and the recorded inventory/duplicate reconciliation. The old export-derived overview illustrations are **superseded** as assessor-facing catalogue visuals; the owner-captured screenshots are the primary evidence.

## Release gate

**Partially complete:** the exact ZIP is published in GitHub releases with a matching digest; validate a fresh independent recipient download/checksum. Do **not** close [independent BrowserStack recipient review #131](https://github.com/smtandabuzo/fraud-rule-engine/issues/131) merely because images were provided in a private chat.

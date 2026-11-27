# Authentic Spec 16 browser screenshots - assessor evidence manifest

**25 November 2026 | Historical screenshots only | Spec 16 CLOSED**

The project owner supplied two original 1920x1080 PNG screenshots. An accompanying **three-page PDF and ZIP** were prepared as an assessor-distributable file bundle titled `Spec16_Assessor_Screenshot_Evidence_2026-11-25.zip`. These **binary assets are not committed to this Git repository**; they must accompany the final submission separately. The names below refer to real owner-provided images, not synthesized illustrations.

| Item | Screenshot file in evidence ZIP | What the actual screenshot establishes | Boundary |
| --- | --- | --- | --- |
| E-01 | `01_BrowserStack_PW003_2of2_PASS.png` | BrowserStack Automate build #12 showed two PW-003 Safari executions, iPhone 15/iOS 17.3 Safari and macOS WebKit, both passed (100%). | Historical focused PW-003 result, **not the full 24-case matrix**. |
| E-02 | `02_Historical_GitHub_Dispatch_Failure.png` | GitHub Actions workflow dispatch of `ios_pw004` initially displayed `Workflow dispatch failed`. | Historical troubleshooting, **not proof of success, an unresolved current failure, or final acceptance**. |

**Original PNG SHA-256 values**, retained byte-for-byte:

- E-01: `56a7e38a2faf6dbb9e754cdf10cdcf456e8fb6c06f22de86718018586fe24e56`
- E-02: `9efef82e54b01681e519ce61a1c86262fbc608a172cb8d3da55ce44b62df2f94`

**Compiled evidence PDF**: `Spec16_BrowserStack_Screenshot_Evidence.pdf`, SHA-256 `58c0e2bc9916bb27b43abf2a5aaafe480ad9694bd1379584cf62932a11ab13d7`; three pages: evidence register, E-01 screenshot, E-02 screenshot.

**Distribution ZIP SHA-256**: `aec74dabd390ede4298ab5c893a91f996eb782c13e2611adc772b8839479fbc6` (prepared outside GitHub). The ZIP includes the two original PNG files, compiled PDF and README with checksum manifest. Assessor must actually receive this binary ZIP or PDF alongside the submission; a path name in this Markdown document is **not a download link**.

## Final acceptance - separate from screenshot scope

- [Accepted composite GitHub Actions run #45651645573](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45651645573) at `efe9e8a12ce4dedbdb82c9c12d43f530495ef6f3`: Windows Chrome 6/6, Android Chrome 6/6, macOS Safari 6/6, iOS Safari 6/6 - **24/24 PASS**.
- [Spec 16 acceptance record](../../specs/16-browserstack-compatibility-acceptance.md) is the authoritative technical description. This acceptance consists of multiple SDK invocations aggregated by GitHub Actions; do not claim that E-01 is a screenshot of the 24/24 run.
- **No additional browser executions or changes to Spec 16 acceptance are requested.** These attachments do not prove live Keycloak/ISO/production release readiness.

## Evidence-only GitHub distribution — 27 November 2026

The project owner published a [Spec 16 evidence-only prerelease](https://github.com/smtandabuzo/fraud-rule-engine/releases/tag/evidence-spec16-2026-11-27) with an independently uploaded [downloadable evidence ZIP](https://github.com/smtandabuzo/fraud-rule-engine/releases/download/evidence-spec16-2026-11-27/Spec16_BrowserStack_Evidence_Distribution_2026-11-27.zip). GitHub's release API confirms asset ID `800221250`, state `uploaded`, and SHA-256 `18cb9f6cc671ad4637e95863ce583125acaa50ac2b7da488e6fecf5eb1f4d6fc`. The local ZIP hash previously matched this value; the original PDF was opened and its three pages inspected. This **new distribution ZIP** contains the original historical PDF and a checksum manifest; it is separate from the originally prepared 25 November ZIP (whose checksum is retained above).

The release has an actual asset under **Assets**, not just a Markdown filename or GitHub-generated source archive. The screenshots are historical PW-003 and dispatch-failure evidence, **not** the final 24/24 matrix. The repository itself has not received binary screenshots.

**Remaining BS-DIST-02 verification:** the release asset has not yet been downloaded by an independent reviewer with the intended GitHub permissions. Ask a separate reviewer to open the release, download the ZIP, verify `sha256sum` and `sha256sum -c SHA256SUMS`, and open the three-page PDF without BrowserStack authentication. If this private repository is access-controlled, GitHub authorization is still required. Record the reviewer/date/result before claiming independently verified distribution. No new BrowserStack execution is necessary.

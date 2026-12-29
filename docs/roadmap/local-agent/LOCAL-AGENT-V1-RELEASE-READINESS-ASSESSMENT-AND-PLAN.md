# OpenAutomate Local Agent V1 — Release Readiness & Distribution Assessment and Implementation Plan

> **Document Type:** Release Readiness Assessment & Phased Implementation Plan (Planning-Only; Implementation NOT Authorized)  
> **Repository:** `/Users/shivam/Desktop/open-automate`  
> **Branch / Verified HEAD:** `local_agent` @ `f83ab638c7bf2c17b0a1668a9c6820815962914e`  
> **Verified GitHub Actions Run:** [Run 49196084785](https://github.com/shivam2894/open-automate/actions/runs/49196084785)  
> **Frozen Architecture Baseline:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`)  
> **Overall Release Disposition:** **BLOCKED** *(Cross-platform unsigned CI is **PASS** across all 4 platforms, but signed production `STABLE` release readiness is blocked by missing signing/notarization runner setup & credentials, a `verify-release.sh` `STABLE` gate conflict with unsigned Linux `.deb`, unverified Windows `.msi` install, and missing server-side `dist-dir` release publishing).*

---

## A. Executive Summary

OpenAutomate Local Agent V1 has achieved a **full four-platform unsigned CI pass** in GitHub Actions [Run 49196084785](https://github.com/shivam2894/open-automate/actions/runs/49196084785) (`f83ab638`), confirming that the standalone Java 21 `jlink` + `jpackage` installers build and pass automated unit/Playwright verification on:
- **Linux `x86_64`** (`ubuntu-24.04`, `.deb`)
- **Windows `x86_64`** (`windows-latest`, `.msi`)
- **macOS `x86_64`** (`macos-15-intel`, `.dmg`)
- **macOS `ARM64`** (`macos-15`, `.dmg`)
- **Real-Backend Packaged E2E** (`Stage 6B` on `ubuntu-24.04` with Testcontainers PostgreSQL & Redis)

However, **moving from verified unsigned CI builds to a production-ready, signed, distributable `STABLE` release is currently BLOCKED** by concrete gaps verified in the repository:
1. **External signing & notarization credentials** (`APPLE_SIGNING_IDENTITY`, `APPLE_NOTARY_PROFILE`, `WINDOWS_CERT_THUMBPRINT`) are not configured/verified, and the workflow does not yet import `.p12` / `.pfx` certificates or `notarytool` profiles onto ephemeral CI runners.
2. **Linux `.deb` `STABLE` gate conflict:** `package-linux.sh` does not sign `.deb` packages, while `verify-release.sh` blocks any `STABLE` release if any artifact has `signed=false` / `UNSIGNED_DEV_BUILD`.
3. **Stage 8 publishing gap:** `Stage 8` uploads a GitHub Actions workflow artifact (`openautomate-local-agent-release-<version>`) but does not publish a GitHub Release or sync artifacts to the OpenAutomate server's `openautomate.local-agent.dist-dir`.
4. **Clean-machine & Windows `.msi` install gap:** `Stage 5` on Windows only checks `.msi` existence and SHA-256 (it does not install or launch the `.msi`), and clean-machine VM install/upgrade/Gatekeeper/SmartScreen tests have not been executed.
5. **End-user UX & documentation gap:** `AddLocalAgentModal.tsx` still instructs users to run `java -jar openautomate-local-agent.jar` ("Java 21+") rather than the installed native binary, and no non-technical end-user Installation & Troubleshooting Guide exists.

All frozen **Revision 2.6** architecture decisions (`LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `PERSONAL_AGENT`, Sections 14 & 15, pairing/credential security, fencing, 15s/90s/120s recovery) remain preserved without modification.

---

## B. Existing Capabilities (Verified in Source & CI)

| Area | Status | Evidence |
|---|---|---|
| **Cross-Platform CI Build & Tests** | **Implemented & Verified** | [local-agent-release.yml](file:///Users/shivam/Desktop/open-automate/.github/workflows/local-agent-release.yml); Run `49196084785`: `Stage 1-3` PASS, `Stage 6B` PASS, all 4 `native-matrix` targets PASS (`macos-arm64` 18/18, `macos-x86_64` 18/18, `linux-x86_64`, `windows-x86_64`). |
| **Self-Contained `jlink` + `jpackage` Packaging** | **Implemented & Verified** | [build-runtime.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/common/build-runtime.sh), [package-macos.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/macos/package-macos.sh), [package-windows.ps1](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/windows/package-windows.ps1), [package-linux.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/linux/package-linux.sh). |
| **Manifest & SHA-256 Generation** | **Implemented & Verified** | [generate-manifest.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/common/generate-manifest.sh) dynamically hashes installers, writes `.sha256` sidecars, detects OS/arch, and records `signingStatus`. |
| **Release Gate Validator** | **Implemented & Verified** | [verify-release.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/common/verify-release.sh) verifies file presence, byte sizes, SHA-256, `.sha256` sidecars, and blocks `SIGNING_FAILED` or unsigned `STABLE` artifacts. |
| **Backend Download API** | **Implemented & Verified** | [LocalAgentDownloadController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/LocalAgentDownloadController.java) (`/manifest`, `/artifacts/{filename}`, `/release-notes`) with path-traversal protection, `ETag`, `Content-Length`, and `emptyManifest()` fallback. |
| **Frontend Download & Agent Management UI** | **Implemented & Verified** | [LocalAgentsPage.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/LocalAgentsPage.tsx), [localAgents.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/localAgents.ts), [AddLocalAgentModal.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/components/localagent/AddLocalAgentModal.tsx). |
| **OS Credential Storage & Instance Lock** | **Implemented & Verified** | [CredentialStoreFactory.java](file:///Users/shivam/Desktop/open-automate/local-agent/src/main/java/com/openautomate/localagent/credentials/CredentialStoreFactory.java), macOS Keychain, Windows Credential Manager, Linux Secret Service (`secret-tool`), headless Linux `EphemeralMemoryCredentialStoreProvider` default, persistent `agent.lock`. |
| **Background Service Helpers** | **Implemented (Not Clean-VM Verified)** | [install-launchagent.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/macos/install-launchagent.sh), [install-systemd-user.sh](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/linux/install-systemd-user.sh), [install-startup-task.ps1](file:///Users/shivam/Desktop/open-automate/local-agent/packaging/windows/install-startup-task.ps1), and matching `uninstall-*` scripts. |

---

## C. Outstanding Gaps (Supported by Repository Evidence)

### Assessment Area A — Code Signing & Notarization
1. **No CI Keychain/Certificate Import on macOS (`local-agent-release.yml:144-145`):** The workflow passes `APPLE_SIGNING_IDENTITY` and `APPLE_NOTARY_PROFILE`, but never imports a base64 `.p12` Developer ID Application certificate into a temporary macOS keychain or stores `notarytool` credentials on the ephemeral runner.
2. **Gatekeeper Failure Masked & Un-notarized `.signed` Marker (`package-macos.sh:79-92`):**
   - `spctl -a -vv -t install "${TARGET_DMG}" || true` silently ignores Gatekeeper errors.
   - If `APPLE_SIGNING_IDENTITY` is set without `APPLE_NOTARY_PROFILE`, `package-macos.sh` still touches `${TARGET_DMG}.signed`, allowing an un-notarized DMG to pass as `SIGNED_RELEASE`.
3. **No CI Certificate Import on Windows (`local-agent-release.yml:155`):** The workflow passes `WINDOWS_CERT_THUMBPRINT`, but never imports a `.pfx` Authenticode certificate into `Cert:\CurrentUser\My` on `windows-latest`.
4. **Linux `.deb` `STABLE` Gate Conflict (`verify-release.sh:66-73` vs `package-linux.sh`):** `package-linux.sh` produces an unsigned `.deb` (`UNSIGNED_DEV_BUILD`), which `verify-release.sh` unconditionally rejects when `RELEASE_CHANNEL=STABLE`.

### Assessment Area B — Release Workflow (`local-agent-release.yml`)
5. **No 4-Platform Completeness Check in `Stage 8` (`verify-release.sh`):** `verify-release.sh` checks `len(artifacts) > 0` rather than asserting all 4 expected targets (`macos/x86_64`, `macos/arm64`, `windows/x86_64`, `linux/x86_64`) exist in `dist-staging`.
6. **No External Release Publishing / Server Sync in `Stage 8` (`local-agent-release.yml:290-295`):** `Stage 8` only uploads a workflow artifact; it does not create a GitHub Release or deploy `dist-staging/*` to the OpenAutomate backend's `openautomate.local-agent.dist-dir`.
7. **Windows `Stage 7` Skipped (`local-agent-release.yml:211-214`):** `Stage 7` has `if: matrix.platform != 'windows'`; Windows only runs `Stage 8` validation later.
8. **No Documented Release Rollback / Withdrawal Procedure.**

### Assessment Area C — Artifact Integrity & Download Distribution
9. **`openautomate.local-agent.dist-dir` Not Wired in Server Deployment:** `LocalAgentDownloadController.java:44` defaults to `local-agent/dist`, and neither `Jenkinsfile` nor server deployment configs currently populate or mount a release bundle there.
10. **Frontend UX Gaps (`LocalAgentsPage.tsx:386-446`):**
    - `detectUserPlatform()` checks OS only, not CPU architecture (`arm64` vs `x86_64`), so both macOS `.dmg` cards show `Recommended`.
    - SHA-256 is truncated (`art.sha256.slice(0, 16)…`) with no copy button or `.sha256` sidecar download link.

### Assessment Area D & F — Clean-Machine Verification & End-User Docs
11. **Windows `.msi` Never Installed in CI (`local-agent-release.yml:178-185`):** `Stage 5` on Windows only checks `.msi` file presence and SHA-256; it does not run `msiexec` install, `version`/`doctor`/`status`, or uninstall.
12. **No Clean-VM Upgrade/Uninstall/Startup-Task Verification:** Upgrade-over-existing-install, macOS Gatekeeper UX, Windows SmartScreen reputation, and background service scripts (`install-launchagent.sh`, `install-systemd-user.sh`, `install-startup-task.ps1`) have not been tested on clean end-user VMs.
13. **User-Facing Pairing & Docs Mismatch (`AddLocalAgentModal.tsx:195,250`):** Modal still references `java -jar openautomate-local-agent.jar` and `(Java 21+)` instead of the installed native executable, and no standalone plain-language User Installation & Troubleshooting Guide exists.

---

## D. External Dependencies Required

| Dependency | Purpose | Current State |
|---|---|---|
| **Apple Developer Program Account + Developer ID Application `.p12` + Password** | Sign macOS `.app` (Intel & ARM64) with Hardened Runtime | **Missing / Unconfigured** (`APPLE_SIGNING_IDENTITY` secret unverified; `.p12` import step missing) |
| **Apple App Store Connect API Key / App-Specific Password** | `xcrun notarytool` notarization & stapling | **Missing / Unconfigured** (`APPLE_NOTARY_PROFILE` secret unverified; keychain profile setup missing) |
| **Windows Authenticode Code-Signing `.pfx` + Password (EV or OV + TSA)** | Sign Windows `.msi` (`signtool.exe`) & mitigate SmartScreen | **Missing / Unconfigured** (`WINDOWS_CERT_THUMBPRINT` secret unverified; `.pfx` import step missing) |
| **GPG Signing Key *(only if `.deb` GPG signing is chosen)*** | Sign `.deb` via `dpkg-sig` / `debsigs` or APT repo metadata | **Decision Needed** (either GPG-sign `.deb` or update `STABLE` gate policy for `.deb` + SHA-256) |
| **Clean Test VMs** | Verify clean install, upgrade, Gatekeeper, SmartScreen, background services | **External Test Environment Needed** (macOS Intel, macOS ARM64, Windows 10/11, Ubuntu 24.04 Desktop & Headless) |

---

## E. Phased Implementation Plan (Assessment-Only; Not Yet Authorized)

### Phase R1 — Signing & Notarization CI Readiness
- **Objective:** Enable real macOS signing/notarization/stapling and Windows Authenticode signing inside GitHub Actions, and resolve the Linux `.deb` `STABLE` gate policy.
- **Scope:** CI keychain/certificate import, `package-macos.sh` strict Gatekeeper/notary checks, `package-windows.ps1` verification, and Linux `.deb` signing or explicit `STABLE` gate rule.
- **Reuse:** Existing `package-macos.sh`, `package-windows.ps1`, `entitlements.plist`, `verify-release.sh`.
- **Required Changes:**
  - Add temporary macOS keychain import (`APPLE_CERT_P12_BASE64`, `APPLE_CERT_PASSWORD`) and `notarytool store-credentials` setup in `.github/workflows/local-agent-release.yml` (with `always()` cleanup).
  - Remove `|| true` from `spctl` in `package-macos.sh` and require `APPLE_NOTARY_PROFILE` before writing `.signed` when signing is enabled.
  - Add Windows `.pfx` import (`WINDOWS_CERT_PFX_BASE64`, `WINDOWS_CERT_PASSWORD`) before `package-windows.ps1`.
  - Resolve Linux `.deb` `STABLE` policy: either GPG-sign `.deb` (`dpkg-sig`) and emit `.signed`, or explicitly document and allow verified unsigned `.deb` + `.sha256` in `verify-release.sh` for direct-download `.deb` distribution.
- **Files Likely Modified:** `.github/workflows/local-agent-release.yml`, `local-agent/packaging/macos/package-macos.sh`, `local-agent/packaging/linux/package-linux.sh`, `local-agent/packaging/common/verify-release.sh`.
- **Dependencies:** External Apple & Windows certificates/secrets (Section D).
- **Acceptance Criteria:** Dry-run `RELEASE_CANDIDATE` (`local-agent-v*-rc*`) produces signed+notarized+stapled `.dmg`s (`spctl -a -vv -t install` passes) and Authenticode-signed `.msi` (`Get-AuthenticodeSignature` `Valid`), and passes `verify-release.sh`.

### Phase R2 — Release Workflow Hardening & Distribution Sync
- **Objective:** Prevent incomplete releases and automate external distribution & server manifest availability.
- **Scope:** 4-platform completeness gate in `Stage 8`, Windows `Stage 5` `.msi` install verification, GitHub Release publishing, server `dist-dir` deployment wiring, and rollback runbook.
- **Reuse:** Existing `Stage 8`, `generate-manifest.sh`, `verify-release.sh`, `LocalAgentDownloadController.java`.
- **Required Changes:**
  - Enhance `verify-release.sh` (or `Stage 8`) with `--require-targets=macos-x86_64,macos-arm64,windows-x86_64,linux-x86_64` for `RELEASE_CANDIDATE` / `STABLE`.
  - Add `msiexec /i ... /qn` + `version`/`doctor`/`status` + `msiexec /x` verification in Windows `Stage 5`.
  - Add GitHub Release upload in `Stage 8` (for tags/dispatch) and document/wire how OpenAutomate server deployments populate `openautomate.local-agent.dist-dir`.
  - Document release withdrawal/rollback steps (delete/yank GitHub Release, remove/replace `dist-dir` bundle, verify `/api/v1/downloads/local-agent/manifest` returns `available: false` or previous version).
- **Files Likely Modified:** `.github/workflows/local-agent-release.yml`, `local-agent/packaging/common/verify-release.sh`, deployment config (`Jenkinsfile` / env docs).
- **Dependencies:** Phase R1.
- **Acceptance Criteria:** `Stage 8` fails if any of the 4 platform artifacts is missing; Windows CI installs & launches `.msi` cleanly; GitHub Release + server `dist-dir` serve valid `manifest.json` + `.sha256` + installers.

### Phase R3 — Download UX & End-User Documentation
- **Objective:** Make downloading, installing, pairing, and troubleshooting effortless for non-technical users.
- **Scope:** Frontend download card polish, `AddLocalAgentModal.tsx` native-installer command alignment, and plain-language User Guide.
- **Reuse:** `LocalAgentsPage.tsx`, `AddLocalAgentModal.tsx`, `RELEASE-NOTES.md`.
- **Required Changes:**
  - Add full SHA-256 copy button & `.sha256` download link on each card in `LocalAgentsPage.tsx`, plus Apple Silicon vs Intel guidance on macOS.
  - Update `AddLocalAgentModal.tsx` so native-installer instructions show the installed binary command (`openautomate-local-agent pair --pair-token=... --start` / OS paths) alongside the JAR fallback.
  - Create a plain-language User Installation & Troubleshooting Guide covering: what Local Agent does, OS/arch selection, install/launch, pairing, online verification, `PERSONAL_AGENT` test execution, revocation, uninstall, and common fixes (Gatekeeper/SmartScreen, headless Linux credential options).
- **Files Likely Modified:** `frontend/src/pages/LocalAgentsPage.tsx`, `frontend/src/components/localagent/AddLocalAgentModal.tsx`, new user guide doc under `docs/`.
- **Dependencies:** Phase R2 (final artifact names/URLs).
- **Acceptance Criteria:** Vitest (`LocalAgentPhase6Downloads.test.tsx`, `PersonalAgentPhase5.test.tsx`) passes; non-technical walkthrough verified against live UI.

### Phase R4 — Clean-Machine VM Verification & Production Release Rehearsal
- **Objective:** Validate real end-user installation, upgrade, security, and `PERSONAL_AGENT` execution on clean VMs, then execute a Release Candidate rehearsal before `STABLE`.
- **Scope:** Manual/VM verification across all 4 targets + `RELEASE_CANDIDATE` tag rehearsal (`local-agent-v1.0.0-rc1`) + `STABLE` tag release (`local-agent-v1.0.0`).
- **Dependencies:** Phases R1, R2, R3.
- **Acceptance Criteria:** Clean-VM checklist (Section G) 100% signed off; RC rehearsal passes end-to-end; `STABLE` tag publishes complete signed bundle with zero failed/skipped required gates.

---

## F. Risk Register

| Risk | Severity | Impact | Mitigation |
|---|---|---|---|
| **Unsigned macOS/Windows `STABLE` release** | High | Gatekeeper/SmartScreen blocks users; `verify-release.sh` fails `STABLE` | Require R1 secrets + `spctl`/`Authenticode` gates before tagging `STABLE`. |
| **Linux `.deb` fails `STABLE` gate** | High | `verify-release.sh` blocks `STABLE` due to `UNSIGNED_DEV_BUILD` on `.deb` | Decide `.deb` GPG signing vs explicit `.deb` SHA-256 policy in R1. |
| **macOS notarization timeout / missing `.p12` in CI** | Medium | `Stage 4` fails on ephemeral runner | Import `.p12` + `notarytool` profile cleanly in CI and clean up keychain in `always()`. |
| **Headless Linux credential loss on restart** | Medium | `EphemeralMemoryCredentialStoreProvider` does not persist across restarts | Document `--credential-store=encrypted-file` clearly in User Guide & `doctor` output. |
| **OpenAutomate server `dist-dir` unpopulated** | Medium | UI shows *"Desktop Installers (Not Published Yet)"* despite GitHub Release | Wire server deployment sync to `openautomate.local-agent.dist-dir` in R2. |
| **Windows SmartScreen unknown-publisher warning** | Low–Med | New OV Authenticode certs may still prompt SmartScreen until reputation builds | Prefer EV cert or timestamped OV cert + document SmartScreen verification in User Guide. |

---

## G. Production Release Verification Checklist

### Pre-Publish (Automated in CI — Phases R1–R2)
- [ ] `Stage 1–3`: `pom.xml` version matches tag, `execution-core` (537+), `local-agent` (13+), `backend`, and `frontend` tests pass.
- [ ] `Stage 4–6` on `ubuntu-24.04`, `windows-latest`, `macos-15-intel`, `macos-15`: all 4 installers built, installed/launched, and `18/18` `local-agent` tests pass.
- [ ] macOS Intel & ARM64 `.app` + `.dmg`: `codesign --verify --deep --strict`, `xcrun notarytool`, `xcrun stapler validate`, and `spctl -a -vv -t install` pass.
- [ ] Windows `x86_64` `.msi`: Authenticode signature `Valid` with timestamp; `msiexec` install + `version`/`doctor`/`status` + uninstall pass.
- [ ] `Stage 6B`: `LocalAgentRealBackendE2EIT` passes against Testcontainers PostgreSQL & Redis.
- [ ] `Stage 8`: All 4 platform artifacts present in `dist-staging`, `generate-manifest.sh` + `verify-release.sh` pass with `releaseChannel=STABLE`.

### Clean-Machine VM Verification (Manual — Phase R4)
- [ ] **macOS Intel & ARM64 clean VMs:** Download `.dmg` from OpenAutomate UI, verify SHA-256, drag to `/Applications`, launch without Gatekeeper block, pair via modal, confirm Keychain storage, run `PERSONAL_AGENT` test, restart/re-upgrade over older version, revoke in UI, uninstall.
- [ ] **Windows 10/11 clean VM:** Download `.msi`, verify SHA-256, install per-user without elevation, confirm Windows Credential Manager storage, pair, run `PERSONAL_AGENT` test, upgrade, revoke, uninstall.
- [ ] **Ubuntu 24.04 Desktop & Headless VMs:** Verify SHA-256, `sudo dpkg -i`, `install-browsers`, Secret Service (Desktop) vs `--credential-store=encrypted-file` (Headless), pair, run `PERSONAL_AGENT` test, `install-systemd-user.sh`, upgrade, revoke, `uninstall-linux.sh`.

### Post-Publish Verification
- [ ] `/api/v1/downloads/local-agent/manifest` returns `available: true`, `releaseChannel: "STABLE"`, and all 4 artifacts with `signed: true` (per policy).
- [ ] Download each artifact + `.sha256` from the live OpenAutomate UI and verify checksums match.

---

## H. Recommended Execution Order

1. **Phase R1 (Signing & Notarization CI Readiness)** — Prerequisite for any `STABLE` release; resolves macOS/Windows CI cert import and Linux `.deb` `STABLE` policy.
2. **Phase R2 (Release Workflow Hardening & Distribution Sync)** — Builds on R1 to enforce 4-platform completeness, Windows `.msi` install testing, GitHub Release publishing, and server `dist-dir` sync.
3. **Phase R3 (Download UX & End-User Documentation)** — Aligns UI instructions, checksum UX, and plain-language user docs with the final R2 artifacts.
4. **Phase R4 (Clean-Machine VM Verification & Release Rehearsal)** — Runs the full RC (`local-agent-v1.0.0-rc1`) and clean-VM checklist before tagging `local-agent-v1.0.0` (`STABLE`).

---

## I. Final Disposition

**Disposition: BLOCKED**  
*(Unsigned four-platform CI is **PASS** on `f83ab638`, but production `STABLE` release distribution is blocked pending Apple/Windows signing credentials & CI import steps, Linux `.deb` `STABLE` gate policy resolution, `Stage 8` external release/server sync, Windows `.msi` install verification, clean-machine VM testing, and user-facing documentation/modal updates.)*

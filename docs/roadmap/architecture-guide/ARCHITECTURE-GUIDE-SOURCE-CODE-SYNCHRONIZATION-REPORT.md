# OpenAutomate — Architecture Guide Source-Code Synchronization Report

**Date:** 2026-12-14  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `local_agent` (Baseline HEAD `85f2ed52ea9059044357cf8ccd61995e1f20a6c0`)  
**Frozen Architecture Baseline:** `docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md` (Revision 2.6 — Frozen, unmodified)  
**Final Disposition:** **PASS**

---

## 1. Existing Architecture Guide Assessment

The in-app Architecture Guide lives at route `/admin/architecture-guide` (`DevAdminRoute` in `frontend/src/App.tsx`), implemented by `frontend/src/pages/admin/ArchitectureGuidePage.tsx` and backed by `frontend/src/data/architecture-guide/`. Prior to this update, it contained 17 sections (`system-overview` through `frontend-architecture-explorer`), `SystemOverviewSection`, `GlobalGuideSearch`, `PlainLanguageExplainer`, and `GuideSubNav`, using `frontend/src/styles/design-system.ts` (`ds`).

## 2. Source-Code Modules Inspected

- `backend/`: `LocalAgentController.java`, `LocalAgentRuntimeController.java`, `LocalAgentDownloadController.java`, `LocalAgentAuthService.java`, `PersonalAgentLifecycleService.java`, `PersonalAgentRecoveryService.java`, `ExecutionTargetResolver.java`, `ExecutionDispatchService.java`, `V4__personal_agent_support.sql`, `V5__personal_agent_concurrent_indexes.sql`.
- `execution-core/`: `FlowExecutionEngine.java`, Playwright action/condition/locator model.
- `worker/`: `WorkerLifecycleManager.java`.
- `local-agent/`: `LocalAgentLifecycleManager.java`, `LocalIpcServer.java`, `WindowsNamedPipeIpcTransport.java`, `AgentInstanceLock.java`, `AgentSettingsStore.java`, `LocalAgentAuthSessionManager.java`, `BrowserProvisioningService.java`, `SecretMasker.java`.
- `local-agent-gui/`: `electron/main.ts`, `electron/preload.ts`, `electron/daemonManager.ts`, `electron/ipcClient.ts`, `src/App.tsx`, and all 7 GUI screens.
- `frontend/`: `App.tsx`, `LocalAgentsPage.tsx`, `AddLocalAgentModal.tsx`, `ExecutionTargetSelector.tsx`, `localAgents.ts`, `ArchitectureGuidePage.tsx`, `SystemOverviewSection.tsx`.
- Packaging & CI/CD: `.github/workflows/local-agent-release.yml`, `local-agent/packaging/` (`build-runtime.sh`, `package-macos.sh`, `package-windows.ps1`, `package-linux.sh`, `generate-manifest.sh`, `verify-release.sh`, `sync-dist.sh`).

## 3. Previous Documentation Inaccuracies or Omissions

1. `SystemOverviewSection.tsx` described the repository as having only 3 Maven modules and 2 npm/Vite projects, omitting `local-agent` and `local-agent-gui`.
2. `GUIDE_SECTIONS`, `GUIDE_TABS`, and `SECTION_PLAIN_LANGUAGE_GUIDES` had no dedicated section for Local Agent V1, `PERSONAL_AGENT`, Electron Desktop GUI, Local IPC, OS credential stores, or native packaging/distribution.

## 4. Architecture Sections Updated

- Updated `SystemOverviewSection.tsx` to reflect **four Maven reactor modules** (`execution-core`, `backend`, `worker`, `local-agent`) and **three npm/Vite projects** (`frontend`, `extension`, `local-agent-gui`).
- Added **Section 18** (`local-agent-desktop-architecture`, `?tab=local-agent`) in `sections.ts`, `sectionPlainLanguageGuides.ts`, and `ArchitectureGuidePage.tsx` with 6 `GuideSubNav` subsections (`overview`, `execution-targets`, `ipc-security`, `lifecycle-credentials`, `packaging-distribution`, `diagrams-verification`).

## 5. New Diagrams and Their Source-Code Basis

Added 10 interactive, keyboard- and screen-reader-accessible architecture diagrams in `localAgentArchitectureCatalog.ts` and `LocalAgentArchitectureSection.tsx`:
1. Overall OpenAutomate System Architecture (`frontend/`, `extension/`, `backend/`, `worker/`, `local-agent/`, `local-agent-gui/`)
2. Control Plane & Execution Plane Boundaries (`LocalAgentRuntimeController`, `WorkerLifecycleManager`, `LocalAgentLifecycleManager`)
3. Execution Target Resolution & Dispatch (`ExecutionTargetResolver`, `ExecutionDispatchService`, `PersonalAgentSuitePinningTest`)
4. Local Agent Component Architecture (`LocalAgentLifecycleManager`, `AgentInstanceLock`, `DaemonManager`)
5. Electron GUI ↔ Java Daemon IPC Boundary (`electron/main.ts`, `electron/preload.ts`, `electron/ipcClient.ts`)
6. Platform-Specific Local IPC (`LocalIpcServer.java`, `WindowsNamedPipeIpcTransport.java`, `ipcClient.ts`)
7. Pairing & Authentication Flow (`LocalAgentController`, `LocalAgentAuthService`, `LocalAgentAuthSessionManager`)
8. Personal Agent Execution Lifecycle (`LocalAgentRuntimeController`, `PersonalAgentLifecycleService`, `PersonalAgentRecoveryService`)
9. Database & Persistence Architecture (`V4__personal_agent_support.sql`, `V5__personal_agent_concurrent_indexes.sql`)
10. Desktop Packaging & Release Distribution (`.github/workflows/local-agent-release.yml`, `local-agent/packaging/`, `LocalAgentDownloadController`)

## 6–10. Local Agent, GUI/CLI, IPC, Platform & Release Coverage

- **Local Agent & GUI/CLI Coexistence:** Documented that the Electron GUI and CLI (`standby`, `pair`, `status`, `doctor`, `unpair`) are two interfaces to the exact same Java 21 daemon guarded by `AgentInstanceLock` on `<stateDir>/agent.lock`, and that closing the GUI leaves an active daemon running.
- **IPC Architecture:** Documented zero-TCP local IPC using `<stateDir>/agent.sock` (`0600`) + `ipc.token` on macOS/Linux and Win32 Named Pipes (`\\.\pipe\openautomate-local-agent-<sha256_12>`, SDDL `O:BAG:DUD:(A;;FA;;;OW)`) via JNA on Windows, with constant-time token verification, 64 KB frame cap, and `SecretMasker` redaction.
- **Platform Matrix & Verification Honesty:** Distinguished `TESTED` vs `NOT VERIFIED` per platform (`macOS Intel`: `TESTED`; `Windows x86-64`: `TESTED` with second non-admin account probe `NOT VERIFIED`; `macOS ARM64` & `Linux x86-64`: build/CLI `TESTED`, interactive desktop GUI launch `NOT VERIFIED`).
- **Release & Distribution:** Documented 4-platform CI matrix, `verify-release.sh`, `sync-dist.sh`, `/api/v1/downloads/local-agent/*`, and the Phase R5 unsigned distribution model (clarifying that SHA-256 verifies artifact integrity, not publisher identity).

## 11. Source-Code Traceability

Implemented progressive disclosure expandable traceability panels in `LocalAgentArchitectureSection.tsx` mapping all 6 Local Agent product areas to exact repository paths and symbols.

## 12. UI/UX Changes

Applied `emil-design-eng` and `ui-ux-pro-max` principles alongside the existing `ds` design tokens: clean `GuideSubNav` topic tabs, accessible `role="tablist"` / `role="tab"` / `role="region"` diagram switcher, explicit screen-reader summaries, `aria-expanded` progressive-disclosure panels, and visible focus rings (`focus-visible:ring-2`).

## 13. Changed-File Inventory

- **Created:**
  - `frontend/src/data/architecture-guide/local-agent/localAgentArchitectureCatalog.ts`
  - `frontend/src/components/admin/architecture/local-agent/LocalAgentArchitectureSection.tsx`
  - `frontend/src/test/LocalAgentArchitectureGuide.test.tsx`
  - `docs/roadmap/architecture-guide/ARCHITECTURE-GUIDE-SOURCE-CODE-SYNCHRONIZATION-REPORT.md`
- **Modified:**
  - `frontend/src/data/architecture-guide/sections.ts`
  - `frontend/src/data/architecture-guide/sectionPlainLanguageGuides.ts`
  - `frontend/src/pages/admin/ArchitectureGuidePage.tsx`
  - `frontend/src/components/admin/architecture/SystemOverviewSection.tsx`
  - `frontend/src/test/ArchitectureGuidePage.test.tsx`

## 14. Exact Tests and Commands

Executed in `frontend/` after all edits:
- `npx vitest run src/test/ArchitectureGuidePage.test.tsx src/test/GuideOverhaulRegression.test.tsx src/test/LocalAgentArchitectureGuide.test.tsx`: **3 test files passed, 35 / 35 tests passed** (`ArchitectureGuidePage.test.tsx`: 25, `GuideOverhaulRegression.test.tsx`: 8, `LocalAgentArchitectureGuide.test.tsx`: 2).
- `npm run typecheck:prod` (`tsc --noEmit`): **PASS** (exit `0`).
- `npm run build` (`tsc && vite build`): **PASS** (exit `0`, `LocalAgentArchitectureSection-Bp-kE1j1.js` `42.56 kB`, built in `11.48s`).

## 15. Known Limitations

- Interactive ARM64 macOS and Linux Desktop GUI launches remain `NOT VERIFIED` and are accurately badged as such inside the Architecture Guide's Platform Verification Matrix.

## 16. Final Disposition

**PASS** — The in-app Architecture Guide is synchronized with the actual OpenAutomate source code, preserves frozen Architecture Revision 2.6, includes all Local Agent V1 additions and 10 source-grounded diagrams, and passes all Vitest, TypeScript, and Vite production build checks.

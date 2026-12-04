# Stage 2A Correction Report — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 2A — Architecture Evidence & Interaction Audit  
**Repository:** `/Users/shivam/Desktop/open-automate`

---

## Finding 1 — Architecture Evidence Traceability

- **Investigation:** Audited all 30 components and 34 relationships (77 `SourceReference` entries) in `frontend/src/data/architecture-guide/architectureData.ts` against the actual repository, plus `validation.ts`.
- **Root Cause / Findings:**
  1. All 77 `SourceReference` paths, symbols, and line ranges exist in the repository (`0` missing files, `0` missing symbols, `0` invalid line ranges).
  2. `STAGE-2-ARCHITECTURE-RESEARCH-REPORT.md` named `WorkerDispatchController` for Grid worker polling; actual implementation uses `WorkerControlPlaneClient` -> `GridAssignmentController`, `GridHandshakeController`, and `GridWorkerController` (`architectureData.ts` already referenced `GridAssignmentController`).
  3. `validation.ts` checked URL sanitization and referential integrity, but did not reject `verified` items with empty `sourceRefs`/`evidenceRefs`, invalid `evidenceStatus`, or missing `displayName`/`description`.
- **Correction Applied:** Extended `validateArchitectureMetadata` in `frontend/src/data/architecture-guide/validation.ts` and documented the boundary between structural metadata validation and manual source verification.
- **Tests & Evidence:** Added validation tests in `frontend/src/test/ArchitectureGuidePage.test.tsx`; generated `STAGE-2A-SOURCE-EVIDENCE-MATRIX.md`.

## Finding 2 — Graph Interaction Verification

- **Investigation:** Inspected `ArchitectureExplorerSection.tsx`, `ArchitectureFlowCanvas.tsx`, and `ArchitectureDetailsPanel.tsx`.
- **Root Cause:** `handleSwitchView` cleared `selectedRelationshipId` but **forgot to clear `selectedComponentId`**, leaving stale component inspector content when switching views. Also, `Textual Equivalent` omitted inline `Evidence:` paths and relationship `syncMode`/`direction`.
- **Correction Applied:** Cleared both `selectedComponentId` and `selectedRelationshipId` in `handleSwitchView`, and added inline `Evidence:` paths + `syncMode`/`direction` to the Textual Equivalent in `ArchitectureExplorerSection.tsx`.
- **Tests & Evidence:** Verified in Vitest (`ArchitectureGuidePage.test.tsx`) and headless Chrome (`verify_stage2a.mjs`).

## Finding 3 — Mobile Sidebar & Diagram Usability

- **Investigation:** Tested `1440x900`, `768x1024`, and `390x844` in headless Chrome.
- **Root Cause:** `AppLayout` defaults to expanded (`256px`) on narrow viewports unless collapsed via `button[aria-label="Collapse sidebar"]` (`64px`). Also, `520px` canvas height was tall for mobile.
- **Correction Applied:** Kept global `AppLayout` untouched per Section 7.3; adjusted canvas height in `ArchitectureFlowCanvas.tsx` to `h-[380px] sm:h-[520px]`.
- **Tests & Evidence:** Verified sidebar collapse (`256px` -> `64px`) and captured `stage2a_tablet_explorer.png` & `stage2a_mobile_collapsed_explorer.png`.

## Finding 4 — Onboarding `localStorage` Persistence

- **Investigation:** Inspected `OnboardingPathSection.tsx`.
- **Root Cause:** Storage key was browser-wide (`openautomate_arch_onboarding_completed`), did not filter out unknown/removed or duplicate step IDs, and had no Reset button.
- **Correction Applied:** Scoped key per authenticated user ID (`getOnboardingStorageKey(user?.id)`), added `loadCompletedStepIds` sanitization/deduplication, and added a `Reset` button in `OnboardingPathSection.tsx`.
- **Tests & Evidence:** Added persistence, reload, corruption, storage-error, reset, and multi-user isolation tests in `ArchitectureGuidePage.test.tsx` and verified reload persistence in `verify_stage2a.mjs`.

## Finding 5 — Deployment Topology Volume Accuracy

- **Investigation:** Parsed all services, networks, top-level volumes, and service mounts in `docker/docker-compose.yml`.
- **Root Cause:** `architectureData.ts` (`deployment-topology` view description) stated `29 declared bind volumes (10 persistent data volumes)`; actual `docker/docker-compose.yml` declares **10** named persistent bind volumes and **30** service-level mounts (`10` named persistent, `1` host data bind, `3` cert/secret, `1` Docker socket, `1` frontend asset, `14` config/init/provisioning).
- **Correction Applied:** Updated the `deployment-topology` view description in `frontend/src/data/architecture-guide/architectureData.ts` and documented the full 30-mount inventory in `STAGE-2A-DEPLOYMENT-VOLUME-AUDIT.md`.

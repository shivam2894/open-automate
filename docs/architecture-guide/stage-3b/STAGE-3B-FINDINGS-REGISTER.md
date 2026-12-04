# Stage 3B Findings Register — OpenAutomate Architecture & Engineering Guide

**Stage:** 3B — Read-Only Engineering Audit

---

## Category A — Architecture Guide Defects & Weaknesses

| ID | Severity | Classification | Component / File | Symbol / Line | Summary & Impact | Recommended Fix | Complexity |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `F-A-01` | **P1 (High)** | `CONFIRMED DEFECT` | `frontend/src/components/admin/architecture/OnboardingPathSection.tsx` | `OnboardingPathSection` (`useEffect` on `[completedIds, storageKey]`) | On a same-mount `user?.id` transition (logout/login without unmount), the persistence `useEffect` writes the previous user's `completedIds` into the new `storageKey` before `setCompletedIds` commits, leaking progress across users. | Persist directly inside `toggleCompleted` and `handleResetProgress` instead of a `[completedIds, storageKey]` effect, and add a same-mount user-switch test. | Small |
| `F-A-02` | **P2 (Medium)** | `DOCUMENTATION MISMATCH` | `frontend/src/data/architecture-guide/featureCatalog.ts` | `feat-auth-rbac` (line 9) | Summary states `"Cookie-backed JWT/session authentication"`, whereas `SecurityConfig.java:45` uses stateful `JSESSIONID` HTTP sessions (`SessionCreationPolicy.IF_REQUIRED`) with no JWT. | Update summary to `"Stateful JSESSIONID HTTP session authentication, CSRF token priming, IP lockout protection, and Dev Admin / Admin / Project RBAC."` | Small |
| `F-A-03` | **P2 (Medium)** | `CONFIRMED TECHNICAL DEBT` | `frontend/src/pages/admin/ArchitectureGuidePage.tsx` | `ArchitectureGuidePage` (`useState<GuideTab>`) | Tab and selected feature state live in local `useState` rather than URL search params, breaking deep-linking and browser Back/Forward navigation. | Sync `tab` and `feature` with `useSearchParams()`. | Small |
| `F-A-04` | **P2 (Medium)** | `POTENTIAL RISK` | `ArchitectureGuidePage.tsx`, `ArchitectureExplorerSection.tsx` | `<Suspense>` around `FeatureCatalogSection` & `ArchitectureFlowCanvas` | No `ErrorBoundary` wraps lazy-loaded chunks; a transient network or stale-hash chunk load failure crashes the entire page. | Add a shared lightweight `ChunkErrorBoundary` with retry button around lazy sections. | Small |
| `F-A-05` | **P2 (Medium)** | `CONFIRMED TECHNICAL DEBT` | `frontend/src/data/architecture-guide/index.ts` | `export * from './featureCatalog'` | Barrel re-exporting `featureCatalog.ts` (`1,556` lines) risks pulling catalog data into non-lazy chunks if any shared consumer imports `FEATURE_CATALOG` from the barrel. | Import `FEATURE_CATALOG` directly from `./featureCatalog` in lazy components, or remove it from the root barrel. | Small |
| `F-A-06` | **P2 (Medium)** | `IMPROVEMENT OPPORTUNITY` | `frontend/src/data/architecture-guide/validation.ts` | `validateArchitectureMetadata`, `validateFeatureCatalogMetadata` | Static metadata is validated in `useMemo` on mount at runtime instead of failing CI/build if invalid metadata is committed. | Add a Vitest/CI gate running all validators + `git show <SHA>:<path>` checks. | Small |
| `F-A-07` | **P3 (Low)** | `IMPROVEMENT OPPORTUNITY` | `frontend/src/components/admin/architecture/ArchitectureFlowCanvas.tsx` | `ReactFlow` edge animation | Async edges use `animated: true` without respecting `prefers-reduced-motion: reduce`. | Gate edge `animated` on `!prefersReducedMotion`. | Small |
| `F-A-08` | **P3 (Low)** | `IMPROVEMENT OPPORTUNITY` | `frontend/src/components/admin/architecture/FeatureDetailView.tsx` | `componentMap` | `new Map(ARCHITECTURE_COMPONENTS.map(...))` is reconstructed on every render instead of `useMemo`. | Wrap in `useMemo`. | Small |
| `F-A-09` | **P3 (Low)** | `CONFIRMED TECHNICAL DEBT` | `frontend/src/data/architecture-guide/architectureData.ts`, `featureCatalog.ts` | File size (`1,667` & `1,556` lines) | Monolithic metadata arrays will become harder to review as Sections 4–13 are added. | Split by view or feature domain when adding Stage 4+ data. | Medium |
| `F-A-10` | **P4 (Info)** | `IMPROVEMENT OPPORTUNITY` | `frontend/src/data/architecture-guide/architectureData.ts` | Lines 82, 141, 492–566 | Contains internal deployment hostnames/IPs (`egov-oam.pune.cdac.in`, `registry.cdac.in`, `172.20-27.x.x`), currently protected by `DevAdminRoute`. | Keep strictly behind `DevAdminRoute`; consider redacting or externalizing if guide scope ever widens. | Small |

## Category B — Shared Platform Dependency Risks

| ID | Severity | Classification | Component / File | Symbol / Line | Summary & Impact | Recommended Fix | Complexity |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `F-B-01` | **P2 (Medium)** | `CONFIRMED TECHNICAL DEBT` | `frontend/src/components/layout/AppLayout.tsx` | `isCollapsed` (`w-64` vs `w-16`) | Sidebar remains expanded (`256px`) on narrow mobile viewports (`390x844`), leaving `134px` for content until the user manually clicks `Collapse sidebar`. | Out of Stage 3B scope; document or consider responsive drawer behavior in a global `AppLayout` task. | Medium |
| `F-B-02` | **P3 (Low)** | `CONFIRMED TECHNICAL DEBT` | `frontend/package.json` | `"lint": "tsc --noEmit"` | `npm run lint` only runs TypeScript typechecking (`tsc --noEmit`), not ESLint/a11y lint rules. | Consider adding ESLint + `eslint-plugin-jsx-a11y` in platform build config. | Medium |

## Category C — Underlying OpenAutomate Product Observations

| ID | Severity | Classification | Feature / Area | Path & Symbol | Observation & Impact |
| --- | --- | --- | --- | --- | --- |
| `F-C-01` | **P4 (Info)** | `POTENTIAL RISK` | `feat-auth-rbac` / Backend Security | `backend/src/main/java/com/openautomate/config/SecurityConfig.java` (`permitAll` / CSRF ignore on `/api/v1/incidents/webhook`, `/api/v1/auth/bootstrap-dev-admin`) | Alertmanager webhook endpoint is CSRF-exempt and `permitAll` at the security filter level; webhook authenticity relies on network segmentation (`notification-net`) and controller-level token validation (`webhook_token`). |

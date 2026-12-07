# Stage 17B — Findings Register

## Stage 17A Scope (Previously Resolved)

- **F16A-01** (Medium) — **Resolved** (Stage 17A)
- **F16A-02** (Low) — **Resolved** (Stage 17A)
- **F16A-03** (Medium) — **Resolved** (Stage 17A)
- **F16A-04** (Low) — **Resolved** (Stage 17A)

## Stage 17B Scope

| Finding | Severity | Status | Summary of Resolution & Qualifications |
|---|---|---|---|
| **F16A-05** | Medium | **Resolved** | Added `frontend/tsconfig.test.json` and `frontend/tsconfig.e2e.json` plus `typecheck`, `typecheck:prod`, `typecheck:test`, and `typecheck:e2e` scripts in `frontend/package.json`; created `audit-production-assets.d.ts` and fixed 73 pre-existing test type errors without weakening `strict` or adding `any`/`@ts-ignore` suppressions. |
| **F16A-06** | Medium | **Resolved (with documented qualifications)** | Added `@playwright/test` (`1.65.2`) + `@axe-core/playwright` (`frontend/playwright.config.ts`, `frontend/e2e/fixtures/mockApi.ts`, 4 Playwright specs covering startup/auth/routing, project/workspace navigation, admin/grid views, and WCAG 2.1 A/AA checks in Chromium). **Qualifications:** Mocked `page.route()` APIs rather than a live Control Plane/Nginx stack; Chromium-only matrix; execution status & completed-result E2E assertions deferred (`E2E-17B-01`); 3 pre-existing `axe-core` rules (`A11Y-17B-01`–`A11Y-17B-03`) suppressed with justification pending remediation. |

## Open / Deferred Findings Identified During Stage 17B Reconciliation

Canonical future owner: **Stage 17E — Accessibility and E2E Regression Hardening** (proposed future stage with separate Accessibility Remediation and E2E Coverage tracks).

| Finding | Severity / Impact | Status | Affected Area & Required Outcome | Canonical Owner & Dependencies |
|---|---|---|---|---|
| **A11Y-17B-01** | Serious (`color-contrast`) | **Open** | `LoginPage` preview tokens & `GridWorkersPage` `.text-slate-500` — achieve >= 4.5:1 contrast and remove `'color-contrast'` suppression | **Stage 17E** (Accessibility track) |
| **A11Y-17B-02** | Serious (`label-content-name-mismatch`) | **Open** | `AppLayout.tsx` (`.mt-2.5` & `button[aria-haspopup="true"]`) — align `aria-label` with visible text and remove suppression | **Stage 17E** (Accessibility track; dependency: coordinate with **Stage 17D** `AppLayout.tsx` changes) |
| **A11Y-17B-03** | Critical (`select-name`) | **Open** | `ProjectWorkspacePage` (Test Cases tab) & `GridWorkersPage.tsx` `<select>` — add accessible labels and remove suppression | **Stage 17E** (Accessibility track) |
| **E2E-17B-01** | Low (E2E coverage gap) | **Deferred** | `e2e/core-workflows.spec.ts` — assert `PASSED` status badge + open `ExecutionResultsModal` with `TEST_EXECUTION_DETAIL` (mocked API, no live backend executions) | **Stage 17E** (E2E Coverage track) |

## Preserved Roadmap Findings (Out of Scope for Stage 17B)

- **Stage 17C (`F16A-07` through `F16A-10`):** Nginx `Cache-Control`, Nginx CSP, `Jenkinsfile.deploy` version, Vite `/ws` proxy.
- **Stage 17D (`F16A-11` and `F16A-12`):** Mobile drawer navigation (`AppLayout.tsx`) and global `ToastProvider` (`App.tsx`).

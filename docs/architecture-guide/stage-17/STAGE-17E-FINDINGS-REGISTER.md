# Stage 17E — Findings Register

**Stage:** Stage 17E — Accessibility Remediation & Execution E2E Regression Hardening

| Finding ID | Category | Description | Resolution Summary | Status |
|---|---|---|---|---|
| `A11Y-17B-01` | Color Contrast | Insufficient contrast on `LoginPage` tour preview badges/text (`AuthoringScene`, `scene-ui`), `GridWorkersPage` secondary metadata (`text-slate-500`), and `CreateProjectModal` secondary text and primary submit button | Updated foreground/background contrast tokens (`text-foreground`, `text-emerald-200`, `text-slate-400`, `bg-primary-strong text-primary-foreground`); removed `color-contrast` suppression from `accessibility.spec.ts` | **RESOLVED** |
| `A11Y-17B-02` | Accessible Name / Visible Label Mismatch | Expanded `AppLayout` Trace Viewer button, `AppLayout` User Profile button, `TestCaseListSection` Execution Settings button, and `GuideHero` Copy SHA button had `aria-label` values diverging from visible text | Aligned accessible names with visible labels (`AppLayout`, `TestCaseListSection`, `GuideHero`); removed `label-content-name-mismatch` suppressions from `accessibility.spec.ts`, `mobile-nav.spec.ts`, and `toast-notifications.spec.ts` | **RESOLVED** |
| `A11Y-17B-03` | Missing Form Control Labels | Status `<select>` in `GridWorkersPage` and Tag `<select>` in `TestCaseListSection` lacked associated `<label>` / accessible names | Added explicit `<label htmlFor=...>` and matching `id` attributes on both `<select>` elements; removed `select-name` suppression from `accessibility.spec.ts` | **RESOLVED** |
| `E2E-17B-01` | Deferred Execution E2E Coverage | Playwright suite lacked deterministic coverage of execution history statuses (`PASSED`, `FAILED`, `RUNNING`, `QUEUED`, `CANCELLED`), completed `ExecutionResultsModal` step/failure views, and loading/empty/error/retry states | Extended `frontend/e2e/fixtures/mockApi.ts` with deterministic execution list/detail mocks and created `frontend/e2e/execution-workflows.spec.ts` (2 tests passing) | **RESOLVED** |

---

## Zero Remaining Suppressions

All `axe-core` `disableRules(...)` calls across `frontend/e2e/accessibility.spec.ts`, `frontend/e2e/mobile-nav.spec.ts`, and `frontend/e2e/toast-notifications.spec.ts` have been removed.

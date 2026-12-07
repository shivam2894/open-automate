# Stage 17E — Baseline and Implementation Plan

## 1. Baseline Audit & Reproduction (`Stage 17E.0`)

- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `conditional_execution`
- **HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`
- **Preserved Prior Work:** All Stage 16 and Stage 17A–17D work preserved intact.
- **Confirmed Reproduction of Stage 17B Findings:**
  1. **`A11Y-17B-01` (`color-contrast`, `serious`):**
     - `LoginPage` (`AuthoringScene.tsx:95`, `scene-ui.tsx:8`): `.text-foreground/90` and `.text-primary-soft` inside animated `<motion.li>` rows triggered WCAG AA contrast violations during/at render.
     - `GridWorkersPage.tsx`: `.text-slate-500` (`#64748b`) on dark `slate-900`/`slate-800` backgrounds (~3.7:1, below 4.5:1).
  2. **`A11Y-17B-02` (`label-content-name-mismatch`, `serious`):**
     - `AppLayout.tsx:730-754`: Trace Viewer button has `aria-label="Playwright Trace Viewer"` while visible text is `"Trace Viewer Playwright"`.
     - `AppLayout.tsx:1085`: User profile menu `button[aria-haspopup="true"]` has `aria-label="User profile menu"` while visible text on `>=sm` is `{user.fullName || user.email}` + role badge.
  3. **`A11Y-17B-03` (`select-name`, `critical`):**
     - `GridWorkersPage.tsx:429`: Status `<select>` lacks an associated `<label>` or `aria-label`.
     - `TestCaseListSection.tsx:266`: Tag filter `<select>` on `ProjectWorkspacePage` (Test Cases tab) lacks an associated `<label>` or `aria-label`.
  4. **`E2E-17B-01` (Deferred E2E gap):**
     - `e2e/core-workflows.spec.ts:20-21` opens the `Executions` tab and checks `Verify Login Navigation` only; it does not assert execution status badges (`PASSED`, `FAILED`, `RUNNING`, `QUEUED`, `CANCELLED`), completed `ExecutionResultsModal` step/failure details, or empty/loading/error states.

## 2. Sequential Implementation Plan

1. **Stage 17E.1:** Remediate `A11Y-17B-01`, `A11Y-17B-02`, and `A11Y-17B-03`, remove `DOCUMENTED_PREEXISTING_SUPPRESSIONS` from `frontend/e2e/accessibility.spec.ts`, add targeted Vitest regression assertions, and pass the Stage 17E.1 completion gate before Stage 17E.2.
2. **Stage 17E.2:** Inspect `ExecutionHistorySection` / `ExecutionResultsModal` / `ExecutionResult` DTOs, create realistic deterministic fixtures in `mockApi.ts`, and implement `frontend/e2e/execution-workflows.spec.ts` covering execution history, supported statuses, completed & failed result modals, and empty/loading/error states (mocked APIs only; zero live backend/worker execution).
3. **Stage 17E.3:** Run full regression suite (`typecheck:prod/test/e2e`, `test:e2e:a11y`, `test:e2e`, `npm test`, `validate:guide`, `npm run build`, `audit-production-assets.mjs`) and write all Stage 17E reports.

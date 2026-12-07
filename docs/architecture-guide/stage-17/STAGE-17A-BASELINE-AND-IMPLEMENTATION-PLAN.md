# Stage 17A — Baseline and Implementation Plan

## 1. Baseline Snapshot

- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `conditional_execution`
- **HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`
- **Stage 16 Baseline (preserved):**
  - 15 modified tracked files and Stage 16A/16B/16B.2/16C/16D artifacts/tests preserved untouched.
  - Known Stage 16D verification baseline: `87/87` Vitest files (`693/693` tests), `tsc --noEmit` 0 errors, `npm run validate:guide` passed (`516` paths), `npm run build` + `audit-production-assets.mjs` passed (`0` exposures).

## 2. Target Scope (F16A-01 through F16A-04 Only)

| Finding | Severity | Target Area | Implementation Plan |
|---|---|---|---|
| **F16A-01** | Medium | Centralized HTTP `401` and session-expiration handling | Add a decoupled unauthorized listener registry (`registerUnauthorizedHandler`) in `frontend/src/api/client.ts` triggered by `authFetch` / `handleResponse` on `401` for non-auth-exempt endpoints (`/api/v1/auth/login`, `/api/v1/auth/me`, `/api/v1/auth/csrf`, `/api/v1/auth/logout`), deduplicated once per authenticated session. Wire `AuthContext.tsx` to clear `user` state so `ProtectedRoute` redirects to `/login` without reload loops, while preserving `403` error handling and normal `ApiClientError` throwing. |
| **F16A-02** | Low | Consistent error parsing across admin API modules | Export `handleResponse<T>` from `frontend/src/api/client.ts` and refactor `adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, and `gridAdmin.ts` to use `handleResponse<T>(response)` so backend `ApiError.message` and validation error maps (`errors` / `validationErrors`) are parsed consistently across all API clients. |
| **F16A-03** | Medium | Root-level React `ErrorBoundary` | Create `frontend/src/components/common/RootErrorBoundary.tsx` and wrap `<App />` in `frontend/src/main.tsx`. Render an accessible, user-friendly recovery UI with Retry and Reload actions without exposing raw stack traces or sensitive details, while preserving `ChunkErrorBoundary` and normal API error states. |
| **F16A-04** | Low | Request cancellation & stale-response protection | Export `isAbortError` from `client.ts`, add optional `signal?: AbortSignal` support to key read/list/query methods in `client.ts` and the four admin API modules, and wire `AbortController` cleanup + stale-response sequence guards into high-risk async `useEffect` callers (`AdminLogExplorerPage.tsx`, `LogContextModal.tsx`, `AdminProjectMembersModal.tsx`, `AdminTransferOwnershipModal.tsx`, `SuiteExecutionModal.tsx`, `AdminAuditLogPage.tsx`, `GridWorkersPage.tsx`, `GridQueuePage.tsx`) without aborting backend test executions. |

## 3. Reconciliation Notes (Plan vs. Actual Implementation)

- **Q17A-01 (Abort Helper Location):** While the initial plan proposed exporting `isAbortError` solely from `client.ts`, the actual implementation places `isAbortError`, `withAbortSignal`, and `getActiveAbortSignal` canonically in `frontend/src/utils/abort.ts` so UI components do not break existing `vi.mock('../api/client')` unit-test mocks (`client.ts` also retains an `isAbortError` export and reads `getActiveAbortSignal()` inside `authFetch`).
- **Q17A-02 (`SuiteExecutionModal.tsx` Exclusion & `DlqRecordsPage.tsx` Inclusion):** `frontend/src/components/suites/SuiteExecutionModal.tsx` was intentionally excluded during implementation because it manages active suite execution polling (`api.getSuiteExecution`, already guarded by `isMounted` + `clearTimeout`) and execution re-run/stop flows. `frontend/src/pages/admin/DlqRecordsPage.tsx` was included instead because it is an admin read/filter list view (`fetchDlqRecords`) with `[statusFilter]` dependencies. Frontend `AbortController` cancellation only aborts browser HTTP reads and discards stale UI responses; it does **not** cancel backend test executions.

## 4. Out-of-Scope Guardrails

- Do **not** implement `F16A-05` through `F16A-12` (reserved for Stages 17B–17D).
- Do **not** modify backend, database, Docker, or Jenkins files.
- Do **not** add new state-management or HTTP client libraries.
- Do **not** commit, push, or alter Stage 16A–16D deliverables or Stage 16B.2 test fixes.

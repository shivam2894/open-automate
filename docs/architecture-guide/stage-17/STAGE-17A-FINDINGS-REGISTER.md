# Stage 17A — Findings Register

## Stage 17A Scope (Completed)

| Finding | Severity | Status | Summary of Resolution |
|---|---|---|---|
| **F16A-01** | Medium | **Resolved** | Centralized HTTP `401` detection in `authFetch` (`client.ts`) with once-per-session deduplication and auth-endpoint exemptions (`/auth/login`, `/auth/logout`, `/auth/me`, `/auth/csrf`); wired `AuthContext` to clear session state so `ProtectedRoute` redirects cleanly to `/login`, while preserving `403` handling. |
| **F16A-02** | Low | **Resolved** | Exported `handleResponse<T>` from `client.ts` and migrated `adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, and `gridAdmin.ts` to use shared `ApiError` + validation-field error parsing and `204` handling. |
| **F16A-03** | Medium | **Resolved** | Added `RootErrorBoundary` (`frontend/src/components/common/RootErrorBoundary.tsx`) wrapping `<App />` in `frontend/src/main.tsx` with accessible recovery actions (`Try Again`, `Reload Page`), no raw stack trace exposure, and Option B safe diagnostic logging (`errorName`, `hasComponentStack`, `category: 'render_boundary'`; no raw `error.message`). |
| **F16A-04** | Low | **Resolved** | Implemented canonical abort helpers (`isAbortError`, `withAbortSignal`, `getActiveAbortSignal`) in `frontend/src/utils/abort.ts` (`client.ts` also exports `isAbortError` and reads `getActiveAbortSignal()` in `authFetch`), added `signal?: AbortSignal` to key read/query APIs, and wired `AbortController` cleanup and stale-response guards into 10 read/filter pages and modals (including `DlqRecordsPage.tsx`, intentionally excluding `SuiteExecutionModal.tsx`) without cancelling backend test executions. |

## Deferred Findings (Out of Scope for Stage 17A)

- **F16A-05 through F16A-06:** Reserved for Stage 17B.
- **F16A-07 through F16A-10:** Reserved for Stage 17C.
- **F16A-11 through F16A-12:** Reserved for Stage 17D.

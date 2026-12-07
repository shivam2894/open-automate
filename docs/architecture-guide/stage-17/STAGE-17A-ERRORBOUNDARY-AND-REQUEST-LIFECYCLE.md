# Stage 17A — Root ErrorBoundary and Request Lifecycle (F16A-03 & F16A-04)

## 1. F16A-03: Root-Level React `ErrorBoundary`

### Root Cause
`frontend/src/main.tsx` mounted `<App />` directly inside `<React.StrictMode>` with no top-level React error boundary. While `ChunkErrorBoundary` protected Architecture Guide lazy chunks, any unexpected rendering exception elsewhere in the application could crash the entire React tree into a blank screen.

### Implementation
- Created `frontend/src/components/common/RootErrorBoundary.tsx`:
  - Class component implementing `getDerivedStateFromError()` and `componentDidCatch()`.
  - Renders an accessible `role="alert"` fallback UI with **"Something went wrong"**, **"Try Again"** (resets error state and calls optional `onReset`), and **"Reload Page"** (user-triggered `window.location.reload()`, never auto-reloading).
  - Never exposes raw JS stack traces, `componentStack`, or raw `error.message` to end users in the DOM or to diagnostic logs (Option B: `componentDidCatch` logs only constrained `errorName`, `hasComponentStack`, and `category: 'render_boundary'` via `console.error`).
- Wrapped `<App />` in `frontend/src/main.tsx` with `<RootErrorBoundary>`.
- Preserved `ChunkErrorBoundary` for Architecture Guide chunk recovery and preserved normal API/form error states.

## 2. F16A-04: Request Cancellation and Stale-Response Protection

### Root Cause
Across the frontend, only `TraceViewerSection.tsx` used `AbortController`. Multiple admin pages and modals either relied solely on `isMounted` boolean flags (which did not cancel in-flight HTTP requests) or had no guard against out-of-order responses during rapid filter/tab changes.

### Implementation
1. **Canonical Abort Helpers (`frontend/src/utils/abort.ts`) & `AbortSignal` Support:**
   - Implemented `isAbortError(error: unknown)`, `withAbortSignal(signal, fn)`, and `getActiveAbortSignal()` canonically in `frontend/src/utils/abort.ts` (avoiding `vi.mock('../api/client')` breakage in existing unit tests; `client.ts` also exports `isAbortError` for API-layer consumers and reads `getActiveAbortSignal()` in `authFetch`).
   - Added optional `signal?: AbortSignal` parameters to:
     - `client.ts`: `api.listProjects`, `api.adminGetProjectMembers`, `api.queryAuditEvents`
     - `adminLogs.ts`: `fetchLogSources`, `queryLogs`, `fetchNearbyEntries`
     - `adminDlq.ts`: `fetchDlqRecords`, `inspectDlqRecord`
     - `adminIncidents.ts`: `fetchIncidents`
     - `gridAdmin.ts`: `fetchGridWorkers`, `fetchGridWorker`, `fetchGridQueue`
2. **Lifecycle Cleanup & Stale-Request Abortion (10 Read/Filter Pages & Modals):**
   - Updated `LogContextModal.tsx`, `AdminLogExplorerPage.tsx`, `AdminAuditLogPage.tsx`, `GridWorkersPage.tsx`, `GridQueuePage.tsx`, `IncidentsPage.tsx`, `DlqRecordsPage.tsx`, `ProjectsListPage.tsx`, `AdminProjectMembersModal.tsx`, and `AdminTransferOwnershipModal.tsx` using `AbortController` + `withAbortSignal` + `isAbortError` from `frontend/src/utils/abort.ts` to:
     - Abort previous in-flight browser HTTP requests when filters/dependencies change or on component unmount.
     - Ignore `AbortError` (`isAbortError(err)` or `controller.signal.aborted`) without displaying spurious error banners.
     - Guard state updates so aborted/stale responses never overwrite newer results.
   - **Intentional Exclusions & Backend Execution Safety:** `frontend/src/components/suites/SuiteExecutionModal.tsx` (which polls active suite executions and handles re-run/stop controls) was intentionally excluded, whereas `DlqRecordsPage.tsx` (an admin filterable read view) was included. Cancelling a frontend `fetch` request via `AbortController` only aborts the client HTTP request and discards stale UI state; it does **not** cancel backend operations or test executions, and execution-triggering mutations (`startExecution`, `cancelExecution`, `replayDlqRecord`, `discardDlqRecord`, etc.) were not wrapped in `AbortController`.

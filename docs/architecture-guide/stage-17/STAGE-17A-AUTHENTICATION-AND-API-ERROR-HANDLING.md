# Stage 17A — Authentication and API Error Handling (F16A-01 & F16A-02)

## 1. F16A-01: Centralized HTTP `401` and Session-Expiration Handling

### Root Cause
Previously, `authFetch` in `frontend/src/api/client.ts` attached `credentials: 'include'` and CSRF headers (`X-XSRF-TOKEN`), but did not inspect HTTP `401` responses centrally. If an authenticated user's session expired mid-session, individual views surfaced generic errors without clearing `AuthContext` state or returning the user to `/login`.

### Implementation
1. **Decoupled Unauthorized Registry in `frontend/src/api/client.ts`:**
   - Added `registerUnauthorizedHandler(handler)` and `resetUnauthorizedNotification()` so `client.ts` has zero circular imports with React context or React Router.
   - Added `isAuthExemptRequest(input)` to exclude `/api/v1/auth/login`, `/api/v1/auth/logout`, `/api/v1/auth/me`, and `/api/v1/auth/csrf` so initial unauthenticated bootstrap, invalid login attempts, and explicit logouts do not trigger false session-expiry redirects.
   - In `authFetch`, when `response.status === 401` on a non-exempt URL, `unauthorizedHandler` is invoked **at most once per authenticated session** (`unauthorizedNotifiedForSession` guard) so concurrent `401` responses do not trigger duplicate state resets or navigation loops.
   - HTTP `403` Forbidden responses are untouched and continue throwing `ApiClientError` with status `403`.
2. **Session Invalidation in `frontend/src/context/AuthContext.tsx`:**
   - `AuthProvider` registers an unauthorized handler on mount that clears `user` state (`userRef.current = null; setUser(null)`) only when an active user session exists and not during an explicit `logout()`.
   - `login()` and successful `refreshSession()` call `resetUnauthorizedNotification()` so subsequent session expirations in a new session are handled properly.
   - `ProtectedRoute` (`frontend/src/components/auth/ProtectedRoute.tsx`) observes `!isAuthenticated && !isLoading` and redirects cleanly via React Router `<Navigate to="/login" state={{ from: location }} replace />`.

## 2. F16A-02: Consistent Error Parsing Across Admin API Modules

### Root Cause
Four admin API modules (`adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts`) bypassed `handleResponse<T>` in `client.ts` and threw `new ApiClientError('...', response.status)` directly, discarding backend `ApiError.message` and `errors` / `validationErrors` details.

### Implementation
- Exported `handleResponse<T>(response: Response)` from `frontend/src/api/client.ts`.
- Refactored all endpoints in:
  - `frontend/src/api/adminDlq.ts` (`fetchDlqRecords`, `inspectDlqRecord`, `replayDlqRecord`, `discardDlqRecord`)
  - `frontend/src/api/adminIncidents.ts` (`fetchIncidents`, `acknowledgeIncident`, `investigateIncident`, `resolveIncident`, `closeIncident`)
  - `frontend/src/api/adminLogs.ts` (`fetchLogSources`, `queryLogs`, `fetchNearbyEntries`)
  - `frontend/src/api/gridAdmin.ts` (`fetchGridWorkers`, `fetchGridWorker`, `drainGridWorker`, `resumeGridWorker`, `terminateGridWorker`, `fetchGridQueue`, `cancelQueuedExecution`)
- All four modules now share the exact same `handleResponse<T>` behavior: `204 No Content` handling, JSON `ApiError.message` + validation field map extraction, plain-text fallback, and structured `ApiClientError` throwing.

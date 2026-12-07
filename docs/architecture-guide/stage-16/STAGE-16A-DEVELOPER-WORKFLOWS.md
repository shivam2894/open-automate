# Stage 16A — Developer Workflows (`STAGE-16A-DEVELOPER-WORKFLOWS.md`)

**Evidence Classification:** `VERIFIED` against live `frontend/src/` conventions, `frontend/vite.config.ts`, `frontend/package.json`, `docker/nginx/conf.d/default.conf`, and `Jenkinsfile.deploy`.

Every workflow below documents the exact files, symbols, guards, and verification commands required in the current OpenAutomate repository.

---

### Workflow 1: Adding a New Route & Page Safely
1. Create page component in `frontend/src/pages/<PageName>.tsx` (or `frontend/src/pages/admin/<PageName>.tsx` for admin/dev-admin tools).
2. Register `<Route path="..." element={<PageName />} />` in `frontend/src/App.tsx`:
   - Public route: top-level `<Routes>` (like `/login`).
   - Authenticated user route: inside `<Route element={<ProtectedRoute />}><Route element={<AppLayout />}>`.
   - `ROLE_ADMIN` route: inside `<Route element={<AdminRoute />}>`.
   - `ROLE_DEV_ADMIN` route: inside `<Route element={<DevAdminRoute />}>`.
   - Heavy/optional pages: use `React.lazy` + `<Suspense>` (as done for `ArchitectureGuidePage` at `App.tsx` L26, L57–70).
3. Add sidebar link entry in `frontend/src/components/layout/AppLayout.tsx` if navigable from main shell.
4. Verify backend endpoint authorization matches (`SecurityConfig.java` / `@PreAuthorize`) — frontend guards are UX-only.
5. Run `cd frontend && npm run typecheck && npm test`.

### Workflow 2: Adding a New Protected Admin or Dev-Admin Page
1. Place component under `frontend/src/pages/admin/` and wire under `<AdminRoute />` (`App.tsx` L40–46) or `<DevAdminRoute />` (`App.tsx` L47–71).
2. Reuse `ds` tokens (`src/styles/design-system.tsx`) for cards, headers, tables, and badges.
3. Add empty state, loading state, inline `errorMessage` banner, and `Retry` button (matching `AdminAuditLogPage.tsx` or `GridWorkersPage.tsx`).
4. If embedding an external admin UI via iframe (Grafana/RabbitMQ/Portainer pattern), also configure Nginx `location /<tool>/` with `auth_request /api/v1/auth/verify-dev-admin` in `docker/nginx/conf.d/default.conf`.

### Workflow 3: Adding a New API Client Method & TypeScript Contract
1. Define request/response interfaces in `frontend/src/types/` (`index.ts`, `auth.ts`, `dataset.ts`, `grid.ts`, `logs.ts`, or `metrics.ts`).
2. Add method to `api` object in `frontend/src/api/client.ts` (using `BASE_URL = '/api/v1'`, `authFetch`, and `handleResponse<T>`). Avoid creating raw `fetch()` calls in components.
3. For new admin modules (following `adminDlq.ts` / `gridAdmin.ts`), prefer `handleResponse<T>` over manual `throw new ApiClientError(..., response.status)` so backend JSON validation messages propagate.
4. Encode path segments with `encodeURIComponent(...)` and query strings with `URLSearchParams`.
5. Add unit/integration test mocking `api` or `globalThis.fetch` in `frontend/src/test/`.

### Workflow 4: Adding a Form with Validation & Server Error Display
1. Use native controlled React `useState` (do not introduce `react-hook-form`/`zod` without team ADR).
2. Implement a pure `validate()` function returning a `Record<string, string>` field error map (pattern: `LoginForm.tsx` L42–80, `CreateProjectModal.tsx` L17–60).
3. Add `noValidate` on `<form>`, render inline field errors with `aria-invalid` / `aria-describedby`, and focus the first invalid field on submit (`LoginForm.tsx` L88–94).
4. Catch `ApiClientError` in `handleSubmit`, display `err.message` in an inline alert banner, and reset form/error state when modal opens/closes.

### Workflow 5: Adding a Modal or Confirmation Dialog
1. Use `ConfirmModal` (`src/components/common/ConfirmModal.tsx`) for destructive/confirmation actions instead of `window.confirm`.
2. For custom modals, follow `CreateProjectModal.tsx` / `CreateUserModal.tsx` backdrop + `role="dialog"` + `aria-modal="true"` + `Escape` key handler + loading/disabled submit button while in-flight.

### Workflow 6: Adding a Reusable UI Component or Design-System Element
1. Compose styles from `ds.*` (`src/styles/design-system.tsx`) and `cn()` (`src/lib/utils.ts`).
2. Use OKLCH semantic Tailwind tokens (`bg-card`, `text-foreground`, `border-border`, `text-primary`) — avoid hardcoded hex colors.
3. Place cross-feature primitives in `src/components/common/` or feature-scoped components in `src/components/<domain>/`.
4. Respect `@media (prefers-reduced-motion: reduce)` / `MotionConfig` for any animation.

### Workflow 7: Connecting a Component to Realtime Updates (WebSocket/STOMP, SSE, or Polling)
1. **Execution Telemetry (STOMP/WS):** Reuse `useExecutionStream` (`src/hooks/useExecutionStream.ts`), which handles STOMP `CONNECT`/`SUBSCRIBE` over `ws(s)://<host>/ws/executions`, `800ms` degraded polling, `10s` watchdog, `syncExecutionSteps` gap recovery, and `visibilitychange` resync.
2. **Log Streaming (SSE):** Reuse `createLogEventSource` (`src/api/adminLogs.ts` L76–89) with `{ withCredentials: true }`, pause buffering, client buffer cap, and `es.close()` cleanup on unmount.
3. **Admin Fleet/Queue Polling:** Use `setInterval` (`5000ms`) gated by an `autoRefresh` toggle and cleared in `useEffect` cleanup (`GridWorkersPage.tsx` L77–83).

### Workflow 8: Handling File Uploads, Downloads & Artifacts
1. **Upload:** Build `FormData`, pass to `authFetch(url, { method: 'POST', body: formData })` **without** manually setting `Content-Type` (let the browser set multipart boundary; `authFetch` automatically injects `X-XSRF-TOKEN`). Pattern: `client.ts` L1058–1078 (`uploadDataset`).
2. **Download:** Either fetch `Blob` via `authFetch` + `response.blob()` (`downloadDataset` L1120–1129) or use direct `/api/v1/...` artifact URL builders (`getExecutionHtmlReportUrl`, `getProjectResourceDownloadUrl`, L627–645, L2060–2062).

### Workflow 9: Extending the Project Workspace (`/workspace/:id?tab=...`)
1. Register the new tab key and component inside `frontend/src/pages/ProjectWorkspacePage.tsx`.
2. Sync tab state with `useSearchParams()` (`?tab=...`) so browser back/forward and deep-links preserve the active tab.
3. Guard mutations by checking project role/permissions returned from `ProjectDetails` and handling `403` `ApiClientError` cleanly.

### Workflow 10: Integrating with the Chrome Extension Bridge
1. Interact with `extension/` exclusively through `useExtensionBridge` (`src/hooks/useExtensionBridge.ts`) and `window.postMessage` protocol messages handled by `extension/content/webapp-bridge.js`.
2. Do not import files across `frontend/` and `extension/` — they are separate Vite builds with separate `package.json` manifests.
3. Persist transient staged objects in `sessionStorage` keyed by `openautomate_staged_objects_<projectId|default>` (`useExtensionBridge.ts` L54, L114).

### Workflow 11: Handling Authentication, CSRF, Forced Password Change & Session Expiration
1. Access auth state solely via `useAuth()` (`src/context/AuthContext.tsx`).
2. Never store passwords or session tokens in `localStorage`/`sessionStorage`; auth uses HTTP-only session cookies + `XSRF-TOKEN` cookie.
3. When adding new mutating endpoints, ensure `authFetch` is used so `X-XSRF-TOKEN` is attached automatically.
4. For `mustChangePassword` flows, rely on `ProtectedRoute` (`ProtectedRoute.tsx`) gating until `useAuth().changePassword()` clears the flag.

### Workflow 12: Extending the Architecture Guide (`tab=...&sub=...`)
1. Add metadata types and catalogs under `frontend/src/data/architecture-guide/<domain>/`.
2. Attach `sourceRefs` / `testRefs` pointing to real repo-relative paths and valid line ranges verified against `STAGE_0_BASELINE_SHA`.
3. Add lazy-loaded section component under `frontend/src/components/admin/architecture/` using `createRetryableLazy` + `ChunkErrorBoundary`.
4. Register tab/sub-tabs in `ArchitectureGuidePage.tsx` (`GuideTab`, `VALID_TABS`, `VALID_STAGE*_SUBS`) and `sections.ts` (`GUIDE_SECTIONS`).
5. Register validator checks in `frontend/scripts/validate-architecture-guide.mjs` and run `npm run validate:guide`.

### Workflow 13: Writing & Running Frontend Unit & Component Tests
1. Create `<Feature>.test.tsx` or `<util>.test.ts` under `frontend/src/test/`.
2. Mock `../api/client` (`vi.mock`) or `globalThis.fetch` (`vi.spyOn`), and stub `window.matchMedia` if testing motion-aware components.
3. Rely on `src/test/setup.ts` for `@testing-library/jest-dom` matchers and `afterEach(cleanup)`.
4. Run `cd frontend && npm test` (`vitest run`) or `npx vitest run src/test/<File>.test.tsx`.
5. Note: `tsconfig.json` excludes `src/test` from `npm run typecheck`, so verify test TypeScript hygiene explicitly in your editor/Vitest run.

### Workflow 14: Running Local Dev Server Against Control Plane & Nginx
1. Start backend Control Plane on `http://localhost:8080`.
2. Run `cd frontend && npm run dev` (Vite serves on port `5173` and proxies `/api` to `http://localhost:8080` per `vite.config.ts` L22–30).
3. Note: Vite dev proxy currently proxies `/api` only — if testing `/ws/` WebSocket locally without Nginx, configure `/ws` proxy or test behind Docker Nginx.

### Workflow 15: Verifying Production Build, Nginx SPA Routing & Deployment
1. Run `cd frontend && npm run typecheck && npm test && npm run validate:guide && npm run build`.
2. Confirm `frontend/dist/` contains `index.html`, hashed `assets/*`, `reactflow` manual chunk, and static `trace-viewer/`.
3. Verify Nginx SPA fallback (`location /` and `location /admin` -> `try_files $uri $uri/ /index.html;`) in `docker/nginx/conf.d/default.conf` L71–78.
4. Deployment runs via `Jenkinsfile.deploy` Stage 4 (`REDEPLOY_FRONTEND=true`), deploying to `/data/open-automate/frontend/releases/0.1.0` and reloading `openautomate-nginx`.

### Workflow 16: Safe Refactoring Without Breaking Backend/Extension/Guide Contracts
1. Never rename or remove `?tab=` / `?sub=` query params without updating `ArchitectureGuidePage.tsx` / `ProjectWorkspacePage.tsx` and cross-stage links.
2. Never change `window.postMessage` event types in `useExtensionBridge.ts` without matching updates in `extension/content/webapp-bridge.js`.
3. Never alter `/api/v1/*` paths or `ExecutionSettings` `localStorage` keys (`openautomate_execution_settings_v1`) without preserving backward compatibility or updating backend DTOs.
4. Always run `npx tsc --noEmit && npm test && npm run validate:guide` after any refactor.

# Stage 16A — Frontend Architecture (`STAGE-16A-FRONTEND-ARCHITECTURE.md`)

**Evidence Classification:** `VERIFIED` from live source inspection across `frontend/src/`, `frontend/vite.config.ts`, `frontend/tsconfig.json`, `docker/nginx/conf.d/default.conf`, and `Jenkinsfile.deploy`.

---

## 1. Application Bootstrap & Initialization (§5.1)

1. **HTML Entry (`frontend/index.html`):** Sets dark theme baseline (`bg-slate-900`), loads fonts (`Geist`, `Inter`, `JetBrains Mono`), mounts `<div id="root">`, and loads `/src/main.tsx` as an ES module.
2. **TypeScript Entry (`frontend/src/main.tsx`):** Imports `./index.css` (Tailwind directives + OKLCH `:root` tokens + keyframes) and calls `ReactDOM.createRoot(document.getElementById('root')!).render(<React.StrictMode><App /></React.StrictMode>)`.
3. **Root Component (`frontend/src/App.tsx` L28–79):** Wraps `<BrowserRouter>` -> `<AuthProvider>` -> `<Routes>`.
4. **Session & CSRF Priming (`frontend/src/context/AuthContext.tsx` L22–41):** On mount, `AuthProvider` invokes `refreshSession()`, which calls `api.getCsrfToken()` (`GET /api/v1/auth/csrf`, non-fatal on catch) followed by `api.getCurrentUser()` (`GET /api/v1/auth/me`). Until `isLoading` resolves to `false`, `ProtectedRoute` renders a loading spinner (`ProtectedRoute.tsx` L11–23).
5. **Code Splitting:** Only `ArchitectureGuidePage` is lazy-loaded at route level (`App.tsx` L26, L57–70); within `ArchitectureGuidePage`, 14 stage sections and 7 diagram/explorer subcomponents are lazy-loaded via `createRetryableLazy` and wrapped in `ChunkErrorBoundary`.

---

## 2. Routing, Layouts & Route Protection (§5.2)

- **Shell Layout (`frontend/src/components/layout/AppLayout.tsx`):** Provides `InAppLayoutContext` (`React.createContext<boolean>(false)`, L47), `AmbientCanvasBackdrop`, a collapsible `<aside>` sidebar (`w-64` expanded / `w-16` collapsed, persisted to `localStorage` key `openautomate_sidebar_collapsed`), project switcher dropdown, navigation links, top `<header>` bar with extension pairing pill and user menu, and `<main>` rendering `<Outlet />`.
- **Client-Side Guards (UX-Only):**
  - `ProtectedRoute` (`src/components/auth/ProtectedRoute.tsx`): Redirects to `/login` when `!isAuthenticated`; if `mustChangePassword` is true, blocks workspace content with `ChangePasswordModal`.
  - `AdminRoute` (`src/components/auth/AdminRoute.tsx`): Requires `ROLE_ADMIN`.
  - `DevAdminRoute` (`src/components/auth/DevAdminRoute.tsx`): Requires `ROLE_DEV_ADMIN`.
  - **Security Boundary Note:** Client guards exist solely for UI routing ergonomics; real enforcement occurs on the backend via Spring Security filter chains (`SecurityConfig.java`) and `@PreAuthorize` annotations, plus Nginx `auth_request /api/v1/auth/verify-dev-admin` for `/grafana/`, `/rabbitmq/`, and `/portainer/`.

---

## 3. Authentication & Security Integration (§5.3)

- **Stateful Session Cookies:** All API requests in `authFetch` (`src/api/client.ts` L133–154) send `credentials: 'include'` so browser `JSESSIONID` / session cookies accompany same-origin `/api/v1/*` calls.
- **CSRF Double-Submit Protection:** `getCookie('XSRF-TOKEN')` (`client.ts` L127–131) reads the cookie set by Spring Security (`CookieCsrfTokenRepository`) and injects `X-XSRF-TOKEN` header automatically on `POST`, `PUT`, `DELETE`, and `PATCH` requests (`client.ts` L142–147).
- **Mid-Session 401 Handling (`PARTIALLY VERIFIED` / Gap F16A-01):** `authFetch` / `handleResponse` does **not** install a global `401 Unauthorized` interceptor or redirect. Callers receive `ApiClientError(msg, 401)` locally; `AuthContext` only re-checks `/api/v1/auth/me` on mount or explicit `refreshSession()`.

---

## 4. State Management Architecture (§5.4)

OpenAutomate intentionally avoids heavy external state stores (Redux/Zustand/React Query) in favor of four native React/Web mechanisms:
1. **React Contexts (2):** `AuthContext` (`user`, `isAuthenticated`, `isLoading`, `mustChangePassword`) and `InAppLayoutContext` (`boolean`).
2. **Domain Hooks (2):** `useExecutionStream` (realtime STOMP/WS + polling + gap reconciliation) and `useExtensionBridge` (`window.postMessage` bridge to Chrome extension + staged Web Spy elements).
3. **URL Query Parameters (`useSearchParams`):** `AppLayout.tsx` L76, `ProjectWorkspacePage.tsx` L51 (`?tab=`), and `ArchitectureGuidePage.tsx` L280 (`?tab=&sub=&item=&feature=&scenario=&node=&term=&step=`).
4. **Browser Storage:**
   - `localStorage`: `openautomate_sidebar_collapsed`, `openautomate_execution_settings_v1` (and legacy `openautomate_execution_settings`), `openautomate_arch_onboarding_completed:<userId|anonymous>`, plus cleanup of legacy `rabbitmq.credentials` / `rabbitmq.auth-scheme` in `RabbitMqConsolePage.tsx` L4–17.
   - `sessionStorage`: `openautomate_extension_modal_dismissed` (`ExtensionPairingModal.tsx` L91), `openautomate_staged_objects_<projectId|default>` (`useExtensionBridge.ts` L54, L114).
5. **Local Component State:** Page and modal state via `useState` / `useEffect` / `useRef` / `useMemo`.

---

## 5. API Client Layer & End-to-End Request Flows (§5.5)

- **Single HTTP Boundary:** Zero `fetch()` calls exist outside `src/api/client.ts` (except `EventSource` in `src/api/adminLogs.ts`).
- **Central Client (`src/api/client.ts`, 2,066 lines, 178 `api.*` methods):**
  - `BASE_URL = '/api/v1'` (L125).
  - `handleResponse<T>` (L158–200) handles `204 No Content`, parses `ApiError` JSON (flattening `errors` / `validationErrors` field maps into `message`), or falls back to `response.text()`, throwing `ApiClientError`.
  - **Uploads (`FormData`):** `importTrace`, `uploadDataset`, `importProjectFromZip`, `uploadProjectResource`.
  - **Downloads (`Blob` & URLs):** `downloadDataset`, `downloadExtensionZip`, audit CSV export, and report/screenshot/trace/video URL builders.
  - **Pagination (`URLSearchParams`):** `listObjects`, `listTestCases`, `syncExecutionSteps`, `getDatasetGrid`, `getGitDiff`, `adminListUsers`, `adminListProjects`, `listQuarantinedDirectories`, audit logs.
- **4 Admin Domain Modules (`adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts`):** Import `authFetch` and `ApiClientError` directly, throwing `new ApiClientError(..., response.status)` on `!response.ok` without calling `handleResponse` (Gap `F16A-02`).

---

## 6. Component Hierarchy & Design System (§5.6)

- **Tailwind + CSS Variables (`frontend/tailwind.config.js`, `frontend/src/index.css`):** OKLCH dark-only palette (`color-scheme: dark`, `brand` teal 50–950, `--surface-*`, `--chart-1..5`, `--radius: 0.625rem`), fonts `Geist`/`Inter` (`sans`) and `JetBrains Mono` (`mono`), `@tailwindcss/container-queries`.
- **Token Registry (`src/styles/design-system.tsx`):** `ds` object exporting `chrome`, `card`, `button`, `input`, `badge`, `typography`, and `table` class sets, alongside `AmbientCanvasBackdrop` and `TopCardHighlight`.
- **Primitives & Effects:** `@base-ui/react` + `class-variance-authority` + `cn()` in `components/login/primitives/`; `lucide-react` icons; `motion/react` animations; `components/magicui/` (5) and `components/reactbits/` (10); shared modals/helpers in `components/common/` (`ConfirmModal.tsx`, `DatasetViewerModal.tsx`, `ExpandableErrorMessage.tsx`).

---

## 7. Forms & Validation (§5.7)

No form library (`react-hook-form`, `zod`, etc.) is used. Forms rely on controlled `useState` inputs with `onSubmit` `preventDefault()`:
- **Pure `validate()` + Field Error Map:** `LoginForm.tsx` (`noValidate`, `aria-busy`, programmatic focus on first invalid field) and `CreateProjectModal.tsx` (`fieldErrors: Record<string, string>` + regex/length checks + `ApiClientError` display).
- **HTML5 Attributes + Trim Guards:** `CreateUserModal.tsx` (`required`, `type="email"`, single `error` banner).

---

## 8. Realtime Communication (§5.8)

1. **Manual STOMP-over-WebSocket + Degraded Polling (`src/hooks/useExecutionStream.ts` L1–487):**
   - Connects to `ws(s)://<host>/ws/executions`, sends raw STOMP `CONNECT` (`heart-beat:10000,10000`) and `SUBSCRIBE` to `/topic/executions/{executionId}` with `receipt:sub-ready-{executionId}` barrier.
   - Runs concurrent `800ms` (`DEGRADED_POLL_INTERVAL_MS`) fallback polling (`api.getExecution`), `10_000ms` inactivity watchdog (`api.syncExecutionSteps`), `500`-item arrival buffer overflow guard, monotonic lifecycle merge (`shouldAdvanceInvocation`), and `visibilitychange` instant resync.
   - Cleans up `wsRef`, `watchdogTimerRef`, and `pollTimerRef` on unmount.
2. **Server-Sent Events (`EventSource`):** `createLogEventSource` (`src/api/adminLogs.ts` L76–89) streams `/api/v1/admin/logs/stream` into `AdminLogExplorerPage.tsx` with pause/resume buffering (`pendingLiveBuffer`), `MAX_LIVE_CLIENT_BUFFER` cap, and `close()` on unmount.
3. **Periodic Polling (`setInterval`):** `GridWorkersPage` (`5000ms`), `GridQueuePage` (`5000ms`), `AdminMetricsPage` (configurable interval), `ExecutionHistorySection` / `ExecutionResultsModal` / `SuiteExecutionModal`, and `useExtensionBridge` heartbeat.

---

## 9. Error Handling & Resilience (§5.9)

- **ErrorBoundary:** No global root `ErrorBoundary` in `App.tsx` or `main.tsx` (Gap `F16A-03`). `ChunkErrorBoundary` (`src/components/admin/architecture/ChunkErrorBoundary.tsx`) wraps the 14 lazy sections in `ArchitectureGuidePage.tsx` and 3 sub-explorers, paired with `createRetryableLazy`.
- **Notifications:** No global `ToastProvider`; pages use inline `errorMessage` / `successMessage` banners.
- **Loading / Empty / Retry:** Inline loading spinners, 29 empty-state views across pages/components, and explicit Retry buttons in key data views (`ProjectsListPage`, `AdminAuditLogPage`, `PersonalAccessTokensPage`, `ObjectRepositorySection`, `ExecutionHistorySection`, `ExecutionAnalyticsSection`, `TraceViewerModal`, `ChunkErrorBoundary`).
- **Cancellation & Stale Checks:** Only 1 `AbortController` (`TraceViewerSection.tsx` L48, L145) and 6 `isMounted` guards across the entire `src/` tree (Gap `F16A-04`).

---

## 10. Frontend Testing Architecture (§5.10)

- **Runner:** Vitest `2.1.5` with `jsdom` `25.0.1`, `globals: true`, `css: true`, setup file `src/test/setup.ts` (`@testing-library/jest-dom` + `afterEach(cleanup)`).
- **Inventory:** **85 test files** (`5` `.test.ts`, `80` `.test.tsx`), **673 test cases** (`664` `it`/`test` + `1` `it.each` of `9` cases in `Stage10DeploymentMetadata.test.tsx`), `0` skipped, `0` todo.
- **Mocking & Boundaries:** Heavy module mocking (`vi.mock('../api/client')`) and `globalThis.fetch` / `window.postMessage` spies. No real-browser E2E runner (Playwright/Cypress) or automated axe-core/visual regression suite exists in `frontend/package.json`. `frontend/tsconfig.json` L29 excludes `src/test` and `**/*.test.*` from `tsc --noEmit` (Gap `F16A-05`).

---

## 11. Build, Nginx & Deployment (§5.11)

- **Vite Build (`frontend/vite.config.ts`):** `@` alias -> `./src`; `manualChunks: { reactflow: ['@xyflow/react'] }`; `sourcemap` unset (defaults `false`); dev proxy `/api` -> `http://localhost:8080`.
- **TypeScript (`frontend/tsconfig.json`):** `strict: true`, `noUnusedLocals: true`, `noUnusedParameters: true`, `ES2020`, `react-jsx`.
- **Env Vars:** `VITE_REPO_BLOB_URL` and `VITE_LOCAL_WORKSPACE_ROOT` (dev-only) in `sourceLinks.ts`. No `VITE_API_URL`; API base is hardcoded `/api/v1`.
- **Nginx (`docker/nginx/conf.d/default.conf`):** Serves `/var/www/frontend/current`, SPA fallbacks on `location /` (L71–73) and `location /admin` (L76–78), WebSocket upgrade proxy on `/ws/` (`proxy_read_timeout 3600s`, `proxy_buffering off`), API proxy on `/api/` (stripping `X-Auth-*` headers), TLS 1.2/1.3, HSTS, `X-Frame-Options: SAMEORIGIN`, and `Content-Security-Policy` containing only `frame-ancestors` (no `Cache-Control` rules for `/assets/*` vs `index.html`, Gap `F16A-06`/`F16A-07`).
- **CI/CD (`Jenkinsfile.deploy` Stage 4, L172–217):** Builds with `node:20-alpine` (`npm ci && npm run build`), tars `frontend/dist`, SCPs to VM `/tmp/frontend-dist.tar.gz`, extracts to `/data/open-automate/frontend/releases/0.1.0` (hardcoded `0.1.0`, Gap `F16A-08`), updates `current` symlink, and reloads `openautomate-nginx`.

---

## 12. Accessibility & Responsive Engineering (§5.12)

- **Semantics & ARIA:** `<aside>`, `<nav>`, `<main>`, `<header>` landmarks in `AppLayout.tsx`; **471** ARIA/role attributes across `src/`; `Escape` handlers in `AppLayout.tsx` L190–195; `aria-current="page"` in `ArchitectureGuidePage.tsx` L760.
- **Reduced Motion:** CSS media query in `index.css` L93, `<MotionConfig reducedMotion="user">` in `components/login/LoginPage.tsx` L20, and `window.matchMedia('(prefers-reduced-motion: reduce)')` checks in Architecture Guide explorers and ReactBits components.
- **Responsive Sidebar Gap:** `AppLayout.tsx` only collapses sidebar (`w-64` <-> `w-16`); no mobile drawer/hamburger menu exists for narrow viewports (Gap `F16A-09`).

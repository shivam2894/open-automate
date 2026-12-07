# Stage 16A — Findings & Gaps (`STAGE-16A-FINDINGS-AND-GAPS.md`)

**Evidence Classification:** `VERIFIED` from live source inspection at branch `conditional_execution`, HEAD `064a482b3ecb4e5747abe5ffa7361c6dae614600`.

Every finding below is an observed architectural fact or gap in the current `frontend/`, `docker/nginx/`, or `Jenkinsfile.deploy` implementation. Stage 16A documents these transparently without modifying application code.

---

## 1. Security, Auth & Error Handling Findings

| ID | Severity | Finding / Gap | Live-Code Evidence | Impact & Recommendation for Future Stages |
|---|---|---|---|---|
| **F16A-01** | Medium | **No global mid-session `401` interceptor** | `frontend/src/api/client.ts` L133–200 (`authFetch`, `handleResponse`); `frontend/src/context/AuthContext.tsx` L22–41 | Mid-session session expiry returns `ApiClientError(..., 401)` to the local caller instead of clearing `AuthContext` or redirecting to `/login`. Document clearly and consider a central `onUnauthorized` hook. |
| **F16A-02** | Low | **Admin domain API modules bypass `handleResponse`** | `frontend/src/api/adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts` | These 4 files call `authFetch` directly and throw `new ApiClientError(..., response.status)` without parsing backend `ApiError` JSON or `validationErrors`. Route through `handleResponse` in future cleanup. |
| **F16A-03** | Medium | **No global/root `ErrorBoundary`** | `frontend/src/App.tsx` L28–79, `frontend/src/main.tsx` L1–10 | `ChunkErrorBoundary` is scoped exclusively to `ArchitectureGuidePage` and 3 sub-explorers. Uncaught render errors on workspace or admin pages crash the React tree. |
| **F16A-04** | Low | **Minimal request cancellation / stale-response guards** | `frontend/src/components/trace/TraceViewerSection.tsx` L48, L145 (only `AbortController`); 6 files use `let isMounted = true` | Rapid navigation or filter changes on other pages can trigger out-of-order `setState` on unmounted components. |

---

## 2. Testing & Typechecking Findings

| ID | Severity | Finding / Gap | Live-Code Evidence | Impact & Recommendation |
|---|---|---|---|---|
| **F16A-05** | Medium | **Test files excluded from `tsc --noEmit`** | `frontend/tsconfig.json` L29 (`"exclude": [..., "src/test", "**/*.test.ts", "**/*.test.tsx", ...]`) | `npm run lint` / `npm run typecheck` does not typecheck the 85 test files (`673` cases) in `src/test/`. Add a dedicated `tsconfig.test.json` check or include tests in CI. |
| **F16A-06** | Medium | **No real-browser E2E or automated accessibility suite in `frontend/`** | `frontend/package.json` L16–46 | `*E2E.test.tsx` files run in `jsdom` with mocked `api/client`. Real Nginx + Control Plane + WebSocket E2E and `axe-core` / visual regression checks are absent. |

---

## 3. Build, Nginx & Deployment Findings

| ID | Severity | Finding / Gap | Live-Code Evidence | Impact & Recommendation |
|---|---|---|---|---|
| **F16A-07** | Medium | **Missing `Cache-Control` headers for `/assets/*` vs `index.html`** | `docker/nginx/conf.d/default.conf` L45–79 | Nginx serves `/var/www/frontend/current` without `Cache-Control: immutable` on hashed `/assets/*` or `no-cache` on `index.html`, risking stale HTML after deploy. |
| **F16A-08** | Medium | **CSP header only sets `frame-ancestors`** | `docker/nginx/conf.d/default.conf` L51 | `Content-Security-Policy` omits `default-src`, `script-src`, `style-src`, `connect-src`, and `img-src`. Document as current behavior and harden carefully (accounting for inline/iframe admin consoles). |
| **F16A-09** | Low | **Hardcoded `0.1.0` release directory in `Jenkinsfile.deploy` Stage 4** | `Jenkinsfile.deploy` L179, L204–208 | All frontend deploys overwrite `/data/open-automate/frontend/releases/0.1.0` instead of a commit/build-stamped release directory, preventing multi-version rollback via symlink. |
| **F16A-10** | Low | **Vite dev proxy omits `/ws` WebSocket proxy** | `frontend/vite.config.ts` L22–30 | Dev server proxies `/api` -> `http://localhost:8080` only; `/ws/executions` requires Nginx or adding a `/ws` `ws: true` proxy entry for standalone local Vite dev. |

---

## 4. UX, Accessibility & Responsive Findings

| ID | Severity | Finding / Gap | Live-Code Evidence | Impact & Recommendation |
|---|---|---|---|---|
| **F16A-11** | Medium | **No mobile drawer/hamburger navigation in `AppLayout`** | `frontend/src/components/layout/AppLayout.tsx` L259–290 | Sidebar only toggles between `w-64` and `w-16` (`localStorage`); narrow mobile viewports lack a slide-over drawer. |
| **F16A-12** | Low | **No global Toast notification system** | Repo-wide grep (`ToastProvider` / `useToast` absent) | Feedback relies on per-page inline banners (`errorMessage` / `successMessage`). |

---

## 5. Verification Summary of Negative Checks

- **AccessLens:** `NOT FOUND IN CURRENT REPOSITORY` (confirmed not merged into `frontend/` or `extension/`).
- **Redux / Zustand / React Query / Axios / RHF / Zod / `@stomp/stompjs` / `sockjs-client`:** `NOT FOUND IN CURRENT REPOSITORY` in `frontend/package.json`.
- **Stage 16A Boundary Compliance:** All 12 findings above are documented strictly as read-only audit outputs; zero runtime code files were edited.

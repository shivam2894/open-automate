# Stage 16A — Frontend Inventory (`STAGE-16A-FRONTEND-INVENTORY.md`)

**Evidence Classification:** `VERIFIED` against live repository at branch `conditional_execution`, HEAD `064a482b3ecb4e5747abe5ffa7361c6dae614600` (baseline `validate:guide` SHA `23d14c8727fa0b3611dfa4efe021241befb4f086`).

---

## 1. Frontend Applications Distinction

| Application | Directory | Package Name & Version | Framework / Runtime | Build Tool & Lockfile | Relationship to Primary Web App | Status |
|---|---|---|---|---|---|---|
| **OpenAutomate Web SPA** (Primary) | `frontend/` | `openautomate-frontend@0.1.0` | React `18.3.1`, TypeScript `5.6.3`, React Router `6.28.0`, Tailwind CSS `3.4.15` | Vite `5.4.11`, `npm` (`frontend/package-lock.json`, 162,422 bytes) | Primary web application | `VERIFIED` |
| **Playwright Trace Viewer** (Static Vendored Asset) | `frontend/public/trace-viewer/` | Static HTML/JS bundle (`index.html`) | Static Playwright trace UI | Copied as public static asset by Vite | Embedded/linked from `TraceViewerSection.tsx` / `TraceViewerModal.tsx` | `VERIFIED` |
| **OpenAutomate Browser Extension** (Separate) | `extension/` | `openautomate-browser-extension@1.0.0` | Chrome Manifest V3 (`extension/manifest.json` L1–59), TypeScript `5.6.3` | Vite `5.4.11` (`extension/vite.config.ts`), `npm` (`extension/package-lock.json`, 62,255 bytes) | Separate standalone Chrome extension; communicates with Web SPA via `content/webapp-bridge.js` & `frontend/src/hooks/useExtensionBridge.ts` | `VERIFIED` |
| **Research Archive** | `research/WAVE-extension.zip` | N/A | Archived ZIP artifact | None | Non-app reference archive | `VERIFIED` |
| **AccessLens** | N/A | N/A | N/A | N/A | Repo-wide search returned 0 matches | `NOT FOUND IN CURRENT REPOSITORY` |

---

## 2. Package Manifest & Verified Usage (`frontend/package.json`)

### 2.1 Production `dependencies` (11 packages)

| Package | Version Spec | Verified Live Usage in `frontend/src/` | Status |
|---|---|---|---|
| `react` | `^18.3.1` | Core UI runtime (`main.tsx`, all components/pages) | `VERIFIED` |
| `react-dom` | `^18.3.1` | `ReactDOM.createRoot` in `frontend/src/main.tsx` | `VERIFIED` |
| `react-router-dom` | `^6.28.0` | `BrowserRouter`, `Routes`, `Route`, `Navigate`, `Outlet`, `useParams`, `useSearchParams`, `useNavigate` | `VERIFIED` |
| `@base-ui/react` | `^1.9.0` | Primitive components in `frontend/src/components/login/primitives/` (e.g. `button.tsx`, `checkbox.tsx`) | `VERIFIED` |
| `@xyflow/react` | `^13.0.3` | Interactive node-edge diagrams in `ArchitectureFlowCanvas.tsx` and Architecture Guide explorers (`vite.config.ts` L17 manual chunk `reactflow`) | `VERIFIED` |
| `class-variance-authority` | `^0.7.1` | Variant styling (`cva`) in `frontend/src/components/login/primitives/button.tsx` | `VERIFIED` |
| `clsx` | `^2.1.1` | Class composition in `frontend/src/lib/utils.ts` (`cn`) | `VERIFIED` |
| `tailwind-merge` | `^3.7.0` | Tailwind class deduplication in `frontend/src/lib/utils.ts` (`twMerge`) | `VERIFIED` |
| `lucide-react` | `^0.460.0` | Application-wide SVG icon library | `VERIFIED` |
| `motion` | `^14.6.0` | `motion/react` animations across 20 files (login showcase/tour, `AdminMetricsPage`, `JvmComputeTab`, `SystemHealthOverviewTab`, `reactbits` `BlurText`/`CountUp`) | `VERIFIED` |
| `three` | `^0.187.0` | WebGL/Three.js visual effects in `frontend/src/components/reactbits/` / login showcase | `VERIFIED` |

### 2.2 Development `devDependencies` (16 packages)

`@tailwindcss/container-queries@^0.1.1`, `@testing-library/jest-dom@^6.6.3`, `@testing-library/react@^16.0.1`, `@testing-library/user-event@^14.5.2`, `@types/node@^22.9.0`, `@types/react@^18.3.12`, `@types/react-dom@^18.3.1`, `@types/three@^0.187.0`, `@vitejs/plugin-react@^4.3.3`, `autoprefixer@^10.4.20`, `jsdom@^25.0.1`, `postcss@^8.4.49`, `tailwindcss@^3.4.15`, `typescript@^5.6.3`, `vite@^5.4.11`, `vitest@^2.1.5`.

### 2.3 Confirmed Absent Libraries (Negative Verification)

- **State management:** `redux`, `@reduxjs/toolkit`, `zustand`, `@tanstack/react-query`, `recoil`, `jotai` — `NOT FOUND IN CURRENT REPOSITORY`.
- **HTTP clients:** `axios` — `NOT FOUND IN CURRENT REPOSITORY` (uses native `fetch` in `src/api/client.ts` + `EventSource` in `src/api/adminLogs.ts`).
- **Forms/validation:** `react-hook-form`, `formik`, `zod`, `yup` — `NOT FOUND IN CURRENT REPOSITORY`.
- **Realtime:** `sockjs-client`, `@stomp/stompjs` — `NOT FOUND IN CURRENT REPOSITORY` (uses native `WebSocket` with manual STOMP framing in `src/hooks/useExecutionStream.ts`).
- **Browser E2E / A11y:** `playwright`, `cypress`, `puppeteer`, `axe-core` — `NOT FOUND IN CURRENT REPOSITORY` inside `frontend/package.json`.

---

## 3. Source Directory Map (`frontend/src/` — 472 files across 64 directories)

| Directory | File Count | Primary Responsibility |
|---|---|---|
| `frontend/src/` (root) | 4 | `App.tsx` (router + providers), `main.tsx` (React root mount), `index.css` (OKLCH tokens & keyframes), `vite-env.d.ts` |
| `frontend/src/api/` | 5 | Central HTTP client (`client.ts`, 2,066 lines, 178 `api.*` methods) + 4 admin domain modules (`adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts`) |
| `frontend/src/assets/` | 6 | Brand PNG logo assets (`openautomate-logo*.png`) |
| `frontend/src/components/` | 245 (across 20 subdirs) | Reusable primitives (`common/`, `layout/`, `auth/`), login showcase (`login/`), animation wrappers (`magicui/`, `reactbits/`), and feature UIs (`tests/`, `suites/`, `execution/`, `objects/`, `spy/`, `recorder/`, `data/`, `resources/`, `git/`, `analytics/`, `trace/`, `extension/`, `projects/`, `admin/` incl. `admin/architecture/`) |
| `frontend/src/context/` | 1 | `AuthContext.tsx` (session bootstrap, login/logout, CSRF priming, `mustChangePassword`) |
| `frontend/src/data/` | 90 | Architecture Guide static TypeScript metadata catalogs & validators (`architecture-guide/*` spanning Stages 0–15) |
| `frontend/src/hooks/` | 2 | `useExecutionStream.ts` (STOMP/WS + 800ms polling + gap sync) & `useExtensionBridge.ts` (Chrome extension pairing & staged spy objects) |
| `frontend/src/lib/` | 1 | `utils.ts` (`cn()` combining `clsx` + `tailwind-merge`) |
| `frontend/src/pages/` | 18 (10 top + 8 `pages/admin/`) | Route-level page components (`LoginPage`, `ProjectsListPage`, `ProjectWorkspacePage`, `UsersManagementPage`, `AdminProjectsPage`, `PersonalAccessTokensPage`, `AdminAuditLogPage`, `AdminMaintenancePage`, `AdminLogExplorerPage`, `AdminMetricsPage`, plus 8 `pages/admin/*` pages) |
| `frontend/src/styles/` | 1 | `design-system.tsx` (`ds` token classes, `AmbientCanvasBackdrop`, `TopCardHighlight`) |
| `frontend/src/test/` | 86 (`setup.ts` + 85 test files) | Vitest + Testing Library test suite (`5` `.test.ts`, `80` `.test.tsx`, `673` total test cases) |
| `frontend/src/types/` | 6 | Shared TypeScript interfaces (`index.ts`, `auth.ts`, `dataset.ts`, `grid.ts`, `logs.ts`, `metrics.ts`) |
| `frontend/src/utils/` | 7 | Pure frontend utilities (`clipboard.ts`, `crumpleEffects.ts`, `executionSettings.ts`, `logFormatters.ts`, `objectMapper.ts`, `suiteExecutionGrouping.ts`, `testNodeTree.ts`) |

---

## 4. Complete Route Inventory (`frontend/src/App.tsx` L28–79)

| Path | Guard Component | Target Page Component | Query Parameters / Notes |
|---|---|---|---|
| `/login` | Public | `LoginPage` | Redirects authenticated users away if already logged in |
| `/` | `ProtectedRoute` + `AppLayout` | `ProjectsListPage` (index) | Enforces `mustChangePassword` modal before workspace access |
| `/workspace/:id` | `ProtectedRoute` + `AppLayout` | `ProjectWorkspacePage` | `?tab=` workspace tab state (`useSearchParams`) |
| `/settings/tokens` | `ProtectedRoute` + `AppLayout` | `PersonalAccessTokensPage` | Personal Access Token (`oat_`) CRUD |
| `/admin/users` | `AdminRoute` (`ROLE_ADMIN`) | `UsersManagementPage` | User creation, status, temp credentials |
| `/admin/projects` | `AdminRoute` (`ROLE_ADMIN`) | `AdminProjectsPage` | Cross-project governance, membership, ownership transfer |
| `/admin/grid/workers` | `AdminRoute` (`ROLE_ADMIN`) | `GridWorkersPage` | Worker fleet status, drain/resume/terminate (`5s` poll) |
| `/admin/grid/queue` | `AdminRoute` (`ROLE_ADMIN`) | `GridQueuePage` | Dispatch queue monitoring & cancel (`5s` poll) |
| `/admin/audit` | `AdminRoute` (`ROLE_ADMIN`) | `AdminAuditLogPage` | Filterable audit explorer & CSV export |
| `/admin/maintenance` | `AdminRoute` (`ROLE_ADMIN`) | `AdminMaintenancePage` | Quarantined workspace directories management |
| `/admin/workers` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `GridWorkersPage` | Dev-admin alias route |
| `/admin/queues` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `GridQueuePage` | Dev-admin alias route |
| `/admin/logs` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `AdminLogExplorerPage` | Loki/log search + SSE `/api/v1/admin/logs/stream` live tail |
| `/admin/metrics` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `AdminMetricsPage` | System health, JVM & compute metrics |
| `/admin/incidents` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `IncidentsPage` | Incident lifecycle (acknowledge/investigate/resolve/close) |
| `/admin/dlq` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `DlqRecordsPage` | RabbitMQ DLQ inspect, replay, discard |
| `/admin/grafana` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `GrafanaConsolePage` | Embedded Grafana console (`/grafana/`) |
| `/admin/rabbitmq` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `RabbitMqConsolePage` | Embedded RabbitMQ console + legacy storage cleanup |
| `/admin/portainer` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `PortainerConsolePage` | Embedded Portainer console (`/portainer/`) |
| `/admin/architecture` | `DevAdminRoute` (`ROLE_DEV_ADMIN`) | `ArchitectureGuidePage` (`React.lazy`) | `?tab=&sub=&item=&feature=&scenario=&node=&term=&step=` |
| `*` | `ProtectedRoute` + `AppLayout` | `<Navigate to="/" replace />` | Fallback catch-all redirect |

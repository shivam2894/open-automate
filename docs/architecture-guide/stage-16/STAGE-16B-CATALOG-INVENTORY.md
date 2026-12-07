# Stage 16B — Catalog Inventory (`STAGE-16B-CATALOG-INVENTORY.md`)

All counts below are verified from `npm run validate:guide` (`stage16` output) and `frontend/src/data/architecture-guide/frontend/`:

| Catalog / Metric | Count | Exact Counting Definition |
|---|---|---|
| `FRONTEND_APPLICATIONS` | `4` | Primary Web SPA (`frontend/`), Static Playwright Trace Viewer (`frontend/public/trace-viewer/`), Chrome MV3 Extension (`extension/`), and AccessLens (`NOT FOUND IN CURRENT REPOSITORY`) |
| `FRONTEND_SOURCE_DIRECTORIES` | `9` | Logical groupings covering `472` files across `64` directories in `frontend/src/` (files are never conflated with components) |
| `FRONTEND_ROUTES` | `21` | `20` concrete navigable paths (`1` public + `3` authenticated + `6` `AdminRoute` + `10` `DevAdminRoute`) + `1` `*` catch-all redirect; `25` total `<Route>` JSX elements including `4` wrapper routes; mapped to `18` page `.tsx` files (`GridWorkersPage` and `GridQueuePage` reused) |
| `FRONTEND_BOOTSTRAP_STEPS` | `5` | `index.html` -> `main.tsx` -> `BrowserRouter`/`AuthProvider` -> guards/`AppLayout` -> lazy `ArchitectureGuidePage` |
| `FRONTEND_AUTH_SECURITY` | `6` | Session init/CSRF, automatic `X-XSRF-TOKEN` header, login/logout, UX-only guards vs backend auth, `mustChangePassword`, mid-session 401 behavior |
| `FRONTEND_STATE_MECHANISMS` | `7` | Covers all 5 state tiers (2 Contexts, 2 Domain Hooks, `useSearchParams`, Web Storage, Local `useState`) |
| `STAGE16_FRONTEND_API_MODULES` | `5` | `client.ts` (2,066 lines, 178 methods) + `adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts` |
| `FRONTEND_DATA_FLOWS` | `3` | End-to-end traced flows: Login, Test Execution + STOMP/Polling, Admin Live Log SSE |
| `FRONTEND_DESIGN_SYSTEM` | `5` | Tailwind OKLCH tokens, `index.css` CSS vars, `ds` registry, `@base-ui/react` + `cn()`, `lucide-react` + `motion/react` |
| `FRONTEND_FORM_PATTERNS` | `3` | Typed `validate()` (`LoginForm`), modal `fieldErrors` (`CreateProjectModal`), HTML5 + trim (`CreateUserModal`) |
| `FRONTEND_REALTIME_CHANNELS` | `4` | Manual STOMP/WS (`useExecutionStream`), SSE (`createLogEventSource`), 5s polling, Chrome extension `window.postMessage` |
| `FRONTEND_ERROR_HANDLING` | `4` | Root `ErrorBoundary` absence, scoped `ChunkErrorBoundary`, `ApiClientError` normalization, `AbortController`/`isMounted` |
| `STAGE16_FINDINGS` | `12` | `F16A-01` through `F16A-12`, all preserved as `open-documented-gap` |
| `FRONTEND_TESTING_METRICS` | `1` summary | `85` test files (`5` `.test.ts`, `80` `.test.tsx`), `665` declared calls (`664` `it`/`test` + `1` `it.each`), `673` executed cases, `0` skipped, `0` real-browser E2E |
| `FRONTEND_TESTING_TOPICS` | `3` | Vitest + jsdom runner, mocking conventions, `tsconfig.json` test exclusions |
| `FRONTEND_BUILD_DEPLOYMENT` | `5` | Vite config, TypeScript config, `VITE_*` env vars, Nginx SPA/proxy routing, Jenkins Stage 4 |
| `FRONTEND_ACCESSIBILITY_ITEMS` | `5` | Semantic landmarks, keyboard/focus, `prefers-reduced-motion`, mobile drawer gap, AccessLens absent |
| `FRONTEND_COMMAND_CATALOG` | `8` | Reconciled `npm` scripts (`5`), direct executable (`1`), recommended sequence (`1`), unsupported E2E (`1`) |
| `FRONTEND_WORKFLOW_PLAYBOOKS` | `16` | All 16 repository-specific developer workflows ordered `1..16` |
| `FRONTEND_DIAGRAMS` | `5` | All 5 full-width interactive diagram specs with ordered nodes, edges, scenario filters, and `textualEquivalent` |
| `FRONTEND_CROSS_STAGE_LINKS` | `19` | Verified links across Stages 2 and 7–15 |
| **Stage 16 Line Ranges Verified** | `217` | Verified by `validate-architecture-guide.mjs` (`pathsVerifiedAtCurrentHead: 516`, `workingTreeOnlyPaths: 0`) |

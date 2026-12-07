# Stage 17B.2 — Browser E2E Architecture and Implementation (F16A-06 Part A)

## 1. Tool Selection & Architecture Decision

- **Selected Framework:** `@playwright/test` (`1.65.2`) with TypeScript (`frontend/tsconfig.e2e.json`).
- **Why Playwright TypeScript (vs. Backend Playwright Java):** The Java Playwright dependency in the backend/worker modules drives test-case execution steps against target applications under test. Using `@playwright/test` directly inside `frontend/` keeps frontend browser E2E testing self-contained, fast (`vite` dev server + Chromium), TypeScript-checked, and cleanly decoupled from backend/worker runtime code.
- **Separation from Vitest:**
  - Browser specs live in `frontend/e2e/*.spec.ts` and are excluded from Vitest discovery in `frontend/vite.config.ts` (`exclude: ['node_modules/**', 'dist/**', 'e2e/**']`).
  - `frontend/tsconfig.json` excludes `e2e/` from production builds; `frontend/tsconfig.e2e.json` typechecks `playwright.config.ts` and `e2e/**/*.ts` (`npm run typecheck:e2e`).

## 2. Configuration (`frontend/playwright.config.ts`)

- **Browser Matrix:** `chromium` (`Desktop Chrome`, Chrome Headless Shell `159.0.8154.6` / playwright chromium `v1255`) is required and verified. Firefox and WebKit are not enabled in the default matrix because only Chromium was installed and verified for this environment.
- **Dev Server & Artifacts:** Starts Vite dev server on `http://127.0.0.1:4173`, captures `screenshot: 'only-on-failure'` and `trace: 'retain-on-failure'`, and collects uncaught `pageerror` exceptions via `mockApi.ts`.

## 3. Environment & Isolation Strategy

- **Strategy Used:** **Real browser execution (Chromium) against the live Vite-served React application with controlled browser-level API network interception** (`page.route('**/api/v1/**', ...)` in `frontend/e2e/fixtures/mockApi.ts`).
- **Explicit Distinction:** These tests prove real-browser rendering, routing, React state transitions, form interactions, and fetch error/session-expiry handling in Chromium, **not** full-stack live-backend integration against Spring Boot, PostgreSQL, Redis, RabbitMQ, or Nginx.
- **Safety:** Uses synthetic test credentials (`e2e-admin@openautomate.local` / `e2e-test-pass-123`) and deterministic JSON fixtures. Zero production credentials, zero production data, and zero real backend test executions are triggered.

## 4. Implemented E2E Specs

1. `frontend/e2e/auth-and-routing.spec.ts` (3 tests):
   - Unauthenticated `/` redirect to `/login` + invalid credentials error handling.
   - Valid login navigation to `/`, unknown-route fallback to `/`, and logout via `AppLayout` user menu returning to `/login`.
   - HTTP `403` preservation (no logout) vs. mid-session HTTP `401` session expiration redirecting to `/login` (`F16A-01`).
2. `frontend/e2e/core-workflows.spec.ts` (1 test):
   - Opens `Checkout Regression Suite` workspace (`/workspace/proj-1`), verifies Object Repository (`btn_submit`), switches to Test Cases (`Verify Login Navigation`), and navigates to the Executions tab (`Verify Login Navigation` visible).
   - **Coverage Boundary (`Q17B-02`):** This test verifies opening the Executions history tab, **not** execution status badge rendering, completed `ExecutionResultsModal` detail rendering, execution initiation, or live backend execution (tracked as deferred finding `E2E-17B-01`).
3. `frontend/e2e/admin-and-grid.spec.ts` (1 test):
   - Navigates `/admin/grid/workers`, `/admin/grid/queue`, `/admin/dlq`, and `/admin/architecture` (Architecture Guide), verifying real-browser rendering with controlled fixtures.

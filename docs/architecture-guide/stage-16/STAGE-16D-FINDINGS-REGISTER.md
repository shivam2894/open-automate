# Stage 16D — Consolidated Findings Register (`STAGE-16D-FINDINGS-REGISTER.md`)

---

## 1. Stage 16A Product & Delivery Findings (`F16A-01`–`F16A-12`)

| ID | Severity | Category | Affected Component | Current Status | Blocks Stage 16 Closure? |
|---|---|---|---|---|---|
| `F16A-01` | Medium | Product/runtime | `frontend/src/api/client.ts` (`authFetch` / `handleResponse` — no global 401 interceptor) | `OPEN` | No (documented baseline finding) |
| `F16A-02` | Low | Product/runtime | `adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts` (bypass `handleResponse`) | `OPEN` | No |
| `F16A-03` | Medium | Product/runtime | `frontend/src/App.tsx`, `main.tsx` (no root `ErrorBoundary`) | `OPEN` | No |
| `F16A-04` | Low | Product/runtime | `frontend/src/` (only `TraceViewerSection.tsx` uses `AbortController`) | `OPEN` | No |
| `F16A-05` | Medium | Test infra | `frontend/tsconfig.json` (`src/test` excluded from `tsc`) | `OPEN` | No |
| `F16A-06` | Medium | Test infra | `frontend/package.json` (no real-browser E2E / `axe-core`) | `OPEN` | No |
| `F16A-07` | Medium | Infra/Nginx | `docker/nginx/conf.d/default.conf` (no `Cache-Control` on `/assets/*` vs `index.html`) | `OPEN` | No |
| `F16A-08` | Medium | Infra/Nginx | `docker/nginx/conf.d/default.conf` (CSP sets `frame-ancestors` only) | `OPEN` | No |
| `F16A-09` | Low | Infra/CI | `Jenkinsfile.deploy` Stage 4 (hardcoded `releases/0.1.0`) | `OPEN` | No |
| `F16A-10` | Low | Dev tooling | `frontend/vite.config.ts` (dev proxy forwards `/api` only, omits `/ws`) | `OPEN` | No |
| `F16A-11` | Medium | UI usability | `frontend/src/components/layout/AppLayout.tsx` (no mobile drawer nav) | `OPEN` | No |
| `F16A-12` | Low | UI architecture | `frontend/src/App.tsx` (no global `ToastProvider`) | `OPEN` | No |

---

## 2. Stage 16B.2 Regression Findings (Resolved)

| ID | Category | Description | Current Status |
|---|---|---|---|
| `F16B-R01` | Test infra | Stale `244` vs `245` Grafana panel count in `Stage9ObservabilityExplorer.test.tsx` | `RESOLVED` |
| `F16B-R02`..`R08` | Test infra | Incomplete `@xyflow/react` mocks in `Stage4..8*.test.tsx` | `RESOLVED` |
| `F16B-R09`..`R21` | Test infra / Env | `1000ms` `asyncUtilTimeout` timeouts on lazy `Suspense` chunks under 86-file load | `RESOLVED` |

---

## 3. Stage 16C / 16D Qualifications

| ID | Severity | Category | Description | Current Status | Blocks Closure? |
|---|---|---|---|---|---|
| `Q16D-01` | Low | Browser verification | Live authenticated browser screenshots (`1440×900`, `1280×800`, `1024×768`, `390×844`) not captured (no running Control Plane + `ROLE_DEV_ADMIN` session) | `ACCEPTED QUALIFICATION` | No |
| `Q16D-02` | Low | Environmental | Live backend `ROLE_DEV_ADMIN` enforcement for `/admin/architecture?tab=frontend` not exercised against running Spring Boot backend | `NOT VERIFIED` (`ACCEPTED QUALIFICATION`) | No |

# Stage 17D — Findings Register

## Stage 17A–17D Findings (`F16A-01`–`F16A-12`)

| Finding | Severity | Stage | Status | Summary |
|---|---|---|---|---|
| **F16A-01** | Medium | 17A | **Resolved** | Centralized HTTP `401` session-expiration handling in `client.ts` & `AuthContext.tsx` |
| **F16A-02** | Low | 17A | **Resolved** | Shared `handleResponse<T>` error parsing across `adminDlq.ts`, `adminIncidents.ts`, `adminLogs.ts`, `gridAdmin.ts` |
| **F16A-03** | Medium | 17A | **Resolved** | `RootErrorBoundary` wrapping `<App />` with Option B safe diagnostic logging |
| **F16A-04** | Low | 17A | **Resolved** | `utils/abort.ts` + `AbortController` cancellation across 10 read/filter pages and modals |
| **F16A-05** | Medium | 17B.1 | **Resolved** | `tsconfig.test.json` & `tsconfig.e2e.json` strict test typechecking |
| **F16A-06** | Medium | 17B.2 | **Resolved (with qualifications)** | `@playwright/test` + `@axe-core/playwright` Chromium E2E & accessibility suite (mocked APIs) |
| **F16A-07** | Medium | 17C.1 | **Resolved (with runtime qualification)** | Nginx `Cache-Control` policies for `/index.html` and `/assets/` (`docker/nginx/conf.d/default.conf`) |
| **F16A-08** | Medium | 17C.2 | **Resolved (with runtime qualification)** | Restrictive Nginx Content Security Policy (`docker/nginx/conf.d/default.conf`) |
| **F16A-09** | Low | 17C.3 | **Resolved (with runtime qualification)** | Dynamic validated release versioning in `Jenkinsfile.deploy` Stage 4 |
| **F16A-10** | Low | 17C.4 | **Resolved (with runtime qualification)** | Vite `/ws` WebSocket dev proxy in `frontend/vite.config.ts` |
| **F16A-11** | Medium | 17D.1 | **Resolved** | Responsive modal mobile drawer navigation in `AppLayout.tsx` (desktop sidebar preserved, keyboard/focus/scroll-lock verified) |
| **F16A-12** | Low | 17D.2 | **Resolved** | Global `ToastProvider` + `useToast` mounted once in `App.tsx`, integrated into `CreateProjectModal.tsx` and `DlqRecordsPage.tsx` |

## Deferred Stage 17E Findings (Unchanged — Out of Scope for Stage 17D)

| Finding | Severity / Impact | Status | Canonical Owner |
|---|---|---|---|
| **A11Y-17B-01** | Serious (`color-contrast`) | **Open** | **Stage 17E** (Accessibility track) |
| **A11Y-17B-02** | Serious (`label-content-name-mismatch`) | **Open** | **Stage 17E** (Accessibility track; coordinated with Stage 17D `AppLayout` controls so no new mismatches were introduced) |
| **A11Y-17B-03** | Critical (`select-name`) | **Open** | **Stage 17E** (Accessibility track) |
| **E2E-17B-01** | Low (E2E coverage gap) | **Deferred** | **Stage 17E** (E2E Coverage track) |

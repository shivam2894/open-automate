# Stage 17C — Findings Register

## Stage 17A & 17B Scope

- **F16A-01** through **F16A-05:** **Resolved**
- **F16A-06:** **Resolved (with documented qualifications)**

## Stage 17C Scope (`F16A-07`–`F16A-10`)

| Finding | Severity | Status | Summary of Resolution & Runtime Qualification |
|---|---|---|---|
| **F16A-07** | Medium | **Resolved (with runtime qualification)** | Added `location = /index.html` (`Cache-Control: no-cache, must-revalidate`) and `location ^~ /assets/` (`Cache-Control: public, max-age=31536000, immutable`) in `docker/nginx/conf.d/default.conf`, preserving security headers and SPA `try_files`. Runtime `nginx -t` / live header check pending VM/Docker environment. |
| **F16A-08** | Medium | **Resolved (with runtime qualification)** | Implemented restrictive CSP (`default-src 'self'`, `script-src 'self'`, `style-src 'self' 'unsafe-inline' https://fonts.googleapis.com`, `font-src 'self' https://fonts.gstatic.com data:`, `img-src 'self' data: blob:`, `connect-src 'self' ws: wss:`, `worker-src 'self' blob:`, `frame-src 'self'`, `object-src 'none'`, `base-uri 'self'`, `form-action 'self'`, preserving `frame-ancestors`) in `docker/nginx/conf.d/default.conf`. Runtime browser CSP check against Nginx pending. |
| **F16A-09** | Low | **Resolved (with runtime qualification)** | Replaced hardcoded `releases/0.1.0` in `Jenkinsfile.deploy` Stage 4 with validated `frontend/package.json` semver + `BUILD_NUMBER` (`${frontendReleaseVersion}`), failing explicitly on missing/malformed version. Live Jenkins execution pending. |
| **F16A-10** | Low | **Resolved (with runtime qualification)** | Added `'/ws': { target: 'http://localhost:8080', ws: true, changeOrigin: true }` in `frontend/vite.config.ts` matching `/ws/executions`. Live STOMP handshake against `localhost:8080` pending running backend. |

## Preserved Deferred Findings (Unchanged)

- **Stage 17D (`F16A-11`, `F16A-12`):** Mobile drawer navigation (`AppLayout.tsx`) and global `ToastProvider` (`App.tsx`) — **Not Started**.
- **Stage 17E (`A11Y-17B-01`, `A11Y-17B-02`, `A11Y-17B-03`):** **Open** (existing `accessibility.spec.ts` suppressions preserved; `A11Y-17B-02` coordinated as dependency with Stage 17D).
- **Stage 17E (`E2E-17B-01`):** **Deferred** (mocked execution status badge + `ExecutionResultsModal` rendering).

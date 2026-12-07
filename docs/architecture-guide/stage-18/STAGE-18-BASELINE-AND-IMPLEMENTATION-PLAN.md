# Stage 18 — Baseline & Implementation Plan

**Date:** 2026-12-06  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`  
**Working Tree:** `113` pre-existing tracked/untracked changes from Stages 16A–17E (all preserved untouched).

---

## 1. Observed Runtime Environment & Deployment Topology

| Component / Tool | Observed State | Notes |
|---|---|---|
| **Docker Daemon** | **Not running** | `docker ps` fails (`Cannot connect to the Docker daemon at unix:///Users/shivam/.docker/run/docker.sock`) |
| **Nginx** | **Not installed locally** | `nginx not found` |
| **PostgreSQL** | **Running** (`127.0.0.1:5432`) | Databases present: `openautomate`, `openautomate_p03`, `openautomate_p03_test`, `openautomate_test`; `openautomate_p03_test` has a pre-existing Flyway V1 checksum mismatch (`-186254898` vs `2026228956`) |
| **Redis / RabbitMQ** | **Not installed locally** | `redis-server not found`, `rabbitmq-server not found` |
| **Java / Maven** | **Available** | Default `java` is OpenJDK `17.0.16`; OpenJDK `25` at `/usr/local/opt/java/libexec/openjdk.jdk/Contents/Home` supports Maven `--release 21` |
| **Node.js / npm** | **Available** | `/usr/local/bin/node`, `/usr/local/bin/npm` |
| **Playwright Browsers** | **Chromium only** | `chromium-1255` and `chromium_headless_shell-1255` installed; Firefox and WebKit not installed |
| **Remote VM / Jenkins** | **Out of scope / Not invoked** | `Jenkinsfile.deploy` targets `egov-oam.pune.cdac.in`; production deployment prohibited |

---

## 2. Verification Gaps & Stage 18 Execution Plan

1. **Stage 18A — Authentication & `ROLE_DEV_ADMIN` Authorization:**
   - Audit `SecurityConfig.java`, `AuthController.java`, `DevAdminRoute.tsx`, `ProtectedRoute.tsx`, `AdminRoute.tsx`, `LoginPage.tsx`, `AuthContext.tsx`, and `frontend/src/api/client.ts`.
   - Execute Chromium E2E auth/authorization scenarios (unauthenticated `/admin/architecture`, non-`DEV_ADMIN` user, `ROLE_DEV_ADMIN` user, mid-session `401`, `403` preservation, redirect preservation) with screenshots, and attempt backend Spring Boot security tests while documenting the Flyway V1 checksum block on `openautomate_p03_test`.
2. **Stage 18B — Nginx Runtime Configuration & Cache Verification:**
   - Audit `docker/nginx/conf.d/default.conf` line by line for `Cache-Control`, security-header inheritance across every `location` block, SPA fallback, `/api/`, `/ws/`, and `auth_request` proxy rules.
   - Document `nginx -t` and live `curl -I` against deployed Nginx as **BLOCKED BY ENVIRONMENT** (no `nginx` binary / no running Docker daemon).
3. **Stage 18C — Content Security Policy (CSP) Runtime Verification:**
   - Extract exact CSP directives from `docker/nginx/conf.d/default.conf`.
   - Test the real built `frontend/dist` production bundle in Chromium with Playwright injecting the exact Nginx CSP header to detect any runtime CSP violations across Admin nav, Architecture Guide, React Flow diagrams, animated sequences, modals, dropdowns, and toasts, while clearly distinguishing simulated CSP header injection from live Nginx serving.
4. **Stage 18D — Jenkins Delivery Pipeline Runtime Verification:**
   - Perform static validation of `Jenkinsfile.deploy` (package.json semver extraction, `BUILD_NUMBER` suffix, deterministic `releases/<ver>`, tarball packaging, symlink switch, failure/rollback behavior) and local packaging dry-check (`npm run build` + `tar`), marking live Jenkins pipeline execution as **NOT VERIFIED**.
5. **Stage 18E — Realtime WebSocket & STOMP Runtime Verification:**
   - Audit `useExecutionStream.ts`, `WebSocketConfig.java`, and `vite.config.ts`.
   - Execute backend `Stage7BWebSocketAndCookieSecurityTest` and frontend `ExecutionStreamRecovery.test.tsx` (`MockWebSocket`), and document live Control Plane + Vite `/ws` STOMP handshake as **BLOCKED BY ENVIRONMENT** (no running Control Plane / Redis / RabbitMQ).
6. **Stage 18F — Cross-Browser & Responsive Smoke Testing:**
   - Run Chromium real-browser smoke tests across `1440×900`, `1280×800`, and `390×844` viewports with `@axe-core/playwright`, console/network error checks, keyboard/Escape checks, and overflow checks; document Firefox/WebKit as **BLOCKED BY ENVIRONMENT** (not installed).
7. **Stage 18G — Findings Consolidation, Targeted Fixes (if any) & Final Reports:**
   - Consolidate all findings (`CONFIRMED DEFECT`, `VERIFIED`, `NOT VERIFIED`, `BLOCKED BY ENVIRONMENT`, `ACCEPTED LIMITATION`), re-run full regression suites, and produce all Stage 18 deliverables under `docs/architecture-guide/stage-18/`.

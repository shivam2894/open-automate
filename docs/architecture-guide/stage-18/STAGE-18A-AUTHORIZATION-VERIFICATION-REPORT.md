# Stage 18A — Authentication & Admin Authorization Verification Report

**Date:** 2026-12-06  
**Disposition:** **PASS WITH QUALIFICATIONS** (Frontend/browser & source boundaries verified; live Control Plane Spring Boot HTTP verification blocked by environment)

---

## 1. Evidence Classification

### A. Verified Through Source Inspection
- **Frontend Route Guard (`frontend/src/App.tsx`, `DevAdminRoute.tsx`, `ProtectedRoute.tsx`, `AdminRoute.tsx`):**
  - `/admin/architecture` is nested under `ProtectedRoute` → `AppLayout` → `DevAdminRoute`.
  - `ProtectedRoute` redirects unauthenticated users to `/login` with `state={{ from: location }}` (`LoginPage.tsx` validates internal path and redirects back post-login).
  - `DevAdminRoute` checks `user?.roles?.includes('ROLE_DEV_ADMIN')` and redirects non-`DEV_ADMIN` authenticated users to `/`.
- **Backend Security Enforcement (`SecurityConfig.java`, `AuthController.java`):**
  - `/api/v1/admin/**` and `/actuator/**` require `hasAnyAuthority("ROLE_ADMIN", "ROLE_DEV_ADMIN")`.
  - `AuthController.verifyDevAdmin` (`GET /api/v1/auth/verify-dev-admin`), `AdminDlqController`, `AdminIncidentController`, `AdminQueueController`, `AdminWorkerController`, `AdminUserController` (DEV_ADMIN transfer), `AdminPortainerController`, `AdminLogController` (cross-project logs), and `AdminMaintenanceController` enforce `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`.
  - `SecurityConfig.java` configures `CookieCsrfTokenRepository.withHttpOnlyFalse()` (`XSRF-TOKEN` / `X-XSRF-TOKEN`), `SessionCreationPolicy.IF_REQUIRED`, and `sessionFixation().changeSessionId()`.
- **401 / 403 Handling (`frontend/src/api/client.ts`, `AuthContext.tsx`):**
  - HTTP `401` triggers `registerUnauthorizedHandler` (clearing session and redirecting to `/login`); HTTP `403` preserves the active session.

### B. Verified Through Automated Tests & Chromium Execution (Mocked Control Plane API)
- Executed against compiled production bundle (`frontend/dist` via `vite preview` at `http://127.0.0.1:4174`):
  1. **Unauthenticated `/admin/architecture?tab=frontend`**: Redirected to `http://127.0.0.1:4174/login`; after signing in as `ROLE_DEV_ADMIN`, redirected back to `/admin/architecture`. Screenshot: `18a-unauth-redirect-login.png`.
  2. **Authenticated non-`DEV_ADMIN` (`ROLE_USER`)**: Accessing `/admin/architecture` redirected to `http://127.0.0.1:4174/`, Architecture Guide nav link absent (`hasArchLink: false`), zero console/page errors. Screenshot: `18a-non-dev-admin-blocked.png`.
  3. **Authenticated `ROLE_DEV_ADMIN`**: Accessing `/admin/architecture?tab=frontend` rendered `OpenAutomate Architecture & Engineering Guide` with zero console/page errors. Screenshot: `18a-dev-admin-allowed.png`.
- Existing Playwright suite (`e2e/auth-and-navigation.spec.ts`): verifies invalid credentials, logout, HTTP `403` session preservation, and mid-session HTTP `401` redirect to `/login`.

### C. Blocked by Unavailable Environment / Credentials
- **Live Spring Boot Control Plane Authorization & Backend `@SpringBootTest` Integration Run:**
  - Running `mvn test -pl backend -Dtest=JenkinsCiCdIntegrationWorkflowTest` with OpenJDK 25 against local PostgreSQL `openautomate_p03_test` failed during `ApplicationContext` startup due to a pre-existing Flyway V1 checksum mismatch (`Applied: -186254898`, `Resolved: 2026228956`). Destructive database repair/reset is prohibited under Stage 18 safety rules.
  - No running Control Plane container or live `ROLE_DEV_ADMIN` / standard user backend session exists locally (Docker daemon not running).

# Stage 18R-C — Live Spring Boot Authentication & Authorization Verification

**Date:** 2026-12-07T00:12+05:30  
**Target:** `https://egov-oam.pune.cdac.in` (Nginx → `openautomate-control-plane`)  
**Disposition:** **PASS WITH QUALIFICATIONS** (Unauthenticated, CSRF, `HEAD` vs `GET`, and edge authorization boundaries verified live; authenticated `ROLE_DEV_ADMIN` vs non-`DEV_ADMIN` live HTTP scenarios blocked by unavailable user credentials)

---

## 1. Scenario Matrix

| Scenario / Request | Auth State | Expected HTTP | Actual HTTP (Live VM) | Expected / Actual Frontend Behavior | Result |
|---|---|---|---|---|---|
| `GET /api/v1/auth/csrf` | Unauthenticated | `200` | `200` | Primed before login | **VERIFIED** |
| `HEAD /api/v1/auth/csrf` & `HEAD /actuator/health` | Unauthenticated | `200` (if `HEAD` permitted) | `401` (Spring Security `permitAll()` only matches `HttpMethod.GET`) | N/A (browser uses `GET`) | **OBSERVED (`S18R-02`)** |
| `GET /api/v1/projects` | Unauthenticated | `401` | `401` JSON | Redirects to `/login` | **VERIFIED** |
| `GET /api/v1/admin/grid/workers` | Unauthenticated | `401` | `401` JSON | Redirects to `/login` | **VERIFIED** |
| `GET /admin/architecture` (Chromium) | Unauthenticated | `200` SPA HTML | `200` HTML -> client redirect to `/login` | Observed `https://egov-oam.pune.cdac.in/login` | **VERIFIED** |
| `GET /api/v1/auth/verify-dev-admin` (external) | Unauthenticated | `404` (`internal;`) | `404 Not Found` | Nginx `internal;` prevents external bypass | **VERIFIED** |
| Authenticated non-`ROLE_DEV_ADMIN` user | Standard user | `403` on admin endpoints, `/` redirect | **Not Executed** | **Not Executed** | **BLOCKED (`S18R-03`)** |
| Authenticated `ROLE_DEV_ADMIN` user | `ROLE_DEV_ADMIN` | `200` on `/api/v1/admin/**`, guide accessible | **Not Executed** | **Not Executed** | **BLOCKED (`S18R-03`)** |
| Session expiry / CSRF invalidation / logout | Active session | `401`/`403` | **Not Executed** (no live session credentials; verified in automated Chromium E2E `auth-and-routing.spec.ts` and `SecurityConfig.java` inspection) | Verified via automated E2E | **BLOCKED (`S18R-03`)** |

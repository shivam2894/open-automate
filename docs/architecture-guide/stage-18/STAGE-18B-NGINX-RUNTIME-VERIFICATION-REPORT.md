# Stage 18B — Nginx Runtime Configuration & Cache Verification Report

**Date:** 2026-12-06  
**Inspected File:** `docker/nginx/conf.d/default.conf`  
**Disposition:** **BLOCKED BY ENVIRONMENT** (Static configuration verified; live `nginx -t` and `curl -I` against Nginx cannot execute without `nginx` or Docker daemon)

---

## 1. Verified Through Source Inspection (`docker/nginx/conf.d/default.conf`)

1. **HTML Entry Point Revalidation (`location = /index.html`, lines 71–78):**
   - Sets `Cache-Control "no-cache, must-revalidate" always;`.
   - Explicitly repeats all 5 security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Content-Security-Policy`, `Referrer-Policy`, `Strict-Transport-Security`) so Nginx `add_header` inheritance suppression does not drop them.
2. **Hashed Vite Assets (`location ^~ /assets/`, lines 81–88):**
   - Sets `Cache-Control "public, max-age=31536000, immutable" always;`.
   - Explicitly repeats all 5 security headers.
3. **SPA Fallback (`location /`, `location /admin`, lines 91–98):**
   - Uses `try_files $uri $uri/ /index.html;`; no `add_header` overrides inside these blocks, so server-level security headers are inherited, and internal fallback to `/index.html` enters `location = /index.html`.
4. **API & WebSocket Proxying (`location /ws/`, `location /api/`, lines 106–150):**
   - `/ws/` sets `proxy_http_version 1.1`, `Upgrade $http_upgrade`, `Connection $connection_upgrade`, `proxy_read_timeout 3600s`, `proxy_buffering off`, and strips `X-Auth-User`, `X-Auth-Role`, `X-WEBAUTH-USER`.
   - `/api/` proxies to `control_plane_backend`, sets `proxy_read_timeout 300s`, `proxy_buffering off`, and strips client-supplied internal auth headers.
   - `/api/` relies on Spring Security's default `Cache-Control: no-cache, no-store, max-age=0, must-revalidate` for authenticated API responses (no explicit `add_header Cache-Control` override in Nginx).
5. **Admin Tool Proxies (`/grafana/`, `/rabbitmq/`, `/portainer/`):**
   - Protected by `auth_request /api/v1/auth/verify-dev-admin;`.

---

## 2. Blocked by Unavailable Environment

- `nginx -t`: **BLOCKED BY ENVIRONMENT** (`nginx not found` on host; Docker daemon stopped).
- Live `curl -I` against deployed entry point and hashed `/assets/*.js`: **BLOCKED BY ENVIRONMENT** (no running Nginx container).

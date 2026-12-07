# Stage 18R-B — Live Nginx Runtime Verification

**Date:** 2026-12-07T00:12+05:30  
**Target:** `https://egov-oam.pune.cdac.in` (`nginx/1.27.5` inside `openautomate-nginx`)  
**Disposition:** **PASS WITH QUALIFICATIONS** (Core Nginx routing, `nginx -t`, SPA fallback, `/api/` proxy, `/ws/` upgrade, and edge blocks verified; **Confirmed Configuration Drift `S18R-01`**: Stage 17C `Cache-Control` and restrictive CSP are not yet deployed on the VM)

---

## 1. `nginx -t` Verification (Directly Observed on VM)

```text
docker compose exec -T openautomate-nginx nginx -v
nginx version: nginx/1.27.5

docker compose exec -T openautomate-nginx nginx -t
nginx: the configuration file /etc/nginx/nginx.conf syntax is ok
nginx: configuration file /etc/nginx/nginx.conf test is successful
```

---

## 2. Live HTTP Header & Behavior Matrix (`curl -ksI` / `curl -ksS`)

| Resource / Request | Expected (Canonical Repo Config) | Actual Observed (Live VM) | Disposition |
|---|---|---|---|
| `GET /` & `GET /index.html` | `200`, `Cache-Control: no-cache, must-revalidate`, restrictive CSP + security headers | `200`, `Last-Modified: Sat, 05 Dec 2026 18:25:06 GMT`, security headers present (`nosniff`, `SAMEORIGIN`, `Referrer-Policy`, `HSTS`), **missing `Cache-Control`**, old `frame-ancestors`-only CSP | **DRIFT (`S18R-01`)** |
| `GET /assets/index-0EH23y4f.js` | `200`, `Cache-Control: public, max-age=31536000, immutable`, security headers | `200`, `application/javascript`, `2364789` bytes, **missing `Cache-Control`**, old `frame-ancestors`-only CSP | **DRIFT (`S18R-01`)** |
| `GET /assets/index-B1qinRIG.css` | `200`, `Cache-Control: public, max-age=31536000, immutable`, security headers | `200`, `text/css`, `165988` bytes, **missing `Cache-Control`**, old `frame-ancestors`-only CSP | **DRIFT (`S18R-01`)** |
| `GET /admin/architecture` (SPA fallback) | `200` (`index.html`) | `200`, `Content-Type: text/html`, `1151` bytes | **VERIFIED** |
| `GET /api/v1/auth/csrf` | `200` proxied to Control Plane | `HTTP 200` | **VERIFIED** |
| `GET /api/v1/nonexistent-stage18r` | Proxied to Control Plane (`401` unauth) | `401` JSON with `X-Correlation-ID` + `Cache-Control: no-cache, no-store, max-age=0, must-revalidate` | **VERIFIED** |
| `GET /api/v1/projects` (unauth) | `401` JSON | `HTTP 401` (`Full authentication is required to access this resource`) | **VERIFIED** |
| `GET /api/v1/admin/grid/workers` (unauth) | `401` JSON | `HTTP 401` JSON | **VERIFIED** |
| `GET /api/v1/auth/verify-dev-admin` (external) | Blocked (`internal;` -> `404`) | `HTTP/1.1 404 Not Found` | **VERIFIED** |
| `GET /actuator/health` | `200` (`{"status":"UP"}`) | `HTTP 200` (`{"status" : "UP"}`) | **VERIFIED** |
| `GET /actuator/prometheus` | `403 Forbidden` | `HTTP/1.1 403 Forbidden` | **VERIFIED** |
| `POST /api/v1/incidents/webhook` | `403 Forbidden` | `HTTP 403` | **VERIFIED** |
| `GET /ws/executions` (`Upgrade: websocket`, allowed `Origin`) | `101 Switching Protocols` | `HTTP/1.1 101`, `Connection: upgrade`, `Upgrade: websocket` | **VERIFIED** |

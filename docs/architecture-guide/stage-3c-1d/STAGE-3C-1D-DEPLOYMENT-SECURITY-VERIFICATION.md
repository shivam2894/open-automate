# Stage 3C.1D — Deployment & Proxy Security Verification Report

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Stage:** Stage 3C.1D (Workstream D)  
**Inspected Files:**
- `docker/nginx/conf.d/default.conf` (lines 164–263)
- `docker/docker-compose.yml` (lines 570–610, 1118–1152)
- `backend/src/main/java/com/openautomate/controller/AuthController.java` (lines 141–158)

---

## 1. Server-Side Dev Admin Authorization Boundary

1. **Backend Verification Endpoint (`AuthController.java:145-157`)**:
   - `GET /api/v1/auth/verify-dev-admin` is annotated with `@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")`.
   - Emits sanitized `X-Auth-User` and `X-Auth-Role: Editor` headers only for authenticated `ROLE_DEV_ADMIN` principals.

2. **Nginx Internal Subrequest (`docker/nginx/conf.d/default.conf:242-255`)**:
   - `location = /api/v1/auth/verify-dev-admin` is marked `internal;`, proxies to `http://control_plane_backend` with `proxy_pass_request_body off;`, and strips/resets `X-Auth-User`, `X-Auth-Role`, and `X-WEBAUTH-USER` request headers.

3. **Nginx Console Proxy Boundaries**:
   - `location /rabbitmq/` (`default.conf:182-211`) enforces `auth_request /api/v1/auth/verify-dev-admin;`.
   - `location /portainer/` (`default.conf:218-239`) enforces `auth_request /api/v1/auth/verify-dev-admin;`.

---

## 2. Deployment & Proxy Findings Requiring Operator Action

1. **Portainer Direct Host Port Exposure (`docker/docker-compose.yml:1128-1129`) — `PENDING OPERATOR ACTION`**:
   - `openautomate-portainer` publishes `ports: - "9000:9000"`. If host port `9000` is reachable externally (not blocked by a host firewall), clients can bypass Nginx `auth_request /api/v1/auth/verify-dev-admin` and reach Portainer directly.
   - `openautomate-rabbitmq` (`docker/docker-compose.yml:570-610`) has **no** `ports:` mapping and is attached only to internal Docker networks (`frontend-net`, `execution-net`, `telemetry-storage-net`).

2. **Nginx RabbitMQ `sub_filter` & Static Basic Header (`docker/nginx/conf.d/default.conf:188,194`) — `PENDING OPERATOR ACTION`**:
   - Although `/rabbitmq/` is gated by `auth_request /api/v1/auth/verify-dev-admin;`, `default.conf:188` injects a static `Authorization: Basic <REDACTED>` header and `default.conf:194` uses `sub_filter` to inject `<script>` seeding `localStorage` (`rabbitmq.credentials`) with `<REDACTED>`.
   - Because that credential was previously exposed in the public frontend bundle, operators must rotate the RabbitMQ admin password, update `default.conf` / environment secrets, and consider removing `sub_filter` HTML credential injection once rotated.

3. **Portainer Admin Password Rotation (`/data/open-automate/portainer/admin_pass`) — `PENDING OPERATOR ACTION`**:
   - Because the previous Portainer `dev_admin` / `admin` password was exposed in the public frontend bundle, operators must rotate the Portainer admin password in `/data/open-automate/portainer/admin_pass` and Portainer's persisted data volume.

---

## 3. Live Runtime Verification Status

- `which nginx`: `nginx not found` locally.
- Live `nginx -t`, running Docker container inspection, and live HTTP `auth_request` / `401` / `403` / `200` proxy checks: **NOT VERIFIED** in this local macOS workspace.

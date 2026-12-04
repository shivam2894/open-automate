# Stage 3C.1C Finding Investigation Report

**Stage:** 3C.1C — Portainer Console Credential Investigation, Remediation & Production Security Verification  
**Target File:** `frontend/src/pages/admin/PortainerConsolePage.tsx`  
**Related Infrastructure:** `docker/docker-compose.yml` (`openautomate-portainer`), `docker/nginx/conf.d/default.conf` (`location /portainer/`)

---

## 1. Investigation Summary

Inspected `PortainerConsolePage.tsx` lines 1–100 (`AdminPortainerConsolePage.test.tsx`, `docker/docker-compose.yml:1119-1127`, and `docker/nginx/conf.d/default.conf:217-239`):

- **Finding A (`PortainerConsolePage.tsx`, line 16):** Inside `authenticateAndLoad`, `fetch('/portainer/api/auth', { method: 'POST', ... })` submits `{ Username: 'dev_admin', Password: '<REDACTED>' }`.
- **Finding B (`PortainerConsolePage.tsx`, line 22):** Fallback `fetch('/portainer/api/auth', { method: 'POST', ... })` submits `{ Username: 'admin', Password: '<REDACTED>' }`.

## 2. Classification & Data-Flow Trace

- **Classification:** **1. Genuine hardcoded authentication credentials** (default/static Portainer admin password bundled into `dist/assets/index-r7ktL15u.js:5362`).
- **Submitted to backend/external service?** Yes — `POST /portainer/api/auth` proxied by Nginx (`proxy_pass http://portainer_backend/`) to `openautomate-portainer` (configured in `docker/docker-compose.yml:1123` with `--admin-password-file=/etc/portainer/admin_pass`).
- **Exposed in public JS bundle?** Yes — bundled into `assets/index-r7ktL15u.js`, which Nginx serves as a static frontend asset before authentication.
- **Related Observation (Untouched, Outside Scope):** `frontend/src/pages/admin/RabbitMqConsolePage.tsx:4` contains a Base64-encoded credential literal (`RABBITMQ_CREDS`, `<REDACTED>`) seeded into `localStorage`/cookies for RabbitMQ Management. Documented separately; not modified per Stage 3C.1C scope.

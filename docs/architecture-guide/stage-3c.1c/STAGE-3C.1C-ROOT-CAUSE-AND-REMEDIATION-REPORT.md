# Stage 3C.1C Root Cause & Remediation Report

**Stage:** 3C.1C — Portainer Console Credential Investigation, Remediation & Production Security Verification

---

## 1. Root Cause

`PortainerConsolePage.tsx` performs client-side auto-authentication to `/portainer/api/auth` using a hardcoded password literal (`Finding A` at line 16 for `dev_admin`; `Finding B` at line 22 for `admin`) so the embedded `<iframe>` opens directly into Portainer without showing Portainer's login form.

## 2. Why Execution Stopped Before Modifying `PortainerConsolePage.tsx` (Sections 3.3 & 4.1)

Per Stage 3C.1C Sections 3.3, 4.1, and 7:
- Replacing the hardcoded password with a `VITE_*` env var or Base64 encoding is prohibited (still bundled into public JS).
- Removing `POST /portainer/api/auth` cleanly without breaking seamless auto-login requires a **server-side session/proxy integration** (e.g., an authenticated `ROLE_DEV_ADMIN` Control Plane endpoint exchanging `/etc/portainer/admin_pass` for a Portainer JWT cookie, or Portainer trusted-header SSO behind Nginx `auth_request`) — or explicit authorization to remove auto-login and fall back to Portainer's interactive login form.
- Implementing new backend endpoints, Nginx auth changes, or Portainer deployment changes is explicitly outside Stage 3C.1C scope without authorization.

## 3. Recommended Authorized Remediation

1. **Rotate** the exposed Portainer admin password in `/etc/portainer/admin_pass` (`openautomate-portainer`).
2. **Authorize** either:
   - **Option A (Preserves Auto-Login):** Add a `ROLE_DEV_ADMIN`-guarded backend endpoint on Control Plane that authenticates with Portainer server-side using a mounted secret and sets the Portainer session cookie, removing all credentials from `PortainerConsolePage.tsx`.
   - **Option B (Frontend-Only):** Remove `authenticateAndLoad` (`fetch('/portainer/api/auth')`) from `PortainerConsolePage.tsx` and let Dev Admins sign in via Portainer's own login UI inside the `auth_request`-protected iframe.
3. Separately authorize remediation for `RabbitMqConsolePage.tsx:4` (`RABBITMQ_CREDS`).

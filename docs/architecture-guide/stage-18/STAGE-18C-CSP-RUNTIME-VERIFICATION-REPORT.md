# Stage 18C — Content Security Policy (CSP) Runtime Verification Report

**Date:** 2026-12-06  
**Disposition:** **PASS WITH QUALIFICATIONS** (Verified on compiled `frontend/dist` in Chromium with injected Nginx CSP header; live Nginx-served header verification blocked by environment)

---

## 1. Policy Under Test (`docker/nginx/conf.d/default.conf`, lines 51, 75, 85)

```text
default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com data:; img-src 'self' data: blob:; connect-src 'self' ws: wss:; worker-src 'self' blob:; frame-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'self' https://egov-oam.pune.cdac.in http://egov-oam.pune.cdac.in;
```

---

## 2. Verified Through Real-Browser Execution (`vite preview` + Playwright CSP Injection)

- Served compiled `frontend/dist` at `http://127.0.0.1:4174` with Playwright injecting the exact `Content-Security-Policy` header above on all same-origin document and asset responses.
- Exercised:
  - `/admin/architecture?tab=frontend` (Architecture Guide + interactive diagrams)
  - `/admin/workers` (Admin navigation)
  - `/` (`ProjectsListPage`, user profile dropdown + Escape, `CreateProjectModal` submission + global toast `data-testid="global-toast-region"`)
- **Observed Result:**
  - `toastVisible: true`
  - `consoleErrors: []`
  - `pageErrors: []`
  - `cspViolations: []`
  - `failedRequests: []`

### Note on `axe-core` In-Browser Audit Interaction
- During Stage 18F `@axe-core/playwright` runs, `axe-core` itself programmatically `fetch()`ed `https://fonts.googleapis.com/css2?...` to inspect CSS rules for color-contrast analysis, triggering `connect-src 'self' ws: wss:` (`blockedURI: https://fonts.googleapis.com/css2?...`).
- Normal application rendering and `<link rel="stylesheet">` loading use `style-src` (which already permits `https://fonts.googleapis.com`) and produced **zero** CSP violations. No CSP weakening is warranted.

---

## 3. Blocked by Unavailable Environment

- Verifying the CSP header directly from a live `openautomate-nginx` container over HTTPS (`egov-oam.pune.cdac.in` or local Docker stack) remains **BLOCKED BY ENVIRONMENT** (no running Docker daemon or `nginx`).

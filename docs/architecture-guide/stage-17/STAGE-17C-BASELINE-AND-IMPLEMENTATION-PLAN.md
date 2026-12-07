# Stage 17C — Baseline and Implementation Plan

## 1. Baseline Snapshot

- **Repository:** `/Users/shivam/Desktop/open-automate`
- **Branch:** `conditional_execution`
- **HEAD:** `064a482b3ecb4e5747abe5ffa7361c6dae614600`
- **Preserved Prior Work:** All Stage 16, Stage 17A, and Stage 17B changes and reports preserved intact.

## 2. Canonical Targets & Sequential Plan (`F16A-07`–`F16A-10`)

| Finding | Canonical Target | Current Gap | Planned Implementation |
|---|---|---|---|
| **F16A-07** | `docker/nginx/conf.d/default.conf` | No `Cache-Control` headers on hashed `/assets/*` or SPA `index.html`. | Add `location ^~ /assets/` (`public, max-age=31536000, immutable`) and `location = /index.html` (`no-cache, must-revalidate`), preserving all server-level security headers in each `location` block (Nginx `add_header` inheritance rule). |
| **F16A-08** | `docker/nginx/conf.d/default.conf` | `Content-Security-Policy` only sets `frame-ancestors`. | Add restrictive CSP (`default-src 'self'`, `script-src 'self'`, `style-src 'self' 'unsafe-inline' https://fonts.googleapis.com`, `font-src 'self' https://fonts.gstatic.com data:`, `img-src 'self' data: blob:`, `connect-src 'self' ws: wss:`, `frame-src 'self'`, `object-src 'none'`, `base-uri 'self'`, `form-action 'self'`, preserving `frame-ancestors`). |
| **F16A-09** | `Jenkinsfile.deploy` (Stage 4) | Hardcodes `releases/0.1.0` and `ln -sfn releases/0.1.0 .../current`. | Read authoritative version from `frontend/package.json`, validate strictly (fail on missing/malformed without falling back to `0.1.0`), and use `${RELEASE_ID}` (`<pkgVersion>-b${BUILD_NUMBER}` or `<pkgVersion>`) consistently for mkdir, tar extraction, and `current` symlink. |
| **F16A-10** | `frontend/vite.config.ts` | `server.proxy` proxies `/api` only; omits `/ws` (`/ws/executions`). | Add `'/ws': { target: 'http://localhost:8080', ws: true, changeOrigin: true }` while preserving `/api` proxy and production Nginx config. |

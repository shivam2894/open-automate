# Stage 17C.1 — Nginx Cache-Control Policy Report (F16A-07)

## 1. Inspection Findings

- **Canonical Ingress File:** `docker/nginx/conf.d/default.conf` (serves `/var/www/frontend/current`, `index index.html`, `try_files $uri $uri/ /index.html`).
- **Build & Public Asset Layout:**
  - `frontend/dist/assets/` contains exclusively content-hashed Vite chunks (`index-*.js`, `ArchitectureGuidePage-*.js`, etc., `sourceMapFilesCount: 0`).
  - `frontend/public/` contains non-fingerprinted static files (`favicon-oa.png`, `favicon.ico`, `favicon.png`, `openautomate-logo.png`, `trace-viewer/`) served outside `/assets/`.
- **Nginx `add_header` Inheritance:** Adding `add_header Cache-Control ...` inside a `location` block suppresses server-level `add_header` directives, so all server security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Content-Security-Policy`, `Referrer-Policy`, `Strict-Transport-Security`) must be included in those `location` blocks.

## 2. Implemented Policies (`docker/nginx/conf.d/default.conf`)

| Location | `Cache-Control` Policy | Rationale |
|---|---|---|
| `location = /index.html` | `no-cache, must-revalidate` | Prevents stale SPA entry points; `/` and SPA `try_files ... /index.html` fallbacks resolve here so new releases are discovered immediately. |
| `location ^~ /assets/` | `public, max-age=31536000, immutable` | Applies only to Vite content-hashed bundles under `/assets/`. Non-fingerprinted files in `public/` (`favicon*`, `trace-viewer/`) are not given `immutable`. |

## 3. Verification & Limitations

- **Static / Configuration Verification:** Verified balanced braces, header preservation in both `location` blocks, and intact `try_files` SPA routing for `/` and `/admin`.
- **Environmental Limitation (`NOT VERIFIED`):** Local `nginx` binary is not installed and local Docker daemon is stopped, so `nginx -t` and live HTTP response-header verification were **not** executed (no live VM deployment/restart performed).

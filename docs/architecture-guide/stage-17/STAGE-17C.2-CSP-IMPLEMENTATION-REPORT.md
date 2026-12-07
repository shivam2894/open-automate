# Stage 17C.2 — Content Security Policy Implementation Report (F16A-08)

## 1. Runtime Resource Audit

- **Scripts:** Vite production build emits external `<script type="module" src="/assets/*.js">` bundles (`frontend/index.html`). No inline scripts or `eval()` are required (`script-src 'self'`).
- **Styles:** `frontend/index.html` loads Google Fonts (`https://fonts.googleapis.com`), and React `style={{...}}`, `motion`, and `@xyflow/react` use inline style attributes/tags. Because static Nginx serving cannot generate per-response nonces without Lua/dynamic templating, `style-src 'self' 'unsafe-inline' https://fonts.googleapis.com` is used and documented.
- **Fonts:** `https://fonts.gstatic.com` (Geist, Inter, JetBrains Mono) + `data:` (`font-src 'self' https://fonts.gstatic.com data:`).
- **Images:** Local assets, trace/execution screenshots, and data/blob previews (`img-src 'self' data: blob:`).
- **API, SSE & WebSocket Connections:** Same-origin `/api/v1/*`, SSE `/api/v1/admin/logs/stream`, and STOMP/WebSocket `/ws/executions` (`connect-src 'self' ws: wss:`).
- **Embedded Consoles & Hardening:** `frame-src 'self'` (Grafana/RabbitMQ/Portainer iframes), `worker-src 'self' blob:`, `object-src 'none'`, `base-uri 'self'`, `form-action 'self'`, and preserved `frame-ancestors 'self' https://egov-oam.pune.cdac.in http://egov-oam.pune.cdac.in`.

## 2. Implementation (`docker/nginx/conf.d/default.conf`)

Updated the `Content-Security-Policy` header in the `server` block, `location = /index.html`, and `location ^~ /assets/` (preserving `/grafana/`, `/rabbitmq/`, and `/portainer/` iframe proxy headers untouched). Vite development server (`vite.config.ts`) does not serve Nginx headers and remains unaffected.

## 3. Verification & Limitations

- **Static / Build Verification:** Verified no inline `<script>` in `frontend/index.html`, production Vite build compatibility, and zero duplicate/conflicting CSP headers in `docker/nginx/conf.d/default.conf`.
- **Runtime Limitation (`NOT VERIFIED`):** Live Nginx `nginx -t` and live browser-console CSP violation testing against Nginx-served assets/WebSocket were not performed (local `nginx` unavailable, Docker daemon stopped, no live VM deployment).

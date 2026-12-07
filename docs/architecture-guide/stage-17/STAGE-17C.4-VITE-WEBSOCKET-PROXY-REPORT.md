# Stage 17C.4 — Vite WebSocket Development Proxy Report (F16A-10)

## 1. Inspection Findings

- **Backend WebSocket Endpoint:** `backend/src/main/java/com/openautomate/config/WebSocketConfig.java` (lines 57, 60) registers `/ws/executions`.
- **Frontend STOMP Client:** `frontend/src/hooks/useExecutionStream.ts` (line 348) connects to `${protocol}//${window.location.host}/ws/executions`.
- **Previous Gap:** `frontend/vite.config.ts` (`server.proxy`) forwarded `/api` to `http://localhost:8080` but omitted `/ws`, preventing local Vite dev-server WebSocket/STOMP upgrades.

## 2. Implementation (`frontend/vite.config.ts`)

Added `'/ws'` proxy entry alongside `'/api'`:
```ts
'/ws': {
  target: 'http://localhost:8080',
  ws: true,
  changeOrigin: true,
},
```
- Preserves `/api` HTTP proxy behavior and cookie/origin forwarding.
- Does not alter production Nginx `/ws/` proxying (`docker/nginx/conf.d/default.conf`).

## 3. Verification & Limitations

- **Static / Config Verification:** Verified `vite.config.ts` loads cleanly in Vite/Vitest (`npm test`) and production `npm run build`.
- **Runtime Limitation (`NOT VERIFIED`):** Live STOMP-over-WebSocket handshake against a running Control Plane (`localhost:8080`) was not executed in this environment.

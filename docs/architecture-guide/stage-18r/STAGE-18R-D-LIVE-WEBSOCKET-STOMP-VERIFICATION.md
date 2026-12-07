# Stage 18R-D — Live WebSocket/STOMP & Redis Verification

**Date:** 2026-12-07T00:12+05:30  
**Target:** `wss://egov-oam.pune.cdac.in/ws/executions` (Nginx → Control Plane → `WebSocketConfig` / `StompSecurityChannelInterceptor` → Redis State `7.2.17`)  
**Disposition:** **PASS WITH QUALIFICATIONS** (Live WebSocket HTTP `101` upgrade, origin allowlist `403`, and unauthenticated STOMP `ERROR` rejection verified on VM; live authenticated execution event delivery over Redis Pub/Sub blocked by missing test credentials & `projects=0`)

---

## 1. Directly Observed Live Runtime Evidence

1. **Allowed Origin WebSocket Upgrade (`curl --http1.1`):**
   - `Origin: https://egov-oam.pune.cdac.in` → `HTTP/1.1 101`, `Upgrade: websocket`, `Connection: upgrade`, `Sec-WebSocket-Accept` returned.
2. **Disallowed Origin Rejection (`curl --http1.1`):**
   - `Origin: https://evil.example.com` → `HTTP/1.1 403` (`WebSocketOriginPolicy` enforced by live Control Plane behind Nginx).
3. **Unauthenticated STOMP `CONNECT` Rejection (Real Chromium `new WebSocket('wss://egov-oam.pune.cdac.in/ws/executions')`):**
   - Sent `CONNECT\naccept-version:1.1,1.2\nheart-beat:10000,10000\n\n\0`.
   - Server responded with STOMP `ERROR` (`Failed to send message to ExecutorSubscribableChannel[clientInboundChannel]`) and closed WebSocket with code `1002`.
4. **Redis State Container:**
   - `openautomate-redis-state` (`redis:7.2-alpine`, `7.2.17`) is up and healthy for 10 days with `NOAUTH` authentication enforced.

---

## 2. Frontend Reconnection & Polling Fallback Verification (`useExecutionStream.ts`)

- **Confirmed by Source Inspection & Automated Test (`ExecutionStreamRecovery.test.tsx`, `9/9` passed):**
  - On `ws.onclose` while execution is non-terminal, `useExecutionStream.ts` (lines 395–400) sets `isReconnecting(true)` and continues polling via `schedulePoll(DEGRADED_POLL_INTERVAL_MS)` (`800ms`) rather than opening a second WebSocket connection.
  - Operational implication: guarantees zero duplicate STOMP subscriptions after socket loss, at the cost of `800ms` HTTP polling load until terminal status. Classified as **ACCEPTED LIMITATION (`S18-10`)**.

---

## 3. Blocked Live Checks

- Authenticated STOMP `SUBSCRIBE` to `/topic/executions/{executionId}` and live Redis Pub/Sub execution progress event delivery are **BLOCKED** (`users=2`, `projects=0`, `executions=0` on VM; no authorized credentials or disposable project).

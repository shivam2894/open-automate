# STAGE-7B-WEBSOCKET-ORIGIN-AND-AUTHORIZATION-AUDIT

**Finding ID:** `F7-03`  
**Original Behavior:** `WebSocketConfig.registerStompEndpoints` used `setAllowedOriginPatterns("*")` on both SockJS and raw `/ws/executions`, and `StompSecurityChannelInterceptor` did not intercept `CONNECT`, `/topic/executions/**`, or unknown destinations, while allowing `ROLE_ADMIN`/`ROLE_DEV_ADMIN` bypass on `/topic/project/**`.  
**Corrected Behavior:**
- Introduced `WebSocketOriginPolicy` (`backend/src/main/java/com/openautomate/config/WebSocketOriginPolicy.java`) rejecting `*` wildcards, malformed URIs, non-HTTP(S) schemes, and path/query/fragment components.
- `WebSocketConfig` resolves `openautomate.websocket.allowed-origins` (falling back to `openautomate.cors.allowed-origins`) and uses exact `setAllowedOrigins(...)`.
- In `prod` profile, an empty allowlist **fails closed** (`IllegalStateException`).
- `StompSecurityChannelInterceptor` now intercepts `CONNECT`, `SUBSCRIBE`, and `SEND` and fails closed on unrecognized destinations.

**Development Behavior:** Explicit local dev origins (`http://localhost:5173`, `127.0.0.1:5173`, etc.) are allowed.  
**Production Behavior:** Only explicit configured HTTPS origins in `OPENAUTOMATE_WEBSOCKET_ALLOWED_ORIGINS` / `OPENAUTOMATE_CORS_ALLOWED_ORIGINS` are permitted; fails closed if empty.  
**Remaining Limitations:** Deployed live HTTPS handshake verification on the target VM remains pending runtime execution.

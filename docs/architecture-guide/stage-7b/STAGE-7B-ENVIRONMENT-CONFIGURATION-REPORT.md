# STAGE-7B-ENVIRONMENT-CONFIGURATION-REPORT

| Property | Development (`application.properties`) | Production (`application-prod.properties`) |
|---|---|---|
| `openautomate.websocket.allowed-origins` | Local Vite/React origins (`http://localhost:5173`, `127.0.0.1:5173`, `3000`, etc.) via `WebSocketOriginPolicy` | `${OPENAUTOMATE_WEBSOCKET_ALLOWED_ORIGINS:${OPENAUTOMATE_CORS_ALLOWED_ORIGINS:}}` (fails closed if empty) |
| `JSESSIONID` `Secure` | `false` (`${SERVER_SERVLET_SESSION_COOKIE_SECURE:false}`) | **`true`** (`${SERVER_SERVLET_SESSION_COOKIE_SECURE:true}`) |
| `JSESSIONID` `HttpOnly` | `true` | `true` |
| `JSESSIONID` `SameSite` | `lax` | `lax` (`${SERVER_SERVLET_SESSION_COOKIE_SAME_SITE:lax}`) |
| `XSRF-TOKEN` `Secure` | `false` (follows `BrowserCookiePolicy`) | **`true`** (follows `BrowserCookiePolicy`) |
| `XSRF-TOKEN` `HttpOnly` | `false` (SPA reads for `X-XSRF-TOKEN`) | `false` (SPA reads for `X-XSRF-TOKEN`) |
| `XSRF-TOKEN` `SameSite` | `Lax` | `Lax` |

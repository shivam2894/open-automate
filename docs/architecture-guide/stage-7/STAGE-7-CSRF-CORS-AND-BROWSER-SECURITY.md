# STAGE-7-CSRF-CORS-AND-BROWSER-SECURITY

| Control | Enforcement File | Class/Method/Endpoint | Test Reference | Evidence Status |
|---|---|---|---|---|
| Cookie CSRF (`XSRF-TOKEN` / `X-XSRF-TOKEN`) | `SecurityConfig.java`, `AuthController.java` | `CookieCsrfTokenRepository.withHttpOnlyFalse()` | `SecurityConfigurationIntegrationTest.java` | Implemented and verified (manual cookie omits `Secure`/`SameSite`) |
| CORS Origin Allowlist | `SecurityConfig.java` | `corsConfigurationSource()` | `CorsConfigurationIntegrationTest.java` | Implemented and verified |
| STOMP `/topic/admin/**` AuthZ | `StompSecurityChannelInterceptor.java`, `AuthoritativeStompSessionRevalidationTask.java` | `preSend()` + 30s revalidation | `AuthoritativeStompSessionRevalidationTaskTest.java` | Implemented and verified |
| WebSocket Origin & `/topic/executions/**` | `WebSocketConfig.java`, `StompSecurityChannelInterceptor.java` | `setAllowedOriginPatterns("*")` | `AuthoritativeStompSessionRevalidationTaskTest.java` | Partially implemented |

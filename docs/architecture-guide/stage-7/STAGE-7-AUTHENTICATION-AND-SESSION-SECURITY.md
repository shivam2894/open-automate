# STAGE-7-AUTHENTICATION-AND-SESSION-SECURITY

| Control | Enforcement File | Class/Method/Endpoint | Test Reference | Evidence Status |
|---|---|---|---|---|
| BCrypt Password Hashing (`cost=12`) | `SecurityConfig.java` | `passwordEncoder()` | `AuthControllerIntegrationTest.java` | Implemented and verified |
| 2-Layer Rate Limit & Lockout | `AuthenticationService.java`, `DistributedRateLimiterService.java`, `DurableAccountLockoutService.java` | `login()` | `AuthControllerIntegrationTest.java` | Implemented and verified |
| Session Fixation & 12h Max Lifetime | `SecurityConfig.java`, `SessionLifetimeFilter.java` | `changeSessionId()`, `doFilterInternal()` | `Stage8FIntegratedSecurityLifecycleTest.java` | Implemented and verified |
| Fail-Closed Session Revocation | `AccountStatusFilter.java`, `SessionRevocationCacheService.java` | `validateSession()` -> 503 | `Stage8FIntegratedSecurityLifecycleTest.java` | Implemented and verified |
| `JSESSIONID` `Secure` Flag Default | `application-prod.properties` | `server.servlet.session.cookie.secure` | `AuthControllerIntegrationTest.java` | Partially implemented (`false` default unless env overridden) |

OpenAutomate uses **stateful Spring Security `HttpSession` (`JSESSIONID`)** — there is no JWT-based application authentication.

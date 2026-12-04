# STAGE-7B-SESSION-AND-CSRF-COOKIE-HARDENING

**Finding ID:** `F7-04`  
**Source Files:**
- `backend/src/main/java/com/openautomate/security/BrowserCookiePolicy.java`
- `backend/src/main/java/com/openautomate/config/SecurityConfig.java`
- `backend/src/main/java/com/openautomate/controller/AuthController.java`
- `backend/src/main/java/com/openautomate/service/auth/AuthenticationService.java`
- `backend/src/main/resources/application.properties`
- `backend/src/main/resources/application-prod.properties`

## Cookie Policy Summary
- **`JSESSIONID`:** `HttpOnly=true`, `Path=/`, `SameSite=Lax` (same-site/same-origin Nginx ingress), `30m` idle timeout, `changeSessionId()` fixation protection, and `Secure=true` default in `application-prod.properties` (`${SERVER_SERVLET_SESSION_COOKIE_SECURE:true}`).
- **`XSRF-TOKEN`:** `HttpOnly=false` (required so `frontend/src/api/client.ts` reads the cookie and sends `X-XSRF-TOKEN`), `Path=/`, `SameSite=Lax`, and `Secure=true` in production via both `CookieCsrfTokenRepository` `setCookieCustomizer` and `BrowserCookiePolicy.buildCsrfCookie(...)` in `AuthController.getCsrfToken`.
- **Logout Cleanup:** `AuthenticationService.logout` expires both `JSESSIONID` and `XSRF-TOKEN` using `BrowserCookiePolicy` (`Max-Age=0`) with matching `Path=/`, `HttpOnly`, `Secure`, and `SameSite` attributes.

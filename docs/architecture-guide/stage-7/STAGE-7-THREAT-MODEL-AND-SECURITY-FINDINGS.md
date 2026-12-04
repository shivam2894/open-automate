# STAGE-7-THREAT-MODEL-AND-SECURITY-FINDINGS

## Findings Summary (`7` Documented)
- **F7-01 (`HIGH`):** Portainer host port `9000:9000` bypasses Nginx `auth_request` & mounts `/var/run/docker.sock` (`OPERATIONAL VERIFICATION REQUIRED`).
- **F7-02 (`HIGH`):** Nginx `/rabbitmq/` injects static Base64 Basic auth & `sub_filter` credential script (`OPERATIONAL VERIFICATION REQUIRED`).
- **F7-03 (`MEDIUM`):** Remediated in code via Stage 7B (`WebSocketOriginPolicy` + `StompSecurityChannelInterceptor` CONNECT/project/execution parity); production runtime `wss://` verification pending (`OPERATIONAL VERIFICATION REQUIRED`).
- **F7-04 (`MEDIUM`):** Remediated in code via Stage 7B (`application-prod.properties` `Secure=true` default + `BrowserCookiePolicy` for `JSESSIONID` & `XSRF-TOKEN`); production runtime HTTPS header verification pending (`OPERATIONAL VERIFICATION REQUIRED`).
- **F7-05 (`MEDIUM`):** `log4j2-spring.xml` lacks secret/token redaction filters (`NOT IMPLEMENTED`).
- **F7-06 (`LOW`):** `hasRole('ROLE_ADMIN')` prefix duplication in `AdminAuditController` & `AdminUserService` (`PARTIALLY IMPLEMENTED`).
- **F7-07 (`LOW`):** `AdminPortainerController` lacks dedicated backend security tests (`PARTIALLY IMPLEMENTED`).

This is a source-backed threat model and findings register, not a live penetration test or security certification.

# STAGE-7B-STOMP-PROJECT-AND-EXECUTION-AUTHORIZATION

**Finding ID:** `F7-03`  
**Source Files:**
- `backend/src/main/java/com/openautomate/service/websocket/StompSecurityChannelInterceptor.java`
- `backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java` (`findProjectIdById`)
- `backend/src/main/java/com/openautomate/service/websocket/AuthoritativeStompSessionRevalidationTask.java`

## STOMP Destination Authorization Parity

| Destination | AuthN | Authorization Check | HTTP Parity |
|---|---|---|---|
| `CONNECT` | Required (non-anonymous) | `SecurityUser` active/unlocked + `SessionRevocationCacheService` (`VALID`) | Matches `AccountStatusFilter` |
| `/topic/admin`, `/topic/admin/**` | Required | `ROLE_DEV_ADMIN` (rejects `ServiceAccountPrincipal`) + 30s DB revalidation | Matches `AuthController.verifyDevAdmin` |
| `/topic/project/{projectId}/**` | Required | Strict single-segment `projectId` + `ProjectSecurityService.hasPermission(projectId, PROJECT_READ)` (NO admin bypass) | Matches HTTP `ProjectSecurityService` |
| `/topic/executions/{executionId}` | Required | Resolves owning `projectId` via `ExecutionJpaRepository.findProjectIdById(executionId)` + `ProjectSecurityService.hasPermission(projectId, EXECUTION_READ)` | Matches `ExecutionArtifactQueryController` / HTTP execution endpoints |
| `/user/queue/**` | Required | Authenticated non-anonymous `Authentication` | Matches user queue isolation |
| `/app/admin`, `/app/admin/**` | Required | `ROLE_DEV_ADMIN` (rejects `ServiceAccountPrincipal`) | Matches Dev Admin commands |
| Other destinations | Required | **Fail-closed (`AccessDeniedException`)** | Fail-closed |

**Session Revalidation:** Preserved `AuthoritativeStompSessionRevalidationTask` (30s periodic `ROLE_DEV_ADMIN` PostgreSQL check, 15s outage fail-closed termination) plus immediate `SessionRevocationCacheService` checks on `CONNECT`, `SUBSCRIBE`, and `SEND`.

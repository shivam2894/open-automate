# STAGE-7-AUTHORIZATION-AND-PROJECT-ISOLATION

| Control | Enforcement File | Class/Method/Endpoint | Test Reference | Evidence Status |
|---|---|---|---|---|
| URL & Method Security | `SecurityConfig.java` | `@EnableMethodSecurity`, `/api/v1/admin/**`, `/api/v1/grid/**` | `SecurityConfigurationIntegrationTest.java` | Implemented and verified |
| `DevAdminRoute` vs Backend | `DevAdminRoute.tsx`, `AuthController.java` | `verifyDevAdmin()` | `AdminLogControllerSecurityTest.java` | Implemented and verified (independent backend/Nginx enforcement) |
| Project Isolation (`ProjectSecurityService`) | `ProjectSecurityService.java` | `requirePermission()`, `verifyResourceBelongsToProject()` | `CrossProjectIdorSecurityTest.java` | Implemented and verified (no platform-admin bypass) |
| Artifact Download AuthZ | `ExecutionArtifactQueryController.java` | `downloadArtifact()` | `CrossProjectIdorSecurityTest.java` | Implemented and verified |
| `hasRole('ROLE_ADMIN')` Prefix Defect | `AdminAuditController.java`, `AdminUserService.java` | `@PreAuthorize("hasRole('ROLE_ADMIN')")` | `AdminAuditExplorerIntegrationTest.java` | Partially implemented (duplicate `ROLE_` prefix) |

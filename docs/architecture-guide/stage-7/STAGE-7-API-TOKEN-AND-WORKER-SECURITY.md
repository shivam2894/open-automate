# STAGE-7-API-TOKEN-AND-WORKER-SECURITY

| Control | Enforcement File | Class/Method/Endpoint | Test Reference | Evidence Status |
|---|---|---|---|---|
| `oat_p_*` / `oat_s_*` SHA-256 Digest | `ApiTokenService.java`, `ApiTokenAuthenticationFilter.java` | `MessageDigest.isEqual()` | `ApiTokenSecurityIntegrationTest.java` | Implemented and verified |
| PAT Admin Stripping & SA Pinning | `ApiTokenService.java`, `ProjectSecurityService.java` | `ServiceAccountPrincipal` | `PersonalAccessTokenIntegrationTest.java` | Implemented and verified |
| Worker `owk_boot_*` & `owk_sess_*` | `GridBootstrapAuthenticationFilter.java`, `GridBootstrapTokenValidator.java`, `GridSessionTokenService.java` | `validateSessionToken()` | `GridSessionTokenServiceTest.java` | Implemented and verified |
| `claimGeneration` Fencing | `ExecutionDispatchService.java`, `GridArtifactService.java` | `FOR UPDATE` + `claimGeneration` | `GridAtomicFencingAndIdempotencyIntegrationTest.java` | Implemented and verified |
| Worker Zero Inbound Ports | `WorkerApplication.java`, `WorkerControlPlaneClient.java` | `WebApplicationType.NONE` | `WorkerApplicationTest.java` | Implemented and verified |

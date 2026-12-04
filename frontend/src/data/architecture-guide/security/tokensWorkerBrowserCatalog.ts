import type { SourceReference, SourceReferenceType } from '../types';
import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type {
  ApiTokenDefinition,
  BrowserSecurityExemption,
  WorkerCredentialDefinition,
} from './securityTypes';

const ref = (
  path: string,
  symbol: string,
  start: number,
  end: number,
  referenceType: SourceReferenceType = 'service'
): SourceReference => ({
  path,
  symbol,
  lineRange: { start, end },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType,
});

const tref = (path: string, verifies: string) => ({
  path,
  suiteName: path.split('/').pop()?.replace(/\.(java|ts|tsx)$/, '') ?? path,
  scope: (path.includes('frontend/') ? 'frontend' : 'backend') as 'frontend' | 'backend',
  verifies,
});

export const API_TOKEN_DEFINITIONS: readonly ApiTokenDefinition[] = [
  {
    id: 'tok-pat',
    family: 'Personal Access Token (PAT)',
    prefixPattern: 'oat_p_<12-char-keyId>_<43-char-secret> (example: oat_p_<REDACTED>)',
    entropyAndFormat: '12 Base62 keyId chars + 32 SecureRandom bytes encoded as 43-char URL-safe Base64 without padding',
    storageHashing: 'SHA-256 hex digest stored in api_tokens.token_hash; raw secret shown once at creation',
    verificationMethod: 'ApiTokenAuthenticationFilter -> ApiTokenService (MessageDigest.isEqual constant-time comparison)',
    privilegeAndScopeRules: 'Strips ROLE_ADMIN / ADMIN authorities; inherits non-admin user project memberships',
    rotationAndRevocation: 'Revocable via DELETE /api/v1/auth/tokens/{tokenId}; rotation clamps predecessor expiry <= 7 days',
    status: 'VERIFIED CONTROL',
    sourceRefs: [
      ref('backend/src/main/java/com/openautomate/controller/ApiTokenController.java', 'ApiTokenController', 22, 49, 'controller'),
      ref('backend/src/main/java/com/openautomate/service/ApiTokenService.java', 'create & validate', 45, 472),
      ref('backend/src/main/java/com/openautomate/security/ApiTokenAuthenticationFilter.java', 'doFilterInternal', 35, 124, 'service'),
    ],
    testRefs: [
      tref('backend/src/test/java/com/openautomate/controller/PersonalAccessTokenIntegrationTest.java', 'PAT creation, auth & revocation'),
      tref('backend/src/test/java/com/openautomate/security/ApiTokenSecurityIntegrationTest.java', 'API token filter & privilege stripping'),
    ],
  },
  {
    id: 'tok-sa',
    family: 'Service Account Token',
    prefixPattern: 'oat_s_<12-char-keyId>_<43-char-secret> (example: oat_s_<REDACTED>)',
    entropyAndFormat: '12 Base62 keyId chars + 32 SecureRandom bytes URL-safe Base64',
    storageHashing: 'SHA-256 hex digest stored in api_tokens.token_hash; raw secret shown once at creation',
    verificationMethod: 'ApiTokenAuthenticationFilter -> ServiceAccountPrincipal (MessageDigest.isEqual)',
    privilegeAndScopeRules: 'Pinned to sa.getProjectId() + scope intersection; blocked from PROJECT_DELETE, OWNERSHIP_TRANSFER, GIT_CREDENTIAL_MANAGE',
    rotationAndRevocation: 'Requires ProjectRole.OWNER + MEMBER_MANAGE; supports rotate endpoint linking rotationSuccessorId',
    status: 'VERIFIED CONTROL',
    sourceRefs: [
      ref('backend/src/main/java/com/openautomate/controller/ServiceAccountController.java', 'ServiceAccountController', 24, 133, 'controller'),
      ref('backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java', 'ServiceAccountPrincipal checks', 155, 215),
    ],
    testRefs: [
      tref('backend/src/test/java/com/openautomate/security/JenkinsCiCdIntegrationWorkflowTest.java', 'CI/CD service account workflow'),
      tref('backend/src/test/java/com/openautomate/security/ApiTokenSecurityIntegrationTest.java', 'Service account isolation tests'),
    ],
  },
];

export const WORKER_SECURITY_DEFINITIONS: readonly WorkerCredentialDefinition[] = [
  {
    id: 'wrk-bootstrap',
    phase: '1. Bootstrap & Registration (Handshake / Register)',
    credentialType: 'Bootstrap Token (owk_boot_<REDACTED>)',
    headerOrTransport: 'Outbound HTTPS/HTTP Authorization: Bearer owk_boot_<REDACTED> + X-Worker-Id (0 inbound ports)',
    validationService: 'GridBootstrapTokenValidator (constant-time SHA-256 MessageDigest.isEqual)',
    fencingOrReplayGuard: 'Grants ROLE_GRID_WORKER only for handshake, validate-bootstrap, and register endpoints',
    status: 'VERIFIED CONTROL',
    sourceRefs: [
      ref('backend/src/main/java/com/openautomate/service/grid/GridBootstrapTokenValidator.java', 'validate', 40, 83),
      ref('worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java', 'handshake & register', 140, 270),
    ],
    testRefs: [
      tref('backend/src/test/java/com/openautomate/service/grid/GridBootstrapTokenValidatorTest.java', 'Bootstrap token constant-time validation'),
      tref('backend/src/test/java/com/openautomate/controller/GridWorkerHandshakeEndToEndIntegrationTest.java', 'Worker handshake E2E'),
    ],
  },
  {
    id: 'wrk-session',
    phase: '2. Polling, Heartbeat & Execution Lifecycle',
    credentialType: 'Worker Session Token (owk_sess_<12>_<43>)',
    headerOrTransport: 'Outbound Authorization: Bearer owk_sess_<REDACTED> + X-Worker-Id',
    validationService: 'GridSessionTokenService (SHA-256 lookup, WorkerStatus check, expiry, X-Worker-Id match)',
    fencingOrReplayGuard: 'ExecutionDispatchService & CanonicalExecutionCoordinationService enforce claimGeneration + workerIncarnationId + lease expiry',
    status: 'VERIFIED CONTROL',
    sourceRefs: [
      ref('backend/src/main/java/com/openautomate/service/grid/GridSessionTokenService.java', 'validateSessionToken', 45, 128),
      ref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'claimGeneration fencing', 279, 500),
      ref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'ActiveAssignmentContext', 690, 740),
    ],
    testRefs: [
      tref('backend/src/test/java/com/openautomate/service/grid/GridSessionTokenServiceTest.java', 'Worker session token tests'),
      tref('backend/src/test/java/com/openautomate/controller/GridAtomicFencingAndIdempotencyIntegrationTest.java', 'Atomic claimGeneration fencing tests'),
    ],
  },
  {
    id: 'wrk-artifact-upload',
    phase: '3. Artifact Upload & Resource Download',
    credentialType: 'Scoped Artifact Upload Token (aut_<REDACTED>)',
    headerOrTransport: 'X-Artifact-Upload-Token (or Bearer aut_*) + X-Worker-Id on /assignments/{id}/artifacts',
    validationService: 'GridArtifactService (constant-time SHA-256 uploadTokenHash + workerId/incarnationId + expiry)',
    fencingOrReplayGuard: 'Pessimistic FOR UPDATE lock + claimGeneration match + Idempotency-Key + SHA-256 + size limits',
    status: 'VERIFIED CONTROL',
    sourceRefs: [
      ref('backend/src/main/java/com/openautomate/controller/GridAssignmentController.java', 'uploadArtifact & downloadResource', 330, 476, 'controller'),
      ref('backend/src/main/java/com/openautomate/service/grid/GridArtifactService.java', 'storeArtifact', 112, 344),
    ],
    testRefs: [
      tref('backend/src/test/java/com/openautomate/controller/GridArtifactStreamingIntegrationTest.java', 'Artifact upload token & streaming tests'),
      tref('backend/src/test/java/com/openautomate/controller/GridAssignmentControllerTest.java', 'Worker resource download & fencing tests'),
    ],
  },
];

export const BROWSER_SECURITY_EXEMPTIONS: readonly BrowserSecurityExemption[] = [
  {
    id: 'brw-csrf-tokens',
    mechanism: 'CSRF Exemption',
    pattern: 'Authorization: Bearer oat_* or Bearer owk_*',
    reason: 'Non-browser programmatic API and Grid worker requests do not rely on ambient browser cookies',
    compensatingControls: 'ApiTokenAuthenticationFilter / GridBootstrapAuthenticationFilter validate SHA-256 token digests',
    status: 'VERIFIED CONTROL',
    sourceRef: ref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'CSRF bearer exemption', 132, 135, 'config'),
    testRef: tref('backend/src/test/java/com/openautomate/config/SecurityConfigurationIntegrationTest.java', 'CSRF and security filter integration tests'),
  },
  {
    id: 'brw-csrf-endpoints',
    mechanism: 'CSRF Exemption',
    pattern: '/api/v1/incidents/webhook, /api/v1/auth/bootstrap-dev-admin, /ws/**',
    reason: 'Alertmanager webhook, one-time CLI bootstrap, and WebSocket handshake do not carry browser CSRF headers',
    compensatingControls: 'Nginx blocks /api/v1/incidents/webhook at edge (403); bootstrap requires X-OpenAutomate-Bootstrap-Secret',
    status: 'PARTIALLY IMPLEMENTED',
    sourceRef: ref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'CSRF path exemptions', 136, 136, 'config'),
    testRef: tref('backend/src/test/java/com/openautomate/controller/AlertmanagerWebhookControllerTest.java', 'Webhook controller tests'),
  },
  {
    id: 'brw-permit-all',
    mechanism: 'PermitAll Route',
    pattern: '/api/v1/auth/csrf, /api/v1/auth/login, /actuator/health/**, /actuator/prometheus (mgmt port), /trace-viewer/**, /ws/**',
    reason: 'Pre-auth bootstrap, liveness probes, internal Prometheus scrape port, and SPA assets',
    compensatingControls: 'Nginx blocks non-health /actuator/*; prometheus requires localPort == managementServerPort',
    status: 'VERIFIED CONTROL',
    sourceRef: ref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'permitAll matchers', 146, 172, 'config'),
    testRef: tref('backend/src/test/java/com/openautomate/config/SecurityConfigurationIntegrationTest.java', 'PermitAll route boundary tests'),
  },
  {
    id: 'brw-cors',
    mechanism: 'CORS Policy',
    pattern: '/api/** and /trace-viewer/** (localhost:517*/3000 + openautomate.cors.allowed-origins, allowCredentials=true)',
    reason: 'Allows local Vite dev server and configured origins to send JSESSIONID + X-XSRF-TOKEN',
    compensatingControls: 'CORS is browser same-origin policy relaxation only — never an authentication or authorization control',
    status: 'VERIFIED CONTROL',
    sourceRef: ref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'corsConfigurationSource', 206, 236, 'config'),
    testRef: tref('backend/src/test/java/com/openautomate/config/CorsConfigurationIntegrationTest.java', 'CORS origin & credentials tests'),
  },
  {
    id: 'brw-ws',
    mechanism: 'WebSocket / STOMP',
    pattern: '/ws/executions (setAllowedOriginPatterns("*")) + StompSecurityChannelInterceptor',
    reason: 'Real-time execution and admin log streaming over STOMP/SockJS',
    compensatingControls: 'SUBSCRIBE /topic/admin/** requires ROLE_DEV_ADMIN + 30s DB revalidation; /topic/executions/** not intercepted in StompSecurityChannelInterceptor',
    status: 'PARTIALLY IMPLEMENTED',
    sourceRef: ref('backend/src/main/java/com/openautomate/config/WebSocketConfig.java', 'registerStompEndpoints', 47, 53, 'config'),
    testRef: tref('backend/src/test/java/com/openautomate/service/websocket/AuthoritativeStompSessionRevalidationTaskTest.java', 'STOMP revalidation tests'),
  },
];

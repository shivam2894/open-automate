import type { TestSuiteEntry } from './testingTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Representative and critical test suites across all 6 OpenAutomate testing surfaces.
 * Each entry explicitly states why it was selected (`selectionCriteria`) rather than pretending to be exhaustive.
 */
export const TEST_SUITES_CATALOG: readonly TestSuiteEntry[] = [
  // --- Backend ---
  {
    id: 'suite-backend-v1-schema',
    name: 'V1BaselineSchemaValidationTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/db/V1BaselineSchemaValidationTest.java',
    primaryCategory: 'spring-boot-test',
    secondaryTags: ['surefire-spring-boot-overlap', 'flyway', 'postgresql'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Critical schema-to-JPA parity gate validating Flyway V1 baseline migrations.',
    productionTargets: ['V1__baseline_schema.sql', 'JPA Entity Model'],
    infrastructureDependencies: ['infra-postgres-test-guard', 'infra-flyway-schema-validation'],
    summary:
      'Boots Spring Boot against PostgreSQL and verifies Flyway baseline migration execution and Hibernate schema validation.',
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-postgres'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/db/V1BaselineSchemaValidationTest.java',
        symbol: 'V1BaselineSchemaValidationTest',
        lineRange: { start: 1, end: 173 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-cross-project-idor',
    name: 'CrossProjectIdorSecurityTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/security/CrossProjectIdorSecurityTest.java',
    primaryCategory: 'spring-boot-test',
    secondaryTags: ['surefire-spring-boot-overlap', 'rbac', 'idor'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Primary cross-tenant/cross-project IDOR and RBAC authorization regression suite.',
    productionTargets: ['SecurityConfig', 'ProjectAuthorizationService', 'REST Controllers'],
    infrastructureDependencies: ['infra-postgres-test-guard', 'infra-dual-redis', 'infra-rabbitmq-broker'],
    summary:
      'Verifies full Spring Security filter chain blocks unauthorized cross-project resource access across roles.',
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-backend'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/security/CrossProjectIdorSecurityTest.java',
        symbol: 'CrossProjectIdorSecurityTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-stage8f-security',
    name: 'Stage8FIntegratedSecurityLifecycleTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/security/Stage8FIntegratedSecurityLifecycleTest.java',
    primaryCategory: 'spring-boot-test',
    secondaryTags: ['surefire-spring-boot-overlap', 'auth-lifecycle'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'End-to-end authentication, token rotation, and session revocation lifecycle suite.',
    productionTargets: ['AuthController', 'JwtService', 'UserSessionService'],
    infrastructureDependencies: ['infra-postgres-test-guard', 'infra-dual-redis'],
    summary:
      'Tests integrated login, CSRF/session/JWT token lifecycle, and security audit behavior end-to-end.',
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-backend'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/security/Stage8FIntegratedSecurityLifecycleTest.java',
        symbol: 'Stage8FIntegratedSecurityLifecycleTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-jenkins-cicd-workflow',
    name: 'JenkinsCiCdIntegrationWorkflowTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/security/JenkinsCiCdIntegrationWorkflowTest.java',
    primaryCategory: 'spring-boot-test',
    secondaryTags: ['surefire-spring-boot-overlap', 'api-token', 'ci-webhook'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Validates CI/CD API token authentication and automated execution trigger workflow.',
    productionTargets: ['ApiTokenAuthFilter', 'ExecutionController'],
    infrastructureDependencies: ['infra-postgres-test-guard', 'infra-rabbitmq-broker'],
    summary:
      'Exercises API token creation, scoped permissions, and Jenkins-style headless suite trigger workflows.',
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-backend'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/security/JenkinsCiCdIntegrationWorkflowTest.java',
        symbol: 'JenkinsCiCdIntegrationWorkflowTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-grid-handshake',
    name: 'GridHandshakeControllerTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/controller/GridHandshakeControllerTest.java',
    primaryCategory: 'spring-boot-test',
    secondaryTags: ['surefire-spring-boot-overlap', 'grid-worker'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Covers worker bootstrap-to-session token exchange and registration handshake.',
    productionTargets: ['GridHandshakeController', 'WorkerAuthService'],
    infrastructureDependencies: ['infra-postgres-test-guard', 'infra-dual-redis'],
    summary:
      'Verifies worker registration handshake, bootstrap token consumption, and session token issuance.',
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-worker', 'sec-backend'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/GridHandshakeControllerTest.java',
        symbol: 'GridHandshakeControllerTest',
        lineRange: { start: 1, end: 116 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-execution-controller-slice',
    name: 'ExecutionControllerTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java',
    primaryCategory: 'web-mvc-test',
    secondaryTags: ['addFilters-false', 'mockmvc'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Representative @WebMvcTest controller slice illustrating addFilters = false pattern.',
    productionTargets: ['ExecutionController'],
    infrastructureDependencies: ['infra-jdk-http-server'],
    summary:
      'Tests ExecutionController HTTP request/response serialization via MockMvc with mocked services and security filters disabled.',
    crossStageLinks: {
      components: ['log-control-plane'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java',
        symbol: 'ExecutionControllerTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-clustered-recovery',
    name: 'ClusteredExecutionRecoveryServiceTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/service/execution/ClusteredExecutionRecoveryServiceTest.java',
    primaryCategory: 'spring-boot-test',
    secondaryTags: ['surefire-spring-boot-overlap', 'cluster-recovery'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Verifies stale lease detection, fencing, and orphaned execution recovery.',
    productionTargets: ['ClusteredExecutionRecoveryService', 'ExecutionLeaseService'],
    infrastructureDependencies: ['infra-postgres-test-guard', 'infra-dual-redis', 'infra-rabbitmq-broker'],
    summary:
      'Tests control-plane recovery of stalled/orphaned executions when worker heartbeats or node leases expire.',
    crossStageLinks: {
      components: ['log-control-plane'],
      troubleshooting: ['diag-exec-stuck-queued'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/execution/ClusteredExecutionRecoveryServiceTest.java',
        symbol: 'ClusteredExecutionRecoveryServiceTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-multinode-lease-fencing',
    name: 'MultiNodeExecutionLeaseAndFencingTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/integration/cluster/MultiNodeExecutionLeaseAndFencingTest.java',
    primaryCategory: 'multi-node-harness',
    secondaryTags: ['cluster-test-harness', 'fencing-tokens'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Representative multi-node cluster harness suite verifying split-brain fencing.',
    productionTargets: ['ClusterExecutionLeaseService', 'DistributedLockService'],
    infrastructureDependencies: ['infra-cluster-test-harness', 'infra-postgres-test-guard', 'infra-dual-redis'],
    summary:
      'Launches multiple control-plane nodes via ClusterTestHarness to validate monotonic fencing tokens and exclusive lease ownership.',
    crossStageLinks: {
      components: ['log-control-plane'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/integration/cluster/MultiNodeExecutionLeaseAndFencingTest.java',
        symbol: 'MultiNodeExecutionLeaseAndFencingTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-project-git-controller',
    name: 'ProjectGitControllerTest',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java',
    primaryCategory: 'web-mvc-test',
    secondaryTags: ['git-integration', 'mockmvc'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Controller slice test for Git branch/commit/sync operations.',
    productionTargets: ['ProjectGitController'],
    infrastructureDependencies: ['infra-jdk-http-server'],
    summary:
      'Verifies ProjectGitController endpoint contracts, validation errors, and DTO mapping.',
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-backend'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/ProjectGitControllerTest.java',
        symbol: 'ProjectGitControllerTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-backend-empty-placeholders',
    name: 'Empty Placeholder Test Files (2 files, 0 bytes)',
    surfaceId: 'backend',
    filePath: 'backend/src/test/java/com/openautomate/service/data/ConcurrentDatasetSnapshotConsistencyTest.java',
    primaryCategory: 'placeholder-empty',
    secondaryTags: ['gap-F14A-05'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'broken-or-unconfigured',
    selectionCriteria: 'Explicitly tracks the two 0-byte placeholder files identified in Stage 14A.',
    productionTargets: ['DatasetSnapshotService', 'SensitivityClassifier'],
    infrastructureDependencies: [],
    summary:
      'ConcurrentDatasetSnapshotConsistencyTest.java and EndToEndSensitivityAndTraceSuppressionIntegrationTest.java are 0-byte empty files with no assertions.',
    crossStageLinks: {
      components: ['log-control-plane'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/data/ConcurrentDatasetSnapshotConsistencyTest.java',
        symbol: '0-byte file',
        lineRange: { start: 1, end: 1 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },

  // --- Execution Core ---
  {
    id: 'suite-exec-step-executor',
    name: 'StepExecutorTest',
    surfaceId: 'execution-core',
    filePath: 'execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java',
    primaryCategory: 'playwright-browser',
    secondaryTags: ['surefire-playwright-tests'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Largest Playwright execution suite (3,077 lines) testing core step execution.',
    productionTargets: ['StepExecutor', 'PlaywrightBrowserActions'],
    infrastructureDependencies: ['infra-playwright-java'],
    summary:
      'Exercises DOM click, type, select, navigation, and locator resolution in live Playwright browser contexts.',
    crossStageLinks: {
      components: ['log-execution-core'],
      observability: ['obs-comp-execution-core'],
    },
    sourceRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/StepExecutorTest.java',
        symbol: 'StepExecutorTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-exec-flow-e2e',
    name: 'Phase1To9EndToEndCompositionTest',
    surfaceId: 'execution-core',
    filePath: 'execution-core/src/test/java/com/openautomate/service/execution/flow/Phase1To9EndToEndCompositionTest.java',
    primaryCategory: 'non-playwright-unit',
    secondaryTags: ['flow-engine', 'ast'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Validates composed control-flow AST execution (conditionals, loops, components).',
    productionTargets: ['FlowExecutionEngine', 'ConditionalNodeExecutor'],
    infrastructureDependencies: [],
    summary:
      'Tests end-to-end flow graph composition across Phases 1-9 without requiring live browser startup.',
    crossStageLinks: {
      components: ['log-execution-core'],
    },
    sourceRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/flow/Phase1To9EndToEndCompositionTest.java',
        symbol: 'Phase1To9EndToEndCompositionTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-exec-playwright-assertion',
    name: 'PlaywrightAssertionTest',
    surfaceId: 'execution-core',
    filePath: 'execution-core/src/test/java/com/openautomate/service/execution/assertion/PlaywrightAssertionTest.java',
    primaryCategory: 'playwright-browser',
    secondaryTags: ['surefire-playwright-tests', 'assertions'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Comprehensive Playwright assertion suite (1,062 lines) covering visibility, text, and attribute checks.',
    productionTargets: ['PlaywrightAssertionEvaluator', 'BoundedDiagnosticSerializer'],
    infrastructureDependencies: ['infra-playwright-java'],
    summary:
      'Verifies browser-backed assertion evaluation, bounded diagnostic serialization, and sensitivity redaction.',
    crossStageLinks: {
      components: ['log-execution-core'],
    },
    sourceRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/assertion/PlaywrightAssertionTest.java',
        symbol: 'PlaywrightAssertionTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-exec-cross-browser-network-mock',
    name: 'PlaywrightCrossBrowserNetworkMockIntegrationTest',
    surfaceId: 'execution-core',
    filePath: 'execution-core/src/test/java/com/openautomate/service/execution/PlaywrightCrossBrowserNetworkMockIntegrationTest.java',
    primaryCategory: 'playwright-browser',
    secondaryTags: ['excluded-integration-suffix', 'gap-F14A-02'],
    executionRunner: 'not-wired-in-pom',
    ciGateStatus: 'unwired-from-ci',
    selectionCriteria: 'Representative of the 10 *IntegrationTest.java Playwright suites omitted by missing Failsafe plugin.',
    productionTargets: ['NetworkRouteStrategyHandler'],
    infrastructureDependencies: ['infra-playwright-java'],
    summary:
      'Tests cross-browser network interception and route mocking, but is skipped in `mvn verify` because execution-core/pom.xml lacks maven-failsafe-plugin.',
    crossStageLinks: {
      components: ['log-execution-core'],
    },
    sourceRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/PlaywrightCrossBrowserNetworkMockIntegrationTest.java',
        symbol: 'PlaywrightCrossBrowserNetworkMockIntegrationTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },

  // --- Worker ---
  {
    id: 'suite-worker-control-plane-client',
    name: 'WorkerControlPlaneClientTest',
    surfaceId: 'worker',
    filePath: 'worker/src/test/java/com/openautomate/worker/net/WorkerControlPlaneClientTest.java',
    primaryCategory: 'plain-junit-unit',
    secondaryTags: ['jdk-http-server', 'worker-api'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Tests worker HTTP client registration, heartbeat, lease renewal, and artifact upload.',
    productionTargets: ['WorkerControlPlaneClient', 'RetryPolicy'],
    infrastructureDependencies: ['infra-jdk-http-server'],
    summary:
      'Uses embedded JDK HttpServer to test Control Plane REST interactions, auth headers, and retry/backoff logic.',
    crossStageLinks: {
      components: ['log-control-plane'],
      observability: ['obs-comp-worker'],
    },
    sourceRefs: [
      {
        path: 'worker/src/test/java/com/openautomate/worker/net/WorkerControlPlaneClientTest.java',
        symbol: 'WorkerControlPlaneClientTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-worker-remote-runner',
    name: 'RemoteExecutionRunnerTest',
    surfaceId: 'worker',
    filePath: 'worker/src/test/java/com/openautomate/worker/execution/RemoteExecutionRunnerTest.java',
    primaryCategory: 'plain-junit-unit',
    secondaryTags: ['worker-execution', 'cancellation'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Largest worker suite (743 lines) verifying remote execution lifecycle and cancellation.',
    productionTargets: ['RemoteExecutionRunner', 'WorkerStagingManager'],
    infrastructureDependencies: ['infra-jdk-http-server'],
    summary:
      'Verifies worker execution staging, telemetry/log emission, result reporting, and cooperative cancellation.',
    crossStageLinks: {
      observability: ['obs-comp-worker'],
      troubleshooting: ['diag-exec-stuck-queued'],
    },
    sourceRefs: [
      {
        path: 'worker/src/test/java/com/openautomate/worker/execution/RemoteExecutionRunnerTest.java',
        symbol: 'RemoteExecutionRunnerTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-worker-sigusr1-draining',
    name: 'Phase06Sigusr1DrainingTest',
    surfaceId: 'worker',
    filePath: 'worker/src/test/java/com/openautomate/worker/Phase06Sigusr1DrainingTest.java',
    primaryCategory: 'plain-junit-unit',
    secondaryTags: ['graceful-shutdown'],
    executionRunner: 'maven-surefire',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Verifies SIGUSR1 graceful draining behavior before worker shutdown.',
    productionTargets: ['WorkerLifecycleManager'],
    infrastructureDependencies: ['infra-jdk-http-server'],
    summary:
      'Tests that a draining worker stops accepting new leases while completing active executions cleanly.',
    crossStageLinks: {
      observability: ['obs-comp-worker'],
    },
    sourceRefs: [
      {
        path: 'worker/src/test/java/com/openautomate/worker/Phase06Sigusr1DrainingTest.java',
        symbol: 'Phase06Sigusr1DrainingTest',
        lineRange: { start: 1, end: 117 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },

  // --- Frontend ---
  {
    id: 'suite-frontend-stage13-metadata',
    name: 'Stage13ApiMetadata.test.tsx',
    surfaceId: 'frontend',
    filePath: 'frontend/src/test/Stage13ApiMetadata.test.tsx',
    primaryCategory: 'vitest-suite',
    secondaryTags: ['architecture-guide', 'metadata-validation'],
    executionRunner: 'vitest-jsdom',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Validates Stage 13 API & Integration Explorer metadata catalogs and negative rejection rules.',
    productionTargets: ['frontend/src/data/architecture-guide/apis/'],
    infrastructureDependencies: ['infra-vitest-jsdom-and-node'],
    summary:
      'Exercises positive catalog completeness, source-reference safety, and negative validation checks for Stage 13.',
    crossStageLinks: {
      components: ['ctx-browser-spa'],
    },
    sourceRefs: [
      {
        path: 'frontend/src/test/Stage13ApiMetadata.test.tsx',
        symbol: 'Stage13ApiMetadata tests',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-frontend-audit-assets',
    name: 'auditProductionAssets.test.ts',
    surfaceId: 'frontend',
    filePath: 'frontend/src/test/auditProductionAssets.test.ts',
    primaryCategory: 'vitest-suite',
    secondaryTags: ['asset-audit', 'build-safety'],
    executionRunner: 'vitest-jsdom',
    ciGateStatus: 'configured-in-jenkinsfile',
    selectionCriteria: 'Verifies production build asset audit rules for unexpected leaks or missing chunks.',
    productionTargets: ['frontend/scripts/audit-production-assets.mjs'],
    infrastructureDependencies: ['infra-vitest-jsdom-and-node'],
    summary:
      'Unit tests the production asset auditor script logic under Vitest.',
    crossStageLinks: {
      components: ['ctx-browser-spa'],
    },
    sourceRefs: [
      {
        path: 'frontend/src/test/auditProductionAssets.test.ts',
        symbol: 'auditProductionAssets tests',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },

  // --- Extension ---
  {
    id: 'suite-extension-recorder',
    name: 'recorder.test.ts',
    surfaceId: 'extension',
    filePath: 'extension/src/test/recorder.test.ts',
    primaryCategory: 'vitest-suite',
    secondaryTags: ['unwired-from-ci', 'chrome-extension'],
    executionRunner: 'vitest-node',
    ciGateStatus: 'unwired-from-ci',
    selectionCriteria: 'Largest extension suite (1,203 lines) covering DOM event recording and locator capture.',
    productionTargets: ['extension/src/content/'],
    infrastructureDependencies: ['infra-vitest-jsdom-and-node'],
    summary:
      'Tests recorder event normalization, selector generation, frame correlation, and sensitive input handling.',
    crossStageLinks: {
      components: ['ctx-extension'],
    },
    sourceRefs: [
      {
        path: 'extension/src/test/recorder.test.ts',
        symbol: 'recorder Vitest suite',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-extension-security-protocol',
    name: 'security.test.ts',
    surfaceId: 'extension',
    filePath: 'extension/src/test/security.test.ts',
    primaryCategory: 'vitest-suite',
    secondaryTags: ['unwired-from-ci', 'pairing-security'],
    executionRunner: 'vitest-node',
    ciGateStatus: 'unwired-from-ci',
    selectionCriteria: 'Verifies extension pairing token validation, origin checks, and storage hygiene.',
    productionTargets: ['extension/src/background/'],
    infrastructureDependencies: ['infra-vitest-jsdom-and-node'],
    summary:
      'Tests extension security boundaries, message origin enforcement, and credential scrubbing.',
    crossStageLinks: {
      components: ['ctx-extension'],
    },
    sourceRefs: [
      {
        path: 'extension/src/test/security.test.ts',
        symbol: 'security Vitest suite',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },

  // --- Ops & Load ---
  {
    id: 'suite-ops-verify-gates',
    name: 'test_verify_gates.py',
    surfaceId: 'ops-and-load',
    filePath: 'scripts/deployment/test_verify_gates.py',
    primaryCategory: 'python-unittest-suite',
    secondaryTags: ['unwired-from-ci', 'deployment-gates'],
    executionRunner: 'python-unittest',
    ciGateStatus: 'unwired-from-ci',
    selectionCriteria: 'Verifies transactional deployment health/telemetry gate scripts.',
    productionTargets: ['scripts/deployment/'],
    infrastructureDependencies: ['infra-python-unittest-and-k6'],
    summary:
      'Python unittest suite (870 lines) testing deployment verification gate pass/fail/rollback conditions.',
    crossStageLinks: {
      deployment: ['svc-control-plane'],
    },
    sourceRefs: [
      {
        path: 'scripts/deployment/test_verify_gates.py',
        symbol: 'test_verify_gates',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-ops-orchestrator-recovery',
    name: 'test_orchestrator_and_recovery.py',
    surfaceId: 'ops-and-load',
    filePath: 'scripts/deployment/test_orchestrator_and_recovery.py',
    primaryCategory: 'python-unittest-suite',
    secondaryTags: ['unwired-from-ci', 'deployment-orchestrator'],
    executionRunner: 'python-unittest',
    ciGateStatus: 'unwired-from-ci',
    selectionCriteria: 'Largest deployment Python suite (2,128 lines) testing rollout orchestration & rollback.',
    productionTargets: ['scripts/deployment/'],
    infrastructureDependencies: ['infra-python-unittest-and-k6'],
    summary:
      'Exercises deployment orchestrator state transitions, failure injection, and automated recovery paths.',
    crossStageLinks: {
      deployment: ['svc-control-plane'],
    },
    sourceRefs: [
      {
        path: 'scripts/deployment/test_orchestrator_and_recovery.py',
        symbol: 'test_orchestrator_and_recovery',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'suite-load-k6-scenarios',
    name: 'k6 Load & Endurance Suite (scenario-a through scenario-d)',
    surfaceId: 'ops-and-load',
    filePath: 'load-tests/scenario-a-api-load.js',
    primaryCategory: 'k6-load-script',
    secondaryTags: ['unwired-from-ci', 'performance-testing'],
    executionRunner: 'k6-cli',
    ciGateStatus: 'unwired-from-ci',
    selectionCriteria: 'Covers API throughput, dispatch burst, suite endurance, and STOMP WebSocket fanout.',
    productionTargets: ['Control Plane REST & STOMP', 'RabbitMQ Dispatch'],
    infrastructureDependencies: ['infra-python-unittest-and-k6'],
    summary:
      'Four manual k6 scripts (scenario-a-api-load.js, scenario-b-dispatch-burst.js, scenario-c-suite-endurance.js, scenario-d-stomp-fanout.js).',
    crossStageLinks: {
      components: ['log-control-plane'],
    },
    sourceRefs: [
      {
        path: 'load-tests/scenario-a-api-load.js',
        symbol: 'scenario-a-api-load',
        lineRange: { start: 1, end: 74 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'load-tests/scenario-b-dispatch-burst.js',
        symbol: 'scenario-b-dispatch-burst',
        lineRange: { start: 1, end: 91 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
];

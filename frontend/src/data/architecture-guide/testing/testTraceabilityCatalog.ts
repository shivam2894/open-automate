import type { TestTraceabilityEntry } from './testingTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * End-to-end feature-to-test-to-CI traceability across 15 core OpenAutomate domains.
 * Explicitly distinguishes `verified`, `partially-verified`, and `not-found-in-current-repository`.
 */
export const TEST_TRACEABILITY_CATALOG: readonly TestTraceabilityEntry[] = [
  {
    id: 'trace-01-auth-rbac-idor',
    domain: 'Authentication, RBAC & Cross-Project Isolation',
    featureSummary: 'JWT/session auth, CSRF enforcement, role authorization, and cross-project IDOR protection.',
    verificationStatus: 'verified',
    productionComponents: ['SecurityConfig', 'AuthController', 'ProjectAuthorizationService'],
    testSuiteIds: ['suite-backend-cross-project-idor', 'suite-backend-stage8f-security'],
    additionalTestFiles: [
      'backend/src/test/java/com/openautomate/controller/Stage8E6ControllerRbacSecurityTest.java',
      'backend/src/test/java/com/openautomate/controller/Stage8E7ControllerRbacSecurityTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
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
    id: 'trace-02-schema-migrations',
    domain: 'Database Schema & Flyway Migrations',
    featureSummary: 'Flyway V1 baseline schema integrity and JPA entity mapping parity.',
    verificationStatus: 'verified',
    productionComponents: ['Flyway Migrations', 'JPA Entities'],
    testSuiteIds: ['suite-backend-v1-schema'],
    additionalTestFiles: [
      'backend/src/test/java/com/openautomate/persistence/DevDatabaseMigrationVerificationTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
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
    id: 'trace-03-ci-api-tokens',
    domain: 'CI/CD API Tokens & Headless Execution Triggers',
    featureSummary: 'Scoped API token authentication and Jenkins-style headless execution triggering.',
    verificationStatus: 'verified',
    productionComponents: ['ApiTokenAuthFilter', 'ExecutionController'],
    testSuiteIds: ['suite-backend-jenkins-cicd-workflow'],
    additionalTestFiles: [],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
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
    id: 'trace-04-grid-worker-handshake',
    domain: 'Grid Worker Registration & Handshake',
    featureSummary: 'Worker bootstrap token exchange, session token issuance, and control-plane HTTP client.',
    verificationStatus: 'verified',
    productionComponents: ['GridHandshakeController', 'WorkerControlPlaneClient'],
    testSuiteIds: ['suite-backend-grid-handshake', 'suite-worker-control-plane-client'],
    additionalTestFiles: [
      'worker/src/test/java/com/openautomate/worker/execution/Phase06ExecutionStartHandshakeTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
    crossStageLinks: {
      components: ['log-control-plane'],
      security: ['sec-worker', 'sec-backend'],
      observability: ['obs-comp-worker'],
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
    id: 'trace-05-cluster-leases-recovery',
    domain: 'Multi-Node Cluster Leases, Fencing & Recovery',
    featureSummary: 'Distributed locks, monotonic fencing tokens, leader election, and orphaned execution recovery.',
    verificationStatus: 'verified',
    productionComponents: ['ClusterExecutionLeaseService', 'ClusteredExecutionRecoveryService'],
    testSuiteIds: ['suite-backend-multinode-lease-fencing', 'suite-backend-clustered-recovery'],
    additionalTestFiles: [
      'backend/src/test/java/com/openautomate/integration/cluster/MultiNodeSchedulerLeaderElectionTest.java',
      'backend/src/test/java/com/openautomate/integration/cluster/MultiNodeDistributedLockTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
    crossStageLinks: {
      components: ['log-control-plane'],
      troubleshooting: ['diag-exec-stuck-queued'],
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
    id: 'trace-06-worker-execution-draining',
    domain: 'Worker Execution Runner, Cancellation & SIGUSR1 Draining',
    featureSummary: 'Remote execution staging, cooperative cancellation, and graceful SIGUSR1 draining.',
    verificationStatus: 'verified',
    productionComponents: ['RemoteExecutionRunner', 'WorkerLifecycleManager'],
    testSuiteIds: ['suite-worker-remote-runner', 'suite-worker-sigusr1-draining'],
    additionalTestFiles: [
      'worker/src/test/java/com/openautomate/worker/execution/WorkerCancellationThreadSafetyTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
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
    id: 'trace-07-flow-execution-engine',
    domain: 'Flow AST & Control-Flow Execution Engine',
    featureSummary: 'Conditional nodes, loops, component calls, and test-node tree walking.',
    verificationStatus: 'verified',
    productionComponents: ['FlowExecutionEngine', 'ConditionalNodeExecutor'],
    testSuiteIds: ['suite-exec-flow-e2e'],
    additionalTestFiles: [
      'execution-core/src/test/java/com/openautomate/service/execution/flow/ConditionalNodeExecutorTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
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
    id: 'trace-08-playwright-dom-assertions',
    domain: 'Playwright Browser Actions & Assertions',
    featureSummary: 'DOM interactions, frame resolution, waits, and browser assertions.',
    verificationStatus: 'verified',
    productionComponents: ['StepExecutor', 'PlaywrightAssertionEvaluator'],
    testSuiteIds: ['suite-exec-step-executor', 'suite-exec-playwright-assertion'],
    additionalTestFiles: [
      'execution-core/src/test/java/com/openautomate/service/execution/PlaywrightFrameResolutionTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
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
    id: 'trace-09-cross-browser-playwright-it',
    domain: 'Cross-Browser Playwright Network Mocking, Video & Permissions',
    featureSummary: 'Cross-browser route interception, video recording, and permission integration suites.',
    verificationStatus: 'partially-verified',
    productionComponents: ['NetworkRouteStrategyHandler', 'BrowserVideoManager'],
    testSuiteIds: ['suite-exec-cross-browser-network-mock'],
    additionalTestFiles: [
      'execution-core/src/test/java/com/openautomate/service/execution/PlaywrightCrossBrowserVideoRecordingIntegrationTest.java',
    ],
    executionMechanism: 'not-wired-in-pom',
    ciGateStageIds: [],
    gapNote:
      '10 *IntegrationTest.java files exist in execution-core but are not executed in CI because execution-core/pom.xml omits maven-failsafe-plugin (F14A-02).',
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
  {
    id: 'trace-10-git-project-sync',
    domain: 'Project Git Integration & Sync Controllers',
    featureSummary: 'Git branch, commit, pull/push controller endpoints and credential security.',
    verificationStatus: 'partially-verified',
    productionComponents: ['ProjectGitController', 'ProjectGitService'],
    testSuiteIds: ['suite-backend-project-git-controller'],
    additionalTestFiles: [
      'backend/src/test/java/com/openautomate/controller/Stage8E8GitSecurityTest.java',
      'backend/src/test/java/com/openautomate/service/git/GitWorkflowAcceptanceAuditTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: ['ci-stage-03-surefire'],
    gapNote:
      'ProjectGitControllerTest uses @WebMvcTest(addFilters = false); security is tested separately in Stage8E8GitSecurityTest.',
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
    id: 'trace-11-architecture-guide-and-frontend',
    domain: 'Frontend UI, Asset Audit & Architecture Guide Metadata',
    featureSummary: 'React console Vitest suites, bundle asset audit, and Architecture Guide metadata validators.',
    verificationStatus: 'partially-verified',
    productionComponents: ['ArchitectureGuidePage', 'validate-architecture-guide.mjs'],
    testSuiteIds: ['suite-frontend-stage13-metadata', 'suite-frontend-audit-assets'],
    additionalTestFiles: [
      'frontend/src/test/ArchitectureGuidePage.test.tsx',
      'frontend/src/test/Stage12TroubleshootingUI.test.tsx',
    ],
    executionMechanism: 'vitest-jsdom',
    ciGateStageIds: ['ci-stage-05-frontend-vitest'],
    gapNote:
      'Vitest runs in CI Stage 5, but `npm run validate:guide` and `audit-production-assets.mjs` CLI are not wired into Jenkinsfile (F14A-04).',
    crossStageLinks: {
      components: ['ctx-browser-spa'],
    },
    sourceRefs: [
      {
        path: 'frontend/src/test/Stage13ApiMetadata.test.tsx',
        symbol: 'Stage13ApiMetadata',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'trace-12-chrome-extension-recorder-spy',
    domain: 'Chrome Extension Recorder, Spy & Pairing',
    featureSummary: 'DOM recording, element spy, frame discovery, pairing protocol, and extension security.',
    verificationStatus: 'partially-verified',
    productionComponents: ['Extension Content Scripts', 'Extension Background Worker'],
    testSuiteIds: ['suite-extension-recorder', 'suite-extension-security-protocol'],
    additionalTestFiles: [
      'extension/src/test/spy.test.ts',
      'extension/src/test/pairing.test.ts',
    ],
    executionMechanism: 'vitest-node',
    ciGateStageIds: [],
    gapNote:
      '11 Vitest suites exist and pass locally, but extension tests are completely unwired from Jenkinsfile (F14A-04).',
    crossStageLinks: {
      components: ['ctx-extension'],
    },
    sourceRefs: [
      {
        path: 'extension/src/test/recorder.test.ts',
        symbol: 'recorder.test.ts',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'trace-13-deployment-verification-ops',
    domain: 'Deployment Orchestration & Verification Gates',
    featureSummary: 'Automated deployment preflight, health/telemetry gate checks, and rollback recovery.',
    verificationStatus: 'partially-verified',
    productionComponents: ['scripts/deployment/'],
    testSuiteIds: ['suite-ops-verify-gates', 'suite-ops-orchestrator-recovery'],
    additionalTestFiles: [],
    executionMechanism: 'python-unittest',
    ciGateStageIds: [],
    gapNote:
      '71 Python unittest methods exist across 2 files, but are not executed in Jenkinsfile (F14A-04).',
    crossStageLinks: {
      deployment: ['svc-control-plane'],
    },
    sourceRefs: [
      {
        path: 'scripts/deployment/test_verify_gates.py',
        symbol: 'test_verify_gates.py',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'trace-14-dataset-snapshot-concurrency',
    domain: 'Concurrent Dataset Snapshot Consistency & Trace Suppression',
    featureSummary: 'Empty 0-byte placeholder files on disk without implemented test coverage.',
    verificationStatus: 'not-found-in-current-repository',
    productionComponents: ['DatasetSnapshotService', 'SensitivityClassifier'],
    testSuiteIds: ['suite-backend-empty-placeholders'],
    additionalTestFiles: [
      'backend/src/test/java/com/openautomate/service/execution/EndToEndSensitivityAndTraceSuppressionIntegrationTest.java',
    ],
    executionMechanism: 'maven-surefire',
    ciGateStageIds: [],
    gapNote:
      'Both ConcurrentDatasetSnapshotConsistencyTest.java and EndToEndSensitivityAndTraceSuppressionIntegrationTest.java are 0-byte empty placeholder files (F14A-05).',
    crossStageLinks: {
      components: ['log-control-plane'],
    },
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/data/ConcurrentDatasetSnapshotConsistencyTest.java',
        symbol: 'Empty 0-byte placeholder',
        lineRange: { start: 1, end: 1 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'trace-15-frontend-browser-e2e',
    domain: 'Frontend Live Browser End-to-End (Playwright) Suites',
    featureSummary: 'Full-stack browser E2E tests driving the React SPA against a live Control Plane.',
    verificationStatus: 'not-found-in-current-repository',
    productionComponents: ['frontend/'],
    testSuiteIds: ['suite-load-k6-scenarios'],
    additionalTestFiles: [],
    executionMechanism: 'k6-cli',
    ciGateStageIds: [],
    gapNote:
      '0 frontend Playwright E2E suites exist in frontend/ (all 79 frontend tests run in jsdom). Load testing relies on manual k6 scripts.',
    crossStageLinks: {
      components: ['ctx-browser-spa'],
    },
    sourceRefs: [
      {
        path: 'frontend/package.json',
        symbol: 'frontend dependencies',
        lineRange: { start: 1, end: 47 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];

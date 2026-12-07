import type { TestingPlaybookEntry } from './testingTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Practical, command-grounded verification playbooks for OpenAutomate developers and CI maintainers.
 */
export const TESTING_PLAYBOOKS: readonly TestingPlaybookEntry[] = [
  {
    id: 'playbook-backend-surefire-unit',
    title: 'Run Fast Backend Unit & Controller Slice Tests',
    audience: 'developer',
    surfaces: ['backend'],
    preconditions: [
      'JDK and Maven installed.',
      'Target a specific unit or @WebMvcTest class to avoid triggering the 27 @SpringBootTest classes named *Test.java.',
    ],
    commands: [
      'mvn -pl backend test -Dtest=ExecutionControllerTest',
    ],
    expectedSignals: [
      'Maven Surefire reports Tests run > 0, Failures: 0, Errors: 0 without needing external DB/Redis/RabbitMQ.',
    ],
    caveats: [
      'Running unfiltered `mvn -pl backend test` will also execute 27 @SpringBootTest classes that require PostgreSQL, Redis, and RabbitMQ.',
    ],
    sourceRefs: [
      {
        path: 'backend/pom.xml',
        symbol: 'maven-surefire-plugin',
        lineRange: { start: 1, end: 289 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-backend-failsafe-integration',
    title: 'Run Backend Failsafe Integration Suites',
    audience: 'developer',
    surfaces: ['backend'],
    preconditions: [
      'PostgreSQL test database (name ending in _test), dual Redis (6379/6380), and RabbitMQ running per application-test.properties.',
    ],
    commands: [
      'mvn -pl backend failsafe:integration-test failsafe:verify -B',
    ],
    expectedSignals: [
      'All 85 *IntegrationTest.java suites execute under Failsafe and pass verification.',
    ],
    caveats: [
      'Testcontainers is not used; services must be running externally.',
    ],
    sourceRefs: [
      {
        path: 'backend/src/test/resources/application-test.properties',
        symbol: 'application-test.properties',
        lineRange: { start: 1, end: 80 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-backend-multinode-cluster',
    title: 'Run Multi-Node Cluster Harness Tests',
    audience: 'developer',
    surfaces: ['backend'],
    preconditions: [
      'PostgreSQL and Redis test services running; sufficient JVM heap for multiple Spring contexts.',
    ],
    commands: [
      'mvn -pl backend test -Dtest="MultiNode*Test"',
    ],
    expectedSignals: [
      'All 7 MultiNode*Test suites boot ClusterTestNode instances and verify distributed locks/fencing/recovery.',
    ],
    caveats: [
      'Slower startup due to multiple Spring contexts inside one JVM.',
    ],
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/integration/cluster/ClusterTestHarness.java',
        symbol: 'ClusterTestHarness',
        lineRange: { start: 1, end: 251 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'playbook-exec-core-surefire',
    title: 'Run Execution Core Surefire & Flow Engine Tests',
    audience: 'developer',
    surfaces: ['execution-core'],
    preconditions: [
      'Playwright browser binaries installed for the 25 Playwright *Test.java suites.',
    ],
    commands: [
      'mvn -pl execution-core test',
    ],
    expectedSignals: [
      '39 *Test.java suites (14 non-Playwright + 25 Playwright) execute via Surefire.',
    ],
    caveats: [
      'Does NOT run the 10 *IntegrationTest.java suites because execution-core/pom.xml lacks maven-failsafe-plugin.',
    ],
    sourceRefs: [
      {
        path: 'execution-core/pom.xml',
        symbol: 'execution-core POM',
        lineRange: { start: 1, end: 77 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-exec-core-skipped-it',
    title: 'Explicitly Run Skipped Execution Core *IntegrationTest Suites',
    audience: 'developer',
    surfaces: ['execution-core'],
    preconditions: [
      'Playwright Chromium/Firefox/WebKit binaries installed.',
    ],
    commands: [
      'mvn -pl execution-core test -Dtest="*IntegrationTest"',
    ],
    expectedSignals: [
      'Executes the 10 Playwright *IntegrationTest.java suites (72 @Test annotations) normally skipped by Surefire.',
    ],
    caveats: [
      'Workaround required until maven-failsafe-plugin is configured in execution-core/pom.xml (F14A-02).',
    ],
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
    id: 'playbook-worker-unit',
    title: 'Run Grid Worker Unit & Handshake Suites',
    audience: 'developer',
    surfaces: ['worker'],
    preconditions: [
      'JDK and Maven installed; no external backend or DB required.',
    ],
    commands: [
      'mvn -pl worker test',
    ],
    expectedSignals: [
      'All 16 worker test classes (83 @Test annotations) pass using embedded JDK HttpServer.',
    ],
    caveats: [
      '0 *IntegrationTest.java files exist in worker.',
    ],
    sourceRefs: [
      {
        path: 'worker/pom.xml',
        symbol: 'worker POM',
        lineRange: { start: 1, end: 140 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-frontend-vitest',
    title: 'Run Full Frontend Vitest Suite Deterministically',
    audience: 'developer',
    surfaces: ['frontend'],
    preconditions: [
      'Node.js and npm dependencies installed (`cd frontend && npm ci`).',
    ],
    commands: [
      'cd frontend && npm test -- --run --testTimeout=15000',
    ],
    expectedSignals: [
      'All 79 Vitest suites pass in jsdom without 5000ms timeout flakes.',
    ],
    caveats: [
      'Passing `--testTimeout=15000` is recommended for large ArchitectureGuidePage suites.',
    ],
    sourceRefs: [
      {
        path: 'frontend/vite.config.ts',
        symbol: 'defineConfig.test',
        lineRange: { start: 1, end: 37 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-frontend-guide-and-assets',
    title: 'Validate Architecture Guide Metadata & Production Bundle Assets',
    audience: 'developer',
    surfaces: ['frontend'],
    preconditions: [
      'Frontend dependencies installed; run `npm run build` before asset audit.',
    ],
    commands: [
      'cd frontend && npm run validate:guide',
      'cd frontend && npm run build && node scripts/audit-production-assets.mjs',
    ],
    expectedSignals: [
      'validate:guide prints JSON validation summary with 0 errors; asset auditor exits 0.',
    ],
    caveats: [
      'Both commands are local/manual gates not yet wired into Jenkinsfile Stage 5 (F14A-04).',
    ],
    sourceRefs: [
      {
        path: 'frontend/package.json',
        symbol: 'validate:guide',
        lineRange: { start: 1, end: 47 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'frontend/scripts/audit-production-assets.mjs',
        symbol: 'audit-production-assets',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-extension-vitest',
    title: 'Run Chrome Extension Vitest Suites',
    audience: 'developer',
    surfaces: ['extension'],
    preconditions: [
      'Node.js and extension npm dependencies installed (`cd extension && npm ci`).',
    ],
    commands: [
      'cd extension && npm test',
    ],
    expectedSignals: [
      'All 11 Vitest suites pass in Node environment.',
    ],
    caveats: [
      'Must be run manually or added to CI; Jenkinsfile does not run extension tests (F14A-04).',
    ],
    sourceRefs: [
      {
        path: 'extension/package.json',
        symbol: 'scripts.test',
        lineRange: { start: 1, end: 21 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-python-deployment-tests',
    title: 'Run Python Deployment Gate & Orchestrator Unittests',
    audience: 'release-operator',
    surfaces: ['ops-and-load'],
    preconditions: [
      'Python 3 installed.',
    ],
    commands: [
      'python3 -m unittest discover -s scripts/deployment -p "test_*.py"',
    ],
    expectedSignals: [
      'All 71 test methods across test_verify_gates.py and test_orchestrator_and_recovery.py pass.',
    ],
    caveats: [
      'Not wired into Jenkinsfile (F14A-04).',
    ],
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
    id: 'playbook-k6-load-scenarios',
    title: 'Run k6 Load & STOMP Fanout Scenarios',
    audience: 'release-operator',
    surfaces: ['ops-and-load'],
    preconditions: [
      'k6 CLI installed and target OpenAutomate staging stack reachable.',
    ],
    commands: [
      'k6 run load-tests/scenario-a-api-load.js',
      'k6 run load-tests/scenario-b-dispatch-burst.js',
    ],
    expectedSignals: [
      'k6 prints p95 latency, error rate, and threshold pass/fail summary.',
    ],
    caveats: [
      'Manual performance harness only; never executed in Jenkinsfile.',
    ],
    sourceRefs: [
      {
        path: 'load-tests/scenario-a-api-load.js',
        symbol: 'scenario-a-api-load',
        lineRange: { start: 1, end: 74 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'playbook-ci-static-analysis-audit',
    title: 'Diagnose Jenkins Stage 2 Static Analysis Failure',
    audience: 'ci-maintainer',
    surfaces: ['backend', 'frontend'],
    preconditions: [
      'Access to Jenkins build logs or local Maven/npm environment.',
    ],
    commands: [
      'cd frontend && npm run lint && npm run typecheck',
    ],
    expectedSignals: [
      'Frontend lint & typecheck pass cleanly; Maven `checkstyle:check spotbugs:check` fails unless plugins are configured in pom.xml.',
    ],
    caveats: [
      'Root Jenkinsfile is an unused legacy CI file (canonical pipeline is Jenkinsfile.deploy); root pom.xml lacks checkstyle/spotbugs plugin definitions (F14A-01).',
    ],
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: 'Backend Static Analysis',
        lineRange: { start: 73, end: 88 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];

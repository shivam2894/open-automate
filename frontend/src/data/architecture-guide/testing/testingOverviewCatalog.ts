import type { TestingSurfaceSummary } from './testingTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Reconciled, mutually exclusive inventory of all 6 testing surfaces in OpenAutomate.
 * Every surface's `primaryCategories` sum exactly to `totalTestFiles` without double-counting.
 */
export const TESTING_SURFACES: readonly TestingSurfaceSummary[] = [
  {
    id: 'backend',
    name: 'Backend Control Plane (Java / Spring Boot)',
    directory: 'backend/src/test/java',
    buildTool: 'Maven (Surefire + Failsafe)',
    totalTestFiles: 231,
    primaryCategories: [
      {
        category: 'spring-boot-test',
        label: '@SpringBootTest Full Context',
        fileCount: 112,
        description:
          'Full Spring Boot application context tests against real PostgreSQL, Redis, and RabbitMQ (85 *IntegrationTest.java run by Failsafe + 27 *Test.java run by Surefire).',
      },
      {
        category: 'mockito-unit',
        label: 'Mockito Unit Tests',
        fileCount: 48,
        description:
          'Isolated unit tests using Mockito mocks without booting Spring Boot.',
      },
      {
        category: 'plain-junit-unit',
        label: 'Plain JUnit 5 Unit Tests',
        fileCount: 44,
        description:
          'Pure JUnit 5 unit tests without Spring context or Mockito.',
      },
      {
        category: 'web-mvc-test',
        label: '@WebMvcTest Controller Slices',
        fileCount: 16,
        description:
          'MockMvc controller slice tests (note: most configure @AutoConfigureMockMvc(addFilters = false) and mock services).',
      },
      {
        category: 'multi-node-harness',
        label: 'Multi-Node Cluster Harness Tests',
        fileCount: 7,
        description:
          'In-JVM multi-node cluster coordination tests using ClusterTestHarness and ClusterTestNode against shared PostgreSQL/Redis.',
      },
      {
        category: 'harness',
        label: 'Test Support Harness Classes',
        fileCount: 2,
        description:
          'Reusable harness infrastructure classes (ClusterTestHarness.java, ClusterTestNode.java) rather than standalone test suites.',
      },
      {
        category: 'placeholder-empty',
        label: 'Empty Placeholder Files (0 bytes)',
        fileCount: 2,
        description:
          'Zero-byte empty files on disk (ConcurrentDatasetSnapshotConsistencyTest.java and EndToEndSensitivityAndTraceSuppressionIntegrationTest.java).',
      },
    ],
    secondaryTags: [
      {
        tag: 'failsafe-integration-suffix',
        fileCount: 85,
        note: 'All 85 *IntegrationTest.java files are @SpringBootTest classes executed in the Maven verify/Failsafe phase.',
      },
      {
        tag: 'surefire-spring-boot-overlap',
        fileCount: 27,
        note: '27 @SpringBootTest classes end in *Test.java instead of *IntegrationTest.java and therefore run during Surefire unit phase.',
      },
    ],
    caseMetric: {
      count: 1581,
      unit: 'junit-test-annotations',
      note: 'Total @Test, @ParameterizedTest, and @RepeatedTest method annotations counted across backend/src/test/java.',
    },
    runners: ['maven-surefire', 'maven-failsafe'],
    keyNotes: [
      '0 @DataJpaTest slices and 0 Testcontainers usage despite testcontainers-bom 1.20.4 declared in root pom.xml.',
      'Requires local/CI PostgreSQL with _test database naming guard, dual Redis (6379/6380), and RabbitMQ for @SpringBootTest runs.',
    ],
    sourceRefs: [
      {
        path: 'backend/pom.xml',
        symbol: 'maven-surefire-plugin / maven-failsafe-plugin',
        lineRange: { start: 1, end: 289 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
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
    id: 'execution-core',
    name: 'Execution Core (Playwright Engine & Flow Runtime)',
    directory: 'execution-core/src/test/java',
    buildTool: 'Maven (Surefire only — Failsafe not configured)',
    totalTestFiles: 49,
    primaryCategories: [
      {
        category: 'playwright-browser',
        label: 'Playwright Browser-Dependent Tests',
        fileCount: 28,
        description:
          'Files that launch a real Playwright browser (338 @Test annotations: 18 Surefire *Test.java [266] + 10 unexecuted *IntegrationTest.java [72]).',
      },
      {
        category: 'non-playwright-unit',
        label: 'Browser-Independent Unit Tests',
        fileCount: 21,
        description:
          'Files requiring no installed browser (174 @Test annotations: 14 zero-Playwright unit files + 6 Mockito-mocked Playwright files + 1 comment-only reference).',
      },
    ],
    secondaryTags: [
      {
        tag: 'excluded-integration-suffix',
        fileCount: 10,
        note: '10 Playwright *IntegrationTest.java files (72 @Test annotations) are excluded by default Surefire naming rules while execution-core/pom.xml omits maven-failsafe-plugin.',
      },
      {
        tag: 'surefire-playwright-tests',
        fileCount: 18,
        note: '18 browser-launching Playwright *Test.java files (266 @Test annotations) run directly under Maven Surefire.',
      },
      {
        tag: 'mocked-playwright-unit',
        fileCount: 6,
        note: '6 unit suites import com.microsoft.playwright types only as Mockito mocks without launching a browser (86 @Test annotations).',
      },
    ],
    caseMetric: {
      count: 512,
      unit: 'junit-test-annotations',
      note: 'Total @Test, @ParameterizedTest, and @RepeatedTest annotations across execution-core/src/test/java (338 browser-dependent + 174 browser-independent).',
    },
    runners: ['maven-surefire', 'not-wired-in-pom'],
    keyNotes: [
      'execution-core/pom.xml does not configure maven-failsafe-plugin, leaving 10 *IntegrationTest.java files unexecuted in mvn verify.',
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
    id: 'worker',
    name: 'Grid Worker Agent (Java)',
    directory: 'worker/src/test/java',
    buildTool: 'Maven (Surefire)',
    totalTestFiles: 16,
    primaryCategories: [
      {
        category: 'plain-junit-unit',
        label: 'Worker Unit & Embedded HTTP Tests',
        fileCount: 16,
        description:
          'Unit and lifecycle/client tests using JUnit 5, Mockito, and JDK com.sun.net.httpserver.HttpServer.',
      },
    ],
    secondaryTags: [
      {
        tag: 'integration-suffix-files',
        fileCount: 0,
        note: '0 *IntegrationTest.java files exist in worker/src/test/java.',
      },
    ],
    caseMetric: {
      count: 83,
      unit: 'junit-test-annotations',
      note: 'Total @Test, @ParameterizedTest, and @RepeatedTest annotations across worker/src/test/java.',
    },
    runners: ['maven-surefire'],
    keyNotes: [
      'Uses JDK built-in HttpServer for ControlPlaneClient and execution start handshake tests without booting the backend.',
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
    id: 'frontend',
    name: 'Frontend Web Console (React + Vite + Vitest)',
    directory: 'frontend/src',
    buildTool: 'Vite + Vitest (jsdom)',
    totalTestFiles: 79,
    primaryCategories: [
      {
        category: 'vitest-suite',
        label: 'Vitest Component, Hook & Metadata Suites',
        fileCount: 79,
        description:
          'Vitest suites running in jsdom environment covering UI components, hooks, architecture guide metadata/UI, and asset audits.',
      },
    ],
    secondaryTags: [
      {
        tag: 'playwright-e2e-suites',
        fileCount: 0,
        note: '0 frontend browser E2E test suites exist in frontend/.',
      },
    ],
    caseMetric: {
      count: 602,
      unit: 'vitest-test-calls',
      note: 'Static count of it(/test( declarations across the 79 pre-Stage-14B frontend test files; Vitest expands dynamic it.each/loop cases to 615 executed tests across those 79 files.',
    },
    runners: ['vitest-jsdom'],
    keyNotes: [
      'vitest default timeout is 5000ms (unset in vite.config.ts); heavy ArchitectureGuidePage tests benefit from --testTimeout=15000.',
      'validate:guide and audit-production-assets.mjs are present in frontend/scripts/ but not wired into Jenkinsfile.',
    ],
    sourceRefs: [
      {
        path: 'frontend/package.json',
        symbol: 'scripts.test / scripts.validate:guide',
        lineRange: { start: 1, end: 47 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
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
    id: 'extension',
    name: 'Browser Recorder & Spy Extension (TypeScript + Vitest)',
    directory: 'extension/src/test',
    buildTool: 'Vitest (Node environment)',
    totalTestFiles: 11,
    primaryCategories: [
      {
        category: 'vitest-suite',
        label: 'Vitest Extension Protocol & Recorder Suites',
        fileCount: 11,
        description:
          'Vitest suites testing Chrome extension recorder, spy, pairing, protocol, storage, security, and manifest build outputs.',
      },
    ],
    secondaryTags: [
      {
        tag: 'ci-wiring',
        fileCount: 11,
        note: 'All 11 extension test files are completely unwired from Jenkinsfile.',
      },
    ],
    caseMetric: {
      count: 204,
      unit: 'vitest-test-calls',
      note: 'Static count of it(/test( calls across 11 test files (4,672 total lines) in extension/src/test.',
    },
    runners: ['vitest-node'],
    keyNotes: [
      'Runs via `npm test` inside extension/ (`vitest run --environment node`), not executed in Jenkinsfile.',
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
    id: 'ops-and-load',
    name: 'Deployment Verification & Load Testing (Python + k6)',
    directory: 'scripts/deployment & load-tests',
    buildTool: 'Python unittest + k6 CLI',
    totalTestFiles: 6,
    primaryCategories: [
      {
        category: 'python-unittest-suite',
        label: 'Deployment Gate & Orchestrator Python Tests',
        fileCount: 2,
        description:
          'Python unittest suites verifying deployment verification gates, orchestrator state transitions, and recovery logic.',
      },
      {
        category: 'k6-load-script',
        label: 'k6 Performance & Endurance Scenarios',
        fileCount: 4,
        description:
          'k6 load-testing scripts (scenario-a through scenario-d) for API load, dispatch burst, suite endurance, and STOMP fanout.',
      },
    ],
    secondaryTags: [
      {
        tag: 'unwired-from-ci',
        fileCount: 6,
        note: 'Neither Python deployment unittests nor k6 load scripts are wired into Jenkinsfile.',
      },
    ],
    caseMetric: {
      count: 71,
      unit: 'python-unittest-methods',
      note: '71 def test_* methods across the 2 Python unittest files; k6 scenarios are 4 separate load-test scripts.',
    },
    runners: ['python-unittest', 'k6-cli'],
    keyNotes: [
      'load-tests/ also contains 2 shared helper modules (common/auth.js, common/config.js) alongside the 4 scenario scripts.',
    ],
    sourceRefs: [
      {
        path: 'scripts/deployment/test_verify_gates.py',
        symbol: 'Deployment gate unit tests',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'load-tests/scenario-a-api-load.js',
        symbol: 'k6 API load scenario',
        lineRange: { start: 1, end: 74 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
];

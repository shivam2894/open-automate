import type { TestInfrastructureItem } from './testingTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Verified test infrastructure components, isolation guards, and runtime environments.
 */
export const TEST_INFRASTRUCTURE_CATALOG: readonly TestInfrastructureItem[] = [
  {
    id: 'infra-postgres-test-guard',
    name: 'PostgreSQL Dedicated Test Database & _test Safety Guard',
    category: 'database',
    surfaces: ['backend'],
    summary:
      'Backend @SpringBootTest suites connect to a real PostgreSQL instance configured in application-test.properties rather than an in-memory H2 database.',
    configurationDetails: [
      'Uses spring.datasource.url targeting PostgreSQL test database (name ending in _test).',
      'Root pom.xml declares testcontainers-bom 1.20.4, but zero backend test classes instantiate Testcontainers.',
    ],
    safetyGuards: [
      'Test datasource configuration enforces a _test database naming convention to prevent accidental execution against development/production schemas.',
    ],
    knownLimitations: [
      'Requires an externally running PostgreSQL instance before running mvn test or mvn verify.',
      '0 @DataJpaTest repository slice tests exist; persistence tests boot the full Spring Boot context.',
    ],
    sourceRefs: [
      {
        path: 'backend/src/test/resources/application-test.properties',
        symbol: 'spring.datasource.*',
        lineRange: { start: 1, end: 80 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'pom.xml',
        symbol: 'testcontainers-bom',
        lineRange: { start: 1, end: 160 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'infra-flyway-schema-validation',
    name: 'Flyway V1 Baseline Schema Validation',
    category: 'database',
    surfaces: ['backend'],
    summary:
      'Dedicated integration test validates Flyway database migrations and Hibernate entity schema alignment against PostgreSQL.',
    configurationDetails: [
      'V1BaselineSchemaValidationTest boots Spring Boot with Flyway enabled and verifies schema integrity.',
    ],
    safetyGuards: [
      'Catches JPA entity vs Flyway SQL migration drift before runtime deployment.',
    ],
    knownLimitations: [
      'Named *Test.java rather than *IntegrationTest.java, so it executes during Surefire phase instead of Failsafe.',
    ],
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
    id: 'infra-dual-redis',
    name: 'Dual Redis Instances (Ports 6379 & 6380)',
    category: 'messaging',
    surfaces: ['backend'],
    summary:
      'Backend integration tests exercise both primary Redis cache/session state and secondary Redis pub/sub or cluster coordination.',
    configurationDetails: [
      'application-test.properties configures Redis connectivity for session/cache and pub/sub workloads.',
    ],
    safetyGuards: [
      'Dedicated test database/keyspace isolation prevents polluting non-test Redis keys when run against local test containers.',
    ],
    knownLimitations: [
      'Full @SpringBootTest runs fail if required Redis services are unavailable locally or in Jenkins.',
    ],
    sourceRefs: [
      {
        path: 'backend/src/test/resources/application-test.properties',
        symbol: 'spring.data.redis.*',
        lineRange: { start: 1, end: 80 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'infra-rabbitmq-broker',
    name: 'RabbitMQ AMQP Test Broker',
    category: 'messaging',
    surfaces: ['backend'],
    summary:
      'Backend integration tests publish and consume execution dispatch, heartbeat, and cancellation messages through a real RabbitMQ broker.',
    configurationDetails: [
      'Configured in application-test.properties for AMQP test queues and exchanges.',
    ],
    safetyGuards: [
      'Test virtual host / queue naming isolates test dispatch traffic.',
    ],
    knownLimitations: [
      'Requires live RabbitMQ broker for @SpringBootTest execution.',
    ],
    sourceRefs: [
      {
        path: 'backend/src/test/resources/application-test.properties',
        symbol: 'spring.rabbitmq.*',
        lineRange: { start: 1, end: 80 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'infra-cluster-test-harness',
    name: 'In-JVM ClusterTestHarness & ClusterTestNode',
    category: 'cluster-harness',
    surfaces: ['backend'],
    summary:
      'Spawns multiple Spring Boot control-plane node contexts inside one JVM to verify distributed locks, fencing tokens, leader election, and crash recovery.',
    configurationDetails: [
      'ClusterTestHarness orchestrates ClusterTestNode instances sharing PostgreSQL and Redis.',
      'Used by 7 MultiNode*Test classes covering registration, resilience, locks, leases, recovery, schedules, and leader election.',
    ],
    safetyGuards: [
      'Programmatic node teardown closes Spring contexts and frees ports after each test.',
    ],
    knownLimitations: [
      'High memory and startup cost because multiple Spring contexts boot concurrently in-JVM.',
    ],
    sourceRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/integration/cluster/ClusterTestHarness.java',
        symbol: 'ClusterTestHarness',
        lineRange: { start: 1, end: 251 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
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
    id: 'infra-playwright-java',
    name: 'Playwright 1.49.0 Browser Runtime (Chromium / Firefox / WebKit)',
    category: 'browser',
    surfaces: ['execution-core'],
    summary:
      'Execution Core runs 35 Playwright-backed test classes exercising real browser DOM, frames, permissions, console telemetry, network mocking, and video recording.',
    configurationDetails: [
      '25 Playwright *Test.java classes run directly under Maven Surefire.',
      '10 Playwright *IntegrationTest.java classes require explicit Failsafe or -Dtest invocation because execution-core/pom.xml omits Failsafe.',
    ],
    safetyGuards: [
      'Tests create isolated browser contexts and @TempDir directories for recordings/artifacts.',
    ],
    knownLimitations: [
      'Requires Playwright browser binaries installed on the host/CI agent.',
    ],
    sourceRefs: [
      {
        path: 'execution-core/pom.xml',
        symbol: 'playwright dependency',
        lineRange: { start: 1, end: 77 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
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
    id: 'infra-jdk-http-server',
    name: 'Embedded JDK HttpServer & Mockito Isolation',
    category: 'mocking-and-http',
    surfaces: ['worker', 'backend'],
    summary:
      'Worker client/handshake tests use JDK com.sun.net.httpserver.HttpServer for realistic HTTP contract testing without starting the backend.',
    configurationDetails: [
      'WorkerControlPlaneClientTest and Phase06ExecutionStartHandshakeTest bind ephemeral localhost ports.',
      'Backend uses Mockito in 48 unit suites and MockMvc (@WebMvcTest with addFilters = false) in 16 controller slices.',
    ],
    safetyGuards: [
      'Ephemeral port 0 binding prevents port collisions in parallel builds.',
    ],
    knownLimitations: [
      'Backend @WebMvcTest slices disable Spring Security filters (addFilters = false), so security enforcement must be verified in full @SpringBootTest security tests.',
    ],
    sourceRefs: [
      {
        path: 'worker/src/test/java/com/openautomate/worker/net/WorkerControlPlaneClientTest.java',
        symbol: 'WorkerControlPlaneClientTest',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'backend/src/test/java/com/openautomate/controller/ExecutionControllerTest.java',
        symbol: '@WebMvcTest(addFilters = false)',
        lineRange: { start: 1, end: 100 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'infra-vitest-jsdom-and-node',
    name: 'Vitest jsdom (Frontend) & Node (Extension) Environments',
    category: 'js-runtime',
    surfaces: ['frontend', 'extension'],
    summary:
      'Frontend runs 79 Vitest suites in jsdom with @testing-library/react; Extension runs 11 Vitest suites in Node.',
    configurationDetails: [
      'Frontend vite.config.ts sets environment: jsdom, globals: true, setupFiles: ./src/test/setup.ts.',
      'Extension package.json invokes `vitest run --environment node`.',
    ],
    safetyGuards: [
      'Frontend asset and Architecture Guide validators enforce bundle and metadata integrity locally.',
    ],
    knownLimitations: [
      'Frontend default 5000ms test timeout can be tight for large ArchitectureGuidePage suites unless --testTimeout=15000 is passed.',
      'Extension Vitest suites are not executed by Jenkinsfile.',
    ],
    sourceRefs: [
      {
        path: 'frontend/vite.config.ts',
        symbol: 'test config',
        lineRange: { start: 1, end: 37 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'extension/package.json',
        symbol: 'vitest run --environment node',
        lineRange: { start: 1, end: 21 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'infra-python-unittest-and-k6',
    name: 'Python Deployment Unittest & k6 Load Harness',
    category: 'ops-and-load',
    surfaces: ['ops-and-load'],
    summary:
      'Deployment verification gates and recovery orchestrator are tested via Python unittest; performance scenarios use k6 CLI.',
    configurationDetails: [
      'test_verify_gates.py (870 lines) and test_orchestrator_and_recovery.py (2,128 lines) test deployment automation.',
      '4 k6 scripts (scenario-a through scenario-d) target API, dispatch burst, suite endurance, and STOMP fanout.',
    ],
    safetyGuards: [
      'Python tests mock subprocess/Docker calls for deterministic local execution.',
    ],
    knownLimitations: [
      'Both Python deployment tests and k6 scripts are manual/unwired in Jenkinsfile.',
    ],
    sourceRefs: [
      {
        path: 'scripts/deployment/test_orchestrator_and_recovery.py',
        symbol: 'Orchestrator & recovery tests',
        lineRange: { start: 1, end: 120 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'load-tests/scenario-d-stomp-fanout.js',
        symbol: 'k6 STOMP fanout scenario',
        lineRange: { start: 1, end: 149 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
];

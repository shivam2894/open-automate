import { STAGE_0_BASELINE_SHA } from './sourceLinks';
import type { OnboardingStep } from './types';

export const ONBOARDING_STEPS: readonly OnboardingStep[] = [
  {
    id: 'onb-01-product',
    stepNumber: 1,
    title: 'Understand the 5-Area Platform Layout',
    learningObjective: 'Distinguish the 3 Maven reactor modules from the 2 npm/Vite frontend projects.',
    explanation:
      'OpenAutomate is split into execution-core, backend (Control Plane), and worker (Maven reactor in pom.xml), plus frontend (React SPA) and extension (Chrome MV3) built with npm/Vite.',
    estimatedMinutes: 5,
    keyPaths: ['pom.xml', 'frontend/package.json', 'extension/package.json'],
    sourceRefs: [
      {
        path: 'pom.xml',
        symbol: 'openautomate-parent',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      },
    ],
    nextStepId: 'onb-02-frontend',
    relatedViewId: 'system-context',
  },
  {
    id: 'onb-02-frontend',
    stepNumber: 2,
    title: 'Trace the React SPA & Routing Guards',
    learningObjective: 'See how routes, ProtectedRoute, AdminRoute, and DevAdminRoute protect workspaces and admin consoles.',
    explanation:
      'frontend/src/App.tsx mounts public /login, authenticated workspace routes inside AppLayout, and role-gated /admin/* consoles using cookie-based JSESSIONID + X-XSRF-TOKEN requests in client.ts.',
    estimatedMinutes: 8,
    keyPaths: ['frontend/src/App.tsx', 'frontend/src/components/layout/AppLayout.tsx', 'frontend/src/api/client.ts'],
    sourceRefs: [
      {
        path: 'frontend/src/App.tsx',
        symbol: 'App',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'entry-point',
      },
      {
        path: 'frontend/src/api/client.ts',
        symbol: 'authFetch',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    nextStepId: 'onb-03-control-plane',
    relatedViewId: 'logical-architecture',
  },
  {
    id: 'onb-03-control-plane',
    stepNumber: 3,
    title: 'Explore the Spring Boot Control Plane',
    learningObjective: 'Understand the executable WAR entry point, 40 controllers, and SecurityFilterChain.',
    explanation:
      'OpenAutomateApplication boots Spring Boot 4.1.2 on Java 21. SecurityConfig enforces session + CSRF, oat_ API tokens, and owk_ worker bootstrap auth across 40 REST/STOMP controllers.',
    estimatedMinutes: 10,
    keyPaths: [
      'backend/src/main/java/com/openautomate/OpenAutomateApplication.java',
      'backend/src/main/java/com/openautomate/config/SecurityConfig.java',
    ],
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/OpenAutomateApplication.java',
        symbol: 'OpenAutomateApplication',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'entry-point',
      },
      {
        path: 'backend/src/main/java/com/openautomate/config/SecurityConfig.java',
        symbol: 'securityFilterChain',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      },
    ],
    nextStepId: 'onb-04-execution-core',
    relatedViewId: 'logical-architecture',
  },
  {
    id: 'onb-04-execution-core',
    stepNumber: 4,
    title: 'Learn the Shared Execution Core & TestNode AST',
    learningObjective: 'Understand how both Local and Grid runs execute polymorphic TestNode flows.',
    explanation:
      'execution-core defines the 9-subtype TestNode AST, FlowExecutionEngine, StepExecutor, BrowserSessionContext, ExecutionGuard, and ConsoleLogMasker—shared identically by backend and worker.',
    estimatedMinutes: 12,
    keyPaths: [
      'execution-core/src/main/java/com/openautomate/model/flow/TestNode.java',
      'execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java',
    ],
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/model/flow/TestNode.java',
        symbol: 'TestNode',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'component',
      },
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java',
        symbol: 'FlowExecutionEngine',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    nextStepId: 'onb-05-worker',
    relatedViewId: 'logical-architecture',
  },
  {
    id: 'onb-05-worker',
    stepNumber: 5,
    title: 'Understand the Headless Worker Daemon',
    learningObjective: 'Verify why Workers poll over HTTP/HTTPS instead of consuming RabbitMQ directly.',
    explanation:
      'WorkerApplication sets WebApplicationType.NONE and excludes RabbitAutoConfiguration. WorkerLifecycleManager polls Control Plane via WorkerControlPlaneClient, executes tests in RemoteExecutionRunner, and uploads artifacts.',
    estimatedMinutes: 8,
    keyPaths: [
      'worker/src/main/java/com/openautomate/worker/WorkerApplication.java',
      'worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java',
    ],
    sourceRefs: [
      {
        path: 'worker/src/main/java/com/openautomate/worker/WorkerApplication.java',
        symbol: 'WorkerApplication',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'entry-point',
      },
    ],
    nextStepId: 'onb-06-local-vs-grid',
    relatedViewId: 'logical-architecture',
  },
  {
    id: 'onb-06-local-vs-grid',
    stepNumber: 6,
    title: 'Compare Local vs. Grid Execution Paths',
    learningObjective: 'Trace when Control Plane runs Playwright locally versus dispatching to the Grid.',
    explanation:
      'Local runs execute in-process via ExecutionService. Grid runs enqueue into execution_dispatch_queue, enforce the 7-tier lock order in CanonicalExecutionCoordinationService, and coordinate worker claims and fencing.',
    estimatedMinutes: 10,
    keyPaths: [
      'backend/src/main/java/com/openautomate/service/execution/ExecutionService.java',
      'backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java',
    ],
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionService.java',
        symbol: 'ExecutionService',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
      {
        path: 'backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java',
        symbol: 'finalizeExecution',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    nextStepId: 'onb-07-persistence',
    relatedViewId: 'logical-architecture',
  },
  {
    id: 'onb-07-persistence',
    stepNumber: 7,
    title: 'Inspect Persistence, Redis Split & Storage',
    learningObjective: 'Understand the 40-table Flyway schema and Cache vs. State Redis separation.',
    explanation:
      'V1__init_openautomate_platform.sql defines all 40 PostgreSQL tables. Redis Cache (6379) holds evictable object/Git caches, while Redis State (6380) holds rate limits, auth epochs, 24h snapshots, and STOMP pub/sub.',
    estimatedMinutes: 8,
    keyPaths: [
      'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql',
      'backend/src/main/java/com/openautomate/service/execution/ExecutionSnapshotService.java',
    ],
    sourceRefs: [
      {
        path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql',
        symbol: 'V1__init_openautomate_platform',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'migration',
      },
    ],
    nextStepId: 'onb-08-deployment',
    relatedViewId: 'deployment-topology',
  },
  {
    id: 'onb-08-deployment',
    stepNumber: 8,
    title: 'Navigate the 19-Container Compose Topology',
    learningObjective: 'See how Nginx, Control Plane, 3 Workers, Datastores, and Observability are networked.',
    explanation:
      'docker/docker-compose.yml runs 19 services across 9 bridge networks (7 internal: true). Root docker-compose*.yml files are deprecated.',
    estimatedMinutes: 8,
    keyPaths: ['docker/docker-compose.yml', 'docker/nginx/conf.d/default.conf'],
    sourceRefs: [
      {
        path: 'docker/docker-compose.yml',
        symbol: 'openautomate',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      },
    ],
    nextStepId: 'onb-09-observability',
    relatedViewId: 'deployment-topology',
  },
  {
    id: 'onb-09-observability',
    stepNumber: 9,
    title: 'Follow Direct Scrapes vs. OTLP/Alloy Telemetry',
    learningObjective: 'Know which metrics are scraped by Prometheus vs. pushed through Alloy.',
    explanation:
      'Prometheus directly scrapes Control Plane :8081/actuator/prometheus and exporters, while Alloy ingests OTLP traces/logs/metrics and exports to Tempo, Loki, and Prometheus remote-write.',
    estimatedMinutes: 8,
    keyPaths: ['docker/observability/prometheus/prometheus.yml', 'docker/observability/alloy/config.alloy'],
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/prometheus.yml',
        symbol: 'prometheus.yml',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      },
      {
        path: 'docker/observability/alloy/config.alloy',
        symbol: 'config.alloy',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      },
    ],
    nextStepId: 'onb-10-tests',
    relatedViewId: 'deployment-topology',
  },
  {
    id: 'onb-10-tests',
    stepNumber: 10,
    title: 'Locate Unit, Integration & Vitest Suites',
    learningObjective: 'Know how to run tests across all 5 product areas.',
    explanation:
      'Run Vitest in frontend/ (63+ files) and extension/ (11 files), and Maven Surefire/Failsafe (Java 21) across execution-core (48), backend (230), and worker (16).',
    estimatedMinutes: 5,
    keyPaths: ['frontend/src/test/', 'backend/src/test/', 'execution-core/src/test/', 'worker/src/test/'],
    sourceRefs: [
      {
        path: 'frontend/vite.config.ts',
        symbol: 'test',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'config',
      },
    ],
    relatedViewId: 'system-context',
  },
];

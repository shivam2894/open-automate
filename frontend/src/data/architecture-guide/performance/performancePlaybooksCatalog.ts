import type { PerformancePlaybookEntry } from './performanceTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Seven safe, placeholder-guarded performance & scalability investigation playbooks.
 */
export const PERFORMANCE_PLAYBOOKS: readonly PerformancePlaybookEntry[] = [
  {
    id: 'playbook-safe-k6-execution',
    title: 'Run an Existing k6 Scenario Safely Against Staging',
    purpose:
      'Execute a k6 load test only against an explicit non-production target, avoiding the F15A-01 external default.',
    preconditions: [
      'k6 CLI installed locally.',
      'Explicit staging/local target URL verified (never target production).',
      'Test user credentials provided via environment variables (not CLI args).',
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
    ],
    safePlaceholderCommands: [
      'OPENAUTOMATE_BASE_URL="<STAGING_BASE_URL>" OPENAUTOMATE_DEVADMIN_EMAIL="<DEVADMIN_EMAIL>" k6 run --summary-export=load-tests/results/scenario-a-summary.json load-tests/scenario-a-api-load.js',
    ],
    orderedSteps: [
      'Verify target environment health via /healthz and /actuator/health.',
      'Export OPENAUTOMATE_BASE_URL explicitly to override common/config.js default.',
      'Run k6 with --summary-export into load-tests/results/ so evidence is retained.',
    ],
    expectedObservations: [
      'k6 reports check pass rates, p(95)/p(99) http_req_duration, and threshold evaluation.',
    ],
    failureSymptoms: [
      'Immediate 401/403 from authenticate() if OPENAUTOMATE_API_TOKEN is used alone (F15A-02).',
    ],
    cleanupInstructions: [
      'Cancel any remaining queued executions if running scenario-b or scenario-c (F15A-04).',
    ],
    safetyWarnings: [
      'F15A-01: Never omit OPENAUTOMATE_BASE_URL or the script falls back to the external default host.',
    ],
    verificationStatus: 'requires-live-runtime-verification',
    sourceRefs: [
      {
        path: 'load-tests/scenario-a-api-load.js',
        symbol: 'scenario-a-api-load',
        lineRange: { start: 1, end: 74 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'load-tests/common/config.js',
        symbol: 'CONFIG',
        lineRange: { start: 1, end: 14 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-interpret-k6-results',
    title: 'Interpret k6 Thresholds & Summary Exports',
    purpose:
      'Correlate k6 client-side latency/error thresholds with server-side Grafana dashboards.',
    preconditions: [
      'A retained k6 JSON summary export in load-tests/results/.',
      'Access to Grafana dashboards 01, 02, 03, and 04.',
    ],
    requiredEnvVars: [],
    safePlaceholderCommands: [
      'jq ".metrics | {http_req_failed, http_req_duration}" load-tests/results/<RUN_SUMMARY>.json',
    ],
    orderedSteps: [
      'Check http_req_failed rate vs configured threshold.',
      'Compare p(95) and p(99) http_req_duration against 01-platform-executive-slo.json.',
      'Inspect Tempo (12-tempo-traces.json) for tail-latency spans.',
    ],
    expectedObservations: [
      'Consistent alignment between k6 client p95 and Control Plane HTTP server timings.',
    ],
    failureSymptoms: [
      'High k6 p99 with low Control Plane CPU indicates DB pool wait or downstream lock contention.',
    ],
    cleanupInstructions: ['Archive JSON summary alongside test configuration and worker count.'],
    safetyWarnings: ['Never label thresholds as passed without retaining the raw summary artifact.'],
    verificationStatus: 'partially-verified',
    sourceRefs: [
      {
        path: 'load-tests/scenario-a-api-load.js',
        symbol: 'thresholds',
        lineRange: { start: 13, end: 17 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'playbook-investigate-latency',
    title: 'Investigate Control Plane API Latency',
    purpose:
      'Isolate whether API slowness originates in virtual-thread carrier saturation, HikariCP pool wait, or Redis.',
    preconditions: ['Prometheus & Grafana running with Control Plane scrape active.'],
    requiredEnvVars: [],
    safePlaceholderCommands: [
      'curl -sS "<PROMETHEUS_URL>/api/v1/query?query=jvm_threads_virtual_carrier_queued"',
    ],
    orderedSteps: [
      'Inspect 02-control-plane-jvm.json for virtual-thread carrier pool active/queued metrics.',
      'Check 04-postgres-engine.json for HikariCP active/pending connections.',
      'Check 09-redis-cache-state.json for Redis command latency.',
    ],
    expectedObservations: ['Identification of the exact saturated tier (JVM, DB, or Redis).'],
    failureSymptoms: ['Carrier pool queued > 0 indicates pinned virtual threads or CPU starvation.'],
    cleanupInstructions: ['None (read-only observability query).'],
    safetyWarnings: ['Do not query unauthenticated Prometheus endpoints over public networks.'],
    verificationStatus: 'partially-verified',
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/config/observability/VirtualThreadMetricsConfiguration.java',
        symbol: 'VirtualThreadMetrics',
        lineRange: { start: 25, end: 55 },
        commitSha: COMMIT_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'playbook-investigate-worker-saturation',
    title: 'Investigate Worker Fleet Saturation',
    purpose:
      'Determine whether queued executions are caused by exhausted worker concurrency slots or offline workers.',
    preconditions: ['Access to Grafana 03-worker-grid-fleet.json and 14-tenant-concurrency-quotas.json.'],
    requiredEnvVars: [],
    safePlaceholderCommands: [
      'curl -sS "<PROMETHEUS_URL>/api/v1/query?query=openautomate_worker_available"',
    ],
    orderedSteps: [
      'Compare openautomate_worker_grid_desired_workers vs openautomate_worker_available.',
      'Check openautomate_executions_active against configured WORKER_MAX_CONCURRENCY.',
      'Inspect worker container /dev/shm and CPU usage in 10-host-container-infra.json.',
    ],
    expectedObservations: ['Clear view of available vs saturated worker browser slots.'],
    failureSymptoms: ['WorkerHeartbeatLost or WorkerCapacityTelemetryDisappeared alerts firing.'],
    cleanupInstructions: ['None (read-only).'],
    safetyWarnings: ['Do not raise WORKER_MAX_CONCURRENCY beyond host RAM/shm capacity.'],
    verificationStatus: 'partially-verified',
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java',
        symbol: 'openautomate_worker_available',
        lineRange: { start: 225, end: 255 },
        commitSha: COMMIT_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'playbook-investigate-queue-buildup',
    title: 'Investigate Execution Queue Buildup',
    purpose:
      'Trace why openautomate_dispatch_queue_depth grows without draining.',
    preconditions: ['Grafana or Control Plane /actuator/prometheus access.'],
    requiredEnvVars: [],
    safePlaceholderCommands: [
      'curl -sS "<PROMETHEUS_URL>/api/v1/query?query=openautomate_dispatch_queue_depth"',
    ],
    orderedSteps: [
      'Check openautomate_dispatch_queue_depth and openautomate_quota_starvation_total.',
      'Verify worker poll interval (2s) and SKIP LOCKED claim behavior.',
      'Cross-reference Stage 12 diagnostic tree diag-exec-stuck-queued.',
    ],
    expectedObservations: ['Distinguishes quota starvation from worker outage or dispatch lock contention.'],
    failureSymptoms: ['ExecutionQueueBacklog alert firing.'],
    cleanupInstructions: ['None (read-only).'],
    safetyWarnings: ['Avoid manual DB deletes on dispatch queue rows during active execution.'],
    verificationStatus: 'partially-verified',
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java',
        symbol: 'openautomate_dispatch_queue_depth',
        lineRange: { start: 65, end: 80 },
        commitSha: COMMIT_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'playbook-investigate-db-pressure',
    title: 'Investigate PostgreSQL & Connection Pool Pressure',
    purpose:
      'Diagnose HikariCP exhaustion, SKIP LOCKED query overhead, or PostgreSQL deadlocks.',
    preconditions: ['Postgres exporter (openautomate-postgres-exporter:9187) scraped by Prometheus.'],
    requiredEnvVars: [],
    safePlaceholderCommands: [
      'curl -sS "<PROMETHEUS_URL>/api/v1/query?query=hikaricp_connections_pending"',
    ],
    orderedSteps: [
      'Inspect 04-postgres-engine.json for active connections, pending threads, and deadlocks.',
      'Verify HikariCP maximum-pool-size configuration (20 in application-prod.properties via SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE).',
    ],
    expectedObservations: ['Identification of connection pool saturation or lock contention.'],
    failureSymptoms: ['PostgresConnectionPoolExhausted or PostgresDeadlockDetected alerts.'],
    cleanupInstructions: ['None (read-only).'],
    safetyWarnings: ['Never run unindexed ad-hoc queries against production PostgreSQL during incidents.'],
    verificationStatus: 'partially-verified',
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/rules/alert_rules.yml',
        symbol: 'PostgresConnectionPoolExhausted',
        lineRange: { start: 108, end: 131 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'playbook-validate-capacity-change',
    title: 'Validate a Proposed Capacity or Concurrency Change',
    purpose:
      'Safely benchmark a worker concurrency, HikariCP pool, or Redis pool change in staging.',
    preconditions: [
      'Isolated staging stack with Prometheus + Grafana active.',
      'Explicit non-production OPENAUTOMATE_BASE_URL and test project/suite IDs.',
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
      'OPENAUTOMATE_PROJECT_ID',
      'OPENAUTOMATE_TEST_CASE_ID',
    ],
    safePlaceholderCommands: [
      'OPENAUTOMATE_BASE_URL="<STAGING_BASE_URL>" OPENAUTOMATE_PROJECT_ID="<PROJECT_UUID>" OPENAUTOMATE_TEST_CASE_ID="<TEST_CASE_UUID>" k6 run --summary-export=load-tests/results/burst-baseline.json load-tests/scenario-b-dispatch-burst.js',
    ],
    orderedSteps: [
      'Run baseline k6 scenario and save summary JSON.',
      'Apply single configuration change (e.g. WORKER_MAX_CONCURRENCY or Hikari pool size).',
      'Re-run identical k6 scenario and compare p95 latency, queue depth, and container CPU/memory.',
    ],
    expectedObservations: ['Reproducible before/after comparison backed by retained JSON artifacts.'],
    failureSymptoms: ['OOM kills or increased error rate when concurrency exceeds host resources.'],
    cleanupInstructions: ['Verify all burst executions reached terminal state and clean temporary test artifacts.'],
    safetyWarnings: ['F15A-01 & F15A-04: Always set explicit staging target and verify execution cleanup.'],
    verificationStatus: 'requires-live-runtime-verification',
    sourceRefs: [
      {
        path: 'load-tests/scenario-b-dispatch-burst.js',
        symbol: 'dispatch_burst',
        lineRange: { start: 1, end: 91 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
];

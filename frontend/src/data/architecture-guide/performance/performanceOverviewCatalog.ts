import type { PerformanceComponentEntry, Stage15FindingEntry } from './performanceTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Seven primary performance-sensitive architecture areas in OpenAutomate.
 */
export const PERFORMANCE_COMPONENTS: readonly PerformanceComponentEntry[] = [
  {
    id: 'perf-comp-control-plane',
    name: 'Control Plane (Spring Boot + Virtual Threads)',
    area: 'control-plane',
    summary:
      'Java 21 virtual-thread-enabled Spring Boot service handling REST API traffic, grid assignment claiming, outbox relay, and multipart artifact uploads.',
    concurrencyControls: [
      'spring.threads.virtual.enabled=true (Java 21 virtual threads)',
      'VirtualThreadMetrics carrier pool instrumentation',
      'PostgreSQL FOR UPDATE SKIP LOCKED for atomic dispatch & outbox claiming',
    ],
    keyConfigurations: [
      'spring.threads.virtual.enabled=true',
      'spring.servlet.multipart.max-file-size=105MB / max-request-size=110MB',
      'openautomate.grid.lease-grace-period-seconds=0',
    ],
    potentialBottlenecks: [
      'HikariCP connection pool saturation under bursty virtual-thread database access',
      'Multipart artifact upload I/O on local filesystem',
    ],
    knownLimitations: [
      'application-prod.properties configures HikariCP maximum-pool-size=20 (minimum-idle=5) for 1 Control Plane instance; horizontal scaling requires recalculating pool size against PostgreSQL max_connections (100).',
    ],
    crossStageLinks: {
      stage6Ids: ['qry-skip-locked-claim'],
      stage9Ids: ['obs-comp-control-plane'],
      stage10Ids: ['manifest-canonical'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/resources/application.properties',
        symbol: 'spring.threads.virtual.enabled / multipart',
        lineRange: { start: 36, end: 85 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'backend/src/main/java/com/openautomate/config/observability/VirtualThreadMetricsConfiguration.java',
        symbol: 'VirtualThreadMetricsConfiguration',
        lineRange: { start: 1, end: 61 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-comp-grid-workers',
    name: 'Grid Workers (Polling & FixedThreadPool)',
    area: 'grid-worker',
    summary:
      'Standalone Java worker agents polling the Control Plane for assignments and executing Playwright flows inside a bounded thread pool.',
    concurrencyControls: [
      'Executors.newFixedThreadPool(Math.max(1, properties.getMaxConcurrency()))',
      'Default maxConcurrency = 2, pollIntervalSeconds = 2, heartbeatIntervalSeconds = 5',
    ],
    keyConfigurations: [
      'OPENAUTOMATE_WORKER_MAX_CONCURRENCY (default 2)',
      'WorkerProperties.pollIntervalSeconds (default 2s)',
      'WorkerProperties.heartbeatIntervalSeconds (default 5s)',
    ],
    potentialBottlenecks: [
      'Fixed 2s polling interval across large worker fleets increases SKIP LOCKED query rate',
      'Workers do not expose a direct Prometheus scrape endpoint (F15A-05)',
    ],
    knownLimitations: [
      '3 Compose worker containers × 2 slots = 6 default browser slots (configured, not benchmarked max).',
    ],
    crossStageLinks: {
      stage8Ids: ['cfg-exec-max-global-workers'],
      stage9Ids: ['obs-comp-worker'],
      stage12Ids: ['diag-exec-stuck-queued'],
    },
    sourceRefs: [
      {
        path: 'worker/src/main/java/com/openautomate/worker/config/WorkerProperties.java',
        symbol: 'WorkerProperties',
        lineRange: { start: 40, end: 95 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java',
        symbol: 'executionThreadPool',
        lineRange: { start: 125, end: 140 },
        commitSha: COMMIT_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'perf-comp-playwright-runtime',
    name: 'Playwright Browser Runtime',
    area: 'playwright-browser',
    summary:
      'Headless Chromium/Firefox/WebKit browser processes launched per execution inside worker containers.',
    concurrencyControls: [
      'Bounded by worker executionThreadPool (maxConcurrency)',
      'Docker Compose worker shm_size: 2gb and cpus: 2.5 limit (0.80 reservation)',
    ],
    keyConfigurations: ['docker-compose.yml shm_size: 2gb', 'cpus: 2.5 per worker'],
    potentialBottlenecks: [
      '/dev/shm exhaustion or browser OOM under concurrent video/trace recording',
      'CPU contention during parallel DOM/locator evaluations',
    ],
    knownLimitations: [
      'Maximum concurrent browser sessions per host is unbenchmarked.',
    ],
    crossStageLinks: {
      stage5Ids: ['eng-flow-engine'],
      stage10Ids: ['net-execution'],
    },
    sourceRefs: [
      {
        path: 'docker/docker-compose.yml',
        symbol: 'worker-1..3 shm_size & cpu limits',
        lineRange: { start: 340, end: 525 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-comp-postgresql',
    name: 'PostgreSQL Dispatch, Leases & Quotas',
    area: 'postgresql',
    summary:
      'Authoritative relational store for execution state, SKIP LOCKED dispatch queue, concurrency reservations, and transactional outbox.',
    concurrencyControls: [
      'SELECT ... LIMIT 1 FOR UPDATE SKIP LOCKED in ExecutionDispatchQueueJpaRepository',
      'project_concurrency_quotas & concurrency_reservations tables',
    ],
    keyConfigurations: [
      'application-prod.properties hikari.maximum-pool-size=20 (minimum-idle=5); application-test.properties hikari.maximum-pool-size=16',
    ],
    potentialBottlenecks: [
      'Single primary Postgres node for both API writes and worker polling',
      'Connection pool exhaustion if long transactions hold connections',
    ],
    knownLimitations: ['Single-primary Compose topology; throughput under load is unmeasured.'],
    crossStageLinks: {
      stage6Ids: ['qry-skip-locked-claim'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/repository/ExecutionDispatchQueueJpaRepository.java',
        symbol: 'FOR UPDATE SKIP LOCKED',
        lineRange: { start: 30, end: 55 },
        commitSha: COMMIT_SHA,
        referenceType: 'entity',
      },
      {
        path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql',
        symbol: 'project_concurrency_quotas / concurrency_reservations',
        lineRange: { start: 453, end: 465 },
        commitSha: COMMIT_SHA,
        referenceType: 'migration',
      },
    ],
  },
  {
    id: 'perf-comp-dual-redis',
    name: 'Dual Redis (Cache 6379 & State 6380)',
    area: 'dual-redis',
    summary:
      'Isolated Redis instances for caching (6379) and execution/WebSocket state & pub/sub fanout (6380).',
    concurrencyControls: [
      'Lettuce pools: max-active=64, min-idle=8, max-wait-ms=200, command-timeout-ms=1000',
    ],
    keyConfigurations: [
      'openautomate.redis.cache.* (port 6379)',
      'openautomate.redis.state.* (port 6380)',
    ],
    potentialBottlenecks: [
      'Pub/sub fanout latency for live STOMP execution streams',
      '200ms max-wait timeout under Redis saturation',
    ],
    knownLimitations: ['Single-node Redis per role in Compose; saturation limits unbenchmarked.'],
    crossStageLinks: {
      stage6Ids: ['redis-cache', 'redis-state'],
      stage13Ids: ['rt-stomp-execution'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/resources/application.properties',
        symbol: 'openautomate.redis.cache / state',
        lineRange: { start: 99, end: 116 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-comp-rabbitmq',
    name: 'RabbitMQ Durable Messaging',
    area: 'rabbitmq',
    summary:
      'AMQP broker carrying outbox-relayed CloudEvents, execution events, and DLQ routing.',
    concurrencyControls: [
      'spring.rabbitmq.publisher-confirm-type=correlated',
      'spring.rabbitmq.publisher-returns=true & template.mandatory=true',
    ],
    keyConfigurations: [
      'Publisher confirms + returns enabled in application.properties',
    ],
    potentialBottlenecks: [
      'Broker memory alarm under unconsumed queue backlogs',
      'Publisher confirm round-trip latency under high event burst',
    ],
    knownLimitations: ['Single RabbitMQ broker in Compose; max msg/sec unbenchmarked.'],
    crossStageLinks: {
      stage10Ids: ['manifest-canonical'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/resources/application.properties',
        symbol: 'spring.rabbitmq.*',
        lineRange: { start: 86, end: 95 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-comp-telemetry-pipeline',
    name: 'Prometheus, Alloy & Grafana Telemetry Pipeline',
    area: 'telemetry-pipeline',
    summary:
      'Scrapes Control Plane, exporters, and Alloy; ingests OTLP worker telemetry with bounded discard-oldest backpressure.',
    concurrencyControls: [
      'InstrumentedDiscardOldestPolicy drops oldest worker telemetry events when buffer saturates',
    ],
    keyConfigurations: [
      '8 Prometheus scrape jobs in docker/observability/prometheus/prometheus.yml',
      '14 Grafana dashboards + 20 alert rules',
    ],
    potentialBottlenecks: [
      'Alloy ingestion backpressure causing openautomate_worker_telemetry_drops_total increments',
    ],
    knownLimitations: [
      'Workers are not directly scraped by Prometheus (F15A-05).',
    ],
    crossStageLinks: {
      stage9Ids: ['obs-comp-prometheus', 'obs-comp-control-plane', 'obs-comp-worker'],
      stage14Ids: ['ci-stage-06-observability-validation'],
    },
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/prometheus.yml',
        symbol: 'scrape_configs',
        lineRange: { start: 1, end: 107 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'worker/src/main/java/com/openautomate/worker/telemetry/InstrumentedDiscardOldestPolicy.java',
        symbol: 'openautomate_worker_telemetry_drops_total',
        lineRange: { start: 1, end: 59 },
        commitSha: COMMIT_SHA,
        referenceType: 'service',
      },
    ],
  },
];

/**
 * Six preserved Stage 15A findings (F15A-01 through F15A-06).
 */
export const STAGE15_FINDINGS: readonly Stage15FindingEntry[] = [
  {
    id: 'F15A-01',
    severity: 'high',
    title: 'External default host and hardcoded UUIDs in load-tests config & preflight',
    summary:
      'load-tests/common/config.js and load-tests/preflight.sh default OPENAUTOMATE_BASE_URL to an external deployment hostname (<EXTERNAL_DEFAULT_HOST>) with hardcoded project/test-case/suite UUIDs.',
    impact:
      'Running k6 or preflight.sh without overriding OPENAUTOMATE_BASE_URL targets an external deployment instead of local/staging.',
    confidence: 'verified-in-source',
    recommendedAction:
      'Require explicit OPENAUTOMATE_BASE_URL and fail fast if unset or matching a protected production hostname.',
    sourceRefs: [
      {
        path: 'load-tests/common/config.js',
        symbol: 'CONFIG.baseUrl',
        lineRange: { start: 1, end: 14 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'load-tests/preflight.sh',
        symbol: 'HOST default',
        lineRange: { start: 9, end: 20 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F15A-02',
    severity: 'high',
    title: 'API-token fallback in auth.js does not implement Bearer authentication',
    summary:
      'authenticate() checks `!CONFIG.devAdminPassword && !CONFIG.apiToken`, but unconditionally posts email/password to /api/v1/auth/login without Bearer header support.',
    impact:
      'Providing OPENAUTOMATE_API_TOKEN alone without OPENAUTOMATE_DEVADMIN_PASSWORD fails authentication.',
    confidence: 'verified-in-source',
    recommendedAction:
      'Implement Bearer token header branch in load-tests/common/auth.js in a separate authorized maintenance task.',
    sourceRefs: [
      {
        path: 'load-tests/common/auth.js',
        symbol: 'authenticate()',
        lineRange: { start: 33, end: 64 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'F15A-03',
    severity: 'medium',
    title: 'k6 scenarios and preflight are unwired from Jenkins with zero retained runs',
    summary:
      'All 4 k6 scripts and preflight.sh are omitted from Jenkinsfile and load-tests/results/ is empty.',
    impact:
      'Configured k6 thresholds (e.g. p95 < 150ms) are unvalidated; no baseline benchmark evidence exists.',
    confidence: 'verified-on-disk',
    recommendedAction:
      'Surface scripts strictly as script-exists-not-executed and schedule controlled staging runs when authorized.',
    sourceRefs: [
      {
        path: 'Jenkinsfile',
        symbol: 'Pipeline stages',
        lineRange: { start: 1, end: 165 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F15A-04',
    severity: 'medium',
    title: 'Burst and endurance scenarios lack teardown cleanup for orphaned executions',
    summary:
      'scenario-b-dispatch-burst.js polls for at most 30s and scenario-c-suite-endurance.js triggers suites every 15s without teardown cancellation.',
    impact:
      'Aborted or saturated runs can leave queued/active executions and video/trace artifacts on disk.',
    confidence: 'verified-in-source',
    recommendedAction:
      'Document teardown/cleanup precautions in Performance Playbooks and add teardown cleanup in future load-test hardening.',
    sourceRefs: [
      {
        path: 'load-tests/scenario-b-dispatch-burst.js',
        symbol: 'poll loop (15 attempts)',
        lineRange: { start: 60, end: 88 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'load-tests/scenario-c-suite-endurance.js',
        symbol: 'suite trigger loop',
        lineRange: { start: 33, end: 54 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'F15A-05',
    severity: 'low',
    title: 'Workers lack direct Prometheus scrape endpoint (prod Hikari pool configured in Stage 16)',
    summary:
      'Stage 16 configured application-prod.properties with HikariCP maximum-pool-size=20 (minimum-idle=5); prometheus.yml still has no direct worker scrape job.',
    impact:
      'Worker JVM/execution metrics rely on OTLP/Alloy and Control Plane heartbeats rather than direct Prometheus scraping.',
    confidence: 'verified-in-config',
    recommendedAction:
      'Document explicit Hikari tuning and OTLP/Alloy worker telemetry path in Architecture & Scalability views.',
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/prometheus.yml',
        symbol: 'scrape_configs',
        lineRange: { start: 26, end: 107 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'F15A-06',
    severity: 'informational',
    title: 'preflight.sh relies on macOS-specific dscacheutil DNS check',
    summary:
      'load-tests/preflight.sh invokes dscacheutil -q host before falling back to dig +short.',
    impact:
      'Linux runners fall back to dig (requires dnsutils) or fail if dig is absent.',
    confidence: 'verified-in-source',
    recommendedAction:
      'Document macOS origin in Performance Playbooks.',
    sourceRefs: [
      {
        path: 'load-tests/preflight.sh',
        symbol: 'DNS Resolution check',
        lineRange: { start: 42, end: 49 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];

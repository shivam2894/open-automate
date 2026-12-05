import type { PerformanceFailureScenarioEntry } from './performanceTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Documented performance failure modes, alert mappings, and recovery guidance.
 */
export const PERFORMANCE_FAILURE_SCENARIOS: readonly PerformanceFailureScenarioEntry[] = [
  {
    id: 'perf-fail-db-pool-exhaustion',
    title: 'Database Connection Pool Exhaustion & Deadlocks',
    symptoms: [
      'API latency spikes and Hikari connection acquisition timeouts under concurrent virtual-thread load.',
      'PostgresConnectionPoolExhausted or PostgresDeadlockDetected alert fires.',
    ],
    relevantMetrics: ['hikaricp_connections_active', 'hikaricp_connections_pending', 'openautomate_dispatch_queue_depth'],
    relatedAlertNames: ['PostgresConnectionPoolExhausted', 'PostgresDeadlockDetected'],
    diagnosticSteps: [
      'Inspect 04-postgres-engine.json and 02-control-plane-jvm.json in Grafana for active/pending Hikari connections.',
      'Check Control Plane logs in Loki (11-loki-logs-search.json) for SQLTimeoutException or deadlock errors.',
    ],
    recoveryGuidance: [
      'Identify long-running queries or lock holders in pg_stat_activity.',
      'Verify spring.datasource.hikari.maximum-pool-size (configured as 20 in application-prod.properties via SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE) against pg_stat_activity.',
    ],
    verificationStatus: 'partially-verified',
    crossStageLinks: {
      stage6Ids: ['qry-skip-locked-claim'],
      stage9Ids: ['obs-comp-control-plane', 'obs-comp-prometheus'],
    },
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/rules/alert_rules.yml',
        symbol: 'PostgresConnectionPoolExhausted / PostgresDeadlockDetected',
        lineRange: { start: 108, end: 131 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-fail-queue-backlog',
    title: 'Execution Dispatch Queue Backlog',
    symptoms: [
      'Executions remain QUEUED while openautomate_dispatch_queue_depth rises.',
      'ExecutionQueueBacklog alert triggers.',
    ],
    relevantMetrics: ['openautomate_dispatch_queue_depth', 'openautomate_executions_active', 'openautomate_worker_available'],
    relatedAlertNames: ['ExecutionQueueBacklog'],
    diagnosticSteps: [
      'Check 03-worker-grid-fleet.json for available worker count vs active executions.',
      'Follow Stage 12 diagnostic tree diag-exec-stuck-queued to isolate Control Plane vs Worker polling.',
    ],
    recoveryGuidance: [
      'Scale worker containers or increase WORKER_MAX_CONCURRENCY within host RAM/CPU/shm limits.',
    ],
    verificationStatus: 'partially-verified',
    crossStageLinks: {
      stage6Ids: ['qry-skip-locked-claim'],
      stage12Ids: ['diag-exec-stuck-queued'],
    },
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/rules/alert_rules.yml',
        symbol: 'ExecutionQueueBacklog',
        lineRange: { start: 24, end: 35 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-fail-worker-saturation',
    title: 'Worker Saturation or Heartbeat Loss',
    symptoms: [
      'Workers stop claiming assignments or miss 5s heartbeat interval.',
      'WorkerHeartbeatLost or WorkerCapacityTelemetryDisappeared alert fires.',
    ],
    relevantMetrics: ['openautomate_worker_available', 'openautomate_worker_last_heartbeat_seconds', 'openautomate.grid.recovery.workers_offline'],
    relatedAlertNames: ['WorkerHeartbeatLost', 'WorkerCapacityTelemetryDisappeared'],
    diagnosticSteps: [
      'Inspect 03-worker-grid-fleet.json and worker container healthcheck (/tmp/worker-heartbeat.alive).',
      'Check GridExecutionRecoveryService sweep metrics for expired leases and fenced executions.',
    ],
    recoveryGuidance: [
      'Inspect worker JVM heap/CPU saturation and restart unhealthy worker containers; Control Plane recovery requeues orphaned executions.',
    ],
    verificationStatus: 'partially-verified',
    crossStageLinks: {
      stage9Ids: ['obs-comp-worker'],
      stage12Ids: ['diag-exec-stuck-queued'],
    },
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/rules/alert_rules.yml',
        symbol: 'WorkerHeartbeatLost',
        lineRange: { start: 12, end: 23 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-fail-playwright-shm',
    title: 'Playwright Browser Resource Exhaustion & /dev/shm Pressure',
    symptoms: [
      'Chromium crashes, page target closed errors, or worker container OOM under parallel browser sessions.',
      'HostDiskSpaceCritical or ExecutionHighFailureRate fires.',
    ],
    relevantMetrics: ['openautomate_step_duration_seconds', 'openautomate_execution_terminal_outcomes_total'],
    relatedAlertNames: ['ExecutionHighFailureRate', 'HostDiskSpaceCritical'],
    diagnosticSteps: [
      'Check 07-playwright-automation-steps.json and 10-host-container-infra.json.',
      'Verify worker container shm_size (2gb in docker-compose.yml) and CPU limits (2.5 cores).',
    ],
    recoveryGuidance: [
      'Reduce WORKER_MAX_CONCURRENCY per worker container or distribute across additional worker hosts.',
    ],
    verificationStatus: 'requires-live-runtime-verification',
    crossStageLinks: {
      stage5Ids: ['eng-flow-engine'],
      stage10Ids: ['net-execution'],
    },
    sourceRefs: [
      {
        path: 'docker/docker-compose.yml',
        symbol: 'shm_size: 2gb',
        lineRange: { start: 340, end: 400 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-fail-rabbitmq-memory',
    title: 'RabbitMQ Memory Alarm & Outbox Relay Lag',
    symptoms: [
      'Publisher confirms stall and Transactional Outbox oldest message age climbs.',
      'RabbitMQMemoryAlarm, OutboxRelayOldestMessageAgeWarning, or OutboxRelayOldestMessageAgeCritical fires.',
    ],
    relevantMetrics: ['openautomate_dlq_archival_failures_total'],
    relatedAlertNames: ['RabbitMQMemoryAlarm', 'OutboxRelayOldestMessageAgeWarning', 'OutboxRelayOldestMessageAgeCritical'],
    diagnosticSteps: [
      'Inspect 05-rabbitmq-dispatch-queues.json and 06-transactional-outbox-dlq.json.',
      'Check unacknowledged queue depth and broker memory watermark.',
    ],
    recoveryGuidance: [
      'Drain or scale slow consumers and verify DLQ archival health so RabbitMQ clears memory alarm.',
    ],
    verificationStatus: 'partially-verified',
    crossStageLinks: {
      stage10Ids: ['manifest-canonical'],
    },
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/rules/alert_rules.yml',
        symbol: 'RabbitMQMemoryAlarm',
        lineRange: { start: 96, end: 107 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-fail-redis-timeout',
    title: 'Redis Cache / State Timeout or Unavailability',
    symptoms: [
      'Lettuce pool max-wait (200ms) or command timeout (1000ms) exceeded; WebSocket STOMP fanout stalls.',
      'RedisInstanceDown alert fires.',
    ],
    relevantMetrics: ['ws_stomp_delivery_latency'],
    relatedAlertNames: ['RedisInstanceDown'],
    diagnosticSteps: [
      'Inspect 09-redis-cache-state.json for Cache (6379) vs State (6380) latency and connected clients.',
    ],
    recoveryGuidance: [
      'Verify Redis container health and memory eviction policies on ports 6379 and 6380.',
    ],
    verificationStatus: 'partially-verified',
    crossStageLinks: {
      stage6Ids: ['redis-cache', 'redis-state'],
      stage13Ids: ['rt-stomp-execution'],
    },
    sourceRefs: [
      {
        path: 'docker/observability/prometheus/rules/alert_rules.yml',
        symbol: 'RedisInstanceDown',
        lineRange: { start: 165, end: 176 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-fail-telemetry-drops',
    title: 'Telemetry Pipeline Drops & Alloy Backpressure',
    symptoms: [
      'Missing worker step spans or logs under burst load.',
      'openautomate_worker_telemetry_drops_total increments or AlloyTelemetryPipelineDropping fires.',
    ],
    relevantMetrics: ['openautomate_worker_telemetry_drops_total'],
    relatedAlertNames: ['AlloyTelemetryPipelineDropping'],
    diagnosticSteps: [
      'Check Alloy scrape target (openautomate-alloy:12345) and Worker OTLP drop counter.',
    ],
    recoveryGuidance: [
      'Reduce telemetry verbosity or scale Alloy collector resources to relieve backpressure.',
    ],
    verificationStatus: 'partially-verified',
    crossStageLinks: {
      stage9Ids: ['obs-comp-worker', 'obs-comp-prometheus'],
    },
    sourceRefs: [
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

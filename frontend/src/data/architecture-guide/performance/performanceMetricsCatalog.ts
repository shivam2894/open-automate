import type {
  PerformanceAlertRuleEntry,
  PerformanceDashboardEntry,
  PerformanceMetricEntry,
  PrometheusScrapeJobEntry,
} from './performanceTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * 8 Prometheus scrape jobs configured in docker/observability/prometheus/prometheus.yml.
 * Note: Grid Workers do not expose a direct Prometheus scrape endpoint (OTLP/Alloy path).
 */
export const PROMETHEUS_SCRAPE_JOBS: readonly PrometheusScrapeJobEntry[] = [
  {
    id: 'scrape-prometheus',
    jobName: 'prometheus',
    target: 'localhost:9090',
    role: 'Prometheus self-monitoring',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: prometheus', lineRange: { start: 27, end: 31 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-control-plane',
    jobName: 'openautomate-control-plane',
    target: '<control-plane-bridge>:8081',
    role: 'Spring Boot Actuator /actuator/prometheus scrape',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: openautomate-control-plane', lineRange: { start: 32, end: 37 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-rabbitmq',
    jobName: 'openautomate-rabbitmq',
    target: '<rabbitmq-bridge>:15692',
    role: 'RabbitMQ Prometheus plugin metrics',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: openautomate-rabbitmq', lineRange: { start: 38, end: 43 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-postgres',
    jobName: 'openautomate-postgres-exporter',
    target: 'openautomate-postgres-exporter:9187',
    role: 'PostgreSQL exporter metrics',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: openautomate-postgres-exporter', lineRange: { start: 74, end: 79 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-redis-cache',
    jobName: 'redis-cache',
    target: 'openautomate-redis-cache-exporter:9121',
    role: 'Redis Cache (6379) exporter metrics',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: redis-cache', lineRange: { start: 80, end: 87 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-redis-state',
    jobName: 'redis-state',
    target: 'openautomate-redis-state-exporter:9121',
    role: 'Redis State (6380) exporter metrics',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: redis-state', lineRange: { start: 88, end: 95 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-alloy',
    jobName: 'openautomate-alloy',
    target: 'openautomate-alloy:12345',
    role: 'Grafana Alloy OTLP collector metrics',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: openautomate-alloy', lineRange: { start: 96, end: 101 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
  {
    id: 'scrape-node-exporter',
    jobName: 'openautomate-node-exporter',
    target: '<host-gateway>:9100',
    role: 'Host OS CPU, memory, and disk metrics',
    sourceRefs: [{ path: 'docker/observability/prometheus/prometheus.yml', symbol: 'job_name: openautomate-node-exporter', lineRange: { start: 102, end: 107 }, commitSha: COMMIT_SHA, referenceType: 'config' }],
  },
];

/**
 * 14 Grafana dashboards under docker/observability/grafana/dashboards/.
 */
export const PERFORMANCE_DASHBOARDS: readonly PerformanceDashboardEntry[] = [
  { id: 'dash-01', fileName: '01-platform-executive-slo.json', title: 'Platform Executive SLO', filePath: 'docker/observability/grafana/dashboards/01-platform-executive-slo.json', primaryFocus: 'SLO availability & worker fleet health', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/01-platform-executive-slo.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-02', fileName: '02-control-plane-jvm.json', title: 'Control Plane JVM & Virtual Threads', filePath: 'docker/observability/grafana/dashboards/02-control-plane-jvm.json', primaryFocus: 'JVM heap, GC, and Java 21 virtual thread carrier pool', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/02-control-plane-jvm.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-03', fileName: '03-worker-grid-fleet.json', title: 'Worker Grid Fleet', filePath: 'docker/observability/grafana/dashboards/03-worker-grid-fleet.json', primaryFocus: 'Worker availability, heartbeats, active executions & recovery', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/03-worker-grid-fleet.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-04', fileName: '04-postgres-engine.json', title: 'PostgreSQL Engine', filePath: 'docker/observability/grafana/dashboards/04-postgres-engine.json', primaryFocus: 'Postgres connections, locks, deadlocks & query latency', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/04-postgres-engine.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-05', fileName: '05-rabbitmq-dispatch-queues.json', title: 'RabbitMQ Dispatch Queues', filePath: 'docker/observability/grafana/dashboards/05-rabbitmq-dispatch-queues.json', primaryFocus: 'RabbitMQ queue depth, publish/deliver rates & memory', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/05-rabbitmq-dispatch-queues.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-06', fileName: '06-transactional-outbox-dlq.json', title: 'Transactional Outbox & DLQ', filePath: 'docker/observability/grafana/dashboards/06-transactional-outbox-dlq.json', primaryFocus: 'Outbox relay lag, DLQ depth & archival failures', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/06-transactional-outbox-dlq.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-07', fileName: '07-playwright-automation-steps.json', title: 'Playwright Automation Steps', filePath: 'docker/observability/grafana/dashboards/07-playwright-automation-steps.json', primaryFocus: 'Step duration, invocation throughput & locator strategies', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/07-playwright-automation-steps.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-08', fileName: '08-storage-authority-artifacts.json', title: 'Storage Authority & Artifacts', filePath: 'docker/observability/grafana/dashboards/08-storage-authority-artifacts.json', primaryFocus: 'Artifact disk usage & storage authority health', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/08-storage-authority-artifacts.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-09', fileName: '09-redis-cache-state.json', title: 'Redis Cache & State', filePath: 'docker/observability/grafana/dashboards/09-redis-cache-state.json', primaryFocus: 'Cache (6379) & State (6380) hit rate, memory & latency', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/09-redis-cache-state.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-10', fileName: '10-host-container-infra.json', title: 'Host & Container Infrastructure', filePath: 'docker/observability/grafana/dashboards/10-host-container-infra.json', primaryFocus: 'Host CPU, memory, disk & network I/O', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/10-host-container-infra.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-11', fileName: '11-loki-logs-search.json', title: 'Loki Logs Search', filePath: 'docker/observability/grafana/dashboards/11-loki-logs-search.json', primaryFocus: 'Aggregated structured logs across Control Plane & Workers', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/11-loki-logs-search.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-12', fileName: '12-tempo-traces.json', title: 'Tempo Distributed Traces', filePath: 'docker/observability/grafana/dashboards/12-tempo-traces.json', primaryFocus: 'OTLP distributed trace latency breakdown', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/12-tempo-traces.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-13', fileName: '13-suite-reliability-analytics.json', title: 'Suite Reliability Analytics', filePath: 'docker/observability/grafana/dashboards/13-suite-reliability-analytics.json', primaryFocus: 'Suite/execution totals, schedules & step reliability', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/13-suite-reliability-analytics.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'dash-14', fileName: '14-tenant-concurrency-quotas.json', title: 'Tenant Concurrency Quotas', filePath: 'docker/observability/grafana/dashboards/14-tenant-concurrency-quotas.json', primaryFocus: 'Desired workers, quota starvation & reconciliation drift', sourceRefs: [{ path: 'docker/observability/grafana/dashboards/14-tenant-concurrency-quotas.json', lineRange: { start: 1, end: 20 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
];

/**
 * All 20 Prometheus alert rules in alert_rules.yml (13 flagged performanceRelated: true).
 */
export const PERFORMANCE_ALERT_RULES: readonly PerformanceAlertRuleEntry[] = [
  { id: 'alert-worker-heartbeat-lost', alertName: 'WorkerHeartbeatLost', severity: 'CRITICAL', performanceRelated: true, category: 'worker-saturation', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 12, end: 23 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-execution-queue-backlog', alertName: 'ExecutionQueueBacklog', severity: 'WARNING', performanceRelated: true, category: 'queue-backlog', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 24, end: 35 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-outbox-age-warn', alertName: 'OutboxRelayOldestMessageAgeWarning', severity: 'WARNING', performanceRelated: true, category: 'outbox-lag', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 36, end: 47 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-outbox-age-crit', alertName: 'OutboxRelayOldestMessageAgeCritical', severity: 'CRITICAL', performanceRelated: true, category: 'outbox-lag', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 48, end: 59 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-outbox-dlq-spike', alertName: 'OutboxDeadLetterSpike', severity: 'WARNING', performanceRelated: false, category: 'reliability', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 60, end: 71 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-dlq-archival-fail', alertName: 'DLQArchivalFailure', severity: 'CRITICAL', performanceRelated: false, category: 'reliability', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 72, end: 83 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-dlq-accumulating', alertName: 'DLQMessagesAccumulating', severity: 'CRITICAL', performanceRelated: false, category: 'reliability', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 84, end: 95 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-rabbitmq-memory', alertName: 'RabbitMQMemoryAlarm', severity: 'CRITICAL', performanceRelated: true, category: 'rabbitmq-saturation', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 96, end: 107 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-pg-pool-exhausted', alertName: 'PostgresConnectionPoolExhausted', severity: 'CRITICAL', performanceRelated: true, category: 'db-saturation', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 108, end: 119 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-pg-deadlock', alertName: 'PostgresDeadlockDetected', severity: 'CRITICAL', performanceRelated: true, category: 'db-contention', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 120, end: 131 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-exec-high-failure', alertName: 'ExecutionHighFailureRate', severity: 'WARNING', performanceRelated: true, category: 'execution-degradation', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 132, end: 152 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-storage-unresponsive', alertName: 'StorageAuthorityUnresponsive', severity: 'CRITICAL', performanceRelated: true, category: 'storage-latency', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 153, end: 164 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-redis-down', alertName: 'RedisInstanceDown', severity: 'CRITICAL', performanceRelated: true, category: 'redis-availability', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 165, end: 176 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-alloy-dropping', alertName: 'AlloyTelemetryPipelineDropping', severity: 'WARNING', performanceRelated: true, category: 'telemetry-backpressure', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 177, end: 193 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-host-disk-critical', alertName: 'HostDiskSpaceCritical', severity: 'CRITICAL', performanceRelated: true, category: 'disk-capacity', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 194, end: 210 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-cp-cluster-degraded', alertName: 'ControlPlaneClusterDegraded', severity: 'WARNING', performanceRelated: false, category: 'cluster-ha', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 211, end: 222 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-cp-quorum-lost', alertName: 'ControlPlaneQuorumLost', severity: 'CRITICAL', performanceRelated: false, category: 'cluster-ha', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 223, end: 234 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-cp-inventory-unavail', alertName: 'ControlPlaneInventoryUnavailable', severity: 'WARNING', performanceRelated: false, category: 'cluster-ha', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 235, end: 246 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-worker-capacity-disappeared', alertName: 'WorkerCapacityTelemetryDisappeared', severity: 'WARNING', performanceRelated: true, category: 'worker-capacity', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 247, end: 320 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
  { id: 'alert-rabbitmq-unmatched', alertName: 'RabbitMQUnmatchedQueueDetected', severity: 'WARNING', performanceRelated: false, category: 'messaging-topology', sourceRefs: [{ path: 'docker/observability/prometheus/rules/alert_rules.yml', lineRange: { start: 329, end: 339 }, commitSha: COMMIT_SHA, referenceType: 'config' }] },
];

type RawMetricSeed = readonly [
  metricName: string,
  module: 'backend' | 'worker',
  meterType: 'Counter' | 'Gauge' | 'Timer',
  category: PerformanceMetricEntry['category'],
  path: string,
  line: number,
  recordedInRules: boolean,
  dashboardRefs: readonly string[],
  alertNames: readonly string[],
];

const RAW_METRIC_SEEDS: readonly RawMetricSeed[] = [
  ['jvm_threads_virtual_carrier_active', 'backend', 'Gauge', 'virtual-threads', 'backend/src/main/java/com/openautomate/config/observability/VirtualThreadMetricsConfiguration.java', 42, false, ['02-control-plane-jvm.json'], []],
  ['jvm_threads_virtual_carrier_parallelism', 'backend', 'Gauge', 'virtual-threads', 'backend/src/main/java/com/openautomate/config/observability/VirtualThreadMetricsConfiguration.java', 46, false, ['02-control-plane-jvm.json'], []],
  ['jvm_threads_virtual_carrier_pool_size', 'backend', 'Gauge', 'virtual-threads', 'backend/src/main/java/com/openautomate/config/observability/VirtualThreadMetricsConfiguration.java', 38, false, ['02-control-plane-jvm.json'], []],
  ['jvm_threads_virtual_carrier_queued', 'backend', 'Gauge', 'virtual-threads', 'backend/src/main/java/com/openautomate/config/observability/VirtualThreadMetricsConfiguration.java', 50, false, ['02-control-plane-jvm.json'], []],

  ['openautomate.grid.recovery.dead_lettered', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 143, false, ['03-worker-grid-fleet.json'], []],
  ['openautomate.grid.recovery.expired_detected', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 137, false, [], []],
  ['openautomate.grid.recovery.fenced', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 146, false, ['03-worker-grid-fleet.json'], []],
  ['openautomate.grid.recovery.requeued', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 140, false, ['03-worker-grid-fleet.json'], []],
  ['openautomate.grid.recovery.sweep_duration', 'backend', 'Timer', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 155, false, [], []],
  ['openautomate.grid.recovery.sweeps', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 134, false, ['03-worker-grid-fleet.json'], []],
  ['openautomate.grid.recovery.temp_artifacts_cleaned', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 152, false, [], []],
  ['openautomate.grid.recovery.workers_offline', 'backend', 'Counter', 'grid-recovery', 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 149, false, ['03-worker-grid-fleet.json'], []],

  ['openautomate_condition_evaluations_total', 'backend', 'Counter', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 327, false, [], []],
  ['openautomate_dispatch_queue_depth', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 70, false, [], ['ExecutionQueueBacklog']],
  ['openautomate_dlq_archival_failures_total', 'backend', 'Counter', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 106, false, [], ['DLQArchivalFailure']],
  ['openautomate_execution_terminal_outcomes_total', 'backend', 'Counter', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 199, false, [], ['ExecutionHighFailureRate']],
  ['openautomate_executions_active', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 66, false, ['03-worker-grid-fleet.json'], []],
  ['openautomate_executions_count', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 78, false, ['13-suite-reliability-analytics.json'], []],
  ['openautomate_executions_total', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 96, false, ['13-suite-reliability-analytics.json'], []],
  ['openautomate_invocation_duration_seconds', 'backend', 'Timer', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 304, false, [], []],
  ['openautomate_invocation_executions_total', 'backend', 'Counter', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 291, false, ['01-platform-executive-slo.json', '07-playwright-automation-steps.json', '13-suite-reliability-analytics.json'], []],
  ['openautomate_locator_strategy_attempts_total', 'backend', 'Counter', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 280, false, ['07-playwright-automation-steps.json', '13-suite-reliability-analytics.json'], []],
  ['openautomate_loop_outcomes_total', 'backend', 'Counter', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 348, false, [], []],
  ['openautomate_quota_reconciliation_drift_total', 'backend', 'Counter', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 114, false, ['14-tenant-concurrency-quotas.json'], []],
  ['openautomate_quota_starvation_total', 'backend', 'Counter', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 190, false, ['14-tenant-concurrency-quotas.json'], []],
  ['openautomate_retry_outcomes_total', 'backend', 'Counter', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 337, false, [], []],
  ['openautomate_step_duration_seconds', 'backend', 'Timer', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 246, false, ['07-playwright-automation-steps.json', '13-suite-reliability-analytics.json'], []],
  ['openautomate_step_executions_total', 'backend', 'Counter', 'playwright-steps', 'backend/src/main/java/com/openautomate/service/telemetry/PlaywrightStepMetricsService.java', 269, false, [], []],
  ['openautomate_suite_executions_count', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 74, false, ['13-suite-reliability-analytics.json'], []],
  ['openautomate_suite_executions_total', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 91, false, ['13-suite-reliability-analytics.json'], []],
  ['openautomate_suite_schedules_active_count', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 86, false, ['13-suite-reliability-analytics.json'], []],
  ['openautomate_suite_schedules_total_count', 'backend', 'Gauge', 'execution-dispatch', 'backend/src/main/java/com/openautomate/service/telemetry/PlatformExecutionMetricsService.java', 82, false, ['13-suite-reliability-analytics.json'], []],

  ['openautomate_worker_available', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 231, true, ['01-platform-executive-slo.json', '03-worker-grid-fleet.json'], ['WorkerHeartbeatLost', 'WorkerCapacityTelemetryDisappeared']],
  ['openautomate_worker_grid_capacity_state', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 100, true, [], ['WorkerCapacityTelemetryDisappeared']],
  ['openautomate_worker_grid_desired_workers', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 96, true, ['14-tenant-concurrency-quotas.json'], ['WorkerCapacityTelemetryDisappeared']],
  ['openautomate_worker_grid_healthy_workers', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 108, false, [], []],
  ['openautomate_worker_grid_missing_worker_series', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 112, false, [], []],
  ['openautomate_worker_grid_registered_workers', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 91, true, [], ['WorkerCapacityTelemetryDisappeared']],
  ['openautomate_worker_grid_registry_last_refresh_seconds', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 104, true, [], ['WorkerCapacityTelemetryDisappeared']],
  ['openautomate_worker_last_heartbeat_seconds', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 249, false, ['03-worker-grid-fleet.json'], []],
  ['openautomate_worker_registry_status', 'backend', 'Gauge', 'worker-fleet', 'backend/src/main/java/com/openautomate/service/grid/WorkerGridMetricsService.java', 269, false, ['03-worker-grid-fleet.json'], []],

  ['openautomate_worker_telemetry_drops_total', 'worker', 'Counter', 'worker-telemetry', 'worker/src/main/java/com/openautomate/worker/telemetry/InstrumentedDiscardOldestPolicy.java', 26, false, [], []],
];

/**
 * All 42 custom Java Micrometer metrics (41 backend + 1 worker) with explicit lifecycle flags.
 */
export const PERFORMANCE_METRICS: readonly PerformanceMetricEntry[] = RAW_METRIC_SEEDS.map(
  ([
    metricName,
    module,
    meterType,
    category,
    path,
    line,
    recordedInRules,
    dashboardRefs,
    alertNames,
  ]) => ({
    id: `metric-${metricName.replace(/[^a-zA-Z0-9]+/g, '-')}`,
    metricName,
    module,
    meterType,
    category,
    instrumented: true,
    exported: true,
    scraped: module === 'backend',
    dashboarded: dashboardRefs.length > 0,
    alerted: alertNames.length > 0,
    recordedInRules,
    dashboardRefs,
    alertNames,
    transportNote:
      module === 'backend'
        ? 'Exposed via Control Plane /actuator/prometheus and scraped by openautomate-control-plane job.'
        : 'Worker does not expose a direct Prometheus scrape endpoint; emitted via OTLP/Alloy pipeline.',
    sourceRefs: [
      {
        path,
        symbol: metricName,
        lineRange: { start: line, end: line },
        commitSha: COMMIT_SHA,
        referenceType: 'service',
      },
    ],
  })
);

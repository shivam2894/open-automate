import type { SourceReference, SourceReferenceType } from '../types';
import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type {
  AdrCodeReconciliationStatus,
  AdrRecord,
  CrossStageLinkGroup,
} from './decisionsExtensionsTypes';

const sref = (
  path: string,
  symbol: string,
  start: number,
  end: number,
  referenceType: SourceReferenceType = 'config'
): SourceReference => ({
  path,
  symbol,
  lineRange: { start, end },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType,
});

const IN_GUIDE_ADR_SOURCE = 'In-Guide Verified ADR Catalog (Live-Code Anchored)';
const IN_GUIDE_STAGE0_SOURCE = 'In-Guide Stage 0 Architecture Baseline (Live-Code Anchored)';

const makeAdr = (
  id: string,
  adrNumber: string | null,
  title: string,
  domain: AdrRecord['domain'],
  codeReconciliationStatus: AdrCodeReconciliationStatus,
  rationaleKnown: boolean,
  context: string,
  decision: string,
  consequences: string,
  reconciliationNotes: string,
  sourceFiles: readonly SourceReference[],
  options?: {
    sourceDocument?: string;
    documentedStatus?: string;
    duplicateNumberWarning?: string;
    rationaleSummary?: string;
    relatedAdrIds?: readonly string[];
    relatedGlossaryIds?: readonly string[];
    crossStageLinks?: CrossStageLinkGroup;
  }
): AdrRecord => ({
  id,
  adrNumber,
  duplicateNumberWarning: options?.duplicateNumberWarning,
  sourceDocument: options?.sourceDocument ?? IN_GUIDE_ADR_SOURCE,
  title,
  domain,
  documentedStatus: options?.documentedStatus ?? 'Adopted',
  codeReconciliationStatus,
  rationaleKnown,
  rationaleSummary:
    options?.rationaleSummary ??
    (rationaleKnown
      ? 'Documented in source ADR specification.'
      : 'Unknown / Pending Owner Confirmation — historical rationale is not recorded in repository source.'),
  context,
  decision,
  consequences,
  reconciliationNotes,
  relatedAdrIds: options?.relatedAdrIds ?? [],
  relatedGlossaryIds: options?.relatedGlossaryIds ?? [],
  crossStageLinks: options?.crossStageLinks ?? {},
  sourceFiles,
});

export const ADR_CATALOG: readonly AdrRecord[] = [
  makeAdr(
    'adr-001-postgresql-sor',
    'ADR-01',
    'PostgreSQL 18 as Authoritative System of Record & Quota Authority',
    'persistence',
    'verified-implemented',
    true,
    'Operational entities, execution state, and concurrency quotas require ACID guarantees.',
    'Use PostgreSQL 18 as the single authoritative system of record.',
    'All durable state, Flyway schema, and quota reservations reside in PostgreSQL.',
    'Verified in docker/docker-compose.yml (postgres:18.3-alpine) and V1__init_openautomate_platform.sql (40 tables).',
    [sref('docker/docker-compose.yml', 'openautomate-postgres', 526, 568)],
    { relatedGlossaryIds: ['term-execution-dispatch-queue'], crossStageLinks: { stage6Ids: ['tbl-executions', 'sys-postgres'], deploymentIds: ['svc-postgres'] } }
  ),
  makeAdr(
    'adr-002-rabbitmq-messaging',
    'ADR-02',
    'RabbitMQ 3.13+ as Primary Messaging & Task Dispatch Engine',
    'messaging',
    'superseded-in-code',
    false,
    'Originally specified RabbitMQ as both async event broker and task dispatch engine.',
    'Use RabbitMQ 3.13+ for async messaging and task dispatch.',
    'Historical doc describes AMQP task dispatch; current code splits responsibilities.',
    'Superseded for worker task dispatch: workers exclude RabbitAutoConfiguration and poll Control Plane via HTTP/HTTPS; Control Plane still uses RabbitMQ for transactional_outbox and DLQ.',
    [sref('worker/src/main/resources/application.properties', 'RabbitAutoConfiguration excluded', 5, 6)],
    {
      rationaleSummary: 'Unknown / Pending Owner Confirmation — original rationale for splitting worker dispatch out of RabbitMQ is not recorded in code.',
      relatedAdrIds: ['adr-006-outbound-worker-comm'],
      relatedGlossaryIds: ['term-worker-polling', 'term-transactional-outbox'],
      crossStageLinks: { stage6Ids: ['sys-rabbitmq'], deploymentIds: ['svc-rabbitmq', 'svc-worker-1'] },
    }
  ),
  makeAdr(
    'adr-003-redis-multitier',
    'ADR-03',
    'Redis 7.2+ Multi-Tier Cache & Ephemeral State Architecture',
    'persistence',
    'verified-implemented',
    true,
    'Ephemeral session checkpoints, rate limits, and caches need separate eviction guarantees.',
    'Separate Redis Cache (6379, allkeys-lru) from Redis State (6380, noeviction).',
    'Protects rate-limit and snapshot state from cache eviction.',
    'Verified in docker/docker-compose.yml (openautomate-redis-cache :6379 and openautomate-redis-state :6380).',
    [sref('docker/docker-compose.yml', 'redis-cache & redis-state', 625, 702)],
    { relatedGlossaryIds: ['term-redis-cache-vs-state'], crossStageLinks: { stage6Ids: ['sys-redis-cache', 'sys-redis-state'], configIds: ['cfg-redis-cache-port', 'cfg-redis-state-port'], deploymentIds: ['svc-redis-cache', 'svc-redis-state'] } }
  ),
  makeAdr(
    'adr-004-transactional-outbox',
    'ADR-04',
    'Transactional Outbox Pattern with Publisher Confirms',
    'messaging',
    'verified-implemented',
    true,
    'Prevent dual-write inconsistency between PostgreSQL commits and RabbitMQ publishing.',
    'Write domain events to transactional_outbox inside DB transactions and relay via OutboxRelayService.',
    'Guarantees at-least-once event publication when openautomate.messaging.enabled=true.',
    'Verified in OutboxRelayService.java and V1 transactional_outbox table.',
    [sref('backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java', 'OutboxRelayService', 1, 80, 'service')],
    { relatedGlossaryIds: ['term-transactional-outbox'], crossStageLinks: { stage6Ids: ['tbl-transactional_outbox'], configIds: ['cfg-messaging-enabled'] } }
  ),
  makeAdr(
    'adr-005-idempotent-inbox',
    'ADR-05',
    'Idempotent Message Consumers via Atomic Inbox Deduplication',
    'messaging',
    'verified-implemented',
    true,
    'At-least-once delivery requires consumer-side deduplication.',
    'Deduplicate incoming broker messages using atomic inbox records in ControlPlaneInboxConsumer.',
    'Prevents duplicate telemetry or state transitions on redelivery.',
    'Verified in ControlPlaneInboxConsumer.java.',
    [sref('backend/src/main/java/com/openautomate/service/messaging/ControlPlaneInboxConsumer.java', 'ControlPlaneInboxConsumer', 1, 65, 'service')]
  ),
  makeAdr(
    'adr-006-outbound-worker-comm',
    'ADR-06',
    'Pure Outbound AMQP Worker Communication with Zero Inbound Ports',
    'execution',
    'superseded-in-code',
    false,
    'Workers must maintain zero inbound listening ports.',
    'Documented as outbound AMQP + OTLP push; implemented as outbound HTTP/HTTPS polling + OTLP push.',
    'Zero inbound ports invariant is preserved, while transport changed from AMQP to HTTP polling.',
    'Superseded in code: WorkerApplication sets WebApplicationType.NONE and excludes RabbitAutoConfiguration; WorkerControlPlaneClient polls /api/v1/grid/workers/* over HTTPS.',
    [sref('worker/src/main/resources/application.properties', 'control-plane-url', 1, 15)],
    {
      rationaleSummary: 'Unknown / Pending Owner Confirmation — historical rationale for migrating worker dispatch from AMQP to HTTP polling is not recorded in source.',
      relatedAdrIds: ['adr-002-rabbitmq-messaging'],
      relatedGlossaryIds: ['term-worker-polling'],
      crossStageLinks: { stage7Ids: ['sec-worker', 'tb-worker-backend'], configIds: ['cfg-worker-control-plane-url'], deploymentIds: ['svc-worker-1'] },
    }
  ),
  makeAdr(
    'adr-007-worker-affinity',
    'ADR-07',
    'Shared-Session Worker Affinity via Incarnation-Bound Queues',
    'execution',
    'partially-implemented',
    false,
    'BrowserContext state is pinned in-memory to a specific worker incarnation.',
    'Bind worker assignments and fencing to worker incarnation UUIDs.',
    'Prevents stale workers from mutating active execution records.',
    'Partially implemented: incarnation UUIDs and claimGeneration fencing are enforced via PostgreSQL + HTTP polling rather than AMQP incarnation queues.',
    [sref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'WorkerLifecycleManager', 118, 201, 'service')],
    { relatedGlossaryIds: ['term-worker-incarnation', 'term-claim-generation'] }
  ),
  makeAdr(
    'adr-008-redis-degraded-mode',
    'ADR-08',
    'Graceful Cache-Bypass Degraded Mode on Redis Failure',
    'persistence',
    'partially-implemented',
    true,
    'Temporary Redis unavailability should not brick core API paths.',
    'Allow cache-bypass degradation on volatile Redis cache paths.',
    'Reduces blast radius of cache-tier outages.',
    'Cache-tier degradation is supported while Redis State (6380) uses fail-safe noeviction for snapshots/rate limits.',
    [sref('docker/docker-compose.yml', 'openautomate-redis-cache', 625, 665)],
  ),
  makeAdr(
    'adr-009-clean-start-schema',
    'ADR-09',
    'Clean-Start Database Schema Redesign without Legacy Debt',
    'persistence',
    'verified-implemented',
    false,
    'Greenfield schema consolidation into a single normalized Flyway baseline.',
    'Maintain a clean-start schema in V1__init_openautomate_platform.sql (40 tables).',
    'All subsequent schema changes must be forward-only Flyway migrations (see F10A-03).',
    'Verified: 1 migration file (V1__init_openautomate_platform.sql) defines 40 tables.',
    [sref('backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', 'V1__init_openautomate_platform.sql', 1, 50)],
    {
      rationaleSummary: 'Unknown / Pending Owner Confirmation — historical rationale for single-file V1 consolidation is not recorded in source.',
      relatedGlossaryIds: ['term-flyway-v1'],
      crossStageLinks: { configIds: ['cfg-flyway-enabled'] },
    }
  ),
  makeAdr(
    'adr-010-multiservice-compose',
    'ADR-10',
    'Multi-Service Containerized Deployment Architecture (15 Containers)',
    'deployment',
    'superseded-in-code',
    true,
    'Single-VM production deployment requires isolated, dependency-ordered containers.',
    'Deploy OpenAutomate via multi-service Docker Compose.',
    'Expanded over time from 15 containers to 19 services.',
    'Superseded in code: canonical docker/docker-compose.yml defines 19 services across 9 networks and 10 persistent volumes.',
    [sref('docker/docker-compose.yml', 'services', 1, 40)],
    { relatedAdrIds: ['adr-033-canonical-topology'], crossStageLinks: { deploymentIds: ['svc-nginx', 'svc-control-plane'] } }
  ),
  makeAdr('adr-011-jenkins-cicd', 'ADR-11', 'Dependency-Aware 25-Stage Jenkins CI/CD Pipeline', 'deployment', 'partially-implemented', true, 'Automated build, security scan, and @sha256 release bundling.', 'Execute Jenkins pipeline stages with Trivy, tests, and bundle verification.', 'Produces immutable @sha256-pinned release bundles.', 'Jenkinsfile implements multi-stage pipeline with Trivy, tests, and assemble_release_bundle.sh (Checkstyle/SpotBugs gap tracked in F10A-04).', [sref('Jenkinsfile', 'pipeline', 1, 68)]),
  makeAdr('adr-012-async-processing', 'ADR-12', 'Application-Wide Asynchronous Processing Model', 'platform', 'verified-implemented', true, 'Long-running executions and Git ops must not block HTTP threads.', 'Decouple execution dispatch, heartbeats, and outbox processing asynchronously.', 'Improves UI responsiveness and bounded scheduler shutdown.', 'Verified across OpenAutomateSchedulerConfiguration and execution dispatch services.', [sref('backend/src/main/java/com/openautomate/config/OpenAutomateSchedulerConfiguration.java', 'OpenAutomateSchedulerConfiguration', 37, 70, 'service')]),
  makeAdr('adr-013-worker-auth-fencing', 'ADR-13', 'Worker Authentication, Incarnation Fencing & Tokens', 'security', 'verified-implemented', true, 'Prevent unauthorized or zombie workers from claiming/mutating executions.', 'Authenticate workers via owk_ bootstrap tokens and fence leases via claimGeneration/incarnation UUID.', 'Isolates Grid worker endpoints under ROLE_GRID_WORKER.', 'Verified in SecurityConfig.java and StompSecurityChannelInterceptor.', [sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 1, 60)], { relatedGlossaryIds: ['term-owk-token', 'term-claim-generation'], crossStageLinks: { stage7Ids: ['auth-owk', 'role-grid-worker'] } }),
  makeAdr('adr-014-clustered-scheduler', 'ADR-14', 'Hybrid Clustered Scheduler (PostgreSQL + Redis + RabbitMQ)', 'execution', 'partially-implemented', true, 'Scheduled suites require deterministic triggering.', 'Coordinate suite schedules via PostgreSQL schedules and application schedulers.', 'Avoids duplicate schedule runs.', 'Verified via suite_schedules table and Spring schedulers.', [sref('backend/src/main/java/com/openautomate/config/OpenAutomateSchedulerConfiguration.java', 'OpenAutomateSchedulerConfiguration', 1, 45)], { crossStageLinks: { stage6Ids: ['tbl-suite_schedules'] } }),
  makeAdr('adr-015-grafana-platform', 'ADR-15', 'Grafana as Primary Observability & Visualization Platform', 'observability', 'verified-implemented', true, 'Unified metrics, logs, and trace visualization.', 'Provision Grafana 11.3.0 with 14 dashboards behind Nginx auth_request.', 'Centralizes Dev Admin operational visibility.', 'Verified in docker/docker-compose.yml (openautomate-grafana) and 14 provisioned JSON dashboards.', [sref('docker/docker-compose.yml', 'openautomate-grafana', 760, 815)], { crossStageLinks: { observabilityIds: ['obs-comp-grafana'], deploymentIds: ['svc-grafana'] } }),
  makeAdr('adr-016-prometheus-metrics', 'ADR-16', 'Prometheus for Time-Series Metrics Collection', 'observability', 'verified-implemented', true, 'Time-series scraping and recording/alert rule evaluation.', 'Run Prometheus v3.13.5 scraping Actuator, RabbitMQ, Postgres, Redis, Alloy, and node_exporter.', 'Evaluates 27 recording rules and 20 alert rules.', 'Verified in docker/observability/prometheus/prometheus.yml.', [sref('docker/observability/prometheus/prometheus.yml', 'scrape_configs', 1, 45)], { crossStageLinks: { observabilityIds: ['obs-comp-prometheus'], deploymentIds: ['svc-prometheus'] } }),
  makeAdr('adr-017-loki-low-cardinality', 'ADR-17', 'Grafana Loki for Low-Cardinality Label Centralized Logging', 'observability', 'verified-implemented', true, 'High-cardinality labels (execution_id, trace_id) cause Loki index explosion.', 'Index strictly low-cardinality stream labels and keep IDs in structured JSON payloads.', 'Preserves Loki query speed and bounded memory.', 'Verified in Alloy config and Log4j2 JSON layout.', [sref('docker/docker-compose.yml', 'openautomate-loki', 816, 853)], { relatedGlossaryIds: ['term-loki-low-cardinality'], crossStageLinks: { observabilityIds: ['obs-comp-loki'], deploymentIds: ['svc-loki'] } }),
  makeAdr('adr-018-tempo-tracing', 'ADR-18', 'Grafana Tempo for Distributed Tracing (TraceQL & SpanMetrics)', 'observability', 'verified-implemented', true, 'End-to-end trace correlation across Control Plane and Workers.', 'Collect OTLP spans in Alloy and forward to Grafana Tempo 2.6.0.', 'Enables TraceQL lookups and span metrics.', 'Verified in docker/docker-compose.yml (openautomate-tempo) and Alloy config.', [sref('docker/docker-compose.yml', 'openautomate-tempo', 854, 897)], { crossStageLinks: { observabilityIds: ['obs-comp-tempo'], deploymentIds: ['svc-tempo'] } }),
  makeAdr('adr-019-alloy-collector', 'ADR-19', 'Grafana Alloy as Unified Telemetry Collection Daemon', 'observability', 'verified-implemented', true, 'Unified OTLP receiver and log forwarder without exposing docker.sock to Control Plane.', 'Run Grafana Alloy v1.21.3 receiving OTLP :4317/:4318.', 'Centralizes tail sampling and telemetry routing.', 'Verified in docker/docker-compose.yml (openautomate-alloy).', [sref('docker/docker-compose.yml', 'openautomate-alloy', 898, 948)], { relatedGlossaryIds: ['term-grafana-alloy'], crossStageLinks: { observabilityIds: ['obs-comp-alloy'], deploymentIds: ['svc-alloy'] } }),
  makeAdr('adr-020-alertmanager-routing', 'ADR-20', 'Alertmanager for Deduplicated Alert Routing & Silencing', 'observability', 'verified-implemented', true, 'Prometheus alerts require deduplication and webhook delivery to Control Plane.', 'Route alerts via Alertmanager v0.28.0 on notification-net to /api/v1/incidents/webhook.', 'Creates durable incident records in Control Plane.', 'Verified in docker/docker-compose.yml (openautomate-alertmanager).', [sref('docker/docker-compose.yml', 'openautomate-alertmanager', 710, 760)], { crossStageLinks: { observabilityIds: ['obs-comp-alertmanager'], deploymentIds: ['svc-alertmanager'] } }),
  makeAdr('adr-021-worker-logging', 'ADR-21', 'Centralized Worker Logging via Container Stdout & Alloy', 'observability', 'verified-implemented', true, 'Eliminate worker log blind spots without inbound worker ports.', 'Emit Log4j2 JSON logs to stdout/OTLP forwarded via Alloy to Loki.', 'Keeps workers headless with full log visibility.', 'Verified in worker OTLP configuration.', [sref('worker/src/main/resources/application.properties', 'worker-otlp', 1, 20)], { crossStageLinks: { deploymentIds: ['svc-worker-1'] } }),
  makeAdr('adr-022-admin-log-explorer', 'ADR-22', 'Admin Log Explorer Integration with Loki & LogQL', 'observability', 'verified-implemented', true, 'Replace in-memory log scanning with indexed Loki queries.', 'Query Loki :3100 from Control Plane over telemetry-query-net.', 'Scales log search for Dev Admins.', 'Verified in AdminLogExplorerPage and telemetry-query-net.', [sref('docker/docker-compose.yml', 'openautomate-loki', 816, 853)], { crossStageLinks: { deploymentIds: ['svc-loki', 'svc-control-plane'] } }),
  makeAdr('adr-023-rabbitmq-memory', 'ADR-23', 'Reconciled RabbitMQ Memory & Disk Resource Governance', 'messaging', 'partially-implemented', true, 'Align container memory limits with Erlang watermark and Prometheus alerts.', 'Set early warning at 80% of watermark and critical alarm at watermark.', 'Prevents silent publisher blocking.', 'Compose configures 768M memory limit on openautomate-rabbitmq (exact watermark alignment subject to host config).', [sref('docker/rabbitmq/20-openautomate.conf', 'rabbitmq-memory', 1, 19)], { crossStageLinks: { deploymentIds: ['svc-rabbitmq'] } }),
  makeAdr('adr-024-dlq-encryption', 'ADR-24', 'Dedicated Controlled DLQ Consumer with AES-256-GCM Encryption', 'security', 'verified-implemented', true, 'Dead-letter payloads may contain sensitive execution metadata.', 'Archive DLQ payloads encrypted in dlq_archive_records.', 'Protects archived broker payloads at rest.', 'Verified via dlq_archive_records table and DlqRecordsPage.', [sref('backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', 'dlq_archive_records', 1, 50)], { crossStageLinks: { stage6Ids: ['tbl-dlq_archive_records'] } }),
  makeAdr('adr-025-redis-eviction-checkpoints', 'ADR-25', 'Redis Multi-Tier Eviction & Session Checkpoint Durability', 'persistence', 'verified-implemented', true, 'Volatile cache must not evict active execution snapshots.', 'Use allkeys-lru on Cache (6379) and noeviction + AOF on State (6380).', 'Preserves live execution stream replay buffers.', 'Verified in docker/docker-compose.yml.', [sref('docker/docker-compose.yml', 'redis-state', 665, 702)], { crossStageLinks: { deploymentIds: ['svc-redis-cache', 'svc-redis-state'] } }),
  makeAdr('adr-026-host-ops-agent', 'ADR-26', 'Secure Host Operations Agent for Container Lifecycle Governance', 'security', 'not-verified', true, 'Control Plane should not mount docker.sock directly.', 'Prohibit docker.sock in Control Plane and restrict container ops.', 'Reduces container escape blast radius.', 'Control Plane does not mount docker.sock; Portainer mounts docker.sock directly (see F10A-01).', [sref('docker/docker-compose.yml', 'openautomate-control-plane', 1, 60)], { crossStageLinks: { deploymentIds: ['svc-control-plane', 'svc-portainer'] } }),
  makeAdr('adr-027-observability-retention', 'ADR-27', 'Observability Storage Retention & Resource Budgets', 'observability', 'verified-implemented', true, 'Bound TSDB, log, and trace disk usage on single-VM host.', 'Configure explicit retention windows (Prometheus 35d, Loki 14d, Tempo 168h).', 'Prevents NVMe disk exhaustion.', 'Verified in Compose and observability configs.', [sref('docker/observability/prometheus/prometheus.yml', 'global', 1, 30)], { crossStageLinks: { deploymentIds: ['svc-prometheus', 'svc-loki', 'svc-tempo'] } }),
  makeAdr('adr-028-two-phase-cancellation', 'ADR-28', 'Decoupled 2-Phase Cancellation State Machine with Fencing', 'execution', 'verified-implemented', true, 'Concurrent cancellation and worker completion can race on quota release.', 'Transition CANCELLATION_REQUESTED -> CANCELLED with fencing and exact-once quota release.', 'Prevents negative or leaked concurrency quotas.', 'Verified in CanonicalExecutionCoordinationService and GridCancellationWatchdogService.', [sref('backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java', 'CanonicalExecutionCoordinationService', 1, 60, 'service')]),
  makeAdr('adr-029-no-queue-purge', 'ADR-29', 'Prohibition of Indiscriminate Execution Queue Purging', 'execution', 'verified-implemented', true, 'Purging queues orphans QUEUED execution records and leaks reservations.', 'Forbid raw queue purges in favor of transactional cancellation.', 'Preserves DB-to-queue consistency.', 'Verified in AdminMaintenanceController and coordination services.', [sref('backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java', 'AdminMaintenanceController', 1, 50, 'service')]),
  makeAdr(
    'adr-030-dev-admin-role',
    'ADR-30',
    'Platform-Level DEV_ADMIN Role & Single-Active Database Invariant',
    'security',
    'verified-implemented',
    true,
    'Separate technical platform administration from tenant/user admin.',
    'Introduce ROLE_DEV_ADMIN with a PostgreSQL partial unique index enforcing single active DEV_ADMIN.',
    'Protects infrastructure consoles and Architecture Guide.',
    'Verified in SecurityConfig.java and DevAdminRoute in frontend/src/App.tsx.',
    [sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 1, 60)],
    {
      duplicateNumberWarning: 'Duplicate historical number ADR-30 in source document (also used at line 55 for Durable PostgreSQL Incident Lifecycle Management).',
      relatedGlossaryIds: ['term-dev-admin'],
      crossStageLinks: { stage7Ids: ['role-dev-admin'] },
    }
  ),
  makeAdr(
    'adr-030-incident-lifecycle',
    'ADR-30',
    'Durable PostgreSQL Incident Lifecycle Management',
    'observability',
    'verified-implemented',
    true,
    'Alertmanager silences are ephemeral and lack durable audit history.',
    'Persist infrastructure_incidents in PostgreSQL via Alertmanager webhook.',
    'Provides durable Dev Admin incident tracking.',
    'Verified in infrastructure_incidents table and IncidentsPage.',
    [sref('backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', 'infrastructure_incidents', 1, 50)],
    {
      duplicateNumberWarning: 'Duplicate historical number ADR-30 in source document (also used at line 46 for Platform-Level DEV_ADMIN Role).',
      crossStageLinks: { stage6Ids: ['tbl-infrastructure_incidents'] },
    }
  ),
  makeAdr(
    'adr-031-dev-admin-transfer',
    'ADR-31',
    'Atomic DEV_ADMIN Ownership Transfer & Host CLI Emergency Recovery',
    'security',
    'partially-implemented',
    true,
    'Single-active DEV_ADMIN requires safe ownership transfer.',
    'Perform atomic transfer with row-level locking and session revocation.',
    'Prevents lockout or dual DEV_ADMIN states.',
    'Ownership transfer is implemented in backend auth/admin services; host CLI recovery is external to app bundle.',
    [sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 1, 60)],
    { duplicateNumberWarning: 'Duplicate historical number ADR-31 in source document (also used at line 56 for High-Frequency Browser Event Coalescing).' }
  ),
  makeAdr(
    'adr-031-telemetry-coalescing',
    'ADR-31',
    'High-Frequency Browser Event Coalescing over OTLP',
    'observability',
    'not-verified',
    true,
    'Unbounded browser step events could overwhelm telemetry ingestion.',
    'Batch/coalesce high-frequency telemetry frames.',
    'Protects Alloy/Tempo ingestion throughput.',
    'Alloy tail sampling and batching are configured; 250ms browser event coalescing claim is not verified at runtime.',
    [sref('docker/docker-compose.yml', 'openautomate-alloy', 898, 948)],
    { duplicateNumberWarning: 'Duplicate historical number ADR-31 in source document (also used at line 47 for Atomic DEV_ADMIN Ownership Transfer).' }
  ),
  makeAdr('adr-032-console-rbac', 'ADR-32', 'Restricting 5 Administrative Consoles to DEV_ADMIN & Default-Deny Policy', 'security', 'verified-implemented', true, 'Grafana, RabbitMQ, Portainer, Logs, and Metrics expose sensitive internals.', 'Gate administrative consoles behind ROLE_DEV_ADMIN and Nginx auth_request.', 'Enforces defense-in-depth route & proxy checks.', 'Verified in App.tsx (DevAdminRoute) and Nginx auth_request (Portainer :9000 direct exposure tracked in F10A-01).', [sref('docker/nginx.conf', 'nginx auth_request', 1, 51)], { crossStageLinks: { stage7Ids: ['sec-consoles', 'tb-nginx-consoles', 'role-dev-admin'] } }),
  makeAdr('adr-033-canonical-topology', 'ADR-33', 'Canonical 16-Container Topology & AlmaLinux 10 Production Cutover', 'deployment', 'superseded-in-code', true, 'Production single-VM AlmaLinux 10 cutover with SELinux Enforcing.', 'Deploy canonical Compose topology with zero-inbound workers and SELinux volume labels.', 'Superseded container count: canonical Compose now defines 19 services.', 'Superseded count (16 -> 19 services across 9 networks); AlmaLinux 10 + SELinux :Z/:z labels verified in docker/docker-compose.yml.', [sref('docker/docker-compose.yml', 'services', 1, 50)], { relatedAdrIds: ['adr-010-multiservice-compose'], crossStageLinks: { deploymentIds: ['svc-nginx', 'svc-control-plane'] } }),
  makeAdr('adr-034-redis-noeviction', 'ADR-34', 'Single-Instance Redis noeviction with TTL Passive Expiration', 'persistence', 'verified-implemented', true, 'Session/snapshot buffers must not be silently evicted under memory pressure.', 'Configure noeviction with TTLs on Redis State (6380).', 'Preserves snapshot integrity.', 'Verified in docker/docker-compose.yml (openautomate-redis-state).', [sref('docker/docker-compose.yml', 'openautomate-redis-state', 665, 702)], { crossStageLinks: { deploymentIds: ['svc-redis-state'] } }),
  makeAdr('adr-035-cursor-snapshot-replay', 'ADR-35', 'Cursor-Based Snapshot Replay for Lossy Redis Pub/Sub Recovery', 'execution', 'verified-implemented', true, 'STOMP/PubSub clients can miss frames on reconnect.', 'Persist cursor-indexed execution snapshots in Redis State for replay.', 'Prevents missed step updates in live ExecutionTreeViewer.', 'Verified in ExecutionSnapshotService and useExecutionStream.', [sref('backend/src/main/java/com/openautomate/service/execution/ExecutionSnapshotService.java', 'ExecutionSnapshotService', 1, 50, 'service')]),
  makeAdr('adr-036-first-user-dev-admin', 'ADR-36', 'Mandatory First-User DEV_ADMIN Bootstrap & Atomic Race Defense', 'security', 'verified-implemented', true, 'Fresh deployments require an initial DEV_ADMIN without race conditions.', 'Enforce atomic first-user bootstrap in registration/auth service.', 'Prevents concurrent bootstrap privilege escalation.', 'Verified in AuthenticationService.java.', [sref('backend/src/main/java/com/openautomate/service/auth/AuthenticationService.java', 'AuthenticationService', 1, 50, 'service')], { crossStageLinks: { stage7Ids: ['auth-bootstrap-secret'] } }),
  makeAdr('adr-037-session-revocation-epochs', 'ADR-37', 'Durable PostgreSQL Session Revocation Epochs for RBAC Invalidation', 'security', 'verified-implemented', true, 'Role changes or lockouts must invalidate active sessions across requests.', 'Track revocation epoch in PostgreSQL and validate on session/STOMP checks.', 'Eliminates stale-privilege windows.', 'Verified in SecurityConfig and StompSecurityChannelInterceptor.', [sref('backend/src/main/java/com/openautomate/service/websocket/StompSecurityChannelInterceptor.java', 'StompSecurityChannelInterceptor', 1, 50, 'service')]),
  makeAdr('adr-038-canonical-lock-ordering', 'ADR-38', 'Canonical Entity-to-Table Naming & Global Lock Ordering Verification', 'persistence', 'verified-implemented', true, 'Concurrent execution, assignment, and quota updates risk deadlocks.', 'Enforce a canonical 7-tier lock ordering across coordination services.', 'Eliminates database deadlocks under load.', 'Verified in CanonicalExecutionCoordinationService.', [sref('backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java', 'CanonicalExecutionCoordinationService', 1, 60, 'service')]),
  makeAdr('adr-s0-01-executable-war', null, 'Executable WAR Packaging Running Standalone via java -jar', 'deployment', 'verified-implemented', false, 'Stage 0 baseline reconciliation of Control Plane packaging.', 'Package backend as ROOT.war with SpringBootServletInitializer while launching via java -jar in Dockerfile.control-plane.', 'Supports standalone container execution without external Tomcat.', 'Verified in backend/pom.xml and docker/Dockerfile.control-plane.', [sref('docker/Dockerfile.control-plane', 'ENTRYPOINT', 76, 77), sref('backend/pom.xml', 'packaging', 1, 30)], { sourceDocument: IN_GUIDE_STAGE0_SOURCE, documentedStatus: 'Stage 0 Verified', crossStageLinks: { deploymentIds: ['svc-control-plane'] } }),
  makeAdr('adr-s0-02-static-guide-metadata', null, 'Static Typed TypeScript Metadata Bundled in Frontend (No Guide Backend)', 'platform', 'verified-implemented', true, 'Architecture & Engineering Guide requires zero backend/DB coupling.', 'Store all guide catalogs and validators as typed TypeScript modules in frontend/src/data/architecture-guide/.', 'Enables compile-time type safety and CI validation via validate-architecture-guide.mjs.', 'Verified across Stages 1–11.', [sref('frontend/src/data/architecture-guide/index.ts', 'Architecture Guide Metadata Barrel', 1, 40, 'component')], { sourceDocument: IN_GUIDE_STAGE0_SOURCE, documentedStatus: 'Approved Planning Baseline' }),
  makeAdr('adr-s0-03-trace-viewer-static', null, 'Playwright Trace Viewer Served as Static SPA Assets', 'platform', 'verified-implemented', true, 'Trace viewer assets live in backend static resources and frontend/dist.', 'Serve trace-viewer assets statically without a dedicated Nginx proxy block.', 'Simplifies deployment and avoids extra upstream routing.', 'Verified in Stage 0 discrepancy #7.', [sref('docker/nginx.conf', 'nginx static SPA', 1, 51)], { sourceDocument: IN_GUIDE_STAGE0_SOURCE, documentedStatus: 'Stage 0 Verified' }),
];

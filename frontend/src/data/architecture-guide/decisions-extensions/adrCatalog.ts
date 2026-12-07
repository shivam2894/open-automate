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
    'RabbitMQ 3.13+ for Control Plane Messaging, Outbox Relay & DLQ',
    'messaging',
    'verified-implemented',
    true,
    'Control Plane domain events, dead-letter archiving, and telemetry fan-out require durable brokered messaging.',
    'Use RabbitMQ 3.13+ in Control Plane for transactional_outbox relay, inbox deduplication, and DLQ archiving, while workers use outbound HTTP polling.',
    'Keeps broker credentials and AMQP connections confined to Control Plane while preserving zero inbound ports and simpler HTTP transport on workers.',
    'Verified in Control Plane OutboxRelayService / ControlPlaneInboxConsumer and worker/src/main/resources/application.properties (RabbitAutoConfiguration excluded on workers).',
    [sref('worker/src/main/resources/application.properties', 'RabbitAutoConfiguration excluded', 5, 6)],
    {
      rationaleSummary: 'Reconstructed current rationale: confining RabbitMQ to Control Plane outbox/inbox/DLQ avoids AMQP client coupling and inbound ports on headless workers.',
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
    'Outbound HTTP/HTTPS Worker Polling with Zero Inbound Ports',
    'execution',
    'verified-implemented',
    true,
    'Workers must maintain zero inbound listening ports across NAT and firewall boundaries.',
    'Run headless workers (WebApplicationType.NONE, RabbitAutoConfiguration excluded) polling /api/v1/grid/workers/* over outbound HTTP/HTTPS and pushing OTLP telemetry.',
    'Preserves the zero-inbound-ports invariant while using stateless HTTP/HTTPS polling instead of worker-side AMQP connections.',
    'Verified: WorkerApplication disables embedded web server, excludes RabbitAutoConfiguration, and polls Control Plane over HTTP/HTTPS.',
    [sref('worker/src/main/resources/application.properties', 'control-plane-url', 1, 15)],
    {
      rationaleSummary: 'Reconstructed current rationale: outbound HTTP/HTTPS polling keeps workers firewall-friendly with zero inbound ports and no broker client dependency.',
      relatedAdrIds: ['adr-002-rabbitmq-messaging'],
      relatedGlossaryIds: ['term-worker-polling'],
      crossStageLinks: { stage7Ids: ['sec-worker', 'tb-worker-backend'], configIds: ['cfg-worker-control-plane-url'], deploymentIds: ['svc-worker-1'] },
    }
  ),
  makeAdr(
    'adr-007-worker-affinity',
    'ADR-07',
    'Worker Incarnation UUID & claimGeneration Fencing',
    'execution',
    'verified-implemented',
    true,
    'BrowserContext state is pinned in-memory to a specific worker process incarnation.',
    'Bind worker registration and assignment leases to per-process worker incarnation UUIDs and monotonic claimGeneration fencing in PostgreSQL.',
    'Prevents stale or restarted workers from mutating active execution records or leaking concurrency quotas.',
    'Verified in WorkerLifecycleManager.java and PostgreSQL-backed claimGeneration lease fencing.',
    [sref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'WorkerLifecycleManager', 118, 201, 'service')],
    {
      rationaleSummary: 'Reconstructed current rationale: incarnation UUIDs and monotonic claimGeneration prevent split-brain mutations from restarted or delayed workers.',
      relatedGlossaryIds: ['term-worker-incarnation', 'term-claim-generation'],
    }
  ),
  makeAdr(
    'adr-008-redis-degraded-mode',
    'ADR-08',
    'Split-Tier Redis Policy: Volatile Cache (6379) vs. Durable State (6380)',
    'persistence',
    'verified-implemented',
    true,
    'Volatile API/session caches and durable execution replay/rate-limit state require distinct eviction and persistence guarantees.',
    'Run Cache Redis (:6379) with allkeys-lru for volatile cache and State Redis (:6380) with noeviction + AOF for snapshots and rate limits.',
    'Isolates volatile cache pressure from durable execution replay buffers and rate-limit state.',
    'Verified in docker/docker-compose.yml (openautomate-redis-cache :6379 and openautomate-redis-state :6380).',
    [sref('docker/docker-compose.yml', 'openautomate-redis-cache', 625, 665)],
  ),
  makeAdr(
    'adr-009-clean-start-schema',
    'ADR-09',
    'Clean-Start Single-Baseline Flyway Schema (40 Tables)',
    'persistence',
    'verified-implemented',
    true,
    'Greenfield schema consolidation into a single normalized Flyway baseline.',
    'Maintain the baseline schema in V1__init_openautomate_platform.sql (40 tables) with forward-only Flyway migrations thereafter.',
    'Establishes deterministic schema initialization across dev, test, and production PostgreSQL 18 instances.',
    'Verified: 1 migration file (V1__init_openautomate_platform.sql) defines 40 CREATE TABLE statements.',
    [sref('backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', 'V1__init_openautomate_platform.sql', 1, 50)],
    {
      rationaleSummary: 'Reconstructed current rationale: consolidates the initial platform data model into one normalized V1 baseline without legacy migration debt.',
      relatedGlossaryIds: ['term-flyway-v1'],
      crossStageLinks: { configIds: ['cfg-flyway-enabled'] },
    }
  ),
  makeAdr(
    'adr-010-multiservice-compose',
    'ADR-10',
    'Multi-Service Containerized Deployment Architecture (19 Services)',
    'deployment',
    'verified-implemented',
    true,
    'Single-VM production deployment requires isolated, dependency-ordered containers.',
    'Deploy OpenAutomate via multi-service Docker Compose (19 services across 9 isolated networks and 10 persistent volumes).',
    'Enforces network segmentation between ingress, control plane, workers, datastores, and observability.',
    'Verified in docker/docker-compose.yml (19 services, 9 networks, 10 volumes).',
    [sref('docker/docker-compose.yml', 'services', 1, 40)],
    { relatedAdrIds: ['adr-033-canonical-topology'], crossStageLinks: { deploymentIds: ['svc-nginx', 'svc-control-plane'] } }
  ),
  makeAdr('adr-011-jenkins-cicd', 'ADR-11', 'Modular Remote VM Deployment Pipeline (Jenkinsfile.deploy)', 'deployment', 'verified-implemented', true, 'Single-VM deployments require selective, deterministic builds for Control Plane, Workers, Frontend SPA, and configs.', 'Use Jenkinsfile.deploy as the canonical pipeline to build linux/amd64 images, version frontend releases from frontend/package.json + BUILD_NUMBER, sync configs, and verify container health. Root Jenkinsfile is an unused legacy CI definition (references unconfigured Checkstyle/SpotBugs plugins).', 'Provides deterministic release directories (releases/<semver>-b<build>) and atomic current symlink cutover.', 'Verified in Jenkinsfile.deploy (Stages 1–6); root Jenkinsfile is unused and Checkstyle/SpotBugs are not configured in pom.xml or backend/pom.xml.', [sref('Jenkinsfile.deploy', 'pipeline', 1, 75), sref('Jenkinsfile.deploy', 'Deploy Frontend SPA', 172, 230)]),
  makeAdr('adr-012-async-processing', 'ADR-12', 'Application-Wide Asynchronous Processing Model', 'platform', 'verified-implemented', true, 'Long-running executions and Git ops must not block HTTP threads.', 'Decouple execution dispatch, heartbeats, and outbox processing asynchronously.', 'Improves UI responsiveness and bounded scheduler shutdown.', 'Verified across OpenAutomateSchedulerConfiguration and execution dispatch services.', [sref('backend/src/main/java/com/openautomate/config/OpenAutomateSchedulerConfiguration.java', 'OpenAutomateSchedulerConfiguration', 37, 70, 'service')]),
  makeAdr('adr-013-worker-auth-fencing', 'ADR-13', 'Worker Authentication, Incarnation Fencing & Tokens', 'security', 'verified-implemented', true, 'Prevent unauthorized or zombie workers from claiming/mutating executions.', 'Authenticate workers via owk_ bootstrap tokens and fence leases via claimGeneration/incarnation UUID.', 'Isolates Grid worker endpoints under ROLE_GRID_WORKER.', 'Verified in SecurityConfig.java and StompSecurityChannelInterceptor.', [sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 1, 60)], { relatedGlossaryIds: ['term-owk-token', 'term-claim-generation'], crossStageLinks: { stage7Ids: ['auth-owk', 'role-grid-worker'] } }),
  makeAdr('adr-014-clustered-scheduler', 'ADR-14', 'Clustered Suite Scheduler with Leader Election Fencing', 'execution', 'verified-implemented', true, 'Scheduled suites require deterministic triggering without duplicate runs across Control Plane instances.', 'Coordinate suite schedules via PostgreSQL suite_schedules, SuiteSchedulerManager, ClusterNodeRegistryService, and ClusterSchedulerLeaderService leadership fencing.', 'Avoids duplicate schedule runs when multiple Control Plane instances exist.', 'Verified in OpenAutomateSchedulerConfiguration, ClusterSchedulerLeaderService, SuiteSchedulerManager, and suite_schedules.', [sref('backend/src/main/java/com/openautomate/config/OpenAutomateSchedulerConfiguration.java', 'OpenAutomateSchedulerConfiguration', 1, 45), sref('backend/src/main/java/com/openautomate/service/schedule/SuiteSchedulerManager.java', 'SuiteSchedulerManager', 26, 60, 'service')], { crossStageLinks: { stage6Ids: ['tbl-suite_schedules'] } }),
  makeAdr('adr-015-grafana-platform', 'ADR-15', 'Grafana as Primary Observability & Visualization Platform', 'observability', 'verified-implemented', true, 'Unified metrics, logs, and trace visualization.', 'Provision Grafana 11.3.0 with 14 dashboards behind Nginx auth_request.', 'Centralizes Dev Admin operational visibility.', 'Verified in docker/docker-compose.yml (openautomate-grafana) and 14 provisioned JSON dashboards.', [sref('docker/docker-compose.yml', 'openautomate-grafana', 760, 815)], { crossStageLinks: { observabilityIds: ['obs-comp-grafana'], deploymentIds: ['svc-grafana'] } }),
  makeAdr('adr-016-prometheus-metrics', 'ADR-16', 'Prometheus for Time-Series Metrics Collection', 'observability', 'verified-implemented', true, 'Time-series scraping and recording/alert rule evaluation.', 'Run Prometheus v3.13.5 scraping Actuator, RabbitMQ, Postgres, Redis, Alloy, and node_exporter.', 'Evaluates 27 recording rules and 20 alert rules.', 'Verified in docker/observability/prometheus/prometheus.yml.', [sref('docker/observability/prometheus/prometheus.yml', 'scrape_configs', 1, 45)], { crossStageLinks: { observabilityIds: ['obs-comp-prometheus'], deploymentIds: ['svc-prometheus'] } }),
  makeAdr('adr-017-loki-low-cardinality', 'ADR-17', 'Grafana Loki for Low-Cardinality Label Centralized Logging', 'observability', 'verified-implemented', true, 'High-cardinality labels (execution_id, trace_id) cause Loki index explosion.', 'Index strictly low-cardinality stream labels and keep IDs in structured JSON payloads.', 'Preserves Loki query speed and bounded memory.', 'Verified in Alloy config and Log4j2 JSON layout.', [sref('docker/docker-compose.yml', 'openautomate-loki', 816, 853)], { relatedGlossaryIds: ['term-loki-low-cardinality'], crossStageLinks: { observabilityIds: ['obs-comp-loki'], deploymentIds: ['svc-loki'] } }),
  makeAdr('adr-018-tempo-tracing', 'ADR-18', 'Grafana Tempo for Distributed Tracing (TraceQL & SpanMetrics)', 'observability', 'verified-implemented', true, 'End-to-end trace correlation across Control Plane and Workers.', 'Collect OTLP spans in Alloy and forward to Grafana Tempo 2.6.0.', 'Enables TraceQL lookups and span metrics.', 'Verified in docker/docker-compose.yml (openautomate-tempo) and Alloy config.', [sref('docker/docker-compose.yml', 'openautomate-tempo', 854, 897)], { crossStageLinks: { observabilityIds: ['obs-comp-tempo'], deploymentIds: ['svc-tempo'] } }),
  makeAdr('adr-019-alloy-collector', 'ADR-19', 'Grafana Alloy as Unified Telemetry Collection Daemon', 'observability', 'verified-implemented', true, 'Unified OTLP receiver and log forwarder without exposing docker.sock to Control Plane.', 'Run Grafana Alloy v1.21.3 receiving OTLP :4317/:4318.', 'Centralizes tail sampling and telemetry routing.', 'Verified in docker/docker-compose.yml (openautomate-alloy).', [sref('docker/docker-compose.yml', 'openautomate-alloy', 898, 948)], { relatedGlossaryIds: ['term-grafana-alloy'], crossStageLinks: { observabilityIds: ['obs-comp-alloy'], deploymentIds: ['svc-alloy'] } }),
  makeAdr('adr-020-alertmanager-routing', 'ADR-20', 'Alertmanager for Deduplicated Alert Routing & Silencing', 'observability', 'verified-implemented', true, 'Prometheus alerts require deduplication and webhook delivery to Control Plane.', 'Route alerts via Alertmanager v0.28.0 on notification-net to /api/v1/incidents/webhook.', 'Creates durable incident records in Control Plane.', 'Verified in docker/docker-compose.yml (openautomate-alertmanager).', [sref('docker/docker-compose.yml', 'openautomate-alertmanager', 710, 760)], { crossStageLinks: { observabilityIds: ['obs-comp-alertmanager'], deploymentIds: ['svc-alertmanager'] } }),
  makeAdr('adr-021-worker-logging', 'ADR-21', 'Centralized Worker Logging via Container Stdout & Alloy', 'observability', 'verified-implemented', true, 'Eliminate worker log blind spots without inbound worker ports.', 'Emit Log4j2 JSON logs to stdout/OTLP forwarded via Alloy to Loki.', 'Keeps workers headless with full log visibility.', 'Verified in worker OTLP configuration.', [sref('worker/src/main/resources/application.properties', 'worker-otlp', 1, 20)], { crossStageLinks: { deploymentIds: ['svc-worker-1'] } }),
  makeAdr('adr-022-admin-log-explorer', 'ADR-22', 'Admin Log Explorer Integration with Loki & LogQL', 'observability', 'verified-implemented', true, 'Replace in-memory log scanning with indexed Loki queries.', 'Query Loki :3100 from Control Plane over telemetry-query-net.', 'Scales log search for Dev Admins.', 'Verified in AdminLogExplorerPage and telemetry-query-net.', [sref('docker/docker-compose.yml', 'openautomate-loki', 816, 853)], { crossStageLinks: { deploymentIds: ['svc-loki', 'svc-control-plane'] } }),
  makeAdr('adr-023-rabbitmq-memory', 'ADR-23', 'RabbitMQ Memory Watermark, Disk Limit & Container Resource Governance', 'messaging', 'verified-implemented', true, 'RabbitMQ internal flow-control thresholds must coexist safely with the container cgroup memory limit.', 'Configure vm_memory_high_watermark.relative = 0.7 and disk_free_limit.absolute = 5GB in docker/rabbitmq/20-openautomate.conf alongside the 768M container memory limit in docker/docker-compose.yml.', 'Internal Erlang watermark triggers publisher flow control before reaching the 768M cgroup OOM boundary.', 'Verified in docker/rabbitmq/20-openautomate.conf (lines 8-9) and docker/docker-compose.yml (768M limit).', [sref('docker/rabbitmq/20-openautomate.conf', 'rabbitmq-memory', 1, 18)], { crossStageLinks: { deploymentIds: ['svc-rabbitmq'] } }),
  makeAdr('adr-024-dlq-encryption', 'ADR-24', 'Dedicated Controlled DLQ Consumer with AES-256-GCM Encryption', 'security', 'verified-implemented', true, 'Dead-letter payloads may contain sensitive execution metadata.', 'Archive DLQ payloads encrypted in dlq_archive_records.', 'Protects archived broker payloads at rest.', 'Verified via dlq_archive_records table and DlqRecordsPage.', [sref('backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', 'dlq_archive_records', 1, 50)], { crossStageLinks: { stage6Ids: ['tbl-dlq_archive_records'] } }),
  makeAdr('adr-025-redis-eviction-checkpoints', 'ADR-25', 'Redis Multi-Tier Eviction & Session Checkpoint Durability', 'persistence', 'verified-implemented', true, 'Volatile cache must not evict active execution snapshots.', 'Use allkeys-lru on Cache (6379) and noeviction + AOF on State (6380).', 'Preserves live execution stream replay buffers.', 'Verified in docker/docker-compose.yml.', [sref('docker/docker-compose.yml', 'redis-state', 665, 702)], { crossStageLinks: { deploymentIds: ['svc-redis-cache', 'svc-redis-state'] } }),
  makeAdr('adr-026-host-ops-agent', 'ADR-26', 'Control Plane Socket Isolation & Portainer Container Management', 'security', 'verified-implemented', true, 'Control Plane must not mount /var/run/docker.sock directly.', 'Exclude docker.sock from openautomate-control-plane and delegate container lifecycle UI to openautomate-portainer (mounting /var/run/docker.sock and publishing :9000), integrated via AdminPortainerController (@PreAuthorize ROLE_DEV_ADMIN) and Nginx /portainer/ auth_request.', 'Separates Control Plane from Docker socket access; direct Portainer :9000 exposure relies on Portainer admin password (/etc/portainer/admin_pass) and host firewall rather than application ROLE_DEV_ADMIN.', 'Verified in docker/docker-compose.yml (Control Plane has no docker.sock; openautomate-portainer mounts /var/run/docker.sock and binds 9000:9000) and AdminPortainerController.java.', [sref('docker/docker-compose.yml', 'openautomate-portainer', 1122, 1155), sref('backend/src/main/java/com/openautomate/controller/AdminPortainerController.java', 'AdminPortainerController', 34, 65, 'controller')], { crossStageLinks: { deploymentIds: ['svc-control-plane', 'svc-portainer'] } }),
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
      relatedGlossaryIds: ['term-dev-admin'],
      crossStageLinks: { stage7Ids: ['role-dev-admin'] },
    }
  ),
  makeAdr(
    'adr-039-incident-lifecycle',
    'ADR-39',
    'Durable PostgreSQL Incident Lifecycle Management',
    'observability',
    'verified-implemented',
    true,
    'Alertmanager silences are ephemeral and lack durable audit history.',
    'Persist infrastructure_incidents in PostgreSQL via Alertmanager webhook.',
    'Provides durable Dev Admin incident tracking.',
    'Verified in infrastructure_incidents table and IncidentsPage. (Renumbered cleanly from historical duplicate ADR-30.)',
    [sref('backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql', 'infrastructure_incidents', 1, 50)],
    {
      crossStageLinks: { stage6Ids: ['tbl-infrastructure_incidents'] },
    }
  ),
  makeAdr(
    'adr-031-dev-admin-transfer',
    'ADR-31',
    'Atomic DEV_ADMIN Ownership Transfer',
    'security',
    'verified-implemented',
    true,
    'Single-active DEV_ADMIN requires safe, auditable ownership transfer without dual-owner windows.',
    'Perform atomic DEV_ADMIN ownership transfer via AdminUserController.transferDevAdminOwnership (@PreAuthorize ROLE_DEV_ADMIN) with row-level locking and session revocation.',
    'Prevents lockout or dual DEV_ADMIN states while logging transfer reason and client IP.',
    'Verified in AdminUserController.java (lines 83-91) and AdminUserService.',
    [sref('backend/src/main/java/com/openautomate/controller/AdminUserController.java', 'transferDevAdminOwnership', 83, 91, 'controller')]
  ),
  makeAdr(
    'adr-040-telemetry-batching',
    'ADR-40',
    'OTLP Telemetry Tail Sampling, Batching & Recorder Keystroke Coalescing',
    'observability',
    'verified-implemented',
    true,
    'High-volume OTLP traces/metrics and rapid recorder keystrokes require bounded ingestion.',
    'Coalesce rapid recorder keystrokes in WebRecorderSession.java, emit OTLP traces/logs from Control Plane & Workers to Grafana Alloy (:4317/:4318), apply Alloy tail_sampling (decision_wait=10s) to Tempo, and batch Prometheus remote_write (batch_send_deadline=5s).',
    'Protects Tempo and Prometheus ingestion without a frontend 250ms OTLP event coalescer.',
    'Verified in docker/observability/alloy/config.alloy (lines 1-145) and WebRecorderSession.java (line 37). (Renumbered cleanly from historical duplicate ADR-31.)',
    [sref('docker/observability/alloy/config.alloy', 'openautomate_sampler', 55, 135), sref('backend/src/main/java/com/openautomate/model/recorder/WebRecorderSession.java', 'WebRecorderSession', 35, 42)]
  ),
  makeAdr('adr-032-console-rbac', 'ADR-32', 'Restricting 5 Administrative Consoles to DEV_ADMIN & Default-Deny Policy', 'security', 'verified-implemented', true, 'Grafana, RabbitMQ, Portainer, Logs, and Metrics expose sensitive internals.', 'Gate administrative consoles behind ROLE_DEV_ADMIN and Nginx auth_request.', 'Enforces defense-in-depth route & proxy checks.', 'Verified in App.tsx (DevAdminRoute) and Nginx auth_request (Portainer :9000 direct exposure tracked separately).', [sref('docker/nginx.conf', 'nginx auth_request', 1, 51)], { crossStageLinks: { stage7Ids: ['sec-consoles', 'tb-nginx-consoles', 'role-dev-admin'] } }),
  makeAdr('adr-033-canonical-topology', 'ADR-33', 'Canonical 19-Service Topology & AlmaLinux 10 Production Cutover', 'deployment', 'verified-implemented', true, 'Production single-VM AlmaLinux 10 cutover with SELinux Enforcing.', 'Deploy canonical 19-service Compose topology with zero-inbound workers and SELinux volume labels (:Z/:z).', 'Runs all ingress, control plane, worker, datastore, and observability services on a single AlmaLinux 10 host.', 'Verified in docker/docker-compose.yml (19 services, 9 networks, 10 volumes, SELinux labels).', [sref('docker/docker-compose.yml', 'services', 1, 50)], { relatedAdrIds: ['adr-010-multiservice-compose'], crossStageLinks: { deploymentIds: ['svc-nginx', 'svc-control-plane'] } }),
  makeAdr('adr-034-redis-noeviction', 'ADR-34', 'Single-Instance Redis noeviction with TTL Passive Expiration', 'persistence', 'verified-implemented', true, 'Session/snapshot buffers must not be silently evicted under memory pressure.', 'Configure noeviction with TTLs on Redis State (6380).', 'Preserves snapshot integrity.', 'Verified in docker/docker-compose.yml (openautomate-redis-state).', [sref('docker/docker-compose.yml', 'openautomate-redis-state', 665, 702)], { crossStageLinks: { deploymentIds: ['svc-redis-state'] } }),
  makeAdr('adr-035-cursor-snapshot-replay', 'ADR-35', 'Cursor-Based Snapshot Replay for Lossy Redis Pub/Sub Recovery', 'execution', 'verified-implemented', true, 'STOMP/PubSub clients can miss frames on reconnect.', 'Persist cursor-indexed execution snapshots in Redis State for replay.', 'Prevents missed step updates in live ExecutionTreeViewer.', 'Verified in ExecutionSnapshotService and useExecutionStream.', [sref('backend/src/main/java/com/openautomate/service/execution/ExecutionSnapshotService.java', 'ExecutionSnapshotService', 1, 50, 'service')]),
  makeAdr('adr-036-first-user-dev-admin', 'ADR-36', 'Mandatory First-User DEV_ADMIN Bootstrap & Atomic Race Defense', 'security', 'verified-implemented', true, 'Fresh deployments require an initial DEV_ADMIN without race conditions.', 'Enforce atomic first-user bootstrap in registration/auth service.', 'Prevents concurrent bootstrap privilege escalation.', 'Verified in AuthenticationService.java.', [sref('backend/src/main/java/com/openautomate/service/auth/AuthenticationService.java', 'AuthenticationService', 1, 50, 'service')], { crossStageLinks: { stage7Ids: ['auth-bootstrap-secret'] } }),
  makeAdr('adr-037-session-revocation-epochs', 'ADR-37', 'Durable PostgreSQL Session Revocation Epochs for RBAC Invalidation', 'security', 'verified-implemented', true, 'Role changes or lockouts must invalidate active sessions across requests.', 'Track revocation epoch in PostgreSQL and validate on session/STOMP checks.', 'Eliminates stale-privilege windows.', 'Verified in SecurityConfig and StompSecurityChannelInterceptor.', [sref('backend/src/main/java/com/openautomate/service/websocket/StompSecurityChannelInterceptor.java', 'StompSecurityChannelInterceptor', 1, 50, 'service')]),
  makeAdr('adr-038-canonical-lock-ordering', 'ADR-38', 'Canonical Entity-to-Table Naming & Global Lock Ordering Verification', 'persistence', 'verified-implemented', true, 'Concurrent execution, assignment, and quota updates risk deadlocks.', 'Enforce a canonical 7-tier lock ordering across coordination services.', 'Eliminates database deadlocks under load.', 'Verified in CanonicalExecutionCoordinationService.', [sref('backend/src/main/java/com/openautomate/service/grid/CanonicalExecutionCoordinationService.java', 'CanonicalExecutionCoordinationService', 1, 60, 'service')]),
  makeAdr('adr-s0-01-executable-war', null, 'Executable WAR Packaging Running Standalone via java -jar', 'deployment', 'verified-implemented', true, 'Stage 0 baseline reconciliation of Control Plane packaging.', 'Package backend as ROOT.war with SpringBootServletInitializer while launching via java -jar in Dockerfile.control-plane.', 'Supports standalone container execution without external Tomcat while preserving WAR compatibility.', 'Verified in backend/pom.xml and docker/Dockerfile.control-plane.', [sref('docker/Dockerfile.control-plane', 'ENTRYPOINT', 76, 77), sref('backend/pom.xml', 'packaging', 1, 30)], { sourceDocument: IN_GUIDE_STAGE0_SOURCE, documentedStatus: 'Stage 0 Verified', rationaleSummary: 'Reconstructed current rationale: executable WAR packaging allows standalone java -jar execution in containers without external Tomcat while keeping servlet-initializer compatibility.', crossStageLinks: { deploymentIds: ['svc-control-plane'] } }),
  makeAdr('adr-s0-02-static-guide-metadata', null, 'Static Typed TypeScript Metadata Bundled in Frontend (No Guide Backend)', 'platform', 'verified-implemented', true, 'Architecture & Engineering Guide requires zero backend/DB coupling.', 'Store all guide catalogs and validators as typed TypeScript modules in frontend/src/data/architecture-guide/.', 'Enables compile-time type safety and CI validation via validate-architecture-guide.mjs.', 'Verified across Stages 1–11.', [sref('frontend/src/data/architecture-guide/index.ts', 'Architecture Guide Metadata Barrel', 1, 40, 'component')], { sourceDocument: IN_GUIDE_STAGE0_SOURCE, documentedStatus: 'Approved Planning Baseline' }),
  makeAdr('adr-s0-03-trace-viewer-static', null, 'Playwright Trace Viewer Served as Static SPA Assets', 'platform', 'verified-implemented', true, 'Trace viewer assets live in backend static resources and frontend/dist.', 'Serve trace-viewer assets statically without a dedicated Nginx proxy block.', 'Simplifies deployment and avoids extra upstream routing.', 'Verified in Stage 0 discrepancy #7.', [sref('docker/nginx.conf', 'nginx static SPA', 1, 51)], { sourceDocument: IN_GUIDE_STAGE0_SOURCE, documentedStatus: 'Stage 0 Verified' }),
];

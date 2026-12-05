import type { ScalabilityDimensionEntry } from './performanceTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Scalability and capacity assessment distinguishing verified config from unmeasured unknowns.
 * Never fabricates maximum worker counts, RPS, or SLAs.
 */
export const SCALABILITY_DIMENSIONS: readonly ScalabilityDimensionEntry[] = [
  {
    id: 'scale-control-plane',
    componentName: 'Control Plane (Spring Boot API & Dispatch)',
    currentArchitecture:
      'Java 21 virtual-thread Spring Boot Control Plane with PostgreSQL-backed leases and leader election.',
    configSupportedScaling: [
      'spring.threads.virtual.enabled=true scales request concurrency via carrier threads',
      'Stateless REST/dispatch path can run multiple replicas behind Nginx',
    ],
    theoreticalCapabilities: [
      'Horizontal API scaling behind Nginx upstream pool',
    ],
    verifiedCapabilities: [
      'Multi-node lease/fencing coordination verified in-JVM by MultiNode*Test harness',
    ],
    knownBottlenecks: [
      'Single Control Plane HikariCP pool is capped at maximum-pool-size=20 (minimum-idle=5) in application-prod.properties; horizontal Control Plane scaling requires rebalancing against PostgreSQL max_connections=100.',
    ],
    unknownCapacities: [
      'Sustained HTTP requests per second (RPS) under 100 VUs is unknown (0 retained k6 results).',
      'p95 and p99 API latency under sustained load is unknown.',
    ],
    requiredOperationalValidation: [
      'Execute scenario-a-api-load.js against a staging stack with Prometheus scraping active.',
    ],
    crossStageLinks: {
      stage9Ids: ['obs-comp-control-plane'],
      stage10Ids: ['manifest-canonical'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/resources/application.properties',
        symbol: 'spring.threads.virtual.enabled=true',
        lineRange: { start: 75, end: 85 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'scale-grid-workers',
    componentName: 'Grid Worker Fleet',
    currentArchitecture:
      '3 static worker containers (worker-1..3) in docker-compose.yml, each running FixedThreadPool(maxConcurrency=2) and polling every 2s.',
    configSupportedScaling: [
      'OPENAUTOMATE_WORKER_MAX_CONCURRENCY env var adjusts per-worker thread pool',
      'Additional worker containers can register via bootstrap/session handshake',
    ],
    theoreticalCapabilities: [
      'Horizontal worker fleet expansion across multiple Docker hosts',
    ],
    verifiedCapabilities: [
      '6 default browser slots configured in docker-compose.yml (3 workers × 2 slots); NOT a proven max capacity.',
    ],
    knownBottlenecks: [
      '2-second polling interval across many workers increases PostgreSQL SKIP LOCKED poll rate.',
    ],
    unknownCapacities: [
      'Maximum supported concurrent workers before polling or DB saturation is unknown.',
    ],
    requiredOperationalValidation: [
      'Execute scenario-b-dispatch-burst.js and monitor openautomate_dispatch_queue_depth and Postgres pool utilization.',
    ],
    crossStageLinks: {
      stage8Ids: ['cfg-exec-max-global-workers'],
      stage9Ids: ['obs-comp-worker'],
      stage12Ids: ['diag-exec-stuck-queued'],
    },
    sourceRefs: [
      {
        path: 'docker/docker-compose.yml',
        symbol: 'worker-1..3 WORKER_MAX_CONCURRENCY',
        lineRange: { start: 340, end: 525 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
      {
        path: 'worker/src/main/java/com/openautomate/worker/config/WorkerProperties.java',
        symbol: 'maxConcurrency / pollIntervalSeconds',
        lineRange: { start: 40, end: 95 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'scale-playwright-browsers',
    componentName: 'Playwright Browser Concurrency',
    currentArchitecture:
      'Headless Playwright browser contexts launched per execution inside worker containers with shm_size=2gb and cpus=2.5.',
    configSupportedScaling: [
      'shm_size and CPU limits configurable in docker-compose.yml',
    ],
    theoreticalCapabilities: [
      'Higher per-worker concurrency on hosts with larger RAM/CPU',
    ],
    verifiedCapabilities: [
      'Container limits configured (2gb /dev/shm, 2.5 CPUs per worker)',
    ],
    knownBottlenecks: [
      '/dev/shm exhaustion and browser memory/CPU spikes during parallel video/trace recording.',
    ],
    unknownCapacities: [
      'Maximum concurrent Playwright browsers per host before OOM or /dev/shm exhaustion is unknown.',
    ],
    requiredOperationalValidation: [
      'Run scenario-c-suite-endurance.js while observing container memory and /dev/shm usage.',
    ],
    crossStageLinks: {
      stage5Ids: ['eng-flow-engine'],
      stage10Ids: ['net-execution'],
    },
    sourceRefs: [
      {
        path: 'docker/docker-compose.yml',
        symbol: 'shm_size: 2gb / cpus: 2.5',
        lineRange: { start: 340, end: 460 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'scale-postgresql',
    componentName: 'PostgreSQL Database & Connection Pool',
    currentArchitecture:
      'Single primary PostgreSQL instance storing execution state, SKIP LOCKED dispatch queue, outbox, and concurrency quotas.',
    configSupportedScaling: [
      'HikariCP pool size tunable via spring.datasource.hikari.maximum-pool-size',
    ],
    theoreticalCapabilities: [
      'Vertical scaling of PostgreSQL CPU/IOPS and tuned connection pooling',
    ],
    verifiedCapabilities: [
      'Lock-free assignment claiming via LIMIT 1 FOR UPDATE SKIP LOCKED',
    ],
    knownBottlenecks: [
      'Production HikariCP pool defaults to 10 (F15A-05); single primary handles all reads/writes.',
    ],
    unknownCapacities: [
      'Production database-pool behavior under sustained concurrent virtual-thread and worker load is unknown.',
    ],
    requiredOperationalValidation: [
      'Monitor PostgresConnectionPoolExhausted and PostgresDeadlockDetected during load bursts.',
    ],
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
    ],
  },
  {
    id: 'scale-dual-redis',
    componentName: 'Dual Redis (Cache 6379 & State 6380)',
    currentArchitecture:
      'Separate Redis instances for cache and state/pub-sub with Lettuce pools (max-active=64, max-wait-ms=200).',
    configSupportedScaling: [
      'Pool sizes and timeouts configurable via OPENAUTOMATE_REDIS_* env vars',
    ],
    theoreticalCapabilities: [
      'Higher Lettuce pool limits or Redis vertical scaling',
    ],
    verifiedCapabilities: [
      'Cache and state workloads isolated onto separate ports (6379 / 6380)',
    ],
    knownBottlenecks: [
      'Single-node Redis per role; 200ms pool wait timeout under saturation.',
    ],
    unknownCapacities: [
      'Redis pub/sub STOMP fanout saturation limit and max concurrent WebSocket subscribers are unknown.',
    ],
    requiredOperationalValidation: [
      'Run scenario-d-stomp-fanout.js against a live execution stream.',
    ],
    crossStageLinks: {
      stage6Ids: ['redis-cache', 'redis-state'],
      stage13Ids: ['rt-stomp-execution'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/resources/application.properties',
        symbol: 'openautomate.redis.*',
        lineRange: { start: 99, end: 116 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'scale-rabbitmq',
    componentName: 'RabbitMQ Broker',
    currentArchitecture:
      'Single RabbitMQ broker with correlated publisher confirms and mandatory routing.',
    configSupportedScaling: [
      'Consumer concurrency and broker memory watermark configurable',
    ],
    theoreticalCapabilities: [
      'Vertical broker scaling or clustered RabbitMQ topology',
    ],
    verifiedCapabilities: [
      'Correlated publisher confirms & DLQ archival alerts configured',
    ],
    knownBottlenecks: [
      'Publisher confirm round-trips and single-broker memory watermark (RabbitMQMemoryAlarm).',
    ],
    unknownCapacities: [
      'RabbitMQ sustained message/sec saturation limit in OpenAutomate is unknown.',
    ],
    requiredOperationalValidation: [
      'Observe OutboxRelayOldestMessageAgeWarning and RabbitMQMemoryAlarm during burst tests.',
    ],
    crossStageLinks: {
      stage10Ids: ['manifest-canonical'],
    },
    sourceRefs: [
      {
        path: 'backend/src/main/resources/application.properties',
        symbol: 'spring.rabbitmq.publisher-confirm-type',
        lineRange: { start: 86, end: 95 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];

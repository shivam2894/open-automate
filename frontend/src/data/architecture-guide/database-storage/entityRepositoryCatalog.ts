import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import { DATABASE_TABLES } from './schemaCatalog';
import type {
  EntityMapping,
  MigrationDefinition,
  QueryDefinition,
  RepositoryDefinition,
} from './databaseStorageTypes';

export const DATABASE_OVERVIEW_META = {
  engine: 'PostgreSQL 18.3 (Alpine)',
  flywayConfig: {
    enabled: true,
    locations: 'classpath:db/migration',
    baselineOnMigrate: true,
    ddlAuto: 'validate',
    openInView: false,
  },
  hikariTestConfig: {
    maximumPoolSize: 16,
    minimumIdle: 2,
    idleTimeoutMs: 10000,
    maxLifetimeMs: 30000,
    connectionInitSql: 'SET search_path TO public;',
    prodNote: 'application-prod.properties explicitly configures HikariCP (pool-name=OpenAutomateProdPool, maximum-pool-size=20, minimum-idle=5) sized for 1 Control Plane instance against PostgreSQL 18.3 (max_connections=100).',
  },
  triggers: [
    'trg_serialize_dev_admin_roles',
    'trg_serialize_user_status_mutations',
    'trg_prevent_audit_tampering',
    'trg_protect_dlq_original_evidence',
    'trg_prevent_dlq_deletion',
  ],
  viewsCount: 0,
  sequencesCount: 0,
  customTypesCount: 0,
  sourceRefs: [
    {
      path: 'backend/src/main/resources/application.properties',
      symbol: 'spring.flyway / spring.jpa',
      lineRange: { start: 22, end: 29 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'config' as const,
    },
    {
      path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql',
      symbol: 'V1__init_openautomate_platform.sql',
      lineRange: { start: 1, end: 60 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'migration' as const,
    },
  ],
} as const;

export const ENTITY_MAPPINGS: readonly EntityMapping[] = DATABASE_TABLES.filter(
  (t): t is typeof t & { entityClass: string; repositoryInterface: string } =>
    Boolean(t.entityClass && t.repositoryInterface)
).map((t) => {
  const pkCols = t.columns.filter((c) => c.isPrimaryKey).map((c) => c.name);
  return {
    id: `ent-${t.entityClass}`,
    className: t.entityClass,
    tableName: t.name,
    primaryKey: pkCols.length > 0 ? pkCols.join(', ') : 'id',
    annotations: [
      '@Entity',
      `@Table(name = "${t.name}")`,
      ...(pkCols.length > 1 ? ['@IdClass(...)'] : ['@Id']),
    ],
    repositoryName: t.repositoryInterface,
    sourceRef: {
      path: `backend/src/main/java/com/openautomate/repository/entity/${t.entityClass}.java`,
      symbol: t.entityClass,
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'entity',
    },
    evidenceStatus: 'verified',
  };
});

export const REPOSITORY_DEFINITIONS: readonly RepositoryDefinition[] = [
  {
    id: 'repo-execution-jpa',
    name: 'ExecutionJpaRepository',
    kind: 'Spring Data JPA',
    tableNames: ['executions'],
    keyMethods: [
      'findByIdForShare',
      'findByIdForUpdate',
      'isClaimLeaseValid',
      'getCurrentDatabaseTime',
      'renewClaimLeaseAtomic',
      'completeExecutionAtomic',
      'completeExecutionAtomicWithInvocation',
    ],
    relatedServices: ['ExecutionService', 'ExecutionDispatchService', 'CanonicalExecutionCoordinationService'],
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java',
      symbol: 'ExecutionJpaRepository',
      lineRange: { start: 80, end: 193 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/persistence/ExecutionFencingIntegrationTest.java',
        suiteName: 'ExecutionFencingIntegrationTest',
        scope: 'backend',
        verifies: 'Atomic lease renewal and fenced completion',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'repo-dispatch-queue-jpa',
    name: 'ExecutionDispatchQueueJpaRepository',
    kind: 'Spring Data JPA',
    tableNames: ['execution_dispatch_queue'],
    keyMethods: ['claimNextEligibleTask', 'claimNextAnyEligibleTask', 'findByExecutionIdForUpdate'],
    relatedServices: ['ExecutionDispatchService'],
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/ExecutionDispatchQueueJpaRepository.java',
      symbol: 'claimNextEligibleTask',
      lineRange: { start: 20, end: 49 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/GridWorkerConcurrencyIntegrationTest.java',
        suiteName: 'GridWorkerConcurrencyIntegrationTest',
        scope: 'backend',
        verifies: 'FOR UPDATE SKIP LOCKED worker polling',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'repo-outbox-jpa',
    name: 'TransactionalOutboxJpaRepository',
    kind: 'Spring Data JPA',
    tableNames: ['transactional_outbox'],
    keyMethods: ['claimBatchForRelay'],
    relatedServices: ['OutboxInboxPersistenceService', 'OutboxRelayService'],
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/TransactionalOutboxJpaRepository.java',
      symbol: 'claimBatchForRelay',
      lineRange: { start: 19, end: 46 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/persistence/Phase03OutboxInboxIntegrationTest.java',
        suiteName: 'Phase03OutboxInboxIntegrationTest',
        scope: 'backend',
        verifies: 'Outbox relay CTE claiming and inbox deduplication',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'repo-inbox-jpa',
    name: 'InboxConsumedEventJpaRepository',
    kind: 'Spring Data JPA',
    tableNames: ['inbox_consumed_events'],
    keyMethods: ['insertIfAbsent'],
    relatedServices: ['OutboxInboxPersistenceService', 'ControlPlaneInboxConsumer'],
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/InboxConsumedEventJpaRepository.java',
      symbol: 'insertIfAbsent',
      lineRange: { start: 18, end: 29 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/messaging/Phase04InboxConsumerIntegrationTest.java',
        suiteName: 'Phase04InboxConsumerIntegrationTest',
        scope: 'backend',
        verifies: 'Idempotent inbox insertion with 7-day retention',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'repo-outbox-jdbc',
    name: 'OutboxInboxPersistenceService (JdbcTemplate)',
    kind: 'JdbcTemplate / NamedParameterJdbcTemplate',
    tableNames: ['transactional_outbox', 'dlq_archive_records', 'infrastructure_incidents', 'security_audit_events', 'inbox_consumed_events'],
    keyMethods: [
      'stageEvent',
      'claimExpiredBatchForSweeper',
      'executeFencedAckTransition',
      'executeFencedFailureTransition',
      'executeFencedArchivalTransition',
      'isMessageBeyondRetentionHorizon',
    ],
    relatedServices: ['OutboxRelayService', 'ControlPlaneInboxConsumer'],
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/service/persistence/OutboxInboxPersistenceService.java',
      symbol: 'OutboxInboxPersistenceService',
      lineRange: { start: 58, end: 436 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/persistence/Phase03DlqEvidenceIntegrationTest.java',
        suiteName: 'Phase03DlqEvidenceIntegrationTest',
        scope: 'backend',
        verifies: 'Fenced archival CTE and DLQ evidence protection',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'repo-advisory-lock-jdbc',
    name: 'DistributedProjectLockService (pg_advisory_lock)',
    kind: 'JdbcTemplate / NamedParameterJdbcTemplate',
    tableNames: ['projects'],
    keyMethods: ['acquireProjectLock', 'acquirePathLock', 'tryAcquireProjectLock'],
    relatedServices: ['GitRepositoryService', 'DataProviderExecutionOrchestrator'],
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/service/cluster/DistributedProjectLockService.java',
      symbol: 'DistributedProjectLockService',
      lineRange: { start: 35, end: 155 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/cluster/DistributedProjectLockIntegrationTest.java',
        suiteName: 'DistributedProjectLockIntegrationTest',
        scope: 'backend',
        verifies: 'PostgreSQL 64-bit session advisory locks',
      },
    ],
    evidenceStatus: 'verified',
  },
];

export const QUERY_DEFINITIONS: readonly QueryDefinition[] = [
  {
    id: 'qry-skip-locked-claim',
    name: 'claimNextEligibleTask (FOR UPDATE SKIP LOCKED)',
    purpose: 'Atomically selects and locks the highest-priority eligible QUEUED/RETRY_PENDING Grid task without blocking concurrent worker pollers.',
    tablesAccessed: ['execution_dispatch_queue'],
    accessMode: 'READ/WRITE',
    lockingBehavior: 'Row-level FOR UPDATE SKIP LOCKED',
    idempotency: 'Single-winner lock prevents double-claiming.',
    transactionContext: 'ExecutionDispatchService.pollAndClaimAssignment',
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/ExecutionDispatchQueueJpaRepository.java',
      symbol: 'claimNextEligibleTask',
      lineRange: { start: 36, end: 42 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/GridWorkerConcurrencyIntegrationTest.java',
        suiteName: 'GridWorkerConcurrencyIntegrationTest',
        scope: 'backend',
        verifies: 'Concurrent SKIP LOCKED task claiming',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'qry-renew-lease',
    name: 'renewClaimLeaseAtomic (clock_timestamp() + claimGeneration)',
    purpose: 'Extends claim_expires_at and last_heartbeat_at only if claim_generation, claimed_by_worker, status, and DB lease validity all match.',
    tablesAccessed: ['executions'],
    accessMode: 'WRITE',
    lockingBehavior: 'Atomic conditional UPDATE fenced by claim_generation',
    idempotency: 'Repeated heartbeats idempotently extend lease; stale generation updates 0 rows.',
    transactionContext: 'ExecutionDispatchService.renewAssignmentLease',
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java',
      symbol: 'renewClaimLeaseAtomic',
      lineRange: { start: 114, end: 130 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/persistence/ExecutionFencingIntegrationTest.java',
        suiteName: 'ExecutionFencingIntegrationTest',
        scope: 'backend',
        verifies: 'Fenced lease renewal',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'qry-complete-atomic',
    name: 'completeExecutionAtomic / completeExecutionAtomicWithInvocation',
    purpose: 'Atomically transitions a RUNNING/CANCEL_PENDING execution to terminal status while verifying claim_generation and active DB lease.',
    tablesAccessed: ['executions'],
    accessMode: 'WRITE',
    lockingBehavior: 'Fenced conditional UPDATE',
    idempotency: 'Returns 0 rows if already completed or fenced by newer generation.',
    transactionContext: 'ExecutionDispatchService.completeAssignment',
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/ExecutionJpaRepository.java',
      symbol: 'completeExecutionAtomic',
      lineRange: { start: 139, end: 164 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/GridAtomicFencingAndIdempotencyIntegrationTest.java',
        suiteName: 'GridAtomicFencingAndIdempotencyIntegrationTest',
        scope: 'backend',
        verifies: 'Atomic execution completion and fencing',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'qry-outbox-claim',
    name: 'claimBatchForRelay (Outbox CTE + SKIP LOCKED)',
    purpose: 'Claims up to 50 PENDING, FAILED (backoff elapsed), or expired IN_FLIGHT outbox events and returns claimed rows.',
    tablesAccessed: ['transactional_outbox'],
    accessMode: 'READ/WRITE',
    lockingBehavior: 'CTE FOR UPDATE SKIP LOCKED + lease_expires_at',
    idempotency: 'Fenced by relay_node_id + lease_token.',
    transactionContext: 'OutboxInboxPersistenceService.claimBatchForRelay (REQUIRES_NEW)',
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/TransactionalOutboxJpaRepository.java',
      symbol: 'claimBatchForRelay',
      lineRange: { start: 19, end: 46 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/messaging/Phase04OutboxPublisherIntegrationTest.java',
        suiteName: 'Phase04OutboxPublisherIntegrationTest',
        scope: 'backend',
        verifies: 'Outbox batch claim and relay',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'qry-inbox-dedup',
    name: 'insertIfAbsent (7-Day Retention + ON CONFLICT DO NOTHING)',
    purpose: 'Deduplicates incoming RabbitMQ CloudEvents within 7-day clock_timestamp() horizon atomically inside the consumer transaction.',
    tablesAccessed: ['inbox_consumed_events'],
    accessMode: 'WRITE',
    lockingBehavior: 'Unique index conflict check on (message_id, consumer_name)',
    idempotency: 'Returns 0 rows inserted for duplicates or expired events.',
    transactionContext: 'OutboxInboxPersistenceService.processInboxEventTransactionally',
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/repository/InboxConsumedEventJpaRepository.java',
      symbol: 'insertIfAbsent',
      lineRange: { start: 18, end: 29 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/messaging/Phase04InboxConsumerIntegrationTest.java',
        suiteName: 'Phase04InboxConsumerIntegrationTest',
        scope: 'backend',
        verifies: '7-day retention and duplicate event suppression',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'qry-pg-advisory-lock',
    name: 'pg_advisory_lock / pg_try_advisory_lock',
    purpose: 'Provides cluster-wide mutual exclusion for Git repository and project workspace operations without Redis distributed locks.',
    tablesAccessed: ['projects'],
    accessMode: 'READ',
    lockingBehavior: 'PostgreSQL 64-bit session advisory lock on pinned autoCommit=true Connection',
    idempotency: 'Reentrant local lock + PostgreSQL session lock.',
    transactionContext: 'DistributedProjectLockService.DualTierProjectLock',
    sourceRef: {
      path: 'backend/src/main/java/com/openautomate/service/cluster/DistributedProjectLockService.java',
      symbol: 'DualTierProjectLock',
      lineRange: { start: 222, end: 320 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'service',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/integration/cluster/MultiNodeDistributedLockTest.java',
        suiteName: 'MultiNodeDistributedLockTest',
        scope: 'backend',
        verifies: 'Multi-node advisory lock mutual exclusion',
      },
    ],
    evidenceStatus: 'verified',
  },
];

export const MIGRATIONS: readonly MigrationDefinition[] = [
  {
    id: 'mig-v1',
    version: 'V1',
    description: 'init_openautomate_platform (Consolidated Baseline)',
    migrationType: 'Versioned SQL (Consolidated Baseline)',
    filePath: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql',
    tablesCreated: DATABASE_TABLES.map((t) => t.name),
    triggersCreated: [...DATABASE_OVERVIEW_META.triggers],
    safetyNotes: [
      'Consolidated baseline replacing historical V1-V16 migrations (archived under db/migration_historical_v1_v16/).',
      'spring.flyway.baseline-on-migrate=true and spring.jpa.hibernate.ddl-auto=validate enforce strict schema parity at boot.',
      'Includes 5 database triggers protecting dev_admin invariants, security_audit_events immutability, and dlq_archive_records evidence.',
    ],
    sourceRef: {
      path: 'backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql',
      symbol: 'V1__init_openautomate_platform.sql',
      lineRange: { start: 1, end: 2599 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'migration',
    },
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/persistence/DevDatabaseMigrationVerificationTest.java',
        suiteName: 'DevDatabaseMigrationVerificationTest',
        scope: 'backend',
        verifies: 'Flyway V1 migration and Hibernate ddl-auto=validate parity',
      },
      {
        path: 'backend/src/test/java/com/openautomate/persistence/Phase03SchemaIntegrityIntegrationTest.java',
        suiteName: 'Phase03SchemaIntegrityIntegrationTest',
        scope: 'backend',
        verifies: 'Triggers, constraints, and schema invariants',
      },
    ],
    evidenceStatus: 'verified',
  },
];

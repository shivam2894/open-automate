import React, { useState } from 'react';
import { BookOpen, Code2, Database, ExternalLink, Lock, ShieldCheck, Zap } from 'lucide-react';
import { OFFICIAL_DOCS_BY_ID } from '../../../../data/architecture-guide/officialDocsCatalog';
import { OfficialDocLinkChip } from '../shared/OfficialDocsPrimitives';

interface LockPatternEntry {
  readonly id: string;
  readonly title: string;
  readonly badge: string;
  readonly annotationOrSql: string;
  readonly plainAnalogy: string;
  readonly howItWorks: string;
  readonly whenToUse: string;
  readonly openAutomateUsage: readonly string[];
  readonly codeExample: string;
  readonly docIds: readonly string[];
}

const LOCK_PATTERNS: readonly LockPatternEntry[] = [
  {
    id: 'pessimistic-write',
    title: 'Pessimistic Write Lock (Exclusive Row Lock)',
    badge: 'Spring Data JPA · Exclusive Lock',
    annotationOrSql: '@Lock(LockModeType.PESSIMISTIC_WRITE) → SELECT ... FOR UPDATE',
    plainAnalogy:
      'Think of checking out a physical key at a hotel desk: while you hold the key to Room 101, nobody else can enter or change Room 101 until you return it (commit or roll back your transaction).',
    howItWorks:
      'Spring Data JPA translates @Lock(LockModeType.PESSIMISTIC_WRITE) into PostgreSQL SELECT ... FOR UPDATE. Any other transaction trying to lock or update that exact row waits until the first transaction finishes.',
    whenToUse:
      'Use when multiple threads or servers frequently contend for the exact same row (such as worker leases, concurrency quotas, or scheduler leadership) and retrying conflicts would be expensive.',
    openAutomateUsage: [
      '17 JPA repositories use @Lock(LockModeType.PESSIMISTIC_WRITE):',
      'ExecutionJpaRepository, ExecutionDispatchQueueJpaRepository, ExecutionWorkerJpaRepository, ExecutionWorkerAssignmentJpaRepository, SuiteExecutionJpaRepository',
      'WorkerSessionLeaseJpaRepository, SchedulerLeaseJpaRepository, ConcurrencyReservationJpaRepository, ProjectConcurrencyQuotaJpaRepository',
      'ProjectJpaRepository, DatasetJpaRepository, UserJpaRepository, ArtifactStorageCoordinationJpaRepository, ArtifactStorageAuthorityLeadershipJpaRepository, ArtifactUploadLeaseJpaRepository, DlqArchiveRecordJpaRepository, PlatformBootstrapStateJpaRepository',
    ],
    codeExample: `@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT q FROM ProjectConcurrencyQuotaEntity q WHERE q.projectId = :projectId")
Optional<ProjectConcurrencyQuotaEntity> findByProjectIdForUpdate(@Param("projectId") UUID projectId);`,
    docIds: ['spring-lock-pessimistic-write', 'spring-transactional', 'tech-postgresql'],
  },
  {
    id: 'pessimistic-read',
    title: 'Pessimistic Read Lock (Shared Row Lock)',
    badge: 'Spring Data JPA · Shared Lock',
    annotationOrSql: '@Lock(LockModeType.PESSIMISTIC_READ) → SELECT ... FOR SHARE',
    plainAnalogy:
      'Multiple people can read the same reference book in a library at the same time, but the librarian prevents anyone from editing or tearing out pages until all readers are done.',
    howItWorks:
      'PostgreSQL FOR SHARE lets multiple transactions read the same row concurrently with a shared lock, while blocking any transaction that tries to acquire an exclusive write lock (FOR UPDATE / UPDATE / DELETE) until readers commit.',
    whenToUse:
      'Use when you must guarantee a parent record (like a Project) is not deleted or structurally altered while you validate child records against it, without blocking other concurrent readers.',
    openAutomateUsage: [
      'ProjectJpaRepository — shared read lock while validating project-scoped operations',
      'ExecutionJpaRepository — shared read lock when reading execution state without blocking concurrent readers',
    ],
    codeExample: `@Lock(LockModeType.PESSIMISTIC_READ)
@Query("SELECT p FROM ProjectEntity p WHERE p.id = :id")
Optional<ProjectEntity> findByIdForShare(@Param("id") UUID id);`,
    docIds: ['spring-lock-pessimistic-read', 'tech-spring-data-jpa', 'tech-postgresql'],
  },
  {
    id: 'optimistic-locking',
    title: 'Optimistic Locking (Version Check / Compare-and-Swap)',
    badge: 'JPA @Version & Fencing Concept',
    annotationOrSql: '@Version private Long version; → UPDATE ... SET version = version + 1 WHERE id = ? AND version = ?',
    plainAnalogy:
      'Like editing a Google Doc offline and hitting Save: it checks whether the document version is still v3. If someone else saved v4 first, your save is rejected (OptimisticLockException) instead of silently overwriting their work.',
    howItWorks:
      'No database row lock is held while reading or thinking. Instead, the row carries a version number (or generation token). On UPDATE, the WHERE clause checks that the version matches what you read. If 0 rows update, JPA throws OptimisticLockException so the caller can safely retry.',
    whenToUse:
      'Best for read-heavy entities where conflicts are rare (editing test cases, user profiles, settings). In high-contention queues or fencing, OpenAutomate combines generation tokens (claimGeneration / fencing_token) with atomic conditional updates and pessimistic locks.',
    openAutomateUsage: [
      'Important live-code note: OpenAutomate entities currently have 0 @Version fields — instead, OpenAutomate uses explicit claimGeneration fencing tokens on execution assignments plus PESSIMISTIC_WRITE / SKIP LOCKED.',
      'Optimistic @Version is shown here as the standard Spring/JPA pattern to contrast with pessimistic locking when low-contention UI edits need lost-update protection.',
    ],
    codeExample: `@Entity
public class ExampleEntity {
    @Id
    private UUID id;

    @Version // Automatically checked & incremented by Hibernate on UPDATE
    private Long version;
}`,
    docIds: ['spring-version-optimistic', 'tech-spring-data-jpa'],
  },
  {
    id: 'skip-locked',
    title: 'Lock-Free Queue Claiming (FOR UPDATE SKIP LOCKED)',
    badge: 'PostgreSQL Native Query · High Throughput',
    annotationOrSql: 'SELECT ... FROM execution_dispatch_queue WHERE status = \'QUEUED\' ORDER BY ... LIMIT 1 FOR UPDATE SKIP LOCKED',
    plainAnalogy:
      'Imagine 3 cashiers pulling orders from a ticket rail. Instead of all 3 grabbing Order #1 and waiting on each other, Cashier B sees Order #1 is already held by Cashier A, skips it immediately, and grabs Order #2.',
    howItWorks:
      'Standard FOR UPDATE makes Worker 2 wait behind Worker 1. Adding SKIP LOCKED tells PostgreSQL: "if a row is already locked by another transaction, skip it and immediately return the next unlocked matching row." This gives non-blocking, exactly-once task claiming inside PostgreSQL.',
    whenToUse:
      'Ideal for database-backed work queues (dispatch queues, transactional outbox relays) where multiple workers or threads poll concurrently.',
    openAutomateUsage: [
      'ExecutionDispatchQueueJpaRepository — Grid Workers claim queued test executions without double-dispatch or lock queues',
      'TransactionalOutboxJpaRepository — OutboxRelayService claims unpublished RabbitMQ events safely across pollers',
    ],
    codeExample: `@Query(value = """
    SELECT * FROM execution_dispatch_queue
    WHERE status = 'QUEUED' AND next_visible_at <= now()
    ORDER BY priority DESC, created_at ASC
    LIMIT 1 FOR UPDATE SKIP LOCKED
    """, nativeQuery = true)
Optional<ExecutionDispatchQueueEntity> claimNextQueued();`,
    docIds: ['spring-skip-locked', 'tech-postgresql'],
  },
  {
    id: 'transactions-propagation',
    title: 'Transactions, Read-Only Mode & REQUIRES_NEW Propagation',
    badge: 'Spring @Transactional',
    annotationOrSql: '@Transactional / @Transactional(readOnly = true) / @Transactional(propagation = Propagation.REQUIRES_NEW)',
    plainAnalogy:
      'A transaction is an "all-or-nothing" envelope. Normally everything inside a method shares one envelope. REQUIRES_NEW opens a separate inner envelope that still mails its letter even if the outer envelope is torn up and rolled back.',
    howItWorks:
      '@Transactional begins a DB transaction before the method runs and commits (or rolls back on RuntimeException) when it exits. readOnly = true hints Hibernate to skip dirty-checking overhead for queries. Propagation.REQUIRES_NEW suspends the outer transaction and commits an independent transaction.',
    whenToUse:
      'Use @Transactional around multi-table writes (e.g. saving an execution + outbox event together), readOnly = true on query endpoints, and REQUIRES_NEW for security audit/lockout counters that must survive an outer failure.',
    openAutomateUsage: [
      '6 backend services use @Transactional(propagation = Propagation.REQUIRES_NEW): DurableAccountLockoutService, SecurityAuditService, OutboxInboxPersistenceService, DatasetEditorService, StaleExecutionAssignmentSweeperTask, and GridExecutionRecoveryService',
      'CustomUserDetailsService & ExecutionArtifactQueryController — @Transactional(readOnly = true) for fast read queries',
      'AdminIncidentController & ClusterNodeRegistryService — @Transactional for atomic state mutations',
    ],
    codeExample: `@Transactional(propagation = Propagation.REQUIRES_NEW)
public void recordFailedAttempt(String email) {
    // Commits immediately in its own transaction even if the caller throws BadCredentialsException
}`,
    docIds: ['spring-transactional', 'tech-hikaricp'],
  },
];

export const DatabaseLocksExplorer: React.FC = () => {
  const [selectedId, setSelectedId] = useState<string>(LOCK_PATTERNS[0].id);
  const active = LOCK_PATTERNS.find((p) => p.id === selectedId) ?? LOCK_PATTERNS[0];

  return (
    <div className="space-y-4" data-testid="stage6-locks-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Lock className="h-4 w-4 text-amber-400" aria-hidden="true" />
            <h3 className="text-sm font-semibold text-foreground">
              Database Locks, Optimistic vs. Pessimistic Locking &amp; Spring Transactions
            </h3>
          </div>
          <span className="inline-flex items-center gap-1 rounded-full border border-emerald-500/40 bg-emerald-500/10 px-2.5 py-0.5 text-[10px] font-semibold text-emerald-700 dark:text-emerald-300">
            <ShieldCheck className="h-3 w-3" aria-hidden="true" />
            Beginner-Friendly + Live Backend Patterns
          </span>
        </div>
        <p className="text-xs text-foreground/85 leading-relaxed">
          When two users or Grid Workers touch the database at the exact same millisecond, locks and
          transactions prevent double-runs, lost updates, and corrupted counters. Select any concept
          below to see how it works in plain English, where OpenAutomate uses it, and its official documentation.
        </p>
      </div>

      {/* Pattern Selector */}
      <div className="flex flex-wrap gap-2" role="tablist" aria-label="Database locking concepts">
        {LOCK_PATTERNS.map((item) => {
          const isSelected = item.id === active.id;
          return (
            <button
              key={item.id}
              type="button"
              role="tab"
              aria-selected={isSelected}
              onClick={() => setSelectedId(item.id)}
              className={`rounded-xl border px-3 py-2 text-left text-xs transition-colors cursor-pointer ${
                isSelected
                  ? 'border-amber-400/70 bg-amber-500/15 text-amber-100 font-semibold'
                  : 'border-border bg-card/85 text-foreground/85 hover:border-slate-500'
              }`}
            >
              <div>{item.title}</div>
              <div className="text-[10px] font-mono text-muted-foreground mt-0.5">{item.badge}</div>
            </button>
          );
        })}
      </div>

      {/* Selected Pattern Detail */}
      <div className="rounded-xl border border-border bg-surface/80 p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-2 border-b border-border pb-3">
          <div>
            <h4 className="text-base font-semibold text-foreground">{active.title}</h4>
            <code className="mt-1 inline-block rounded bg-card px-2 py-0.5 font-mono text-[11px] text-cyan-700 dark:text-cyan-300 border border-border">
              {active.annotationOrSql}
            </code>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {active.docIds.map((id) => {
              const doc = OFFICIAL_DOCS_BY_ID[id];
              return doc ? <OfficialDocLinkChip key={id} doc={doc} /> : null;
            })}
          </div>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
          <div className="rounded-xl border border-amber-500/30 bg-amber-500/5 p-3.5 space-y-1.5">
            <div className="flex items-center gap-1.5 font-semibold text-amber-800 dark:text-amber-200">
              <BookOpen className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Plain-English Analogy</span>
            </div>
            <p className="text-foreground leading-relaxed">{active.plainAnalogy}</p>
          </div>

          <div className="rounded-xl border border-cyan-500/30 bg-cyan-500/5 p-3.5 space-y-1.5">
            <div className="flex items-center gap-1.5 font-semibold text-cyan-800 dark:text-cyan-200">
              <Database className="h-3.5 w-3.5" aria-hidden="true" />
              <span>How It Works Under the Hood</span>
            </div>
            <p className="text-foreground leading-relaxed">{active.howItWorks}</p>
          </div>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 text-xs">
          <div className="rounded-xl border border-border bg-card/85 p-3.5 space-y-2">
            <div className="flex items-center gap-1.5 font-semibold text-emerald-700 dark:text-emerald-300">
              <Zap className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Where OpenAutomate Uses This</span>
            </div>
            <ul className="list-disc pl-4 space-y-1 text-foreground/85 leading-relaxed">
              {active.openAutomateUsage.map((u) => (
                <li key={u}>{u}</li>
              ))}
            </ul>
            <p className="pt-1 text-[11px] text-muted-foreground">
              <strong className="text-foreground">When to choose this:</strong> {active.whenToUse}
            </p>
          </div>

          <div className="rounded-xl border border-border bg-card/85 p-3.5 space-y-2">
            <div className="flex items-center justify-between gap-2">
              <span className="inline-flex items-center gap-1.5 font-semibold text-foreground">
                <Code2 className="h-3.5 w-3.5 text-sky-400" aria-hidden="true" />
                <span>Java / SQL Pattern</span>
              </span>
              {active.docIds[0] && OFFICIAL_DOCS_BY_ID[active.docIds[0]] && (
                <a
                  href={OFFICIAL_DOCS_BY_ID[active.docIds[0]].officialUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 text-[11px] text-sky-700 dark:text-sky-300 hover:underline"
                >
                  <span>Read Official Spec</span>
                  <ExternalLink className="h-3 w-3" aria-hidden="true" />
                </a>
              )}
            </div>
            <pre className="overflow-x-auto rounded-lg bg-surface p-3 font-mono text-[11px] leading-relaxed text-emerald-800 dark:text-emerald-200 border border-border">
              {active.codeExample}
            </pre>
          </div>
        </div>
      </div>

      {/* Quick Comparison Table: Optimistic vs Pessimistic vs SKIP LOCKED */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-2">
        <h4 className="text-xs font-semibold text-foreground">
          Quick Cheat Sheet: Which Locking Strategy Should You Pick?
        </h4>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-border text-muted-foreground">
                <th className="py-2 pr-3">Strategy</th>
                <th className="py-2 pr-3">Locks Held?</th>
                <th className="py-2 pr-3">What Happens on Conflict?</th>
                <th className="py-2">Best Used For</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60 text-foreground/85">
              <tr>
                <td className="py-2 pr-3 font-mono text-amber-700 dark:text-amber-300">PESSIMISTIC_WRITE</td>
                <td className="py-2 pr-3">Yes (exclusive row lock)</td>
                <td className="py-2 pr-3">Other writer waits until commit</td>
                <td className="py-2">Quotas, worker leases, leader election</td>
              </tr>
              <tr>
                <td className="py-2 pr-3 font-mono text-cyan-700 dark:text-cyan-300">PESSIMISTIC_READ</td>
                <td className="py-2 pr-3">Yes (shared read lock)</td>
                <td className="py-2 pr-3">Other readers proceed; writers wait</td>
                <td className="py-2">Preventing parent delete while reading</td>
              </tr>
              <tr>
                <td className="py-2 pr-3 font-mono text-emerald-700 dark:text-emerald-300">@Version (Optimistic)</td>
                <td className="py-2 pr-3">No lock during read</td>
                <td className="py-2 pr-3">Second saver gets OptimisticLockException</td>
                <td className="py-2">Low-contention UI edits (forms, settings)</td>
              </tr>
              <tr>
                <td className="py-2 pr-3 font-mono text-sky-700 dark:text-sky-300">SKIP LOCKED</td>
                <td className="py-2 pr-3">Locks only claimed row</td>
                <td className="py-2 pr-3">Other workers skip locked row immediately</td>
                <td className="py-2">Work queues &amp; outbox relays</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};

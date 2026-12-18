import React from 'react';
import { Database, Layers, Lock, Server, ShieldCheck } from 'lucide-react';
import {
  DATABASE_OVERVIEW_META,
  type DatabaseDomainId,
  type DatabaseTable,
  type Stage4SubSectionId,
  type Stage6MetadataCounts,
  type Stage6SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DatabaseOverviewExplorerProps {
  counts: Stage6MetadataCounts;
  tables: readonly DatabaseTable[];
  onNavigateSubSection: (sub: Stage6SubSectionId, itemId?: string | null) => void;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

const DOMAIN_SUMMARY: ReadonlyArray<{
  domain: DatabaseDomainId;
  description: string;
}> = [
  {
    domain: 'Identity & Security',
    description: 'Users, projects, project memberships, API keys, refresh tokens, and RBAC permission boundaries.',
  },
  {
    domain: 'Projects, Suites & Datasets',
    description: 'Test cases, test suites, suite test case links, datasets, and dataset variable mappings.',
  },
  {
    domain: 'Execution, Grid & Telemetry',
    description: 'Executions, steps, Grid workers, assignments, heartbeats, session leases, and concurrency reservations.',
  },
  {
    domain: 'Artifacts & Traces',
    description: 'Execution artifacts, upload leases, reconciliation claims, and storage authority leadership.',
  },
  {
    domain: 'Cluster, Messaging & Operations',
    description: 'Outbox/inbox event tables, cluster lock leases, audit logs, and system deployment configuration.',
  },
];

export const DatabaseOverviewExplorer: React.FC<DatabaseOverviewExplorerProps> = ({
  counts,
  tables,
  onNavigateSubSection,
  onOpenStage4,
}) => {
  const domainCounts = React.useMemo(() => {
    const map = new Map<DatabaseDomainId, number>();
    for (const t of tables) {
      map.set(t.domain, (map.get(t.domain) ?? 0) + 1);
    }
    return map;
  }, [tables]);

  return (
    <div className="space-y-6" data-testid="stage6-overview-explorer">
      {/* Architecture Header Banner */}
      <div className="rounded-xl border border-border bg-card/85 p-5">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-2 max-w-3xl">
            <div className="inline-flex items-center gap-2 rounded-full border border-emerald-500/30 bg-emerald-500/10 px-3 py-1 text-xs font-medium text-emerald-700 dark:text-emerald-300">
              <Database className="h-3.5 w-3.5" />
              {DATABASE_OVERVIEW_META.engine} • Flyway ({DATABASE_OVERVIEW_META.flywayConfig.locations})
            </div>
            <h2 className="text-lg font-semibold text-foreground">
              OpenAutomate Persistence &amp; Storage Overview
            </h2>
            <p className="text-sm text-foreground/85 leading-relaxed">
              OpenAutomate uses PostgreSQL ({DATABASE_OVERVIEW_META.engine}) as its system of record,
              managed via Flyway (`{DATABASE_OVERVIEW_META.flywayConfig.locations}`) with Hibernate{' '}
              `ddl-auto: {DATABASE_OVERVIEW_META.flywayConfig.ddlAuto}` and `open-in-view:{' '}
              {String(DATABASE_OVERVIEW_META.flywayConfig.openInView)}`.
              Hot caches and execution Pub/Sub run on dual isolated Redis instances, durable control-plane
              events flow through RabbitMQ Quorum queues, and binary test evidence is persisted atomically
              to artifact storage.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => onNavigateSubSection('schema')}
              className="rounded-lg border border-sky-500/40 bg-sky-500/10 px-3 py-1.5 text-xs font-medium text-sky-700 dark:text-sky-300 hover:bg-sky-500/20"
            >
              Browse {counts.tables} Tables
            </button>
            <button
              type="button"
              onClick={() => onNavigateSubSection('er-diagram')}
              className="rounded-lg border border-indigo-500/40 bg-indigo-500/10 px-3 py-1.5 text-xs font-medium text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/20"
            >
              Open ER Explorer ({counts.foreignKeys} FKs)
            </button>
            <button
              type="button"
              onClick={() => onOpenStage4('database', null)}
              className="rounded-lg border border-border bg-surface-raised/80 px-3 py-1.5 text-xs font-medium text-foreground hover:bg-surface-raised"
            >
              Stage 4 DB Flows
            </button>
          </div>
        </div>

        {/* Dynamic Verified KPI Strip */}
        <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
          {[
            { label: 'PostgreSQL Tables', value: counts.tables },
            { label: 'Total Columns', value: counts.columns },
            { label: 'SQL Foreign Keys', value: counts.foreignKeys },
            { label: 'Declared Indexes', value: counts.indexes },
            { label: 'JPA Entities', value: counts.entities },
            { label: 'Redis Key Patterns', value: counts.redisKeyPatterns },
          ].map((metric) => (
            <div
              key={metric.label}
              className="rounded-lg border border-border bg-surface/80 px-3 py-2.5"
            >
              <div className="text-xs text-muted-foreground">{metric.label}</div>
              <div className="mt-1 text-lg font-semibold text-foreground">{metric.value}</div>
            </div>
          ))}
        </div>
      </div>

      {/* Connection Pooling & Lock Ordering */}
      <div className="grid gap-4 lg:grid-cols-2">
        <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
            <Server className="h-4 w-4 text-sky-400" />
            Connection Pooling &amp; Transaction Configuration
          </div>
          <dl className="grid grid-cols-2 gap-2 text-xs">
            <div className="rounded-lg bg-surface/80 p-2.5">
              <dt className="text-muted-foreground">Pool Engine</dt>
              <dd className="mt-0.5 font-mono text-foreground">HikariCP</dd>
            </div>
            <div className="rounded-lg bg-surface/80 p-2.5">
              <dt className="text-muted-foreground">HikariCP Test / Prod Config</dt>
              <dd className="mt-0.5 font-mono text-foreground">
                maxPool={DATABASE_OVERVIEW_META.hikariTestConfig.maximumPoolSize} (test) • Spring Boot defaults (prod)
              </dd>
            </div>
            <div className="rounded-lg bg-surface/80 p-2.5">
              <dt className="text-muted-foreground">Hibernate DDL</dt>
              <dd className="mt-0.5 font-mono text-foreground">
                {DATABASE_OVERVIEW_META.flywayConfig.ddlAuto} (open-in-view:{' '}
                {String(DATABASE_OVERVIEW_META.flywayConfig.openInView)})
              </dd>
            </div>
            <div className="rounded-lg bg-surface/80 p-2.5">
              <dt className="text-muted-foreground">Flyway Triggers / Views</dt>
              <dd className="mt-0.5 font-mono text-foreground">
                {counts.triggers} triggers • {DATABASE_OVERVIEW_META.viewsCount} views
              </dd>
            </div>
          </dl>
          <p className="text-xs text-muted-foreground leading-relaxed">
            {DATABASE_OVERVIEW_META.hikariTestConfig.prodNote} Database access is owned by the
            Spring Boot backend (`backend`). Grid workers do not hold direct PostgreSQL connections.
          </p>
        </div>

        <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
            <Lock className="h-4 w-4 text-amber-400" />
            Deterministic 7-Tier Lock Acquisition Order
          </div>
          <p className="text-xs text-foreground/85">
            To prevent deadlocks during concurrent execution dispatch, sweeping, and cancellation,
            backend transactions acquire row locks strictly in this order:
          </p>
          <ol className="flex flex-wrap items-center gap-1.5 text-xs">
            {[
              'concurrency_reservations',
              'suite_executions',
              'suite_test_case_executions',
              'executions',
              'execution_worker_assignments',
              'execution_workers',
              'worker_session_leases',
            ].map((tier, idx) => (
              <li
                key={tier}
                className="inline-flex items-center gap-1 rounded border border-amber-500/30 bg-amber-500/10 px-2 py-1 font-mono text-amber-800 dark:text-amber-200"
              >
                <span className="text-amber-400">{idx + 1}.</span>
                {tier}
              </li>
            ))}
          </ol>
          <div className="flex items-center gap-2 text-xs text-emerald-700 dark:text-emerald-300">
            <ShieldCheck className="h-3.5 w-3.5" />
            Non-blocking worker claims use `FOR UPDATE SKIP LOCKED` and PostgreSQL `clock_timestamp()`.
          </div>
        </div>
      </div>

      {/* Domain Breakdown */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <Layers className="h-4 w-4 text-indigo-400" />
          Schema Domains ({counts.tables} Tables)
        </div>
        <div className="grid gap-3 md:grid-cols-2 lg:grid-cols-3">
          {DOMAIN_SUMMARY.map((item) => (
            <button
              key={item.domain}
              type="button"
              onClick={() => onNavigateSubSection('schema')}
              className="text-left rounded-lg border border-border bg-surface/80 p-3 hover:border-sky-500/50 transition-colors"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-semibold text-foreground">{item.domain}</span>
                <span className="rounded-full bg-surface-raised px-2 py-0.5 text-[11px] font-mono text-sky-700 dark:text-sky-300">
                  {domainCounts.get(item.domain) ?? 0} tables
                </span>
              </div>
              <p className="mt-1.5 text-xs text-muted-foreground leading-relaxed">{item.description}</p>
            </button>
          ))}
        </div>
      </div>

      {/* Verified Source References */}
      <div className="rounded-xl border border-border bg-card/85 p-4">
        <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground mb-2">
          Verified Configuration &amp; Schema Sources
        </h3>
        <SourceRefList refs={DATABASE_OVERVIEW_META.sourceRefs} />
      </div>
    </div>
  );
};

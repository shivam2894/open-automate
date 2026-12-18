import React, { useMemo, useState } from 'react';
import { Clock, Database, FileText, GitBranch, Lock, ShieldCheck } from 'lucide-react';
import {
  DATABASE_INTERACTIONS,
  STAGE_0_BASELINE_SHA,
  type DatabaseInteraction,
  type LearningLevel,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface DatabaseFlowExplorerProps {
  selectedDbFlowId: string;
  onSelectDbFlow: (dbFlowId: string) => void;
  learningLevel: LearningLevel;
  onOpenSequence: (sequenceId: string) => void;
}

const BOUNDARY_BADGE_LABELS: Record<string, string> = {
  'single-tx': 'Single DB Transaction',
  'independent-tx': 'Independent Transaction',
  'eventual-consistency': 'Eventual Consistency',
  'cross-service-http': 'Cross-Service HTTP',
  'idempotent-op': 'Idempotent Upsert',
};

export const DatabaseFlowExplorer: React.FC<DatabaseFlowExplorerProps> = ({
  selectedDbFlowId,
  onSelectDbFlow,
  learningLevel,
  onOpenSequence,
}) => {
  const [tableFilter, setTableFilter] = useState<string>('all');

  const allTables = useMemo(() => {
    const set = new Set<string>();
    for (const db of DATABASE_INTERACTIONS) {
      for (const b of db.boundaries) {
        for (const t of b.tables) set.add(t.table);
      }
    }
    return Array.from(set).sort();
  }, []);

  const visibleWorkflows = useMemo(() => {
    if (tableFilter === 'all') return DATABASE_INTERACTIONS;
    return DATABASE_INTERACTIONS.filter((db) =>
      db.boundaries.some((b) => b.tables.some((t) => t.table === tableFilter))
    );
  }, [tableFilter]);

  const activeWorkflow: DatabaseInteraction =
    visibleWorkflows.find((w) => w.id === selectedDbFlowId) ??
    visibleWorkflows[0] ??
    DATABASE_INTERACTIONS[0];

  return (
    <div className="space-y-5">
      {/* Header & Table Filter */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <Database className="w-4 h-4 text-amber-400" aria-hidden="true" />
            Database Interaction & Transaction Boundaries
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            {learningLevel === 'understand'
              ? 'OpenAutomate never holds a single PostgreSQL transaction across Playwright execution. Instead, each phase commits cleanly in its own transaction with fencing and idempotency keys.'
              : 'Inspect table reads/inserts/updates, FOR UPDATE SKIP LOCKED, 7-tier canonical lock ordering, DB clock_timestamp(), and consolidated V1__init_openautomate_platform.sql.'}
          </p>
        </div>

        <select
          value={tableFilter}
          onChange={(e) => setTableFilter(e.target.value)}
          aria-label="Filter workflows by database table"
          className="rounded-lg border border-border/80 bg-background/80 px-2.5 py-1.5 text-xs font-mono text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
        >
          <option value="all">All Tables ({allTables.length})</option>
          {allTables.map((tbl) => (
            <option key={tbl} value={tbl}>
              {tbl}
            </option>
          ))}
        </select>
      </div>

      {/* Workflow Selector + Details */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-4 space-y-2" role="list" aria-label="Database workflows">
          {visibleWorkflows.map((wf) => {
            const active = wf.id === activeWorkflow.id;
            return (
              <button
                key={wf.id}
                type="button"
                role="listitem"
                onClick={() => onSelectDbFlow(wf.id)}
                aria-current={active ? 'true' : undefined}
                className={`w-full text-left rounded-xl border p-3 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                  active
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-[var(--surface-card-muted)] hover:border-primary/40'
                }`}
              >
                <div className="text-xs font-semibold text-foreground">{wf.title}</div>
                <div className="text-[11px] text-muted-foreground mt-1 line-clamp-2">
                  {wf.summary}
                </div>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-8 space-y-4">
          <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <h4 className="text-base font-semibold text-foreground">{activeWorkflow.title}</h4>
                <p className="text-xs text-foreground/90 mt-1">{activeWorkflow.summary}</p>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeWorkflow.relatedSequenceIds.map((seqId) => (
                  <button
                    key={seqId}
                    type="button"
                    onClick={() => onOpenSequence(seqId)}
                    className="inline-flex items-center gap-1 rounded-md border border-sky-500/40 bg-sky-500/10 px-2 py-1 text-[11px] text-sky-700 dark:text-sky-300 hover:bg-sky-500/20 cursor-pointer"
                  >
                    <GitBranch className="w-3 h-3" aria-hidden="true" />
                    Sequence: {seqId.replace('seq-', '')}
                  </button>
                ))}
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Data Ownership
                </div>
                <div className="text-foreground/90 mt-0.5">{activeWorkflow.dataOwnership}</div>
              </div>
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Flyway Migration
                </div>
                <div className="font-mono text-[11px] text-amber-700 dark:text-amber-300 mt-0.5 break-all">
                  {activeWorkflow.migrationFile}
                </div>
              </div>
            </div>

            {/* Transaction Boundaries */}
            <div className="space-y-3">
              {activeWorkflow.boundaries.map((b) => (
                <div
                  key={b.id}
                  className="rounded-xl border border-border/70 bg-background/60 p-3.5 space-y-2.5"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="text-xs font-semibold text-foreground">
                      Step {b.stepOrder}: {b.title}
                    </div>
                    <span className="rounded bg-primary/15 border border-primary/40 px-2 py-0.5 text-[10px] font-mono text-primary">
                      {BOUNDARY_BADGE_LABELS[b.boundaryKind] ?? b.boundaryKind}
                    </span>
                  </div>

                  <p className="text-xs text-foreground/90">{b.description}</p>

                  {/* Table Operations Matrix */}
                  <div className="overflow-x-auto">
                    <table className="w-full text-left text-[11px] border-collapse">
                      <thead>
                        <tr className="border-b border-border/60 text-muted-foreground">
                          <th className="py-1.5 pr-3">Table</th>
                          <th className="py-1.5 pr-3">Operation</th>
                          <th className="py-1.5 pr-3">Locking Strategy</th>
                          <th className="py-1.5">Purpose</th>
                        </tr>
                      </thead>
                      <tbody>
                        {b.tables.map((t, idx) => (
                          <tr key={`${t.table}-${idx}`} className="border-b border-border/40">
                            <td className="py-1.5 pr-3 font-mono text-amber-700 dark:text-amber-300">{t.table}</td>
                            <td className="py-1.5 pr-3 font-mono text-sky-700 dark:text-sky-300">{t.operation}</td>
                            <td className="py-1.5 pr-3 text-foreground/85">{t.lockingStrategy}</td>
                            <td className="py-1.5 text-foreground/85">{t.purpose}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-[11px]">
                    <div className="rounded border border-border/50 bg-[var(--surface-card-muted)] p-2">
                      <div className="font-semibold text-muted-foreground flex items-center gap-1">
                        <ShieldCheck className="w-3 h-3 text-emerald-400" aria-hidden="true" />
                        Idempotency
                      </div>
                      <div className="text-foreground/90 mt-0.5">{b.idempotencyMechanism}</div>
                    </div>
                    <div className="rounded border border-border/50 bg-[var(--surface-card-muted)] p-2">
                      <div className="font-semibold text-muted-foreground flex items-center gap-1">
                        <Clock className="w-3 h-3 text-sky-400" aria-hidden="true" />
                        Clock Usage
                      </div>
                      <div className="text-foreground/90 mt-0.5">{b.clockUsage}</div>
                    </div>
                  </div>

                  {b.constraintsAndIndexes.length > 0 && (
                    <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                      <Lock className="w-3 h-3 text-muted-foreground" aria-hidden="true" />
                      {b.constraintsAndIndexes.map((c) => (
                        <span
                          key={c}
                          className="rounded bg-background/80 border border-border/60 px-2 py-0.5 font-mono text-foreground/80"
                        >
                          {c}
                        </span>
                      ))}
                    </div>
                  )}

                  <SourceRefList
                    refs={[
                      ...b.sourceRefs,
                      {
                        path: activeWorkflow.migrationFile,
                        symbol: 'V1__init_openautomate_platform.sql',
                        commitSha: STAGE_0_BASELINE_SHA,
                        referenceType: 'migration',
                      },
                    ]}
                  />
                </div>
              ))}
            </div>

            {/* Textual Explanation */}
            <div
              className="rounded-lg border border-border/70 bg-background/50 p-3 text-xs space-y-1"
              role="region"
              aria-label="Textual transaction summary"
            >
              <div className="text-[11px] font-semibold uppercase text-muted-foreground flex items-center gap-1">
                <FileText className="w-3.5 h-3.5" aria-hidden="true" />
                Textual Transaction Flow
              </div>
              {activeWorkflow.boundaries.map((b) => (
                <p key={b.id} className="text-foreground/90">
                  {b.stepOrder}. [{BOUNDARY_BADGE_LABELS[b.boundaryKind]}] {b.title}: {b.description}
                </p>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

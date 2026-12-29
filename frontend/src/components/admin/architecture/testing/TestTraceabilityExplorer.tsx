import React, { useMemo, useState } from 'react';
import { ArrowRight, GitCommit, Search } from 'lucide-react';
import {
  CI_QUALITY_GATE_STAGES,
  TEST_SUITES_CATALOG,
  TEST_TRACEABILITY_CATALOG,
  type TraceabilityVerificationStatus,
} from '../../../../data/architecture-guide/testing';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  TestingCrossStageLinks,
  TestingSourceReferences,
  TraceabilityStatusBadge,
} from './TestingSharedPrimitives';

interface TestTraceabilityExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (traceId: string) => void;
  onOpenSuite?: (suiteId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

export const TestTraceabilityExplorer: React.FC<TestTraceabilityExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenSuite,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<TraceabilityVerificationStatus | 'all'>('all');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return TEST_TRACEABILITY_CATALOG.filter((entry) => {
      if (statusFilter !== 'all' && entry.verificationStatus !== statusFilter) return false;
      if (!q) return true;
      return `${entry.domain} ${entry.featureSummary} ${entry.productionComponents.join(' ')} ${entry.gapNote ?? ''}`
        .toLowerCase()
        .includes(q);
    });
  }, [query, statusFilter]);

  const activeEntry = useMemo(() => {
    if (selectedItemId) {
      const found = TEST_TRACEABILITY_CATALOG.find((t) => t.id === selectedItemId);
      if (found) return found;
    }
    return filtered[0] ?? TEST_TRACEABILITY_CATALOG[0];
  }, [selectedItemId, filtered]);

  const suiteMap = useMemo(() => new Map(TEST_SUITES_CATALOG.map((s) => [s.id, s])), []);
  const stageMap = useMemo(() => new Map(CI_QUALITY_GATE_STAGES.map((s) => [s.id, s])), []);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <label className="relative min-w-[240px] flex-1">
          <span className="sr-only">Search traceability domains</span>
          <Search
            className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
            aria-hidden="true"
          />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search domain, production class, or gap note..."
            className="w-full rounded-lg border border-border bg-background/80 py-2 pl-8 pr-3 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
          />
        </label>

        <div className="flex flex-wrap gap-1.5 text-[11px]">
          {(
            [
              'all',
              'verified',
              'partially-verified',
              'not-found-in-current-repository',
            ] as const
          ).map((st) => (
            <button
              key={st}
              type="button"
              onClick={() => setStatusFilter(st)}
              className={`rounded border px-2 py-1 font-mono transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                statusFilter === st
                  ? 'border-emerald/55 bg-emerald/15 text-emerald'
                  : 'border-border/70 bg-background/60 text-muted-foreground hover:text-foreground'
              }`}
            >
              {st}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="max-h-[600px] space-y-2 overflow-y-auto pr-1 lg:col-span-5"
          role="list"
          aria-label="Feature-to-Test Traceability Domains"
        >
          {filtered.length === 0 ? (
            <div className="rounded-xl border border-border/70 bg-surface/60 p-6 text-center text-xs text-muted-foreground">
              No traceability domains match the current filter.
            </div>
          ) : (
            filtered.map((entry) => {
              const selected = activeEntry?.id === entry.id;
              return (
                <button
                  key={entry.id}
                  type="button"
                  role="listitem"
                  aria-current={selected ? 'true' : undefined}
                  onClick={() => onSelectItem?.(entry.id)}
                  className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                    selected
                      ? 'border-emerald/55 bg-emerald/10'
                      : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                  }`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <span className="text-xs font-semibold text-foreground">{entry.domain}</span>
                  </div>
                  <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                    <TraceabilityStatusBadge status={entry.verificationStatus} />
                    <span className="rounded bg-muted/50 px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground">
                      {entry.executionMechanism}
                    </span>
                  </div>
                </button>
              );
            })
          )}
        </div>

        {activeEntry && (
          <aside
            aria-label="Traceability Chain Detail"
            className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
          >
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <h3 className="text-base font-bold text-foreground">{activeEntry.domain}</h3>
                <p className="mt-1 text-xs text-muted-foreground">{activeEntry.featureSummary}</p>
              </div>
              <TraceabilityStatusBadge status={activeEntry.verificationStatus} />
            </div>

            {activeEntry.gapNote && (
              <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 p-3 text-xs text-amber-800 dark:text-amber-200">
                <div className="font-mono text-[10px] font-semibold uppercase tracking-wider text-amber-700 dark:text-amber-300">
                  Verification Gap / Qualification
                </div>
                <p className="mt-1">{activeEntry.gapNote}</p>
              </div>
            )}

            {/* Chain Visualization: Feature -> Component -> Suite -> Runner -> CI Gate */}
            <div className="space-y-2 rounded-xl border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Traceability Chain
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <span className="rounded border border-emerald/35 bg-emerald/10 px-2 py-1 font-mono text-[11px] text-emerald">
                  Feature: {activeEntry.domain}
                </span>
                <ArrowRight className="h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
                <span className="rounded border border-cyan/35 bg-cyan/10 px-2 py-1 font-mono text-[11px] text-cyan">
                  {activeEntry.productionComponents.join(', ')}
                </span>
                <ArrowRight className="h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
                <span className="rounded border border-border bg-muted/40 px-2 py-1 font-mono text-[11px] text-foreground">
                  Runner: {activeEntry.executionMechanism}
                </span>
                <ArrowRight className="h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
                {activeEntry.ciGateStageIds.length > 0 ? (
                  activeEntry.ciGateStageIds.map((stageId) => {
                    const st = stageMap.get(stageId);
                    return (
                      <span
                        key={stageId}
                        className="rounded border border-emerald/35 bg-emerald/10 px-2 py-1 font-mono text-[11px] text-emerald"
                      >
                        {st ? `CI Stage ${st.stageNumber}: ${st.stageName}` : stageId}
                      </span>
                    );
                  })
                ) : (
                  <span className="rounded border border-rose-500/35 bg-rose-500/10 px-2 py-1 font-mono text-[11px] text-rose-700 dark:text-rose-300">
                    No CI Gate Wired
                  </span>
                )}
              </div>
            </div>

            {/* Linked Suites */}
            <div className="space-y-1.5">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Linked Representative Test Suites
              </div>
              <div className="flex flex-wrap gap-2">
                {activeEntry.testSuiteIds.map((suiteId) => {
                  const s = suiteMap.get(suiteId);
                  return (
                    <button
                      key={suiteId}
                      type="button"
                      onClick={() => onOpenSuite?.(suiteId)}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-emerald/35 bg-emerald/10 px-2.5 py-1.5 font-mono text-[11px] text-emerald transition-colors hover:bg-emerald/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
                    >
                      <GitCommit className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{s ? s.name : suiteId}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            {activeEntry.additionalTestFiles.length > 0 && (
              <div className="space-y-1">
                <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                  Additional Verified Test Files
                </div>
                <ul className="space-y-1 font-mono text-[11px] text-cyan">
                  {activeEntry.additionalTestFiles.map((file) => (
                    <li key={file}>• {file}</li>
                  ))}
                </ul>
              </div>
            )}

            <div className="space-y-1.5">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Cross-Stage Links
              </div>
              <TestingCrossStageLinks
                links={activeEntry.crossStageLinks}
                onOpenStage={onOpenStage}
                onOpenArchitectureComponent={onOpenArchitectureComponent}
                onOpenDecisions={onOpenDecisions}
                onOpenTroubleshooting={onOpenTroubleshooting}
              />
            </div>

            <TestingSourceReferences refs={activeEntry.sourceRefs} />
          </aside>
        )}
      </div>
    </div>
  );
};

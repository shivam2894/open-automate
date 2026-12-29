import React, { useMemo, useState } from 'react';
import { Filter, Search, Terminal } from 'lucide-react';
import {
  TEST_INFRASTRUCTURE_CATALOG,
  TEST_SUITES_CATALOG,
  type CiGateWiringStatus,
  type TestExecutionRunner,
  type TestSuiteEntry,
  type TestingSurfaceId,
} from '../../../../data/architecture-guide/testing';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  CiGateStatusBadge,
  CopyCommandButton,
  TestingCrossStageLinks,
  TestingSourceReferences,
} from './TestingSharedPrimitives';

interface TestSuitesExplorerProps {
  selectedItemId?: string | null;
  initialSurfaceFilter?: TestingSurfaceId | 'all';
  onSelectItem?: (suiteId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

const SUITE_RUN_COMMANDS: Record<TestExecutionRunner, (suite: TestSuiteEntry) => string> = {
  'maven-surefire': (s) => `mvn -pl ${s.surfaceId} test -Dtest=${s.name}`,
  'maven-failsafe': (s) =>
    `mvn -pl ${s.surfaceId} failsafe:integration-test failsafe:verify -Dit.test=${s.name}`,
  'vitest-jsdom': (s) =>
    `cd frontend && npx vitest run ${s.filePath.replace(/^frontend\//, '')} --testTimeout=15000`,
  'vitest-node': (s) =>
    `cd extension && npx vitest run ${s.filePath.replace(/^extension\//, '')}`,
  'python-unittest': (s) => `python3 -m unittest ${s.filePath}`,
  'k6-cli': (s) => `k6 run ${s.filePath}`,
  'shell-script': (s) => `bash ${s.filePath}`,
  'not-wired-in-pom': (s) => `mvn -pl ${s.surfaceId} test -Dtest=${s.name}`,
};

export const TestSuitesExplorer: React.FC<TestSuitesExplorerProps> = ({
  selectedItemId,
  initialSurfaceFilter = 'all',
  onSelectItem,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const [query, setQuery] = useState('');
  const [surfaceFilter, setSurfaceFilter] = useState<TestingSurfaceId | 'all'>(
    initialSurfaceFilter
  );
  const [runnerFilter, setRunnerFilter] = useState<TestExecutionRunner | 'all'>('all');
  const [ciStatusFilter, setCiStatusFilter] = useState<CiGateWiringStatus | 'all'>('all');
  const [infraFilter, setInfraFilter] = useState<string>('all');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return TEST_SUITES_CATALOG.filter((suite) => {
      if (surfaceFilter !== 'all' && suite.surfaceId !== surfaceFilter) return false;
      if (runnerFilter !== 'all' && suite.executionRunner !== runnerFilter) return false;
      if (ciStatusFilter !== 'all' && suite.ciGateStatus !== ciStatusFilter) return false;
      if (infraFilter !== 'all' && !suite.infrastructureDependencies.includes(infraFilter))
        return false;
      if (!q) return true;
      return `${suite.name} ${suite.filePath} ${suite.summary} ${suite.productionTargets.join(' ')} ${suite.selectionCriteria}`
        .toLowerCase()
        .includes(q);
    });
  }, [query, surfaceFilter, runnerFilter, ciStatusFilter, infraFilter]);

  const activeSuite = useMemo(() => {
    if (selectedItemId) {
      const found = TEST_SUITES_CATALOG.find((s) => s.id === selectedItemId);
      if (found) return found;
    }
    return filtered[0] ?? TEST_SUITES_CATALOG[0];
  }, [selectedItemId, filtered]);

  const infraMap = useMemo(
    () => new Map(TEST_INFRASTRUCTURE_CATALOG.map((i) => [i.id, i.name])),
    []
  );

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-surface/60 p-3 text-xs text-muted-foreground">
        Showing <strong className="text-foreground">{TEST_SUITES_CATALOG.length}</strong>{' '}
        representative &amp; critical suites selected across all 6 surfaces (not an exhaustive
        listing of every test file on disk). Each entry includes its{' '}
        <code className="font-mono text-foreground">selectionCriteria</code> and CI wiring status.
      </div>

      {/* Filters */}
      <div className="grid grid-cols-1 gap-2 md:grid-cols-5">
        <label className="relative md:col-span-2">
          <span className="sr-only">Search test suites</span>
          <Search
            className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
            aria-hidden="true"
          />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search suite, file path, target class..."
            className="w-full rounded-lg border border-border bg-background/80 py-2 pl-8 pr-3 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
          />
        </label>

        <select
          aria-label="Filter by testing surface"
          value={surfaceFilter}
          onChange={(e) => setSurfaceFilter(e.target.value as TestingSurfaceId | 'all')}
          className="rounded-lg border border-border bg-background/80 px-2.5 py-2 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <option value="all">All Surfaces</option>
          <option value="backend">backend</option>
          <option value="execution-core">execution-core</option>
          <option value="worker">worker</option>
          <option value="frontend">frontend</option>
          <option value="extension">extension</option>
          <option value="ops-and-load">ops-and-load</option>
        </select>

        <select
          aria-label="Filter by CI gate status"
          value={ciStatusFilter}
          onChange={(e) => setCiStatusFilter(e.target.value as CiGateWiringStatus | 'all')}
          className="rounded-lg border border-border bg-background/80 px-2.5 py-2 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <option value="all">All CI Statuses</option>
          <option value="configured-in-jenkinsfile">Configured in Jenkinsfile</option>
          <option value="unwired-from-ci">Unwired from CI</option>
          <option value="broken-or-unconfigured">Broken / Unconfigured</option>
        </select>

        <select
          aria-label="Filter by infrastructure dependency"
          value={infraFilter}
          onChange={(e) => setInfraFilter(e.target.value)}
          className="rounded-lg border border-border bg-background/80 px-2.5 py-2 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <option value="all">All Infrastructure</option>
          {TEST_INFRASTRUCTURE_CATALOG.map((inf) => (
            <option key={inf.id} value={inf.id}>
              {inf.name.split(' (')[0]}
            </option>
          ))}
        </select>
      </div>

      {/* Runner quick-filter pills */}
      <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
        <Filter className="h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
        {(
          [
            'all',
            'maven-surefire',
            'vitest-jsdom',
            'vitest-node',
            'python-unittest',
            'k6-cli',
            'not-wired-in-pom',
          ] as const
        ).map((runner) => (
          <button
            key={runner}
            type="button"
            onClick={() => setRunnerFilter(runner)}
            className={`rounded border px-2 py-0.5 font-mono transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
              runnerFilter === runner
                ? 'border-emerald/50 bg-emerald/15 text-emerald'
                : 'border-border/70 bg-background/60 text-muted-foreground hover:text-foreground'
            }`}
          >
            {runner}
          </button>
        ))}
      </div>

      {/* Master-detail layout */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="max-h-[600px] space-y-2 overflow-y-auto pr-1 lg:col-span-5"
          role="list"
          aria-label="Representative Test Suites"
        >
          {filtered.length === 0 ? (
            <div className="rounded-xl border border-border/70 bg-surface/60 p-6 text-center text-xs text-muted-foreground">
              No test suites match the current filters.
            </div>
          ) : (
            filtered.map((suite) => {
              const selected = activeSuite?.id === suite.id;
              return (
                <button
                  key={suite.id}
                  type="button"
                  role="listitem"
                  aria-current={selected ? 'true' : undefined}
                  onClick={() => onSelectItem?.(suite.id)}
                  className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                    selected
                      ? 'border-emerald/55 bg-emerald/10'
                      : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                  }`}
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-mono text-xs font-semibold text-foreground">
                      {suite.name}
                    </span>
                    <CiGateStatusBadge status={suite.ciGateStatus} />
                  </div>
                  <div className="mt-1 truncate font-mono text-[10px] text-cyan">
                    {suite.filePath}
                  </div>
                  <div className="mt-1.5 flex flex-wrap gap-1.5 font-mono text-[10px] text-muted-foreground">
                    <span className="rounded bg-muted/50 px-1.5 py-0.5">{suite.surfaceId}</span>
                    <span className="rounded bg-muted/50 px-1.5 py-0.5">
                      {suite.executionRunner}
                    </span>
                  </div>
                </button>
              );
            })
          )}
        </div>

        {/* Detail panel */}
        {activeSuite && (
          <aside
            aria-label="Test Suite Detail"
            className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
          >
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <h3 className="font-mono text-base font-bold text-foreground">
                  {activeSuite.name}
                </h3>
                <div className="mt-0.5 font-mono text-xs text-cyan">{activeSuite.filePath}</div>
              </div>
              <CiGateStatusBadge status={activeSuite.ciGateStatus} />
            </div>

            <p className="text-xs leading-relaxed text-muted-foreground">{activeSuite.summary}</p>

            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Selection Criteria
              </div>
              <p className="mt-1 text-foreground">{activeSuite.selectionCriteria}</p>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
                <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                  Production Targets
                </div>
                <ul className="mt-1.5 space-y-1 font-mono text-[11px] text-foreground">
                  {activeSuite.productionTargets.map((target) => (
                    <li key={target}>• {target}</li>
                  ))}
                </ul>
              </div>

              <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
                <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                  Infrastructure Dependencies
                </div>
                {activeSuite.infrastructureDependencies.length === 0 ? (
                  <p className="mt-1.5 text-[11px] text-emerald">
                    None (pure unit / isolated suite)
                  </p>
                ) : (
                  <ul className="mt-1.5 space-y-1 text-[11px] text-amber-700 dark:text-amber-300">
                    {activeSuite.infrastructureDependencies.map((depId) => (
                      <li key={depId}>• {infraMap.get(depId) ?? depId}</li>
                    ))}
                  </ul>
                )}
              </div>
            </div>

            {/* Run command */}
            <div className="space-y-1.5">
              <div className="flex items-center justify-between">
                <span className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                  <Terminal className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
                  <span>Local Execution Command</span>
                </span>
                <CopyCommandButton text={SUITE_RUN_COMMANDS[activeSuite.executionRunner](activeSuite)} />
              </div>
              <pre className="overflow-x-auto rounded-lg border border-border/70 bg-background/90 p-2.5 font-mono text-[11px] text-emerald">
                <code>{SUITE_RUN_COMMANDS[activeSuite.executionRunner](activeSuite)}</code>
              </pre>
            </div>

            <div className="space-y-1.5">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Cross-Stage Links
              </div>
              <TestingCrossStageLinks
                links={activeSuite.crossStageLinks}
                onOpenStage={onOpenStage}
                onOpenArchitectureComponent={onOpenArchitectureComponent}
                onOpenDecisions={onOpenDecisions}
                onOpenTroubleshooting={onOpenTroubleshooting}
              />
            </div>

            <TestingSourceReferences refs={activeSuite.sourceRefs} />
          </aside>
        )}
      </div>
    </div>
  );
};

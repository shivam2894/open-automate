import React, { Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { GuideSubNav } from '../shared/GuideSubNav';
import {
  AlertTriangle,
  Database,
  FileCheck2,
  GitBranch,
  Layers,
  Network,
  Search,
  ShieldCheck,
  Terminal,
  X,
} from 'lucide-react';
import {
  CI_QUALITY_GAP_FINDINGS,
  CI_QUALITY_GATE_STAGES,
  TESTING_PLAYBOOKS,
  TESTING_SURFACES,
  TEST_INFRASTRUCTURE_CATALOG,
  TEST_SUITES_CATALOG,
  TEST_TRACEABILITY_CATALOG,
  type TestingSurfaceId,
} from '../../../../data/architecture-guide/testing';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { createRetryableLazy } from '../retryableLazy';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import { CiQualityGatesExplorer } from './CiQualityGatesExplorer';
import { TestEnvironmentExplorer } from './TestEnvironmentExplorer';
import { TestSuitesExplorer } from './TestSuitesExplorer';
import { TestTraceabilityExplorer } from './TestTraceabilityExplorer';
import { TestingOverview } from './TestingOverview';
import { TestingPlaybooksExplorer } from './TestingPlaybooksExplorer';

const testArchitectureGraphLazy = createRetryableLazy(() => import('./TestArchitectureGraph'));
const TestArchitectureGraph = testArchitectureGraphLazy.Component;

export type Stage14TestingSubSectionId =
  | 'overview'
  | 'architecture'
  | 'suites'
  | 'environments'
  | 'ci-gates'
  | 'traceability'
  | 'playbooks';

export interface TestingExplorerSectionProps {
  activeSubSection: Stage14TestingSubSectionId;
  selectedItemId?: string | null;
  invalidSubFallback?: boolean;
  onNavigateSubSection: (sub: Stage14TestingSubSectionId, itemId?: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

interface SearchHit {
  readonly id: string;
  readonly kind: string;
  readonly title: string;
  readonly subtitle: string;
  readonly sub: Stage14TestingSubSectionId;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage14TestingSubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: `Testing Overview (${TESTING_SURFACES.length})`, Icon: Layers },
  { id: 'architecture', label: 'Test Architecture', Icon: Network },
  { id: 'suites', label: `Test Suites (${TEST_SUITES_CATALOG.length})`, Icon: FileCheck2 },
  {
    id: 'environments',
    label: `Environments (${TEST_INFRASTRUCTURE_CATALOG.length})`,
    Icon: Database,
  },
  {
    id: 'ci-gates',
    label: `CI/CD Gates (${CI_QUALITY_GATE_STAGES.length}s/${CI_QUALITY_GAP_FINDINGS.length}f)`,
    Icon: ShieldCheck,
  },
  {
    id: 'traceability',
    label: `Traceability (${TEST_TRACEABILITY_CATALOG.length})`,
    Icon: GitBranch,
  },
  { id: 'playbooks', label: `Playbooks (${TESTING_PLAYBOOKS.length})`, Icon: Terminal },
];

export const TestingExplorerSection: React.FC<TestingExplorerSectionProps> = ({
  activeSubSection,
  selectedItemId,
  invalidSubFallback = false,
  onNavigateSubSection,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const [globalQuery, setGlobalQuery] = useState('');
  const [suiteSurfaceSeed, setSuiteSurfaceSeed] = useState<TestingSurfaceId | 'all'>('all');
  const searchInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchInputRef.current?.focus();
      } else if (e.key === 'Escape') {
        setGlobalQuery((prev) => (prev ? '' : prev));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const invalidItemFallback = useMemo(() => {
    if (!selectedItemId) return false;
    if (activeSubSection === 'suites') {
      return !TEST_SUITES_CATALOG.some((s) => s.id === selectedItemId);
    }
    if (activeSubSection === 'environments') {
      return !TEST_INFRASTRUCTURE_CATALOG.some((i) => i.id === selectedItemId);
    }
    if (activeSubSection === 'ci-gates') {
      return (
        !CI_QUALITY_GATE_STAGES.some((s) => s.id === selectedItemId) &&
        !CI_QUALITY_GAP_FINDINGS.some((f) => f.id === selectedItemId)
      );
    }
    if (activeSubSection === 'traceability') {
      return !TEST_TRACEABILITY_CATALOG.some((t) => t.id === selectedItemId);
    }
    if (activeSubSection === 'playbooks') {
      return !TESTING_PLAYBOOKS.some((p) => p.id === selectedItemId);
    }
    return false;
  }, [activeSubSection, selectedItemId]);

  const searchResults = useMemo<SearchHit[]>(() => {
    const q = globalQuery.trim().toLowerCase();
    if (!q) return [];
    const hits: SearchHit[] = [];

    for (const suite of TEST_SUITES_CATALOG) {
      if (
        `${suite.name} ${suite.filePath} ${suite.productionTargets.join(' ')} ${suite.summary}`
          .toLowerCase()
          .includes(q)
      ) {
        hits.push({
          id: suite.id,
          kind: `Suite · ${suite.surfaceId}`,
          title: suite.name,
          subtitle: suite.filePath,
          sub: 'suites',
        });
      }
    }
    for (const infra of TEST_INFRASTRUCTURE_CATALOG) {
      if (`${infra.name} ${infra.category} ${infra.summary}`.toLowerCase().includes(q)) {
        hits.push({
          id: infra.id,
          kind: 'Infrastructure',
          title: infra.name,
          subtitle: infra.surfaces.join(', '),
          sub: 'environments',
        });
      }
    }
    for (const stage of CI_QUALITY_GATE_STAGES) {
      if (
        `${stage.stageName} ${stage.commands.join(' ')} ${stage.summary}`
          .toLowerCase()
          .includes(q)
      ) {
        hits.push({
          id: stage.id,
          kind: `CI Stage ${stage.stageNumber}`,
          title: stage.stageName,
          subtitle: stage.commands[0] ?? '',
          sub: 'ci-gates',
        });
      }
    }
    for (const finding of CI_QUALITY_GAP_FINDINGS) {
      if (`${finding.id} ${finding.title} ${finding.summary}`.toLowerCase().includes(q)) {
        hits.push({
          id: finding.id,
          kind: `Finding · ${finding.severity}`,
          title: `${finding.id}: ${finding.title}`,
          subtitle: finding.affectedSurfaces.join(', '),
          sub: 'ci-gates',
        });
      }
    }
    for (const tr of TEST_TRACEABILITY_CATALOG) {
      if (
        `${tr.domain} ${tr.productionComponents.join(' ')} ${tr.gapNote ?? ''}`
          .toLowerCase()
          .includes(q)
      ) {
        hits.push({
          id: tr.id,
          kind: `Traceability · ${tr.verificationStatus}`,
          title: tr.domain,
          subtitle: tr.productionComponents.join(', '),
          sub: 'traceability',
        });
      }
    }
    for (const pb of TESTING_PLAYBOOKS) {
      if (`${pb.title} ${pb.commands.join(' ')} ${pb.surfaces.join(' ')}`.toLowerCase().includes(q)) {
        hits.push({
          id: pb.id,
          kind: `Playbook · ${pb.audience}`,
          title: pb.title,
          subtitle: pb.commands[0] ?? '',
          sub: 'playbooks',
        });
      }
    }
    return hits.slice(0, 25);
  }, [globalQuery]);

  return (
    <div className="space-y-5">
      {/* Header + Cmd/Ctrl+K Search */}
      <div className="flex flex-col gap-3 rounded-xl border border-border/80 bg-surface/75 p-4 md:flex-row md:items-center md:justify-between">
        <div>
          <div className="font-mono text-[10px] uppercase tracking-wider text-emerald">
            Section 16 · Testing &amp; Quality Engineering Explorer
          </div>
          <h2 className="mt-0.5 text-lg font-bold text-foreground">
            OpenAutomate Testing, CI Quality Gates &amp; Traceability
          </h2>
        </div>

        <div className="relative w-full md:w-80">
          <label className="sr-only" htmlFor="testing-global-search">
            Search testing explorer
          </label>
          <Search
            className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
            aria-hidden="true"
          />
          <input
            id="testing-global-search"
            ref={searchInputRef}
            type="search"
            value={globalQuery}
            onChange={(e) => setGlobalQuery(e.target.value)}
            placeholder="Search suites, CI, findings, playbooks (⌘K)"
            className="w-full rounded-lg border border-border bg-background/85 py-2 pl-8 pr-8 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
          />
          {globalQuery && (
            <button
              type="button"
              onClick={() => setGlobalQuery('')}
              aria-label="Clear search"
              className="absolute right-2 top-2 rounded p-0.5 text-muted-foreground hover:text-foreground"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      </div>

      {/* Global Search Dropdown */}
      {globalQuery.trim().length > 0 && (
        <div
          className="rounded-xl border border-emerald/40 bg-surface/90 p-3 shadow-lg"
          role="region"
          aria-label="Testing Explorer Search Results"
        >
          <div className="mb-2 flex items-center justify-between font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <span>Search Results ({searchResults.length})</span>
            <span>Esc to clear</span>
          </div>
          {searchResults.length === 0 ? (
            <div className="py-3 text-center text-xs text-muted-foreground">
              No matching testing suites, CI stages, findings, or playbooks.
            </div>
          ) : (
            <div className="grid grid-cols-1 gap-1.5 sm:grid-cols-2">
              {searchResults.map((hit) => (
                <button
                  key={`${hit.sub}-${hit.id}`}
                  type="button"
                  onClick={() => {
                    onNavigateSubSection(hit.sub, hit.id);
                    setGlobalQuery('');
                  }}
                  className="rounded-lg border border-border/70 bg-background/70 p-2.5 text-left transition-colors hover:border-emerald/45 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
                >
                  <div className="font-mono text-[10px] text-cyan">{hit.kind}</div>
                  <div className="truncate text-xs font-semibold text-foreground">{hit.title}</div>
                  <div className="truncate font-mono text-[10px] text-muted-foreground">
                    {hit.subtitle}
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Fallback notices for invalid deep-links */}
      {(invalidSubFallback || invalidItemFallback) && (
        <div
          role="status"
          className="flex items-center gap-2 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-800 dark:text-amber-200"
        >
          <AlertTriangle className="h-4 w-4 shrink-0 text-amber-700 dark:text-amber-300" aria-hidden="true" />
          <span>
            {invalidSubFallback
              ? 'Unrecognized testing subsection in URL — fell back safely to Testing Overview.'
              : `Requested item "${selectedItemId}" was not found in this subsection — showing default entry.`}
          </span>
        </div>
      )}

      {/* 7-View Navigation Tabs */}
      <GuideSubNav
        ariaLabel="Testing Explorer Views"
        items={SUB_TABS}
        activeId={activeSubSection}
        onSelect={(id) => onNavigateSubSection(id as Stage14TestingSubSectionId)}
      />

      {/* Active View */}
      {activeSubSection === 'overview' && (
        <TestingOverview
          onSelectSurface={(surfaceId) => {
            setSuiteSurfaceSeed(surfaceId);
            onNavigateSubSection('suites');
          }}
          onOpenCiGates={() => onNavigateSubSection('ci-gates')}
          onOpenSuites={() => {
            setSuiteSurfaceSeed('all');
            onNavigateSubSection('suites');
          }}
        />
      )}

      {activeSubSection === 'architecture' && (
        <ChunkErrorBoundary
          sectionLabel="Test Architecture Graph"
          onRetry={testArchitectureGraphLazy.reset}
        >
          <Suspense
            fallback={
              <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center font-mono text-xs text-muted-foreground">
                Loading Test Architecture Graph...
              </div>
            }
          >
            <TestArchitectureGraph
              selectedItemId={selectedItemId}
              onSelectItem={(nodeId) => onNavigateSubSection('architecture', nodeId)}
            />
          </Suspense>
        </ChunkErrorBoundary>
      )}

      {activeSubSection === 'suites' && (
        <TestSuitesExplorer
          selectedItemId={selectedItemId}
          initialSurfaceFilter={suiteSurfaceSeed}
          onSelectItem={(suiteId) => onNavigateSubSection('suites', suiteId)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}

      {activeSubSection === 'environments' && (
        <TestEnvironmentExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(infraId) => onNavigateSubSection('environments', infraId)}
        />
      )}

      {activeSubSection === 'ci-gates' && (
        <CiQualityGatesExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(itemId) => onNavigateSubSection('ci-gates', itemId)}
        />
      )}

      {activeSubSection === 'traceability' && (
        <TestTraceabilityExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(traceId) => onNavigateSubSection('traceability', traceId)}
          onOpenSuite={(suiteId) => onNavigateSubSection('suites', suiteId)}
          onOpenStage={onOpenStage}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenDecisions={onOpenDecisions}
          onOpenTroubleshooting={onOpenTroubleshooting}
        />
      )}

      {activeSubSection === 'playbooks' && (
        <TestingPlaybooksExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(pbId) => onNavigateSubSection('playbooks', pbId)}
        />
      )}
    </div>
  );
};

export default TestingExplorerSection;

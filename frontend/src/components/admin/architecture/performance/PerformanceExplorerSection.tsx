import React, { Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { GuideSubNav } from '../shared/GuideSubNav';
import {
  Activity,
  AlertTriangle,
  FileCode2,
  Gauge,
  Layers,
  Network,
  Scale,
  Search,
  Stethoscope,
  Terminal,
  X,
} from 'lucide-react';
import {
  LOAD_TEST_SCRIPTS,
  PERFORMANCE_ALERT_RULES,
  PERFORMANCE_COMPONENTS,
  PERFORMANCE_DASHBOARDS,
  PERFORMANCE_FAILURE_SCENARIOS,
  PERFORMANCE_METRICS,
  PERFORMANCE_PLAYBOOKS,
  PROMETHEUS_SCRAPE_JOBS,
  SCALABILITY_DIMENSIONS,
  STAGE15_FINDINGS,
} from '../../../../data/architecture-guide/performance';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { createRetryableLazy } from '../retryableLazy';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import { LoadTestScenarioExplorer } from './LoadTestScenarioExplorer';
import { PerformanceMetricsExplorer } from './PerformanceMetricsExplorer';
import { PerformanceOverview } from './PerformanceOverview';
import { PerformancePlaybookExplorer } from './PerformancePlaybookExplorer';
import { PerformanceTroubleshootingExplorer } from './PerformanceTroubleshootingExplorer';
import { ScalabilityExplorer } from './ScalabilityExplorer';

const performanceArchitectureGraphLazy = createRetryableLazy(
  () => import('./PerformanceArchitectureGraph')
);
const PerformanceArchitectureGraph = performanceArchitectureGraphLazy.Component;

export type Stage15PerformanceSubSectionId =
  | 'overview'
  | 'architecture'
  | 'load-tests'
  | 'metrics'
  | 'scalability'
  | 'troubleshooting'
  | 'playbooks';

export interface PerformanceExplorerSectionProps {
  activeSubSection: Stage15PerformanceSubSectionId;
  selectedItemId?: string | null;
  invalidSubFallback?: boolean;
  onNavigateSubSection: (sub: Stage15PerformanceSubSectionId, itemId?: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenTroubleshooting?: (scenarioId: string) => void;
  onOpenApis?: (sub: string, itemId?: string) => void;
  onOpenTesting?: (sub: string, itemId?: string) => void;
}

interface SearchHit {
  readonly id: string;
  readonly kind: string;
  readonly title: string;
  readonly subtitle: string;
  readonly sub: Stage15PerformanceSubSectionId;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage15PerformanceSubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'Overview', Icon: Layers },
  {
    id: 'architecture',
    label: `Architecture (${PERFORMANCE_COMPONENTS.length})`,
    Icon: Network,
  },
  { id: 'load-tests', label: `Load Tests (${LOAD_TEST_SCRIPTS.length})`, Icon: FileCode2 },
  { id: 'metrics', label: `Metrics (${PERFORMANCE_METRICS.length})`, Icon: Activity },
  { id: 'scalability', label: `Scalability (${SCALABILITY_DIMENSIONS.length})`, Icon: Scale },
  {
    id: 'troubleshooting',
    label: `Troubleshooting (${PERFORMANCE_FAILURE_SCENARIOS.length})`,
    Icon: Stethoscope,
  },
  { id: 'playbooks', label: `Playbooks (${PERFORMANCE_PLAYBOOKS.length})`, Icon: Terminal },
];

export const PerformanceExplorerSection: React.FC<PerformanceExplorerSectionProps> = ({
  activeSubSection,
  selectedItemId,
  invalidSubFallback = false,
  onNavigateSubSection,
  onOpenStage,
  onOpenTroubleshooting,
  onOpenApis,
  onOpenTesting,
}) => {
  const [globalQuery, setGlobalQuery] = useState('');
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
    if (activeSubSection === 'overview') {
      return !STAGE15_FINDINGS.some((f) => f.id === selectedItemId);
    }
    if (activeSubSection === 'architecture') {
      return !PERFORMANCE_COMPONENTS.some((c) => c.id === selectedItemId);
    }
    if (activeSubSection === 'load-tests') {
      return !LOAD_TEST_SCRIPTS.some((s) => s.id === selectedItemId);
    }
    if (activeSubSection === 'metrics') {
      return (
        !PERFORMANCE_METRICS.some((m) => m.id === selectedItemId) &&
        !PROMETHEUS_SCRAPE_JOBS.some((j) => j.id === selectedItemId) &&
        !PERFORMANCE_DASHBOARDS.some((d) => d.id === selectedItemId) &&
        !PERFORMANCE_ALERT_RULES.some((a) => a.id === selectedItemId)
      );
    }
    if (activeSubSection === 'scalability') {
      return !SCALABILITY_DIMENSIONS.some((d) => d.id === selectedItemId);
    }
    if (activeSubSection === 'troubleshooting') {
      return !PERFORMANCE_FAILURE_SCENARIOS.some((s) => s.id === selectedItemId);
    }
    if (activeSubSection === 'playbooks') {
      return !PERFORMANCE_PLAYBOOKS.some((p) => p.id === selectedItemId);
    }
    return false;
  }, [activeSubSection, selectedItemId]);

  const searchResults = useMemo<SearchHit[]>(() => {
    const q = globalQuery.trim().toLowerCase();
    if (!q) return [];
    const hits: SearchHit[] = [];

    for (const f of STAGE15_FINDINGS) {
      if (`${f.id} ${f.title} ${f.summary}`.toLowerCase().includes(q)) {
        hits.push({
          id: f.id,
          kind: `Finding · ${f.severity}`,
          title: `${f.id}: ${f.title}`,
          subtitle: f.confidence,
          sub: 'overview',
        });
      }
    }
    for (const c of PERFORMANCE_COMPONENTS) {
      if (`${c.name} ${c.summary}`.toLowerCase().includes(q)) {
        hits.push({
          id: c.id,
          kind: 'Component',
          title: c.name,
          subtitle: c.area,
          sub: 'architecture',
        });
      }
    }
    for (const s of LOAD_TEST_SCRIPTS) {
      if (`${s.name} ${s.filePath} ${s.purpose}`.toLowerCase().includes(q)) {
        hits.push({
          id: s.id,
          kind: s.executionTool,
          title: s.name,
          subtitle: s.filePath,
          sub: 'load-tests',
        });
      }
    }
    for (const m of PERFORMANCE_METRICS) {
      if (`${m.metricName} ${m.category} ${m.alertNames.join(' ')}`.toLowerCase().includes(q)) {
        hits.push({
          id: m.id,
          kind: `Metric · ${m.module}`,
          title: m.metricName,
          subtitle: m.category,
          sub: 'metrics',
        });
      }
    }
    for (const d of SCALABILITY_DIMENSIONS) {
      if (`${d.componentName} ${d.currentArchitecture}`.toLowerCase().includes(q)) {
        hits.push({
          id: d.id,
          kind: 'Scalability',
          title: d.componentName,
          subtitle: `${d.unknownCapacities.length} unknowns`,
          sub: 'scalability',
        });
      }
    }
    for (const sc of PERFORMANCE_FAILURE_SCENARIOS) {
      if (`${sc.title} ${sc.relatedAlertNames.join(' ')}`.toLowerCase().includes(q)) {
        hits.push({
          id: sc.id,
          kind: 'Troubleshooting',
          title: sc.title,
          subtitle: sc.relatedAlertNames.join(', '),
          sub: 'troubleshooting',
        });
      }
    }
    for (const pb of PERFORMANCE_PLAYBOOKS) {
      if (`${pb.title} ${pb.purpose}`.toLowerCase().includes(q)) {
        hits.push({
          id: pb.id,
          kind: 'Playbook',
          title: pb.title,
          subtitle: pb.verificationStatus,
          sub: 'playbooks',
        });
      }
    }
    return hits.slice(0, 25);
  }, [globalQuery]);

  return (
    <div className="space-y-5">
      {/* Header + Search */}
      <div className="flex flex-col gap-3 rounded-xl border border-border/80 bg-surface/75 p-4 md:flex-row md:items-center md:justify-between">
        <div>
          <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-emerald">
            <Gauge className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Section 17 · Performance, Load Testing &amp; Scalability Explorer</span>
          </div>
          <h2 className="mt-0.5 text-lg font-bold text-foreground">
            OpenAutomate Performance Architecture, Load Scripts &amp; Capacity Model
          </h2>
        </div>

        <div className="relative w-full md:w-80">
          <label className="sr-only" htmlFor="performance-global-search">
            Search performance explorer
          </label>
          <Search
            className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
            aria-hidden="true"
          />
          <input
            id="performance-global-search"
            ref={searchInputRef}
            type="search"
            value={globalQuery}
            onChange={(e) => setGlobalQuery(e.target.value)}
            placeholder="Search scripts, metrics, findings, playbooks (⌘K)"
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

      {globalQuery.trim().length > 0 && (
        <div
          className="rounded-xl border border-emerald/40 bg-surface/90 p-3 shadow-lg"
          role="region"
          aria-label="Performance Explorer Search Results"
        >
          <div className="mb-2 flex items-center justify-between font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <span>Search Results ({searchResults.length})</span>
            <span>Esc to clear</span>
          </div>
          {searchResults.length === 0 ? (
            <div className="py-3 text-center text-xs text-muted-foreground">
              No matching performance components, scripts, metrics, findings, or playbooks.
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

      {(invalidSubFallback || invalidItemFallback) && (
        <div
          role="status"
          className="flex items-center gap-2 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-800 dark:text-amber-200"
        >
          <AlertTriangle className="h-4 w-4 shrink-0 text-amber-700 dark:text-amber-300" aria-hidden="true" />
          <span>
            {invalidSubFallback
              ? 'Unrecognized performance subsection in URL — fell back safely to Overview.'
              : `Requested item "${selectedItemId}" was not found in this subsection — showing default entry.`}
          </span>
        </div>
      )}

      <GuideSubNav
        ariaLabel="Performance Explorer Views"
        items={SUB_TABS}
        activeId={activeSubSection}
        onSelect={(id) => onNavigateSubSection(id as Stage15PerformanceSubSectionId)}
      />

      {activeSubSection === 'overview' && (
        <PerformanceOverview
          selectedItemId={selectedItemId}
          onSelectFinding={(findingId) => onNavigateSubSection('overview', findingId)}
          onNavigateView={(sub, itemId) => onNavigateSubSection(sub, itemId)}
        />
      )}

      {activeSubSection === 'architecture' && (
        <ChunkErrorBoundary
          sectionLabel="Performance Architecture Graph"
          onRetry={performanceArchitectureGraphLazy.reset}
        >
          <Suspense
            fallback={
              <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center font-mono text-xs text-muted-foreground">
                Loading Performance Architecture Graph...
              </div>
            }
          >
            <PerformanceArchitectureGraph
              selectedItemId={selectedItemId}
              onSelectItem={(compId) => onNavigateSubSection('architecture', compId)}
              onOpenStage={onOpenStage}
              onOpenTroubleshooting={onOpenTroubleshooting}
              onOpenApis={onOpenApis}
              onOpenTesting={onOpenTesting}
            />
          </Suspense>
        </ChunkErrorBoundary>
      )}

      {activeSubSection === 'load-tests' && (
        <LoadTestScenarioExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(scriptId) => onNavigateSubSection('load-tests', scriptId)}
          onOpenStage={onOpenStage}
          onOpenTroubleshooting={onOpenTroubleshooting}
          onOpenApis={onOpenApis}
          onOpenTesting={onOpenTesting}
        />
      )}

      {activeSubSection === 'metrics' && (
        <PerformanceMetricsExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(itemId) => onNavigateSubSection('metrics', itemId)}
        />
      )}

      {activeSubSection === 'scalability' && (
        <ScalabilityExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(dimId) => onNavigateSubSection('scalability', dimId)}
          onOpenStage={onOpenStage}
          onOpenTroubleshooting={onOpenTroubleshooting}
          onOpenApis={onOpenApis}
          onOpenTesting={onOpenTesting}
        />
      )}

      {activeSubSection === 'troubleshooting' && (
        <PerformanceTroubleshootingExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(scId) => onNavigateSubSection('troubleshooting', scId)}
          onOpenStage={onOpenStage}
          onOpenTroubleshooting={onOpenTroubleshooting}
          onOpenApis={onOpenApis}
          onOpenTesting={onOpenTesting}
        />
      )}

      {activeSubSection === 'playbooks' && (
        <PerformancePlaybookExplorer
          selectedItemId={selectedItemId}
          onSelectItem={(pbId) => onNavigateSubSection('playbooks', pbId)}
        />
      )}
    </div>
  );
};

export default PerformanceExplorerSection;

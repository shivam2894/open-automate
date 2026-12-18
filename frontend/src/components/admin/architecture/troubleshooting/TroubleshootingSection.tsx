import React, { Suspense, lazy, useEffect, useMemo, useState } from 'react';
import { useReducedMotion } from 'framer-motion';
import {
  AlertOctagon,
  AlertTriangle,
  ArrowLeft,
  BookOpen,
  CheckCircle2,
  ChevronRight,
  Compass,
  ExternalLink,
  GitBranch,
  Info,
  RotateCcw,
  Search,
  ShieldAlert,
  Stethoscope,
  Terminal,
  Wrench,
} from 'lucide-react';
import {
  ADR_CATALOG,
  DEPLOYMENT_FINDINGS,
  DIAGNOSTIC_SCENARIOS,
  EXTENSION_PLAYBOOKS,
  GLOSSARY_TERMS,
  TROUBLESHOOTING_SCENARIOS,
  type DiagnosticCategory,
  type DiagnosticEvidenceKind,
  type DiagnosticScenario,
  type DiagnosticSeverity,
  type LearningLevel,
  type Stage11DecisionsSubSectionId,
  type Stage11ExtensionsSubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';
import {
  CrossStageLinksBar,
  type OpenStageFn,
} from '../decisions-extensions/CrossStageLinksBar';

const DiagnosticTreeGraph = lazy(() => import('./DiagnosticTreeGraph'));

const CATEGORIES: readonly ('all' | DiagnosticCategory)[] = [
  'all',
  'execution',
  'worker',
  'browser',
  'infrastructure',
  'database',
  'redis',
  'messaging',
  'frontend',
  'security',
];

const SEVERITIES: readonly ('ALL' | DiagnosticSeverity)[] = ['ALL', 'CRITICAL', 'HIGH', 'MEDIUM'];

const EVIDENCE_BADGE: Record<DiagnosticEvidenceKind, { label: string; cls: string }> = {
  'verified-source': {
    label: 'Verified Source',
    cls: 'border-emerald-500/40 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300',
  },
  'documented-architecture': {
    label: 'Documented Architecture',
    cls: 'border-cyan/40 bg-cyan/15 text-cyan',
  },
  'inferred-conceptual': {
    label: 'Inferred / Conceptual',
    cls: 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300',
  },
};

const SEVERITY_BADGE: Record<DiagnosticSeverity, string> = {
  CRITICAL: 'border-rose-500/40 bg-rose-500/15 text-rose-700 dark:text-rose-300',
  HIGH: 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300',
  MEDIUM: 'border-sky-500/40 bg-sky-500/15 text-sky-700 dark:text-sky-300',
};

export interface TroubleshootingSectionProps {
  selectedScenarioId: string | null;
  selectedNodeId: string | null;
  onSelectScenario: (scenarioId: string, nodeId?: string | null) => void;
  onSelectNode: (nodeId: string | null) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenDecisions?: (sub: Stage11DecisionsSubSectionId, itemId?: string | null) => void;
  onOpenExtensions?: (sub: Stage11ExtensionsSubSectionId, itemId?: string | null) => void;
}

function findShortestPath(scenario: DiagnosticScenario, targetNodeId: string): string[] {
  if (targetNodeId === scenario.rootNodeId) return [scenario.rootNodeId];
  const nodeMap = new Map(scenario.nodes.map((n) => [n.id, n]));
  const queue: string[][] = [[scenario.rootNodeId]];
  const seen = new Set<string>([scenario.rootNodeId]);
  while (queue.length > 0) {
    const path = queue.shift()!;
    const tail = path[path.length - 1];
    const node = nodeMap.get(tail);
    if (node?.kind === 'decision') {
      for (const br of node.branches) {
        if (br.nextNodeId === targetNodeId) return [...path, targetNodeId];
        if (!seen.has(br.nextNodeId)) {
          seen.add(br.nextNodeId);
          queue.push([...path, br.nextNodeId]);
        }
      }
    }
  }
  return [scenario.rootNodeId];
}

export const TroubleshootingSection: React.FC<TroubleshootingSectionProps> = ({
  selectedScenarioId,
  selectedNodeId,
  onSelectScenario,
  onSelectNode,
  onOpenArchitectureComponent,
  onOpenStage,
  onOpenDecisions,
  onOpenExtensions,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const [search, setSearch] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'all' | DiagnosticCategory>('all');
  const [severityFilter, setSeverityFilter] = useState<'ALL' | DiagnosticSeverity>('ALL');
  const [learningLevel, setLearningLevel] = useState<LearningLevel>('explore');

  const stage9Map = useMemo(
    () => new Map(TROUBLESHOOTING_SCENARIOS.map((s) => [s.id, s.title])),
    []
  );
  const stage10Map = useMemo(
    () => new Map(DEPLOYMENT_FINDINGS.map((f) => [f.id, f.title])),
    []
  );
  const adrMap = useMemo(() => new Map(ADR_CATALOG.map((a) => [a.id, a.title])), []);
  const glossaryMap = useMemo(() => new Map(GLOSSARY_TERMS.map((g) => [g.id, g.term])), []);
  const playbookMap = useMemo(() => new Map(EXTENSION_PLAYBOOKS.map((p) => [p.id, p.title])), []);

  const filteredScenarios = useMemo(() => {
    const q = search.trim().toLowerCase();
    return DIAGNOSTIC_SCENARIOS.filter((sc) => {
      if (categoryFilter !== 'all' && sc.category !== categoryFilter) return false;
      if (severityFilter !== 'ALL' && sc.severity !== severityFilter) return false;
      if (!q) return true;
      return (
        sc.id.toLowerCase().includes(q) ||
        sc.title.toLowerCase().includes(q) ||
        sc.shortDescription.toLowerCase().includes(q) ||
        sc.symptoms.some((s) => s.toLowerCase().includes(q)) ||
        sc.affectedComponents.some((c) => c.toLowerCase().includes(q)) ||
        sc.sourceReferences.some(
          (r) => r.path.toLowerCase().includes(q) || (r.symbol ?? '').toLowerCase().includes(q)
        )
      );
    });
  }, [search, categoryFilter, severityFilter]);

  const invalidScenarioRequested =
    Boolean(selectedScenarioId) && !DIAGNOSTIC_SCENARIOS.some((s) => s.id === selectedScenarioId);

  const activeScenario = useMemo(() => {
    if (selectedScenarioId) {
      const exact = DIAGNOSTIC_SCENARIOS.find((s) => s.id === selectedScenarioId);
      if (exact) return exact;
    }
    return filteredScenarios[0] ?? DIAGNOSTIC_SCENARIOS[0];
  }, [selectedScenarioId, filteredScenarios]);

  const invalidNodeRequested =
    Boolean(selectedNodeId) && !activeScenario.nodes.some((n) => n.id === selectedNodeId);

  const currentNode = useMemo(() => {
    if (selectedNodeId) {
      const found = activeScenario.nodes.find((n) => n.id === selectedNodeId);
      if (found) return found;
    }
    return activeScenario.nodes.find((n) => n.id === activeScenario.rootNodeId) ?? activeScenario.nodes[0];
  }, [activeScenario, selectedNodeId]);

  const [pathHistory, setPathHistory] = useState<string[]>([activeScenario.rootNodeId]);
  const [selectedEdges, setSelectedEdges] = useState<string[]>([]);

  // Synchronize pathHistory & selectedEdges when URL scenario/node changes (deep links & Back/Forward)
  useEffect(() => {
    setPathHistory((prev) => {
      const targetId = currentNode.id;
      if (prev.length > 0 && prev[prev.length - 1] === targetId && activeScenario.nodes.some((n) => n.id === prev[0])) {
        return prev;
      }
      const existingIdx = prev.indexOf(targetId);
      if (existingIdx >= 0 && activeScenario.nodes.some((n) => n.id === prev[0])) {
        const trimmed = prev.slice(0, existingIdx + 1);
        setSelectedEdges((edges) => edges.slice(0, Math.max(0, trimmed.length - 1)));
        return trimmed;
      }
      setSelectedEdges([]);
      return findShortestPath(activeScenario, targetId);
    });
  }, [activeScenario, currentNode.id]);

  // Derive selected edges along pathHistory
  const derivedSelectedEdgeIds = useMemo(() => {
    const edgeSet = new Set<string>(selectedEdges);
    const nodeMap = new Map(activeScenario.nodes.map((n) => [n.id, n]));
    for (let i = 0; i < pathHistory.length - 1; i++) {
      const fromNode = nodeMap.get(pathHistory[i]);
      const toId = pathHistory[i + 1];
      if (fromNode?.kind === 'decision') {
        const matchedBranch = fromNode.branches.find((b) => b.nextNodeId === toId);
        if (matchedBranch) {
          edgeSet.add(`${fromNode.id}::${matchedBranch.id}->${toId}`);
        }
      }
    }
    return edgeSet;
  }, [activeScenario.nodes, pathHistory, selectedEdges]);

  const visitedNodeIds = useMemo(() => new Set(pathHistory), [pathHistory]);

  const handleChooseScenario = (scenarioId: string) => {
    const target = DIAGNOSTIC_SCENARIOS.find((s) => s.id === scenarioId);
    if (!target) return;
    setPathHistory([target.rootNodeId]);
    setSelectedEdges([]);
    onSelectScenario(target.id, target.rootNodeId);
  };

  const handleSelectBranch = (branchId: string, nextNodeId: string) => {
    const edgeId = `${currentNode.id}::${branchId}->${nextNodeId}`;
    setSelectedEdges((prev) => [...prev, edgeId]);
    setPathHistory((prev) => [...prev, nextNodeId]);
    onSelectNode(nextNodeId);
  };

  const handleBackStep = () => {
    if (pathHistory.length <= 1) return;
    const nextPath = pathHistory.slice(0, -1);
    const prevNodeId = nextPath[nextPath.length - 1];
    setPathHistory(nextPath);
    setSelectedEdges((prev) => prev.slice(0, -1));
    onSelectNode(prevNodeId);
  };

  const handleRestart = () => {
    setPathHistory([activeScenario.rootNodeId]);
    setSelectedEdges([]);
    onSelectNode(activeScenario.rootNodeId);
  };

  const handleGraphSelectNode = (nodeId: string) => {
    const target = activeScenario.nodes.find((n) => n.id === nodeId);
    if (!target) return;
    const nextPath = findShortestPath(activeScenario, nodeId);
    setPathHistory(nextPath);
    setSelectedEdges([]);
    onSelectNode(nodeId);
  };

  const decisionCount = activeScenario.nodes.filter((n) => n.kind === 'decision').length;
  const terminalCount = activeScenario.nodes.filter((n) => n.kind === 'terminal').length;
  const nodeMap = useMemo(
    () => new Map(activeScenario.nodes.map((n) => [n.id, n])),
    [activeScenario.nodes]
  );

  return (
    <div className="space-y-5" data-testid="stage12-troubleshooting-section">
      {/* Landing Header */}
      <section className="rounded-xl border border-border bg-card p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1.5 max-w-3xl">
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-1.5 rounded-full border border-primary/30 bg-primary/10 px-2.5 py-0.5 font-mono text-[11px] text-primary">
                <Stethoscope className="w-3.5 h-3.5" aria-hidden="true" />
                <span>Stage 12 · Troubleshooting &amp; Diagnostic Trees</span>
              </span>
              <span className="font-mono text-[11px] text-muted-foreground">
                Scenarios ({filteredScenarios.length} / {DIAGNOSTIC_SCENARIOS.length})
              </span>
            </div>
            <h2 className="text-xl font-bold text-foreground">Troubleshooting &amp; Diagnostics</h2>
            <p className="text-xs text-muted-foreground leading-relaxed">
              Interactive, source-grounded diagnostic trees for isolating failures across OpenAutomate execution,
              Grid Workers, Playwright, PostgreSQL/Flyway, Redis, RabbitMQ, Nginx, WebSockets, and Auth/CSRF.
            </p>
          </div>

          {/* Learning Level Toggle */}
          <div className="flex items-center gap-1 rounded-lg border border-border bg-background/70 p-1" role="group" aria-label="Diagnostic detail level">
            {(['understand', 'explore', 'engineer'] as const).map((lvl) => (
              <button
                key={lvl}
                type="button"
                onClick={() => setLearningLevel(lvl)}
                aria-pressed={learningLevel === lvl}
                className={`rounded-md px-2.5 py-1 text-[11px] font-mono capitalize transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  learningLevel === lvl
                    ? 'bg-primary text-primary-foreground font-semibold'
                    : 'text-muted-foreground hover:text-foreground'
                }`}
              >
                {lvl}
              </button>
            ))}
          </div>
        </div>

        {/* Reference-only disclaimer */}
        <div className="rounded-lg border border-cyan/30 bg-cyan/10 px-3 py-2 text-[11px] text-cyan flex items-start gap-2">
          <Info className="w-3.5 h-3.5 shrink-0 mt-0.5" aria-hidden="true" />
          <span>
            <strong>Guided Diagnostic Reference:</strong> Outcomes are derived deterministically from the
            observations you select and verified repository metadata. This workbench does not execute shell
            commands, SQL queries, or live production probes.
          </span>
        </div>

        {(invalidScenarioRequested || invalidNodeRequested) && (
          <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-[11px] text-amber-800 dark:text-amber-200 flex items-center gap-2">
            <AlertTriangle className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
            <span>
              Requested URL parameter was not found in the catalog; showing safe fallback{' '}
              <code>{activeScenario.id}</code> / <code>{currentNode.id}</code>.
            </span>
          </div>
        )}

        {/* Search & Filters */}
        <div className="space-y-2.5">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search symptoms, scenario IDs, components (e.g. QUEUED, Flyway, traceparent, 502, CSRF)..."
              aria-label="Search diagnostic scenarios"
              className="w-full rounded-lg border border-border bg-background/80 pl-9 pr-3 py-2 text-xs text-foreground placeholder:text-muted-foreground focus:border-primary focus:outline-none focus:ring-2 focus:ring-primary/30"
            />
          </div>

          <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Filter scenarios by category">
            {CATEGORIES.map((cat) => (
              <button
                key={cat}
                type="button"
                onClick={() => setCategoryFilter(cat)}
                aria-pressed={categoryFilter === cat}
                className={`rounded-full border px-2.5 py-1 text-[11px] font-mono capitalize transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  categoryFilter === cat
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border bg-surface text-muted-foreground hover:text-foreground'
                }`}
              >
                {cat}
              </button>
            ))}
            <span className="mx-1 text-border">|</span>
            {SEVERITIES.map((sev) => (
              <button
                key={sev}
                type="button"
                onClick={() => setSeverityFilter(sev)}
                aria-pressed={severityFilter === sev}
                className={`rounded-full border px-2.5 py-1 text-[11px] font-mono transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  severityFilter === sev
                    ? 'border-cyan bg-cyan/15 text-cyan font-semibold'
                    : 'border-border bg-surface text-muted-foreground hover:text-foreground'
                }`}
              >
                {sev}
              </button>
            ))}
          </div>
        </div>

        {/* Scenario Selector Grid */}
        {filteredScenarios.length === 0 ? (
          <div className="rounded-xl border border-border bg-background/60 p-6 text-center space-y-2">
            <p className="text-xs text-muted-foreground">
              No diagnostic scenarios match your current search or filter criteria.
            </p>
            <button
              type="button"
              onClick={() => {
                setSearch('');
                setCategoryFilter('all');
                setSeverityFilter('ALL');
              }}
              className="rounded-md border border-border bg-surface px-3 py-1.5 text-xs font-mono text-foreground hover:border-primary cursor-pointer"
            >
              Reset filters
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-5 gap-2.5">
            {filteredScenarios.map((sc) => {
              const isSelected = sc.id === activeScenario.id;
              const scDecisions = sc.nodes.filter((n) => n.kind === 'decision').length;
              const scTerminals = sc.nodes.filter((n) => n.kind === 'terminal').length;
              return (
                <button
                  key={sc.id}
                  type="button"
                  onClick={() => handleChooseScenario(sc.id)}
                  aria-pressed={isSelected}
                  className={`rounded-xl border p-3 text-left transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary flex flex-col justify-between gap-2 ${
                    isSelected
                      ? 'border-primary bg-primary/12 ring-1 ring-primary/40'
                      : 'border-border bg-[var(--surface-card-muted)] hover:border-input-strong'
                  }`}
                >
                  <div className="space-y-1">
                    <div className="flex items-center justify-between gap-1.5">
                      <span className="font-mono text-[10px] uppercase text-muted-foreground">
                        {sc.category}
                      </span>
                      <span className={`rounded border px-1.5 py-0.5 font-mono text-[9px] ${SEVERITY_BADGE[sc.severity]}`}>
                        {sc.severity}
                      </span>
                    </div>
                    <div className="text-xs font-semibold text-foreground leading-snug">
                      {sc.title}
                    </div>
                    <p className="text-[11px] text-muted-foreground line-clamp-2">{sc.shortDescription}</p>
                  </div>
                  <div className="flex flex-wrap items-center justify-between gap-1 text-[10px] font-mono text-muted-foreground pt-1 border-t border-border/50">
                    <span>{scDecisions} checks · {scTerminals} outcomes</span>
                    <span>{sc.affectedComponents[0]}</span>
                  </div>
                </button>
              );
            })}
          </div>
        )}
      </section>

      {/* Screen reader polite announcement */}
      <div className="sr-only" aria-live="polite">
        Scenario {activeScenario.title}. Step {pathHistory.length} of current path: {currentNode.title}.
      </div>

      {/* Full-Width Interactive Scenario Explorer */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
        {/* Left Panel: Path Breadcrumb & Related Scenarios */}
        <aside className="lg:col-span-6 space-y-4">
          <div className="rounded-xl border border-border bg-card p-4 space-y-3">
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-xs font-semibold text-foreground">Current Diagnostic Path</h3>
              <span className="font-mono text-[10px] text-muted-foreground">
                Step {pathHistory.length} of current path
              </span>
            </div>
            <ol className="space-y-1.5">
              {pathHistory.map((nodeId, idx) => {
                const n = nodeMap.get(nodeId);
                const isCurr = idx === pathHistory.length - 1;
                return (
                  <li key={`${nodeId}-${idx}`}>
                    <button
                      type="button"
                      onClick={() => handleGraphSelectNode(nodeId)}
                      className={`w-full rounded-lg border px-2.5 py-1.5 text-left text-[11px] transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                        isCurr
                          ? 'border-primary bg-primary/15 text-foreground font-semibold'
                          : 'border-border/70 bg-background/50 text-muted-foreground hover:text-foreground'
                      }`}
                    >
                      <span className="font-mono text-[10px] text-primary mr-1.5">{idx + 1}.</span>
                      {n?.title ?? nodeId}
                    </button>
                  </li>
                );
              })}
            </ol>
            <div className="flex flex-wrap gap-2 pt-1">
              <button
                type="button"
                onClick={handleBackStep}
                disabled={pathHistory.length <= 1}
                className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1.5 text-[11px] font-mono text-foreground hover:border-primary disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
              >
                <ArrowLeft className="w-3 h-3" aria-hidden="true" />
                <span>Previous step</span>
              </button>
              <button
                type="button"
                onClick={handleRestart}
                className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1.5 text-[11px] font-mono text-foreground hover:border-cyan cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
              >
                <RotateCcw className="w-3 h-3" aria-hidden="true" />
                <span>Restart</span>
              </button>
            </div>
          </div>

          <div className="rounded-xl border border-border bg-card p-4 space-y-2.5">
            <h3 className="text-xs font-semibold text-foreground">Observed Symptoms</h3>
            <ul className="space-y-1 text-[11px] text-muted-foreground list-disc pl-4">
              {activeScenario.symptoms.map((sym) => (
                <li key={sym}>{sym}</li>
              ))}
            </ul>
            {activeScenario.relatedScenarioIds.length > 0 && (
              <div className="pt-2 border-t border-border/60 space-y-1.5">
                <div className="text-[11px] font-semibold text-foreground">Related Scenarios</div>
                <div className="flex flex-col gap-1">
                  {activeScenario.relatedScenarioIds.map((relId) => {
                    const rel = DIAGNOSTIC_SCENARIOS.find((s) => s.id === relId);
                    if (!rel) return null;
                    return (
                      <button
                        key={relId}
                        type="button"
                        onClick={() => handleChooseScenario(relId)}
                        className="inline-flex items-center justify-between gap-1 rounded-md border border-border bg-surface px-2.5 py-1.5 text-left text-[11px] text-foreground hover:border-primary cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                      >
                        <span className="truncate">{rel.title}</span>
                        <ChevronRight className="w-3 h-3 shrink-0 text-primary" aria-hidden="true" />
                      </button>
                    );
                  })}
                </div>
              </div>
            )}
          </div>
        </aside>

        {/* Right Panel: Evidence, Source References & Cross-Stage Links */}
        <aside className="lg:col-span-6 space-y-4">
          <div className="rounded-xl border border-border bg-card p-4 space-y-3">
            <h3 className="text-xs font-semibold text-foreground">Node Evidence &amp; Inspection</h3>
            <div className="text-[11px] text-muted-foreground">
              <strong className="text-foreground">Component:</strong>{' '}
              <code>{currentNode.responsibleComponent}</code>
            </div>

            {currentNode.relevantMetrics && currentNode.relevantMetrics.length > 0 && (
              <div className="space-y-1">
                <div className="text-[11px] font-semibold text-foreground">Relevant Metrics</div>
                <div className="flex flex-wrap gap-1">
                  {currentNode.relevantMetrics.map((m) => (
                    <code key={m} className="rounded border border-border bg-background px-1.5 py-0.5 text-[10px] text-cyan">
                      {m}
                    </code>
                  ))}
                </div>
              </div>
            )}

            {currentNode.relevantDbRecords && currentNode.relevantDbRecords.length > 0 && (
              <div className="space-y-1">
                <div className="text-[11px] font-semibold text-foreground">DB &amp; Queue Records</div>
                <div className="flex flex-wrap gap-1">
                  {currentNode.relevantDbRecords.map((db) => (
                    <code key={db} className="rounded border border-border bg-background px-1.5 py-0.5 text-[10px] text-emerald-700 dark:text-emerald-300">
                      {db}
                    </code>
                  ))}
                </div>
              </div>
            )}
          </div>
        </aside>

        {/* Main Panel: Guided Player + Full-Width Interactive Decision Tree */}
        <div className="lg:col-span-12 space-y-4">
          {/* Scenario Summary Banner */}
          <div className="rounded-xl border border-border bg-card p-4 space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-sm font-bold text-foreground">{activeScenario.title}</h3>
              <span className={`rounded border px-2 py-0.5 font-mono text-[10px] ${EVIDENCE_BADGE[activeScenario.evidenceSummary.kind].cls}`}>
                {EVIDENCE_BADGE[activeScenario.evidenceSummary.kind].label}
              </span>
            </div>
            <p className="text-xs text-muted-foreground">{activeScenario.evidenceSummary.summary}</p>
            <div className="flex flex-wrap gap-1.5 text-[10px] font-mono text-muted-foreground">
              <span>{decisionCount} decision checkpoints</span>
              <span>·</span>
              <span>{terminalCount} terminal outcomes</span>
              <span>·</span>
              <span>Components: {activeScenario.affectedComponents.join(', ')}</span>
            </div>
          </div>

          {/* Active Guided Player Card */}
          {currentNode.kind === 'decision' ? (
            <section
              aria-label="Guided diagnostic question"
              className={`rounded-xl border border-primary/40 bg-card p-5 space-y-4 ${
                shouldReduceMotion ? '' : 'transition-colors duration-150'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1.5 font-mono text-[11px] text-primary uppercase">
                  <GitBranch className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>Step {pathHistory.length} of current path · {currentNode.title}</span>
                </span>
                <span className={`rounded border px-2 py-0.5 font-mono text-[10px] ${EVIDENCE_BADGE[currentNode.evidenceStatus].cls}`}>
                  {EVIDENCE_BADGE[currentNode.evidenceStatus].label}
                </span>
              </div>

              <h4 className="text-base font-semibold text-foreground">{currentNode.questionOrObservation}</h4>
              <p className="text-xs text-muted-foreground leading-relaxed">{currentNode.contextAndInstructions}</p>

              {currentNode.expectedObservation && (
                <div className="rounded-lg border border-border/80 bg-background/70 px-3 py-2 text-xs text-foreground">
                  <strong className="text-emerald-700 dark:text-emerald-300">Expected observation:</strong> {currentNode.expectedObservation}
                </div>
              )}

              <div className="space-y-2">
                <div className="text-xs font-semibold text-foreground">Select what you observe:</div>
                <div className="space-y-2">
                  {currentNode.branches.map((br) => (
                    <button
                      key={br.id}
                      type="button"
                      onClick={() => handleSelectBranch(br.id, br.nextNodeId)}
                      className="w-full rounded-xl border border-border bg-[var(--surface-card-muted)] px-4 py-3 text-left hover:border-primary hover:bg-primary/10 transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary flex items-center justify-between gap-3"
                    >
                      <div className="space-y-0.5">
                        <div className="text-xs font-semibold text-foreground">{br.label}</div>
                        {br.observationHint && (
                          <div className="text-[11px] text-muted-foreground">{br.observationHint}</div>
                        )}
                      </div>
                      <ChevronRight className="w-4 h-4 text-primary shrink-0" aria-hidden="true" />
                    </button>
                  ))}
                </div>
              </div>
            </section>
          ) : (
            <section
              aria-label="Diagnostic terminal outcome"
              className="rounded-xl border border-emerald-500/40 bg-card p-5 space-y-4"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1.5 font-mono text-[11px] text-emerald-700 dark:text-emerald-300 uppercase">
                  <CheckCircle2 className="w-4 h-4" aria-hidden="true" />
                  <span>Diagnostic Outcome · {currentNode.title}</span>
                </span>
                <span className={`rounded border px-2 py-0.5 font-mono text-[10px] ${EVIDENCE_BADGE[currentNode.outcome.evidenceStatus].cls}`}>
                  {EVIDENCE_BADGE[currentNode.outcome.evidenceStatus].label}
                </span>
              </div>

              <div className="rounded-lg border border-border bg-background/70 p-3 space-y-1">
                <div className="text-[11px] font-mono uppercase text-muted-foreground">Likely Failure Location</div>
                <div className="text-sm font-semibold text-foreground">{currentNode.outcome.likelyFailureLocation}</div>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
                <div className="rounded-lg border border-border/80 bg-background/50 p-3 space-y-1.5">
                  <div className="font-semibold text-foreground">Supporting Evidence</div>
                  <ul className="list-disc pl-4 space-y-1 text-[11px] text-muted-foreground">
                    {currentNode.outcome.supportingEvidence.map((item) => (
                      <li key={item}>{item}</li>
                    ))}
                  </ul>
                </div>
                <div className="rounded-lg border border-border/80 bg-background/50 p-3 space-y-1.5">
                  <div className="font-semibold text-foreground">Possible Causes</div>
                  <ul className="list-disc pl-4 space-y-1 text-[11px] text-muted-foreground">
                    {currentNode.outcome.possibleCauses.map((item) => (
                      <li key={item}>{item}</li>
                    ))}
                  </ul>
                </div>
              </div>

              <div className="rounded-lg border border-primary/30 bg-primary/5 p-3 space-y-1.5">
                <div className="text-xs font-semibold text-primary">Recommended Remediation</div>
                <ol className="list-decimal pl-4 space-y-1 text-xs text-foreground">
                  {currentNode.outcome.recommendedRemediation.map((step) => (
                    <li key={step}>{step}</li>
                  ))}
                </ol>
              </div>

              <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/5 p-3 space-y-1.5">
                <div className="text-xs font-semibold text-emerald-700 dark:text-emerald-300">Recovery Verification</div>
                <ul className="list-disc pl-4 space-y-1 text-xs text-foreground">
                  {currentNode.outcome.recoveryVerification.map((v) => (
                    <li key={v}>{v}</li>
                  ))}
                </ul>
              </div>

              <div className="flex flex-wrap gap-2 pt-1">
                <button
                  type="button"
                  onClick={handleBackStep}
                  disabled={pathHistory.length <= 1}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-3 py-1.5 text-xs font-mono text-foreground hover:border-primary disabled:opacity-40 cursor-pointer"
                >
                  <ArrowLeft className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>Return to previous decision</span>
                </button>
                <button
                  type="button"
                  onClick={handleRestart}
                  className="inline-flex items-center gap-1 rounded-md border border-primary/50 bg-primary/15 px-3 py-1.5 text-xs font-mono text-primary hover:bg-primary/25 cursor-pointer"
                >
                  <RotateCcw className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>Restart this diagnostic</span>
                </button>
              </div>
            </section>
          )}

          {/* Interactive Decision DAG (Explore & Engineer levels) */}
          {learningLevel !== 'understand' && (
            <Suspense
              fallback={
                <div className="rounded-xl border border-border bg-card p-6 text-center text-xs font-mono text-muted-foreground">
                  Loading Interactive Diagnostic Graph...
                </div>
              }
            >
              <DiagnosticTreeGraph
                scenario={activeScenario}
                currentNodeId={currentNode.id}
                visitedNodeIds={visitedNodeIds}
                selectedBranchEdgeIds={derivedSelectedEdgeIds}
                onSelectNode={handleGraphSelectNode}
              />
            </Suspense>
          )}
        </div>

        {/* Right Panel: Evidence, Source References & Cross-Stage Links */}
        <aside className="lg:col-span-12 space-y-4">
          <div className="rounded-xl border border-border bg-card p-4 space-y-3">
            <h3 className="text-xs font-semibold text-foreground">Node Evidence &amp; Inspection</h3>
            <div className="text-[11px] text-muted-foreground">
              <strong className="text-foreground">Component:</strong>{' '}
              <code>{currentNode.responsibleComponent}</code>
            </div>

            {currentNode.relevantMetrics && currentNode.relevantMetrics.length > 0 && (
              <div className="space-y-1">
                <div className="text-[11px] font-semibold text-foreground">Relevant Metrics</div>
                <div className="flex flex-wrap gap-1">
                  {currentNode.relevantMetrics.map((m) => (
                    <code key={m} className="rounded border border-border bg-background px-1.5 py-0.5 text-[10px] text-cyan">
                      {m}
                    </code>
                  ))}
                </div>
              </div>
            )}

            {currentNode.relevantDbRecords && currentNode.relevantDbRecords.length > 0 && (
              <div className="space-y-1">
                <div className="text-[11px] font-semibold text-foreground">Database Records</div>
                <ul className="list-disc pl-4 text-[11px] text-muted-foreground space-y-0.5">
                  {currentNode.relevantDbRecords.map((db) => (
                    <li key={db}>{db}</li>
                  ))}
                </ul>
              </div>
            )}

            {learningLevel === 'engineer' &&
              currentNode.safeDiagnosticCommands &&
              currentNode.safeDiagnosticCommands.length > 0 && (
                <div className="space-y-1">
                  <div className="inline-flex items-center gap-1 text-[11px] font-semibold text-foreground">
                    <Terminal className="w-3 h-3 text-primary" aria-hidden="true" />
                    <span>Reference Inspection Commands</span>
                  </div>
                  {currentNode.safeDiagnosticCommands.map((cmd) => (
                    <pre
                      key={cmd}
                      className="rounded-lg border border-border bg-background/90 p-2 text-[10px] font-mono text-emerald-700 dark:text-emerald-300 overflow-x-auto"
                    >
                      {cmd}
                    </pre>
                  ))}
                </div>
              )}

            <div className="space-y-1.5 pt-1 border-t border-border/60">
              <div className="text-[11px] font-semibold text-foreground">Verified Source References</div>
              <SourceRefList
                refs={
                  currentNode.sourceReferences.length > 0
                    ? currentNode.sourceReferences
                    : activeScenario.sourceReferences
                }
              />
            </div>

            {activeScenario.limitations.length > 0 && (
              <div className="rounded-lg border border-amber-500/30 bg-amber-500/5 p-2.5 space-y-1">
                <div className="inline-flex items-center gap-1 text-[11px] font-semibold text-amber-700 dark:text-amber-300">
                  <AlertOctagon className="w-3 h-3" aria-hidden="true" />
                  <span>Scope &amp; Limitations</span>
                </div>
                <ul className="list-disc pl-4 text-[11px] text-amber-800 dark:text-amber-200/90 space-y-0.5">
                  {activeScenario.limitations.map((lim) => (
                    <li key={lim}>{lim}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>

          {/* Cross-Stage References */}
          <div className="rounded-xl border border-border bg-card p-4 space-y-3">
            <h3 className="text-xs font-semibold text-foreground">Cross-Stage Architecture Links</h3>
            <CrossStageLinksBar
              links={activeScenario.crossStageReferences}
              onOpenArchitectureComponent={onOpenArchitectureComponent}
              onOpenStage={onOpenStage}
            />

            {/* Stage 9 / 10 / 11 specialized links */}
            <div className="flex flex-wrap gap-1.5 text-[11px]">
              {(activeScenario.crossStageReferences.stage9ScenarioIds ?? []).map((id) => (
                <button
                  key={`s9-${id}`}
                  type="button"
                  onClick={() => onOpenStage?.('observability', 'troubleshooting', id)}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-cyan cursor-pointer"
                >
                  <ExternalLink className="w-3 h-3 text-cyan" aria-hidden="true" />
                  <span>Stage 9: {stage9Map.get(id) ?? id}</span>
                </button>
              ))}
              {(activeScenario.crossStageReferences.stage10FindingIds ?? []).map((id) => (
                <button
                  key={`s10f-${id}`}
                  type="button"
                  onClick={() => onOpenStage?.('deployment', 'troubleshooting', id)}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-amber-400 cursor-pointer"
                >
                  <ShieldAlert className="w-3 h-3 text-amber-700 dark:text-amber-300" aria-hidden="true" />
                  <span>Stage 10: {stage10Map.get(id) ?? id}</span>
                </button>
              ))}
              {(activeScenario.crossStageReferences.adrIds ?? []).map((id) => (
                <button
                  key={`adr-${id}`}
                  type="button"
                  onClick={() => onOpenDecisions?.('adrs', id)}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-primary cursor-pointer"
                >
                  <BookOpen className="w-3 h-3 text-primary" aria-hidden="true" />
                  <span>ADR: {adrMap.get(id) ?? id}</span>
                </button>
              ))}
              {(activeScenario.crossStageReferences.glossaryIds ?? []).map((id) => (
                <button
                  key={`gl-${id}`}
                  type="button"
                  onClick={() => onOpenDecisions?.('glossary', id)}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-primary cursor-pointer"
                >
                  <Compass className="w-3 h-3 text-primary" aria-hidden="true" />
                  <span>Glossary: {glossaryMap.get(id) ?? id}</span>
                </button>
              ))}
              {(activeScenario.crossStageReferences.playbookIds ?? []).map((id) => (
                <button
                  key={`pb-${id}`}
                  type="button"
                  onClick={() => onOpenExtensions?.('playbooks', id)}
                  className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-primary cursor-pointer"
                >
                  <Wrench className="w-3 h-3 text-primary" aria-hidden="true" />
                  <span>Playbook: {playbookMap.get(id) ?? id}</span>
                </button>
              ))}
            </div>
          </div>
        </aside>
      </div>
    </div>
  );
};

export default TroubleshootingSection;

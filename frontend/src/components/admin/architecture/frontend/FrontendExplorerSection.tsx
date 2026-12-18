import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Database,
  GitBranch,
  Layers,
  Palette,
  Search,
  Shield,
  Terminal,
  Wrench,
  X,
} from 'lucide-react';
import {
  FRONTEND_DIAGRAMS,
  FRONTEND_ROUTES,
  FRONTEND_STATE_MECHANISMS,
  FRONTEND_WORKFLOW_PLAYBOOKS,
  STAGE16_FINDINGS,
  STAGE16_FRONTEND_API_MODULES,
} from '../../../../data/architecture-guide';
import type { LearningLevel } from '../../../../data/architecture-guide/types';
import { GuideSubNav, type GuideSubNavItem } from '../shared/GuideSubNav';
import type { FrontendOpenStageFn } from './FrontendSharedPrimitives';
import { FrontendBootstrapRoutingView } from './FrontendBootstrapRoutingView';
import { FrontendComponentsDesignView } from './FrontendComponentsDesignView';
import { FrontendDeliveryView } from './FrontendDeliveryView';
import { FrontendOverviewView } from './FrontendOverviewView';
import { FrontendRealtimeResilienceView } from './FrontendRealtimeResilienceView';
import { FrontendSecurityApiView } from './FrontendSecurityApiView';
import { LearningLevelFilterBar } from './FrontendSharedPrimitives';
import { FrontendStateView } from './FrontendStateView';
import { FrontendWorkflowsView } from './FrontendWorkflowsView';

export type Stage16FrontendSubSectionId =
  | 'overview'
  | 'bootstrap-routing'
  | 'security-api'
  | 'state-data'
  | 'components-design'
  | 'realtime-resilience'
  | 'testing-build'
  | 'workflows';

export const VALID_STAGE16_SUBS = new Set<Stage16FrontendSubSectionId>([
  'overview',
  'bootstrap-routing',
  'security-api',
  'state-data',
  'components-design',
  'realtime-resilience',
  'testing-build',
  'workflows',
]);

export interface FrontendExplorerSectionProps {
  activeSubSection: Stage16FrontendSubSectionId;
  selectedItemId?: string | null;
  invalidSubFallback?: boolean;
  onNavigateSubSection: (sub: Stage16FrontendSubSectionId, itemId?: string | null) => void;
  onOpenStage?: FrontendOpenStageFn;
}

interface SearchHit {
  readonly id: string;
  readonly kind: string;
  readonly title: string;
  readonly subtitle: string;
  readonly sub: Stage16FrontendSubSectionId;
}

const SUB_TABS: readonly GuideSubNavItem[] = [
  { id: 'overview', label: 'Overview', Icon: Layers },
  { id: 'bootstrap-routing', label: 'Bootstrap & Routing', count: FRONTEND_ROUTES.length, Icon: GitBranch },
  { id: 'security-api', label: 'Auth, Security & APIs', count: STAGE16_FRONTEND_API_MODULES.length, Icon: Shield },
  { id: 'state-data', label: 'State & Data Flow', count: FRONTEND_STATE_MECHANISMS.length, Icon: Database },
  { id: 'components-design', label: 'Components & Design', Icon: Palette },
  { id: 'realtime-resilience', label: 'Realtime & Resilience', count: STAGE16_FINDINGS.length, Icon: Activity },
  { id: 'testing-build', label: 'Testing, Build & Deploy', Icon: Terminal },
  { id: 'workflows', label: 'Developer Workflows', count: FRONTEND_WORKFLOW_PLAYBOOKS.length, Icon: Wrench },
];

export const FrontendExplorerSection: React.FC<FrontendExplorerSectionProps> = ({
  activeSubSection,
  selectedItemId,
  invalidSubFallback = false,
  onNavigateSubSection,
  onOpenStage,
}) => {
  const [learningLevel, setLearningLevel] = useState<LearningLevel | 'all'>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const searchInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchInputRef.current?.focus();
      } else if (e.key === 'Escape') {
        setSearchQuery((prev) => (prev ? '' : prev));
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const invalidItemFallback = useMemo(() => {
    if (!selectedItemId) return false;
    const knownIds = new Set([
      ...FRONTEND_ROUTES.map((r) => r.id),
      ...FRONTEND_WORKFLOW_PLAYBOOKS.map((w) => w.id),
      ...FRONTEND_DIAGRAMS.map((d) => d.id),
      ...STAGE16_FINDINGS.map((f) => f.id),
      ...STAGE16_FRONTEND_API_MODULES.map((m) => m.id),
      ...FRONTEND_STATE_MECHANISMS.map((s) => s.id),
    ]);
    return !knownIds.has(selectedItemId);
  }, [selectedItemId]);

  const searchResults = useMemo<SearchHit[]>(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return [];
    const hits: SearchHit[] = [];

    for (const r of FRONTEND_ROUTES) {
      if (r.path.toLowerCase().includes(q) || r.targetComponent.toLowerCase().includes(q)) {
        hits.push({ id: r.id, kind: 'Route', title: r.path, subtitle: r.targetComponent, sub: 'bootstrap-routing' });
      }
    }
    for (const m of STAGE16_FRONTEND_API_MODULES) {
      if (m.filePath.toLowerCase().includes(q) || m.exportedSurface.toLowerCase().includes(q)) {
        hits.push({ id: m.id, kind: 'API Module', title: m.filePath, subtitle: m.exportedSurface, sub: 'security-api' });
      }
    }
    for (const s of FRONTEND_STATE_MECHANISMS) {
      if (s.title.toLowerCase().includes(q) || s.owningSymbol.toLowerCase().includes(q)) {
        hits.push({ id: s.id, kind: 'State', title: s.title, subtitle: s.owningSymbol, sub: 'state-data' });
      }
    }
    for (const wf of FRONTEND_WORKFLOW_PLAYBOOKS) {
      if (wf.title.toLowerCase().includes(q) || wf.sourceFiles.some((f) => f.toLowerCase().includes(q))) {
        hits.push({ id: wf.id, kind: 'Workflow', title: wf.title, subtitle: wf.whenToUse, sub: 'workflows' });
      }
    }
    for (const f of STAGE16_FINDINGS) {
      if (f.id.toLowerCase().includes(q) || f.title.toLowerCase().includes(q)) {
        hits.push({ id: f.id, kind: 'Finding', title: `${f.id}: ${f.title}`, subtitle: f.summary, sub: 'realtime-resilience' });
      }
    }
    for (const d of FRONTEND_DIAGRAMS) {
      if (
        d.title.toLowerCase().includes(q) ||
        d.nodes.some((n) => n.label.toLowerCase().includes(q))
      ) {
        hits.push({ id: d.id, kind: 'Diagram', title: d.title, subtitle: d.questionAnswered, sub: 'overview' });
      }
    }

    return hits.slice(0, 12);
  }, [searchQuery]);

  return (
    <section
      data-testid="frontend-architecture-section"
      aria-labelledby="frontend-explorer-heading"
      className="space-y-5"
    >
      {/* Section Header + Search + Depth */}
      <div className="rounded-2xl border border-border/80 bg-card p-5 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3">
          <div className="space-y-1">
            <p className="text-[11px] font-mono uppercase tracking-wider text-primary">
              Stage 16 · Frontend Architecture &amp; Engineering Explorer
            </p>
            <h2 id="frontend-explorer-heading" className="text-xl font-bold text-foreground">
              OpenAutomate Frontend Architecture &amp; Engineering
            </h2>
            <p className="text-xs text-muted-foreground max-w-3xl leading-relaxed">
              Source-verified guide to the React 18 + TypeScript + Vite SPA, its 25 JSX route elements (20
              concrete paths, 18 page files), cookie/CSRF API client, 5-tier state model, STOMP/SSE/polling
              resilience, 5 full-width diagrams, 12 findings, and 16 developer workflows.
            </p>
          </div>

          <div className="relative w-full lg:w-80 shrink-0">
            <Search
              className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
              aria-hidden="true"
            />
            <input
              ref={searchInputRef}
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search routes, APIs, hooks, workflows..."
              aria-label="Search Frontend Architecture Explorer"
              className="w-full rounded-xl border border-border/80 bg-background/80 py-2 pl-8 pr-8 text-xs text-foreground placeholder:text-muted-foreground focus:border-primary/60 focus:outline-none focus:ring-2 focus:ring-primary/30"
            />
            {searchQuery ? (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                aria-label="Clear frontend search"
                className="absolute right-2.5 top-2 text-muted-foreground hover:text-foreground cursor-pointer"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            ) : null}
          </div>
        </div>

        <LearningLevelFilterBar activeLevel={learningLevel} onChange={setLearningLevel} />

        {searchQuery.trim().length > 0 ? (
          <div className="rounded-xl border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-2">
            <p className="text-[11px] font-mono text-muted-foreground">
              {searchResults.length} match(es) for "{searchQuery.trim()}"
            </p>
            {searchResults.length === 0 ? (
              <p className="text-xs text-muted-foreground">No matching routes, modules, workflows, or findings.</p>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
                {searchResults.map((hit) => (
                  <button
                    key={`${hit.kind}-${hit.id}`}
                    type="button"
                    onClick={() => {
                      onNavigateSubSection(hit.sub, hit.id);
                      setSearchQuery('');
                    }}
                    className="rounded-lg border border-border/70 bg-card p-2.5 text-left hover:border-cyan-400/60 cursor-pointer"
                  >
                    <span className="font-mono text-[10px] uppercase text-cyan-700 dark:text-cyan-300">{hit.kind}</span>
                    <div className="text-xs font-semibold text-foreground truncate">{hit.title}</div>
                    <div className="text-[11px] text-muted-foreground truncate">{hit.subtitle}</div>
                  </button>
                ))}
              </div>
            )}
          </div>
        ) : null}
      </div>

      {/* Secondary Subsection Navigation */}
      <GuideSubNav
        ariaLabel="Frontend Explorer Subsections"
        items={SUB_TABS}
        activeId={activeSubSection}
        onSelect={(id) => onNavigateSubSection(id as Stage16FrontendSubSectionId, null)}
      />

      {/* Safe Fallback Banners */}
      {invalidSubFallback ? (
        <div
          role="status"
          className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2"
        >
          <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>Requested frontend subsection was not found; showing Overview fallback.</span>
        </div>
      ) : null}

      {invalidItemFallback ? (
        <div
          role="status"
          className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2"
        >
          <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>Requested item "{selectedItemId}" was not found in Stage 16 metadata; showing section view.</span>
        </div>
      ) : null}

      {/* Active View */}
      {activeSubSection === 'overview' && <FrontendOverviewView onOpenStage={onOpenStage} />}
      {activeSubSection === 'bootstrap-routing' && (
        <FrontendBootstrapRoutingView selectedItemId={selectedItemId} />
      )}
      {activeSubSection === 'security-api' && <FrontendSecurityApiView onOpenStage={onOpenStage} />}
      {activeSubSection === 'state-data' && <FrontendStateView onOpenStage={onOpenStage} />}
      {activeSubSection === 'components-design' && <FrontendComponentsDesignView />}
      {activeSubSection === 'realtime-resilience' && (
        <FrontendRealtimeResilienceView onOpenStage={onOpenStage} />
      )}
      {activeSubSection === 'testing-build' && <FrontendDeliveryView onOpenStage={onOpenStage} />}
      {activeSubSection === 'workflows' && (
        <FrontendWorkflowsView selectedItemId={selectedItemId} onOpenStage={onOpenStage} />
      )}
    </section>
  );
};

export default FrontendExplorerSection;

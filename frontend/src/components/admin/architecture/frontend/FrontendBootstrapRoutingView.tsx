import React, { Suspense, useMemo, useState } from 'react';
import {
  FRONTEND_BOOTSTRAP_STEPS,
  FRONTEND_DIAGRAMS,
  FRONTEND_ROUTE_RECONCILIATION,
  FRONTEND_ROUTES,
  type FrontendRouteEntry,
} from '../../../../data/architecture-guide';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { createRetryableLazy } from '../retryableLazy';
import { SourceRefList } from '../SourceRefList';
import { EvidenceBadge } from './FrontendSharedPrimitives';

const graphLazy = createRetryableLazy(() => import('./FrontendArchitectureGraph'));
const FrontendArchitectureGraph = graphLazy.Component;

export const FrontendBootstrapRoutingView: React.FC<{ selectedItemId?: string | null }> = ({
  selectedItemId,
}) => {
  const [routeFilter, setRouteFilter] = useState<'all' | FrontendRouteEntry['routeKind']>('all');
  const [selectedRouteId, setSelectedRouteId] = useState<string>(() => {
    if (selectedItemId && FRONTEND_ROUTES.some((r) => r.id === selectedItemId)) {
      return selectedItemId;
    }
    return FRONTEND_ROUTES[0].id;
  });

  const filteredRoutes = useMemo(
    () =>
      routeFilter === 'all'
        ? FRONTEND_ROUTES
        : FRONTEND_ROUTES.filter((r) => r.routeKind === routeFilter),
    [routeFilter]
  );

  const selectedRoute = useMemo(
    () => FRONTEND_ROUTES.find((r) => r.id === selectedRouteId) ?? FRONTEND_ROUTES[0],
    [selectedRouteId]
  );

  const bootstrapDiagram = FRONTEND_DIAGRAMS[0];

  return (
    <div className="space-y-6" data-testid="frontend-bootstrap-routing-view">
      {/* Reconciled Route & Page Counts */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold text-foreground">
            Reconciled Route &amp; Page Inventory (App.tsx &amp; pages/)
          </h3>
          <span className="font-mono text-[11px] text-cyan-700 dark:text-cyan-300">
            25 JSX &lt;Route&gt; = 4 wrappers + 21 leaf (20 concrete + 1 catch-all) · 18 page files
          </span>
        </div>
        <p className="text-xs text-muted-foreground leading-relaxed">
          {FRONTEND_ROUTE_RECONCILIATION.reconciliationNote}
        </p>
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 text-center">
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-foreground">
              {FRONTEND_ROUTE_RECONCILIATION.totalRouteElementsInAppTsx}
            </div>
            <div className="text-[11px] text-muted-foreground">Total &lt;Route&gt; Elements</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-foreground">
              {FRONTEND_ROUTE_RECONCILIATION.wrapperRouteElements}
            </div>
            <div className="text-[11px] text-muted-foreground">Wrapper Routes</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-cyan-700 dark:text-cyan-300">
              {FRONTEND_ROUTE_RECONCILIATION.concreteNavigablePaths}
            </div>
            <div className="text-[11px] text-muted-foreground">Concrete Paths</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-amber-700 dark:text-amber-300">
              {FRONTEND_ROUTE_RECONCILIATION.catchAllFallbackRoutes}
            </div>
            <div className="text-[11px] text-muted-foreground">Catch-All (*)</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-emerald-700 dark:text-emerald-300">
              {FRONTEND_ROUTE_RECONCILIATION.pageComponentFilesTotal}
            </div>
            <div className="text-[11px] text-muted-foreground">Page Files (2 reused)</div>
          </div>
        </div>
      </div>

      {/* Interactive Bootstrap & Route Guard Diagram */}
      <ChunkErrorBoundary sectionLabel="Bootstrap & Route Guard Diagram" onRetry={graphLazy.reset}>
        <Suspense
          fallback={
            <div className="rounded-xl border border-border/70 bg-card p-6 text-center text-xs font-mono text-muted-foreground">
              Loading Bootstrap &amp; Route Guard Diagram...
            </div>
          }
        >
          <FrontendArchitectureGraph diagram={bootstrapDiagram} />
        </Suspense>
      </ChunkErrorBoundary>

      {/* 5-Step Bootstrap Sequence */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Application Startup Sequence ({FRONTEND_BOOTSTRAP_STEPS.length} Steps)
        </h3>
        <div className="space-y-2.5">
          {FRONTEND_BOOTSTRAP_STEPS.map((step) => (
            <div
              key={step.id}
              className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-1.5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-xs font-semibold text-foreground">
                  {step.order}. {step.title}{' '}
                  <code className="font-mono text-cyan-700 dark:text-cyan-300 ml-1">({step.symbol})</code>
                </span>
                <EvidenceBadge status={step.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground">{step.plainLanguageExplanation}</p>
              <p className="text-[11px] text-amber-800 dark:text-amber-200/90">
                <strong>Failure mode:</strong> {step.failureMode}
              </p>
              <SourceRefList refs={step.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Interactive Route Tree & Inspector */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold text-foreground">
            Interactive Route Tree ({FRONTEND_ROUTES.length} Leaf Routes)
          </h3>
          <div className="flex flex-wrap gap-1.5">
            {(['all', 'public', 'authenticated', 'admin', 'dev-admin', 'catch-all'] as const).map(
              (kind) => (
                <button
                  key={kind}
                  type="button"
                  onClick={() => setRouteFilter(kind)}
                  className={`rounded-lg border px-2.5 py-1 text-[11px] font-medium cursor-pointer ${
                    routeFilter === kind
                      ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-800 dark:text-cyan-200'
                      : 'border-border bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
                  }`}
                >
                  {kind}
                </button>
              )
            )}
          </div>
        </div>

        <div className="flex flex-wrap gap-1.5" role="listbox" aria-label="Frontend routes">
          {filteredRoutes.map((route) => {
            const active = route.id === selectedRoute.id;
            return (
              <button
                key={route.id}
                type="button"
                role="option"
                aria-selected={active}
                onClick={() => setSelectedRouteId(route.id)}
                className={`rounded-lg border px-2.5 py-1.5 font-mono text-xs cursor-pointer ${
                  active
                    ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-800 dark:text-cyan-200 font-semibold'
                    : 'border-border/80 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
                }`}
              >
                {route.path}
              </button>
            );
          })}
        </div>

        <div className="rounded-lg border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <span className="font-mono text-sm font-semibold text-cyan-700 dark:text-cyan-300">{selectedRoute.path}</span>
              <span className="ml-2 text-xs text-muted-foreground">→ {selectedRoute.targetComponent}</span>
            </div>
            <EvidenceBadge status={selectedRoute.evidenceStatus} />
          </div>
          <p className="text-xs text-muted-foreground">{selectedRoute.plainLanguagePurpose}</p>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 text-[11px]">
            <div>
              <strong className="text-foreground">Guard:</strong>{' '}
              <span className="text-muted-foreground">{selectedRoute.guardComponent}</span>
            </div>
            <div>
              <strong className="text-foreground">Role:</strong>{' '}
              <span className="text-muted-foreground">{selectedRoute.roleRequirement}</span>
            </div>
            <div>
              <strong className="text-foreground">Query Params:</strong>{' '}
              <span className="font-mono text-muted-foreground">
                {selectedRoute.urlQueryParams.length > 0 ? selectedRoute.urlQueryParams.join(', ') : 'None'}
              </span>
            </div>
          </div>
          <SourceRefList refs={selectedRoute.sourceRefs} />
        </div>
      </div>
    </div>
  );
};

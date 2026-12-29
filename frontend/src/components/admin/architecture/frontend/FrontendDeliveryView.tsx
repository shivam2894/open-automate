import React, { Suspense } from 'react';
import {
  FRONTEND_ACCESSIBILITY_ITEMS,
  FRONTEND_BUILD_DEPLOYMENT,
  FRONTEND_COMMAND_CATALOG,
  FRONTEND_DIAGRAMS,
  FRONTEND_TESTING_METRICS,
  FRONTEND_TESTING_TOPICS,
} from '../../../../data/architecture-guide';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { CrossStageLinkPills, EvidenceBadge, FindingsCalloutList, type FrontendOpenStageFn } from './FrontendSharedPrimitives';

import { createRetryableLazy } from '../retryableLazy';
import { SourceRefList } from '../SourceRefList';

const graphLazy = createRetryableLazy(() => import('./FrontendArchitectureGraph'));
const FrontendArchitectureGraph = graphLazy.Component;

export const FrontendDeliveryView: React.FC<{ onOpenStage?: FrontendOpenStageFn }> = ({ onOpenStage }) => {
  const deliveryDiagram = FRONTEND_DIAGRAMS[4];

  return (
    <div className="space-y-6" data-testid="frontend-delivery-view">
      {/* Testing Metrics (Explicitly labeled as Stage 16A Discovery Snapshot) */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold text-foreground">
            Frontend Testing Inventory (Stage 16A Discovery Snapshot)
          </h3>
          <EvidenceBadge status={FRONTEND_TESTING_METRICS.evidenceStatus} />
        </div>
        <p className="text-xs text-muted-foreground leading-relaxed">
          {FRONTEND_TESTING_METRICS.countMethodology} Subsequent stages (16B/16C) add tests on top of this
          snapshot; run <code className="font-mono text-cyan-700 dark:text-cyan-300">npm test</code> for live suite totals.
        </p>
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 text-center">
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-foreground">
              {FRONTEND_TESTING_METRICS.testFiles}
            </div>
            <div className="text-[11px] text-muted-foreground">Test Source Files</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-foreground">
              {FRONTEND_TESTING_METRICS.declaredTestCalls}
            </div>
            <div className="text-[11px] text-muted-foreground">Static Test Calls</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-emerald-700 dark:text-emerald-300">
              {FRONTEND_TESTING_METRICS.executedTestCases}
            </div>
            <div className="text-[11px] text-muted-foreground">Executed Cases</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-foreground">
              {FRONTEND_TESTING_METRICS.skippedTests}
            </div>
            <div className="text-[11px] text-muted-foreground">Skipped</div>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
            <div className="font-mono text-base font-bold text-amber-700 dark:text-amber-300">
              {FRONTEND_TESTING_METRICS.realBrowserTests}
            </div>
            <div className="text-[11px] text-muted-foreground">Real-Browser E2E</div>
          </div>
        </div>
      </div>

      {/* Testing Topics */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        {FRONTEND_TESTING_TOPICS.map((tt) => (
          <div key={tt.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2">
            <div className="flex items-center justify-between gap-2">
              <h4 className="text-xs font-semibold text-foreground">{tt.title}</h4>
              <EvidenceBadge status={tt.evidenceStatus} />
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">{tt.plainLanguageExplanation}</p>
            {tt.knownGap ? (
              <p className="text-[11px] text-amber-800 dark:text-amber-200/90">{tt.knownGap}</p>
            ) : null}
            <SourceRefList refs={tt.sourceRefs} />
          </div>
        ))}
      </div>

      {/* Build & Deployment Diagram */}
      <ChunkErrorBoundary sectionLabel="Build, Nginx & Deployment Diagram" onRetry={graphLazy.reset}>
        <Suspense
          fallback={
            <div className="rounded-xl border border-border/70 bg-card p-6 text-center text-xs font-mono text-muted-foreground">
              Loading Build &amp; Deployment Diagram...
            </div>
          }
        >
          <FrontendArchitectureGraph diagram={deliveryDiagram} />
        </Suspense>
      </ChunkErrorBoundary>

      {/* Build & Deployment Entries */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
        {FRONTEND_BUILD_DEPLOYMENT.map((bd) => (
          <div key={bd.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2">
            <div className="flex items-center justify-between gap-2">
              <h4 className="text-xs font-semibold text-foreground">{bd.title}</h4>
              <EvidenceBadge status={bd.evidenceStatus} />
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">{bd.plainLanguageExplanation}</p>
            <ul className="list-disc list-inside text-[11px] text-muted-foreground space-y-0.5">
              {bd.keyBehaviors.map((k) => (
                <li key={k}>{k}</li>
              ))}
            </ul>
            <SourceRefList refs={bd.sourceRefs} />
          </div>
        ))}
      </div>

      {/* Accessibility & Responsive */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Accessibility &amp; Responsive Engineering ({FRONTEND_ACCESSIBILITY_ITEMS.length})
        </h3>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {FRONTEND_ACCESSIBILITY_ITEMS.map((acc) => (
            <div key={acc.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <h4 className="text-xs font-semibold text-foreground">{acc.title}</h4>
                <EvidenceBadge status={acc.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground">{acc.verifiedState}</p>
              <p className="text-[11px] text-amber-800 dark:text-amber-200/90">{acc.limitationOrBoundary}</p>
              {acc.sourceRefs.length > 0 ? <SourceRefList refs={acc.sourceRefs} /> : null}
            </div>
          ))}
        </div>
      </div>

      {/* Verified Commands */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Reconciled Frontend Commands ({FRONTEND_COMMAND_CATALOG.length})
        </h3>
        <div className="space-y-2">
          {FRONTEND_COMMAND_CATALOG.map((cmd) => (
            <div
              key={cmd.id}
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border/70 bg-[var(--surface-card-muted)] px-3 py-2 text-xs"
            >
              <div className="space-y-0.5">
                <code className="font-mono text-cyan-700 dark:text-cyan-300">{cmd.command}</code>
                <p className="text-[11px] text-muted-foreground">{cmd.purpose}</p>
              </div>
              <div className="flex items-center gap-2">
                <span className="rounded-full border border-border px-2 py-0.5 font-mono text-[10px] text-muted-foreground">
                  {cmd.category}
                </span>
                <EvidenceBadge status={cmd.evidenceStatus} />
              </div>
            </div>
          ))}
        </div>
      </div>

      <FindingsCalloutList findingIds={['F16A-05', 'F16A-06', 'F16A-07', 'F16A-08', 'F16A-09', 'F16A-10']} />
      <CrossStageLinkPills
        entityIds={['test-topic-vitest-jsdom', 'build-ts-config', 'deploy-nginx-routing', 'build-env-vars']}
        onOpenStage={onOpenStage}
      />
    </div>
  );
};

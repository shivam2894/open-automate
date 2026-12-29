import React, { Suspense, useState } from 'react';
import {
  FRONTEND_DIAGRAMS,
  FRONTEND_ERROR_HANDLING,
  FRONTEND_REALTIME_CHANNELS,
  STAGE16_FINDINGS,
} from '../../../../data/architecture-guide';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { CrossStageLinkPills, EvidenceBadge, FindingsCalloutList, type FrontendOpenStageFn } from './FrontendSharedPrimitives';

import { createRetryableLazy } from '../retryableLazy';
import { SourceRefList } from '../SourceRefList';

const graphLazy = createRetryableLazy(() => import('./FrontendArchitectureGraph'));
const FrontendArchitectureGraph = graphLazy.Component;

export const FrontendRealtimeResilienceView: React.FC<{ onOpenStage?: FrontendOpenStageFn }> = ({
  onOpenStage,
}) => {
  const [severityFilter, setSeverityFilter] = useState<'all' | 'medium' | 'low'>('all');
  const realtimeDiagram = FRONTEND_DIAGRAMS[2];

  const filteredFindingIds = STAGE16_FINDINGS.filter(
    (f) => severityFilter === 'all' || f.severity === severityFilter
  ).map((f) => f.id);

  return (
    <div className="space-y-6" data-testid="frontend-realtime-resilience-view">
      {/* Execution Stream Diagram */}
      <ChunkErrorBoundary sectionLabel="Hybrid Realtime Execution Stream" onRetry={graphLazy.reset}>
        <Suspense
          fallback={
            <div className="rounded-xl border border-border/70 bg-card p-6 text-center text-xs font-mono text-muted-foreground">
              Loading Realtime Execution Stream Diagram...
            </div>
          }
        >
          <FrontendArchitectureGraph diagram={realtimeDiagram} />
        </Suspense>
      </ChunkErrorBoundary>

      {/* Realtime Channels */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Browser Realtime Channels vs Backend RabbitMQ ({FRONTEND_REALTIME_CHANNELS.length})
        </h3>
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {FRONTEND_REALTIME_CHANNELS.map((ch) => (
            <div key={ch.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <span className="rounded-full border border-border px-2 py-0.5 font-mono text-[10px] text-cyan-700 dark:text-cyan-300">
                    {ch.transport}
                  </span>
                  <h4 className="text-sm font-semibold text-foreground mt-1">{ch.title}</h4>
                </div>
                <EvidenceBadge status={ch.evidenceStatus} />
              </div>
              <p className="font-mono text-[11px] text-cyan-800 dark:text-cyan-200">{ch.endpointOrChannel}</p>
              <p className="text-xs text-muted-foreground leading-relaxed">
                <strong className="text-foreground">Resilience &amp; Limits:</strong> {ch.resilienceAndLimits}
              </p>
              <p className="text-xs text-muted-foreground">
                <strong className="text-foreground">Cleanup:</strong> {ch.cleanupOnUnmount}
              </p>
              <p className="text-[11px] text-emerald-800 dark:text-emerald-200/90 rounded-lg border border-emerald-500/25 bg-emerald-500/10 px-2.5 py-1.5">
                <strong>RabbitMQ Boundary:</strong> {ch.backendRabbitMqDistinction}
              </p>
              <SourceRefList refs={ch.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Error Handling & Resilience */}
      <div className="space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Error Boundaries, Normalization &amp; Cancellation ({FRONTEND_ERROR_HANDLING.length})
        </h3>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {FRONTEND_ERROR_HANDLING.map((eh) => (
            <div key={eh.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h4 className="text-xs font-semibold text-foreground">{eh.title}</h4>
                <EvidenceBadge status={eh.evidenceStatus} />
              </div>
              <p className="text-xs text-muted-foreground">{eh.currentBehavior}</p>
              <p className="text-[11px] text-amber-800 dark:text-amber-200/90">
                <strong>Tradeoff / Gap:</strong> {eh.gapOrTradeoff}
              </p>
              <SourceRefList refs={eh.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* All 12 Stage 16A Findings */}
      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold text-foreground">
            Complete Stage 16A Findings Ledger ({STAGE16_FINDINGS.length})
          </h3>
          <div className="flex items-center gap-1.5">
            {(['all', 'medium', 'low'] as const).map((sev) => (
              <button
                key={sev}
                type="button"
                onClick={() => setSeverityFilter(sev)}
                className={`rounded-lg border px-2.5 py-1 text-[11px] font-medium cursor-pointer ${
                  severityFilter === sev
                    ? 'border-amber-400/60 bg-amber-500/15 text-amber-800 dark:text-amber-200'
                    : 'border-border bg-card text-muted-foreground hover:text-foreground'
                }`}
              >
                {sev === 'all' ? 'All Severities' : sev}
              </button>
            ))}
          </div>
        </div>
        <FindingsCalloutList
          findingIds={filteredFindingIds}
          title="Stage 16A Frontend Findings (F16A-01 through F16A-12)"
        />
      </div>

      <CrossStageLinkPills
        entityIds={['rt-fe-stomp-ws', 'rt-fe-sse-logs']}
        onOpenStage={onOpenStage}
      />
    </div>
  );
};

import React, { Suspense } from 'react';
import {
  FRONTEND_DIAGRAMS,
  FRONTEND_STATE_MECHANISMS,
} from '../../../../data/architecture-guide';
import { ChunkErrorBoundary } from '../ChunkErrorBoundary';
import { CrossStageLinkPills, EvidenceBadge, type FrontendOpenStageFn } from './FrontendSharedPrimitives';

import { createRetryableLazy } from '../retryableLazy';
import { SourceRefList } from '../SourceRefList';

const graphLazy = createRetryableLazy(() => import('./FrontendArchitectureGraph'));
const FrontendArchitectureGraph = graphLazy.Component;

export const FrontendStateView: React.FC<{ onOpenStage?: FrontendOpenStageFn }> = ({ onOpenStage }) => {
  const stateDiagram = FRONTEND_DIAGRAMS[3];

  return (
    <div className="space-y-6" data-testid="frontend-state-view">
      {/* Where Should State Live? */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Hybrid 5-Tier State Model (No Redux, Zustand, or React Query)
        </h3>
        <p className="text-xs text-muted-foreground leading-relaxed">
          OpenAutomate intentionally avoids global external store libraries. Instead, state lives at the
          narrowest scope that matches its lifetime: React Context for session/shell presence, domain hooks for
          streaming and Chrome extension IPC, URL query params for shareable navigation, Web Storage for user
          preferences, and local <code className="font-mono text-cyan-700 dark:text-cyan-300">useState</code> for page data.
        </p>
      </div>

      <ChunkErrorBoundary sectionLabel="State Ownership Diagram" onRetry={graphLazy.reset}>
        <Suspense
          fallback={
            <div className="rounded-xl border border-border/70 bg-card p-6 text-center text-xs font-mono text-muted-foreground">
              Loading State Ownership Diagram...
            </div>
          }
        >
          <FrontendArchitectureGraph diagram={stateDiagram} />
        </Suspense>
      </ChunkErrorBoundary>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {FRONTEND_STATE_MECHANISMS.map((st) => (
          <div key={st.id} className="rounded-xl border border-border/80 bg-card p-4 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <span className="rounded-full border border-border px-2 py-0.5 font-mono text-[10px] text-cyan-700 dark:text-cyan-300">
                  {st.category}
                </span>
                <h4 className="text-sm font-semibold text-foreground mt-1">{st.title}</h4>
              </div>
              <EvidenceBadge status={st.evidenceStatus} />
            </div>
            <p className="text-xs text-muted-foreground leading-relaxed">{st.purpose}</p>
            <div className="text-[11px] space-y-1 rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-2.5">
              <div>
                <strong className="text-foreground">Owner:</strong>{' '}
                <span className="font-mono text-cyan-800 dark:text-cyan-200">{st.owningSymbol}</span>
              </div>
              <div>
                <strong className="text-foreground">Consumers:</strong>{' '}
                <span className="text-muted-foreground">{st.consumers.join(', ')}</span>
              </div>
              <div>
                <strong className="text-foreground">Persistence:</strong>{' '}
                <span className="text-muted-foreground">{st.persistenceBehavior}</span>
              </div>
              {st.storageKeys && st.storageKeys.length > 0 ? (
                <div>
                  <strong className="text-foreground">Keys:</strong>{' '}
                  <span className="font-mono text-amber-800 dark:text-amber-200">{st.storageKeys.join(', ')}</span>
                </div>
              ) : null}
            </div>
            <SourceRefList refs={st.sourceRefs} />
          </div>
        ))}
      </div>

      <CrossStageLinkPills entityIds={['state-auth-context']} onOpenStage={onOpenStage} />
    </div>
  );
};

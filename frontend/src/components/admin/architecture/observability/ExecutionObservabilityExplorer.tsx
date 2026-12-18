import React from 'react';
import type {
  ExecutionObservabilityStage,
  Stage9SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ExecutionObservabilityExplorerProps {
  stages: readonly ExecutionObservabilityStage[];
  onNavigateSub: (sub: Stage9SubSectionId, itemId?: string | null) => void;
  onOpenStage?: (tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config', sub?: string, itemId?: string) => void;
}

export const ExecutionObservabilityExplorer: React.FC<ExecutionObservabilityExplorerProps> = ({
  stages,
  onNavigateSub,
  onOpenStage,
}) => {
  return (
    <div className="space-y-4" data-testid="stage9-execution-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-3 text-xs text-foreground/85 flex flex-wrap items-center justify-between gap-2">
        <span>
          <strong>Dispatch Architecture Distinction:</strong> Grid worker assignments use
          PostgreSQL <code>execution_dispatch_queue</code> with{' '}
          <code>FOR UPDATE SKIP LOCKED</code> polling — <strong>NOT</strong> RabbitMQ. Progress &amp;
          artifacts travel over HTTPS; live UI updates use Redis State Pub/Sub → STOMP.
        </span>
        {onOpenStage && (
          <button
            type="button"
            onClick={() => onOpenStage('engine', 'architecture')}
            className="text-xs text-sky-400 hover:underline"
          >
            Open Execution Engine (Stage 5) →
          </button>
        )}
      </div>

      <div className="space-y-3">
        {stages.map((st) => (
          <div key={st.id} className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold text-foreground">
                Stage {st.order}: {st.stageName}
              </h2>
              <div className="flex gap-1.5">
                {st.dashboardIds.map((dId) => (
                  <button
                    key={dId}
                    type="button"
                    onClick={() => onNavigateSub('dashboards', dId)}
                    className="rounded bg-surface-raised px-2 py-0.5 text-[10px] text-sky-700 dark:text-sky-300 hover:bg-surface-raised"
                  >
                    {dId}
                  </button>
                ))}
              </div>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-3 text-xs">
              <div className="rounded-lg border border-border bg-surface/80 p-3 space-y-1">
                <div className="font-semibold text-emerald-700 dark:text-emerald-300">Local Execution Path</div>
                <div className="text-foreground/85"><strong>Component:</strong> {st.localPath.component}</div>
                <div className="text-foreground/85"><strong>Metrics:</strong> {st.localPath.metrics.join(', ') || 'None'}</div>
                <div className="text-foreground/85"><strong>Logs:</strong> {st.localPath.logs}</div>
                <div className="text-foreground/85"><strong>Traces:</strong> {st.localPath.traceCoverage}</div>
                <div className="text-muted-foreground"><strong>Coordination:</strong> {st.localPath.dbOrMessaging}</div>
              </div>

              <div className="rounded-lg border border-border bg-surface/80 p-3 space-y-1">
                <div className="font-semibold text-sky-700 dark:text-sky-300">Grid Execution Path</div>
                <div className="text-foreground/85"><strong>Component:</strong> {st.gridPath.component}</div>
                <div className="text-foreground/85"><strong>Metrics:</strong> {st.gridPath.metrics.join(', ') || 'None'}</div>
                <div className="text-foreground/85"><strong>Logs:</strong> {st.gridPath.logs}</div>
                <div className="text-foreground/85"><strong>Traces:</strong> {st.gridPath.traceCoverage}</div>
                <div className="text-muted-foreground"><strong>Coordination:</strong> {st.gridPath.dbOrMessaging}</div>
              </div>
            </div>

            <SourceRefList refs={st.sourceFiles} />
          </div>
        ))}
      </div>
    </div>
  );
};

import React from 'react';
import type { HealthCheckDefinition } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface HealthReadinessExplorerProps {
  checks: readonly HealthCheckDefinition[];
  onOpenStage?: (tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config', sub?: string, itemId?: string) => void;
}

export const HealthReadinessExplorer: React.FC<HealthReadinessExplorerProps> = ({
  checks,
  onOpenStage,
}) => {
  return (
    <div className="space-y-4" data-testid="stage9-health-explorer">
      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-3 text-xs text-slate-300 space-y-1">
        <div>
          <strong>Key Health Semantics:</strong> Control Plane has{' '}
          <strong>zero custom HealthIndicator beans</strong> and relies on Spring Boot
          auto-configured DB, Redis, RabbitMQ, diskSpace, livenessState, and readinessState checks.
        </div>
        <div className="text-slate-400">
          Process running ≠ Application ready · Container healthy ≠ Workers available · Worker
          registered ≠ Execution guaranteed to complete.
        </div>
      </div>

      <div className="space-y-3">
        {checks.map((hc) => (
          <div key={hc.id} className="rounded-xl border border-slate-800 bg-slate-900/60 p-4 space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <span className="rounded bg-sky-500/20 px-2 py-0.5 text-[10px] font-mono text-sky-300">
                  {hc.layer} · {hc.probeKind}
                </span>
                <h2 className="text-sm font-semibold text-slate-100">{hc.name}</h2>
              </div>
              <span className="rounded bg-slate-800 px-2 py-0.5 text-[10px] font-mono text-emerald-300">
                {hc.evidenceStatus}
              </span>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs text-slate-300">
              <div><strong>Tests:</strong> {hc.testsWhat}</div>
              <div><strong>Passing Means:</strong> {hc.passingMeans}</div>
              <div><strong>Does NOT Prove:</strong> {hc.doesNotProve}</div>
              <div><strong>On Failure:</strong> {hc.failureBehavior}</div>
            </div>
            <div className="text-[11px] text-slate-400">
              Consumed by: {hc.consumedBy.join(' · ')}
            </div>
            {hc.layer === 'worker' && onOpenStage && (
              <button
                type="button"
                onClick={() => onOpenStage('config', 'inventory', 'cfg-worker-heartbeat-interval')}
                className="text-xs text-sky-400 hover:underline"
              >
                Inspect Worker Heartbeat Configuration →
              </button>
            )}
            <SourceRefList refs={hc.sourceFiles} />
          </div>
        ))}
      </div>
    </div>
  );
};

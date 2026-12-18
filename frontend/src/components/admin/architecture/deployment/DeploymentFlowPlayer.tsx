import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  Info,
  RotateCcw,
  Server,
  ShieldAlert,
} from 'lucide-react';
import {
  DEPLOYMENT_FLOWS,
  DEPLOYMENT_SERVICES,
  type DeploymentFlow,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DeploymentFlowPlayerProps {
  categories: ReadonlyArray<DeploymentFlow['category']>;
  selectedFlowId?: string | null;
  onSelectFlow?: (flowId: string) => void;
  onOpenService?: (serviceId: string) => void;
  title: string;
  subtitle: string;
  rollbackNotice?: boolean;
}

export const DeploymentFlowPlayer: React.FC<DeploymentFlowPlayerProps> = ({
  categories,
  selectedFlowId,
  onSelectFlow,
  onOpenService,
  title,
  subtitle,
  rollbackNotice = false,
}) => {
  const flows = useMemo(
    () => DEPLOYMENT_FLOWS.filter((f) => categories.includes(f.category)),
    [categories]
  );

  const [internalFlowId, setInternalFlowId] = useState<string>(flows[0]?.id ?? '');
  const activeFlow =
    flows.find((f) => f.id === selectedFlowId) ??
    flows.find((f) => f.id === internalFlowId) ??
    flows[0];

  const [stepIndex, setStepIndex] = useState(0);
  const clampedStepIndex = activeFlow
    ? Math.min(stepIndex, Math.max(0, activeFlow.steps.length - 1))
    : 0;
  const activeStep = activeFlow?.steps[clampedStepIndex];

  const selectFlow = (flowId: string) => {
    setInternalFlowId(flowId);
    setStepIndex(0);
    onSelectFlow?.(flowId);
  };

  if (!activeFlow || !activeStep) {
    return (
      <div className="rounded-xl border border-border/70 bg-surface/60 p-6 text-xs text-muted-foreground">
        No deployment flows found for the requested categories.
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 className="text-sm font-semibold text-foreground">{title}</h3>
            <p className="text-xs text-muted-foreground mt-0.5">{subtitle}</p>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full border border-amber-500/40 bg-amber-500/10 px-2.5 py-0.5 text-[11px] font-mono text-amber-700 dark:text-amber-300">
            <Info className="w-3 h-3" aria-hidden="true" />
            <span>
              {activeFlow.runtimeVerified
                ? 'Runtime Verified'
                : 'Documented Sequence (Runtime Unverified)'}
            </span>
          </span>
        </div>

        <div className="flex flex-wrap gap-2" role="tablist" aria-label={title}>
          {flows.map((flow) => {
            const isSelected = flow.id === activeFlow.id;
            return (
              <button
                key={flow.id}
                type="button"
                role="tab"
                aria-selected={isSelected}
                onClick={() => selectFlow(flow.id)}
                className={`rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  isSelected
                    ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                    : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
                }`}
              >
                {flow.name}
              </button>
            );
          })}
        </div>

        <p className="text-xs text-muted-foreground leading-relaxed">{activeFlow.description}</p>
      </div>

      {rollbackNotice && (
        <div
          role="note"
          className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-4 py-3 text-xs text-rose-800 dark:text-rose-200 flex items-start gap-2.5"
        >
          <ShieldAlert className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" aria-hidden="true" />
          <div>
            <span className="font-semibold text-rose-700 dark:text-rose-300">Database Rollback Limitation (F10A-03):</span>{' '}
            <code className="font-mono text-rose-100">orchestrate_deploy.sh execute_rollback</code> reverts
            application containers, Nginx configs, and frontend symlinks, but{' '}
            <strong>does NOT automatically reverse Flyway database migrations</strong>. Schema rollbacks
            require backward-compatible expand/contract migrations or pre-deploy database backups.
          </div>
        </div>
      )}

      <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-1.5">
            {activeFlow.steps.map((step, idx) => {
              const isCurrent = idx === clampedStepIndex;
              return (
                <button
                  key={step.id}
                  type="button"
                  onClick={() => setStepIndex(idx)}
                  aria-current={isCurrent ? 'step' : undefined}
                  className={`rounded-lg border px-2.5 py-1 text-xs font-mono transition-colors cursor-pointer ${
                    isCurrent
                      ? 'border-primary bg-primary/20 text-primary font-semibold'
                      : 'border-border/70 bg-surface text-muted-foreground hover:text-foreground'
                  }`}
                >
                  Step {step.order}
                </button>
              );
            })}
          </div>

          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => setStepIndex(0)}
              disabled={clampedStepIndex === 0}
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-xs text-muted-foreground hover:text-foreground disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
              aria-label="Reset to first step"
            >
              <RotateCcw className="w-3 h-3" aria-hidden="true" />
              <span>Start</span>
            </button>
            <button
              type="button"
              onClick={() => setStepIndex((i) => Math.max(0, i - 1))}
              disabled={clampedStepIndex === 0}
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-xs text-muted-foreground hover:text-foreground disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
              aria-label="Previous step"
            >
              <ChevronLeft className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Previous</span>
            </button>
            <button
              type="button"
              onClick={() =>
                setStepIndex((i) => Math.min(activeFlow.steps.length - 1, i + 1))
              }
              disabled={clampedStepIndex >= activeFlow.steps.length - 1}
              className="inline-flex items-center gap-1 rounded-lg border border-primary/50 bg-primary/15 px-2.5 py-1 text-xs font-medium text-primary hover:bg-primary/20 disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
              aria-label="Next step"
            >
              <span>Next</span>
              <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>

        <div className="rounded-xl border border-primary/40 bg-surface/70 p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h4 className="text-sm font-semibold text-foreground">
              Step {activeStep.order} of {activeFlow.steps.length}: {activeStep.title}
            </h4>
            <span className="rounded-md border border-border bg-card px-2 py-0.5 text-[11px] font-mono text-cyan">
              {activeStep.responsibleComponent}
            </span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
            <div className="rounded-lg border border-border/70 bg-card/70 p-3">
              <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
                Input
              </div>
              <div className="mt-1 text-foreground font-mono">{activeStep.input}</div>
            </div>
            <div className="rounded-lg border border-border/70 bg-card/70 p-3">
              <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
                Output
              </div>
              <div className="mt-1 text-emerald-700 dark:text-emerald-300 font-mono">{activeStep.output}</div>
            </div>
            <div className="rounded-lg border border-amber-500/30 bg-amber-500/[0.06] p-3">
              <div className="flex items-center gap-1.5 text-[10px] font-mono uppercase tracking-wider text-amber-700 dark:text-amber-300">
                <AlertTriangle className="w-3 h-3" aria-hidden="true" />
                <span>Failure Condition</span>
              </div>
              <div className="mt-1 text-foreground">{activeStep.failureCondition}</div>
            </div>
            <div className="rounded-lg border border-cyan/30 bg-cyan/[0.06] p-3">
              <div className="flex items-center gap-1.5 text-[10px] font-mono uppercase tracking-wider text-cyan">
                <ArrowRight className="w-3 h-3" aria-hidden="true" />
                <span>Recovery Action</span>
              </div>
              <div className="mt-1 text-foreground">{activeStep.recoveryAction}</div>
            </div>
          </div>

          <SourceRefList refs={activeStep.sourceFiles} />
        </div>

        <div className="flex flex-wrap items-center gap-2 pt-1">
          <span className="text-[11px] font-mono text-muted-foreground">Related Services:</span>
          {activeFlow.relatedServiceIds.map((svcId) => {
            const svc = DEPLOYMENT_SERVICES.find((s) => s.id === svcId);
            return (
              <button
                key={svcId}
                type="button"
                onClick={() => onOpenService?.(svcId)}
                className="inline-flex items-center gap-1 rounded-md border border-border/70 bg-surface px-2 py-0.5 text-[11px] font-mono text-cyan hover:border-cyan/60 cursor-pointer"
              >
                <Server className="w-3 h-3" aria-hidden="true" />
                <span>{svc ? svc.serviceName : svcId}</span>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
};

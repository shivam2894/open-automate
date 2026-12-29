import React, { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, ChevronLeft, ChevronRight, Stethoscope } from 'lucide-react';
import { PERFORMANCE_FAILURE_SCENARIOS } from '../../../../data/architecture-guide/performance';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  PerformanceCrossStageLinks,
  PerformanceSourceReferences,
  PerformanceVerificationBadge,
} from './PerformanceSharedPrimitives';

interface PerformanceTroubleshootingExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (scenarioId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenTroubleshooting?: (scenarioId: string) => void;
  onOpenApis?: (sub: string, itemId?: string) => void;
  onOpenTesting?: (sub: string, itemId?: string) => void;
}

export const PerformanceTroubleshootingExplorer: React.FC<
  PerformanceTroubleshootingExplorerProps
> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenTroubleshooting,
  onOpenApis,
  onOpenTesting,
}) => {
  const activeScenario = useMemo(() => {
    if (selectedItemId) {
      const found = PERFORMANCE_FAILURE_SCENARIOS.find((s) => s.id === selectedItemId);
      if (found) return found;
    }
    return PERFORMANCE_FAILURE_SCENARIOS[0];
  }, [selectedItemId]);

  const [stepIdx, setStepIdx] = useState(0);

  useEffect(() => {
    setStepIdx(0);
  }, [activeScenario.id]);

  const totalSteps = activeScenario.diagnosticSteps.length;
  const safeStepIdx = Math.min(stepIdx, Math.max(0, totalSteps - 1));

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-cyan/30 bg-cyan/5 p-3 text-xs text-muted-foreground">
        <strong className="text-foreground">Static Diagnostic Guide:</strong> Selecting a failure
        scenario walks through documented symptoms, metrics, and recovery steps without probing
        live infrastructure.
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="space-y-2 lg:col-span-5"
          role="list"
          aria-label="Performance Failure Scenarios"
        >
          {PERFORMANCE_FAILURE_SCENARIOS.map((sc) => {
            const selected = activeScenario.id === sc.id;
            return (
              <button
                key={sc.id}
                type="button"
                role="listitem"
                aria-current={selected ? 'true' : undefined}
                onClick={() => onSelectItem?.(sc.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                  selected
                    ? 'border-emerald/55 bg-emerald/10'
                    : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="flex items-center gap-1.5 text-xs font-semibold text-foreground">
                    <Stethoscope className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
                    <span>{sc.title}</span>
                  </span>
                </div>
                <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                  <PerformanceVerificationBadge status={sc.verificationStatus} />
                  {sc.relatedAlertNames.slice(0, 2).map((a) => (
                    <span
                      key={a}
                      className="rounded bg-amber-500/15 px-1.5 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300"
                    >
                      {a}
                    </span>
                  ))}
                </div>
              </button>
            );
          })}
        </div>

        <aside
          aria-label="Performance Troubleshooting Detail"
          className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
        >
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div>
              <div className="font-mono text-[10px] text-cyan">{activeScenario.id}</div>
              <h3 className="mt-0.5 text-base font-bold text-foreground">
                {activeScenario.title}
              </h3>
            </div>
            <PerformanceVerificationBadge status={activeScenario.verificationStatus} />
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase text-amber-700 dark:text-amber-300">Symptoms</div>
              <ul className="mt-1.5 space-y-1 text-foreground">
                {activeScenario.symptoms.map((sym) => (
                  <li key={sym}>• {sym}</li>
                ))}
              </ul>
            </div>
            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase text-cyan">
                Relevant Metrics &amp; Alerts
              </div>
              <div className="mt-1.5 flex flex-wrap gap-1">
                {activeScenario.relevantMetrics.map((m) => (
                  <code
                    key={m}
                    className="rounded bg-muted/50 px-1.5 py-0.5 font-mono text-[10px] text-emerald"
                  >
                    {m}
                  </code>
                ))}
                {activeScenario.relatedAlertNames.map((a) => (
                  <code
                    key={a}
                    className="rounded bg-amber-500/15 px-1.5 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300"
                  >
                    {a}
                  </code>
                ))}
              </div>
            </div>
          </div>

          {/* Guided Diagnostic Stepper */}
          <div className="space-y-2 rounded-xl border border-emerald/30 bg-emerald/5 p-3.5 text-xs">
            <div className="flex items-center justify-between gap-2">
              <span className="font-mono text-[10px] uppercase tracking-wider text-emerald">
                Guided Diagnostic Step {safeStepIdx + 1} of {totalSteps}
              </span>
              <div className="flex gap-1.5">
                <button
                  type="button"
                  disabled={safeStepIdx === 0}
                  onClick={() => setStepIdx((i) => Math.max(0, i - 1))}
                  className="inline-flex items-center gap-1 rounded border border-border bg-surface-elevated px-2 py-1 font-mono text-[10px] text-foreground disabled:opacity-40"
                >
                  <ChevronLeft className="h-3 w-3" aria-hidden="true" />
                  <span>Previous</span>
                </button>
                <button
                  type="button"
                  disabled={safeStepIdx >= totalSteps - 1}
                  onClick={() => setStepIdx((i) => Math.min(totalSteps - 1, i + 1))}
                  className="inline-flex items-center gap-1 rounded border border-border bg-surface-elevated px-2 py-1 font-mono text-[10px] text-foreground disabled:opacity-40"
                >
                  <span>Next</span>
                  <ChevronRight className="h-3 w-3" aria-hidden="true" />
                </button>
              </div>
            </div>
            <p className="text-sm font-medium text-foreground">
              {activeScenario.diagnosticSteps[safeStepIdx]}
            </p>
          </div>

          <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
            <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-emerald">
              <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Recovery Guidance</span>
            </div>
            <ul className="mt-1.5 space-y-1 text-foreground">
              {activeScenario.recoveryGuidance.map((rec) => (
                <li key={rec}>• {rec}</li>
              ))}
            </ul>
          </div>

          <PerformanceCrossStageLinks
            links={activeScenario.crossStageLinks}
            onOpenStage={onOpenStage}
            onOpenTroubleshooting={onOpenTroubleshooting}
            onOpenApis={onOpenApis}
            onOpenTesting={onOpenTesting}
          />
          <PerformanceSourceReferences refs={activeScenario.sourceRefs} />
        </aside>
      </div>
    </div>
  );
};

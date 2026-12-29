import React, { useState } from 'react';
import { ChevronRight, GitBranch, Repeat, RotateCcw } from 'lucide-react';
import {
  CONTROL_FLOW_FEATURES,
  type LearningLevel,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ControlFlowExplorerProps {
  learningLevel: LearningLevel;
}

const BOUNDED_ITEMS = ['Item A', 'Item B', 'Item C'] as const;

export const ControlFlowExplorer: React.FC<ControlFlowExplorerProps> = ({
  learningLevel,
}) => {
  // Deterministic Conditional Simulator state
  const [loginSuccessful, setLoginSuccessful] = useState<boolean>(true);
  const [condStep, setCondStep] = useState<number>(0);

  // Deterministic Loop Simulator state
  const [loopIdx, setLoopIdx] = useState<number>(0);

  const condSteps = [
    { label: 'Start', detail: 'Enter ConditionalNodeExecutor.execute()' },
    { label: 'Read Variable', detail: `loginSuccessful = ${String(loginSuccessful)}` },
    { label: 'Evaluate Condition', detail: `loginSuccessful == true -> ${String(loginSuccessful)}` },
    {
      label: loginSuccessful ? 'TRUE Branch: Navigate to Dashboard' : 'FALSE Branch: Capture Login Error',
      detail: loginSuccessful
        ? 'Executes true branch; elseNodes emitted as SKIPPED (BRANCH_NOT_TAKEN).'
        : 'Executes elseNodes; true branch emitted as SKIPPED (BRANCH_NOT_TAKEN).',
    },
    { label: 'Continue Execution', detail: 'Local variable scope popped; sequence continues.' },
  ];

  return (
    <div className="space-y-6">
      {/* Capability Inventory */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <div>
          <h3 className="text-base font-semibold text-foreground">
            Control Flow, Nested Components & Data-Driven Capability Inventory
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            {learningLevel === 'understand'
              ? 'OpenAutomate supports if/else conditionals, 4 loop modes, break/continue, try/catch/finally, retry blocks, reusable components, and dataset row iterations.'
              : 'Every capability below is classified directly from execution-core and DataProviderExecutionOrchestrator source code.'}
          </p>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {CONTROL_FLOW_FEATURES.map((cf) => (
            <div
              key={cf.id}
              className="rounded-xl border border-border/70 bg-background/60 p-3.5 space-y-2 text-xs"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-foreground">{cf.name}</span>
                <span
                  className={`rounded px-2 py-0.5 text-[10px] font-mono ${
                    cf.capabilityStatus === 'IMPLEMENTED_AND_VERIFIED'
                      ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/40'
                      : 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/40'
                  }`}
                >
                  {cf.capabilityStatus}
                </span>
              </div>
              <div className="font-mono text-[11px] text-sky-700 dark:text-sky-300">{cf.nodeTypeOrOrchestrator}</div>
              <p className="text-foreground/90">{cf.executionMechanism}</p>
              <div className="text-[11px] text-muted-foreground">
                Limits: {cf.knownLimitations}
              </div>
              <SourceRefList refs={cf.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Deterministic Simulators (Static Local State Only) */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {/* Conditional Simulator */}
        <div
          className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3"
          role="region"
          aria-label="Interactive conditional execution simulator"
        >
          <div className="flex items-center justify-between gap-2">
            <h4 className="text-sm font-semibold text-foreground flex items-center gap-1.5">
              <GitBranch className="w-4 h-4 text-sky-400" aria-hidden="true" />
              Conditional Execution Simulator (Illustrative)
            </h4>
            <button
              type="button"
              onClick={() => setCondStep(0)}
              aria-label="Restart conditional simulator"
              className="inline-flex items-center gap-1 rounded border border-border/70 bg-background/70 px-2 py-1 text-[11px] cursor-pointer"
            >
              <RotateCcw className="w-3 h-3" aria-hidden="true" />
              Restart
            </button>
          </div>

          <div className="flex items-center gap-2 text-xs">
            <span className="text-muted-foreground">Input variable <code className="font-mono">loginSuccessful</code>:</span>
            <button
              type="button"
              onClick={() => {
                setLoginSuccessful((v) => !v);
                setCondStep(0);
              }}
              aria-pressed={loginSuccessful}
              className="rounded border border-primary/50 bg-primary/15 px-2.5 py-1 font-mono text-xs text-primary font-semibold cursor-pointer"
            >
              {String(loginSuccessful)} (toggle)
            </button>
          </div>

          <div className="space-y-1.5">
            {condSteps.map((s, idx) => (
              <div
                key={s.label}
                className={`rounded-lg border p-2 text-xs ${
                  idx === condStep
                    ? 'border-primary bg-primary/15 text-foreground'
                    : 'border-border/60 bg-background/50 text-muted-foreground'
                }`}
              >
                <div className="font-semibold">{idx + 1}. {s.label}</div>
                <div className="text-[11px]">{s.detail}</div>
              </div>
            ))}
          </div>

          <div className="flex items-center justify-between pt-1">
            <button
              type="button"
              onClick={() => setCondStep((s) => Math.max(0, s - 1))}
              disabled={condStep === 0}
              className="rounded border border-border/80 bg-background/70 px-2.5 py-1 text-xs disabled:opacity-40 cursor-pointer"
            >
              Prev
            </button>
            <span className="text-xs font-mono tabular-nums text-muted-foreground">
              Step {condStep + 1} of {condSteps.length}
            </span>
            <button
              type="button"
              onClick={() => setCondStep((s) => Math.min(condSteps.length - 1, s + 1))}
              disabled={condStep >= condSteps.length - 1}
              className="inline-flex items-center gap-1 rounded border border-primary/50 bg-primary/15 px-2.5 py-1 text-xs text-primary disabled:opacity-40 cursor-pointer"
            >
              Next
              <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>

        {/* Loop Simulator */}
        <div
          className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3"
          role="region"
          aria-label="Interactive loop execution simulator"
        >
          <div className="flex items-center justify-between gap-2">
            <h4 className="text-sm font-semibold text-foreground flex items-center gap-1.5">
              <Repeat className="w-4 h-4 text-emerald-400" aria-hidden="true" />
              Bounded Loop Simulator (FOR_EACH)
            </h4>
            <button
              type="button"
              onClick={() => setLoopIdx(0)}
              aria-label="Restart loop simulator"
              className="inline-flex items-center gap-1 rounded border border-border/70 bg-background/70 px-2 py-1 text-[11px] cursor-pointer"
            >
              <RotateCcw className="w-3 h-3" aria-hidden="true" />
              Restart
            </button>
          </div>

          <div className="flex flex-wrap gap-1.5">
            {BOUNDED_ITEMS.map((item, idx) => (
              <button
                key={item}
                type="button"
                onClick={() => setLoopIdx(idx)}
                aria-pressed={idx === loopIdx}
                className={`rounded border px-2.5 py-1 text-xs font-mono cursor-pointer ${
                  idx === loopIdx
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-background/60 text-muted-foreground'
                }`}
              >
                Iteration {idx} ({item})
              </button>
            ))}
          </div>

          <div className="rounded-lg border border-border/60 bg-background/60 p-3 text-xs space-y-1.5">
            <div className="font-semibold text-foreground">
              Local Scope Variables (Iteration {loopIdx}):
            </div>
            <div className="font-mono text-sky-700 dark:text-sky-300">
              item = "{BOUNDED_ITEMS[loopIdx]}" | index = "{loopIdx}"
            </div>
            <div className="text-[11px] text-muted-foreground">
              Accumulated Results: {BOUNDED_ITEMS.slice(0, loopIdx + 1).map((x, i) => `#${i}:${x}=PASSED`).join(', ')}
            </div>
          </div>

          <div className="flex items-center justify-between pt-1">
            <button
              type="button"
              onClick={() => setLoopIdx((i) => Math.max(0, i - 1))}
              disabled={loopIdx === 0}
              className="rounded border border-border/80 bg-background/70 px-2.5 py-1 text-xs disabled:opacity-40 cursor-pointer"
            >
              Prev Iteration
            </button>
            <span className="text-xs font-mono tabular-nums text-muted-foreground">
              Iteration {loopIdx + 1} of {BOUNDED_ITEMS.length}
            </span>
            <button
              type="button"
              onClick={() => setLoopIdx((i) => Math.min(BOUNDED_ITEMS.length - 1, i + 1))}
              disabled={loopIdx >= BOUNDED_ITEMS.length - 1}
              className="inline-flex items-center gap-1 rounded border border-primary/50 bg-primary/15 px-2.5 py-1 text-xs text-primary disabled:opacity-40 cursor-pointer"
            >
              Next Iteration
              <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

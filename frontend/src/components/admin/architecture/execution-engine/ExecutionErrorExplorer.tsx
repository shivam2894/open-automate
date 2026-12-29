import React, { useState } from 'react';
import { AlertTriangle, FileText, GitBranch, ShieldAlert } from 'lucide-react';
import {
  EXECUTION_ERROR_CATEGORIES,
  RETRY_POLICIES,
  type ExecutionErrorCategory,
  type LearningLevel,
  type Stage4SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ExecutionErrorExplorerProps {
  learningLevel: LearningLevel;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

export const ExecutionErrorExplorer: React.FC<ExecutionErrorExplorerProps> = ({
  learningLevel,
  onOpenStage4,
}) => {
  const [selectedErrorId, setSelectedErrorId] = useState<string>(
    EXECUTION_ERROR_CATEGORIES[0].id
  );
  const [decisionOutcome, setDecisionOutcome] = useState<'success' | 'retryable' | 'fatal'>('retryable');

  const activeError: ExecutionErrorCategory =
    EXECUTION_ERROR_CATEGORIES.find((e) => e.id === selectedErrorId) ??
    EXECUTION_ERROR_CATEGORIES[0];

  const linkedPolicy = RETRY_POLICIES.find((p) => p.id === activeError.retryPolicyId);

  return (
    <div className="space-y-6">
      {/* 4-Layer Retry Distinction */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <ShieldAlert className="w-4 h-4 text-amber-400" aria-hidden="true" />
            4 Distinct Retry & Recovery Layers (Do Not Confuse Them)
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            {learningLevel === 'understand'
              ? 'Locator fallback, in-flow RetryNode blocks, local execution, and Grid assignment requeuing each have completely separate rules and limits.'
              : 'Local execution has 0 automatic execution retries, while Grid assignments retry up to 3 times (5s/15s/45s) only for unstarted/retryable failures.'}
          </p>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {RETRY_POLICIES.map((rp) => (
            <div
              key={rp.id}
              className="rounded-xl border border-border/70 bg-background/60 p-3.5 space-y-1.5 text-xs"
            >
              <div className="text-[10px] font-mono uppercase text-sky-400">{rp.layer}</div>
              <div className="font-semibold text-foreground">{rp.title}</div>
              <p className="text-foreground/90">{rp.mechanism}</p>
              <div className="text-[11px] font-mono text-amber-800 dark:text-amber-200">{rp.limitsAndBackoff}</div>
              <div className="text-[11px] text-muted-foreground">
                Bypass/Fatal: {rp.bypassOrFatalConditions}
              </div>
              <SourceRefList refs={rp.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Interactive Error Decision Tree + Error Categories */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 space-y-3">
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2.5"
            role="region"
            aria-label="Interactive error decision tree"
          >
            <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Error Decision Tree
            </h4>
            <div className="flex flex-wrap gap-1.5">
              {(
                [
                  { id: 'success', label: 'Action Succeeded' },
                  { id: 'retryable', label: 'Non-Fatal Failure' },
                  { id: 'fatal', label: 'Fatal (Cancel/Fence/Crash)' },
                ] as const
              ).map((opt) => (
                <button
                  key={opt.id}
                  type="button"
                  onClick={() => setDecisionOutcome(opt.id)}
                  aria-pressed={decisionOutcome === opt.id}
                  className={`rounded border px-2 py-1 text-[11px] cursor-pointer ${
                    decisionOutcome === opt.id
                      ? 'border-primary bg-primary/15 text-primary font-semibold'
                      : 'border-border/70 bg-background/60 text-muted-foreground'
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
            <div className="rounded-lg border border-border/60 bg-background/60 p-3 text-xs space-y-1">
              {decisionOutcome === 'success' && (
                <p className="text-emerald-700 dark:text-emerald-300">
                  StepExecutionResult(PASSED, rev=2) → FlowTelemetrySink → next node in sequence.
                </p>
              )}
              {decisionOutcome === 'retryable' && (
                <p className="text-amber-800 dark:text-amber-200">
                  StepExecutionResult(FAILED, rev=2) → FAILURE screenshot → RetryNode / TryCatchNode if enclosed, else ABORT_FAILED (emitRemainingAsSkipped).
                </p>
              )}
              {decisionOutcome === 'fatal' && (
                <p className="text-rose-700 dark:text-rose-300">
                  FatalFailureClassifier.isFatal() == true → bypasses RetryNode and TryCatchNode catch blocks → immediate CANCELLED or ERROR.
                </p>
              )}
            </div>
          </div>

          <div className="space-y-2" role="list" aria-label="Error categories">
            {EXECUTION_ERROR_CATEGORIES.map((err) => (
              <button
                key={err.id}
                type="button"
                role="listitem"
                onClick={() => setSelectedErrorId(err.id)}
                aria-current={err.id === activeError.id ? 'true' : undefined}
                className={`w-full text-left rounded-xl border p-3 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  err.id === activeError.id
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-[var(--surface-card-muted)] hover:border-primary/40'
                }`}
              >
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-foreground flex items-center gap-1.5">
                    <AlertTriangle className="w-3.5 h-3.5 text-amber-400" aria-hidden="true" />
                    {err.category}
                  </span>
                  <span className="text-[10px] font-mono text-sky-700 dark:text-sky-300">
                    {err.retryEligible ? 'retry-eligible' : 'non-retryable'}
                  </span>
                </div>
              </button>
            ))}
          </div>
        </div>

        <div className="lg:col-span-7 space-y-4">
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3 text-xs"
            role="region"
            aria-label="Error category inspector"
          >
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <span className="text-[10px] font-mono uppercase text-primary">
                  Detection: {activeError.detectionPoint}
                </span>
                <h4 className="text-base font-semibold text-foreground mt-0.5">
                  {activeError.category}
                </h4>
              </div>
              {activeError.relatedStage4SequenceId && (
                <button
                  type="button"
                  onClick={() => onOpenStage4('sequences', activeError.relatedStage4SequenceId)}
                  className="inline-flex items-center gap-1 rounded border border-sky-500/40 bg-sky-500/10 px-2 py-1 text-[11px] text-sky-700 dark:text-sky-300 cursor-pointer"
                >
                  <GitBranch className="w-3 h-3" aria-hidden="true" />
                  Stage 4 Sequence
                </button>
              )}
            </div>

            <p className="text-foreground/90">{activeError.exceptionHandling}</p>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
              <div className="rounded border border-border/60 bg-background/60 p-2.5">
                <div className="font-semibold text-muted-foreground">Result Recording</div>
                <div className="text-foreground/90 mt-0.5">{activeError.resultRecording}</div>
              </div>
              <div className="rounded border border-border/60 bg-background/60 p-2.5">
                <div className="font-semibold text-muted-foreground">Artifact & Final Status</div>
                <div className="text-foreground/90 mt-0.5">
                  {activeError.artifactBehavior} → <span className="font-mono text-amber-700 dark:text-amber-300">{activeError.finalStatus}</span>
                </div>
              </div>
            </div>

            {linkedPolicy && (
              <div className="rounded border border-sky-500/30 bg-sky-500/10 p-2.5">
                <div className="font-semibold text-sky-700 dark:text-sky-300">Linked Policy: {linkedPolicy.title}</div>
                <div className="text-foreground/90 mt-0.5">{linkedPolicy.limitsAndBackoff}</div>
              </div>
            )}

            <SourceRefList refs={activeError.sourceRefs} />
          </div>

          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-1.5 text-xs"
            role="region"
            aria-label="Result collection walkthrough"
          >
            <div className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Result Collection & Invocation Identity Walkthrough
            </div>
            <p className="text-foreground/90">
              1. <code className="font-mono">StepExecutor</code> creates <code className="font-mono">StepExecutionResult</code> → 2. <code className="font-mono">ActionNodeExecutor</code> tags <code className="font-mono">invocationId</code> + <code className="font-mono">invocationRevision=2</code> → 3. <code className="font-mono">FlowTelemetrySink</code> emits to local <code className="font-mono">ExecutionService</code> or Grid <code className="font-mono">POST /progress</code> (monotonic <code className="font-mono">lifecycleRank</code>) → 4. <code className="font-mono">FlowExecutionResult</code> finalizes execution.
            </p>
            <button
              type="button"
              onClick={() => onOpenStage4('database', 'db-step-results')}
              className="mt-1 inline-flex items-center gap-1 rounded border border-amber-500/40 bg-amber-500/10 px-2.5 py-1 text-[11px] text-amber-700 dark:text-amber-300 cursor-pointer"
            >
              Open Stage 4 DB Step Result Persistence
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

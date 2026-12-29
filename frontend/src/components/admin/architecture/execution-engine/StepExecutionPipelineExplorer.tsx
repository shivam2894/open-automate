import React, { useState } from 'react';
import { ChevronLeft, ChevronRight, FileText, Layers, RotateCcw } from 'lucide-react';
import {
  STEP_PIPELINE_STAGES,
  type LearningLevel,
  type PipelineStage,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface StepExecutionPipelineExplorerProps {
  learningLevel: LearningLevel;
}

export const StepExecutionPipelineExplorer: React.FC<StepExecutionPipelineExplorerProps> = ({
  learningLevel,
}) => {
  const [activeIndex, setActiveIndex] = useState(0);
  const stage: PipelineStage = STEP_PIPELINE_STAGES[activeIndex] ?? STEP_PIPELINE_STAGES[0];

  return (
    <div className="space-y-5">
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <Layers className="w-4 h-4 text-sky-400" aria-hidden="true" />
            7-Stage Step Execution Pipeline (ActionNodeExecutor → StepExecutor)
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            Illustrative static walkthrough of how a single ACTION node moves through guard checks, variable interpolation, locator resolution, Playwright dispatch, and revision-2 telemetry.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setActiveIndex((i) => Math.max(0, i - 1))}
            disabled={activeIndex === 0}
            aria-label="Previous pipeline stage"
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs text-foreground disabled:opacity-40 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <ChevronLeft className="w-3.5 h-3.5" aria-hidden="true" />
            Prev
          </button>
          <button
            type="button"
            onClick={() => setActiveIndex((i) => Math.min(STEP_PIPELINE_STAGES.length - 1, i + 1))}
            disabled={activeIndex >= STEP_PIPELINE_STAGES.length - 1}
            aria-label="Next pipeline stage"
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs text-foreground disabled:opacity-40 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            Next
            <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
          </button>
          <button
            type="button"
            onClick={() => setActiveIndex(0)}
            aria-label="Restart pipeline walkthrough"
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs text-foreground cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <RotateCcw className="w-3.5 h-3.5" aria-hidden="true" />
            Restart
          </button>
          <span className="text-xs font-mono tabular-nums text-muted-foreground ml-1" aria-live="polite">
            Stage {activeIndex + 1} of {STEP_PIPELINE_STAGES.length}
          </span>
        </div>
      </div>

      {/* Stage Stepper + Details */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 space-y-2" role="list" aria-label="Pipeline stages">
          {STEP_PIPELINE_STAGES.map((st, idx) => {
            const selected = idx === activeIndex;
            return (
              <button
                key={st.id}
                type="button"
                role="listitem"
                onClick={() => setActiveIndex(idx)}
                aria-current={selected ? 'step' : undefined}
                className={`w-full text-left rounded-xl border p-3 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  selected
                    ? 'border-primary bg-primary/15 ring-1 ring-primary/40'
                    : 'border-border/80 bg-[var(--surface-card-muted)] hover:border-primary/40'
                }`}
              >
                <div className="flex items-center justify-between text-[11px] font-mono">
                  <span className="text-primary font-semibold">Stage {st.stepNumber}</span>
                  {st.phaseEnum && (
                    <span className="rounded bg-background/80 border border-border/60 px-1.5 py-0.5 text-[10px] text-amber-700 dark:text-amber-300">
                      {st.phaseEnum}
                    </span>
                  )}
                </div>
                <div className="text-xs font-semibold text-foreground mt-1">{st.title}</div>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-7 space-y-4">
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3.5"
            role="region"
            aria-label="Selected pipeline stage inspector"
          >
            <div>
              <span className="text-[10px] font-mono uppercase text-primary">
                Stage {stage.stepNumber} of {STEP_PIPELINE_STAGES.length}
                {stage.phaseEnum ? ` • StepExecutionPhase.${stage.phaseEnum}` : ''}
              </span>
              <h4 className="text-base font-semibold text-foreground mt-0.5">{stage.title}</h4>
            </div>

            <p className="text-xs text-foreground/90 leading-relaxed">{stage.whatHappens}</p>
            {learningLevel !== 'understand' && (
              <p className="text-xs text-muted-foreground">
                <span className="font-semibold text-foreground">Why:</span> {stage.whyItHappens}
              </p>
            )}

            <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Sample Input (Illustrative)
                </div>
                <code className="text-[11px] font-mono text-sky-700 dark:text-sky-300 block mt-1 break-all">
                  {stage.inputSample}
                </code>
              </div>
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Sample Output (Illustrative)
                </div>
                <code className="text-[11px] font-mono text-emerald-700 dark:text-emerald-300 block mt-1 break-all">
                  {stage.outputSample}
                </code>
              </div>
            </div>

            <div>
              <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                Failure Conditions
              </div>
              <ul className="list-disc list-inside text-xs text-amber-800 dark:text-amber-200 space-y-0.5">
                {stage.failureConditions.map((fc) => (
                  <li key={fc}>{fc}</li>
                ))}
              </ul>
            </div>

            <div>
              <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                Source References
              </div>
              <SourceRefList refs={stage.sourceRefs} />
            </div>

            {stage.testRefs.length > 0 && (
              <div>
                <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                  Related Tests
                </div>
                <ul className="space-y-1 text-[11px]">
                  {stage.testRefs.map((t) => (
                    <li key={t.path} className="rounded border border-border/60 bg-background/60 p-2">
                      <div className="font-mono text-emerald-700 dark:text-emerald-300">{t.suiteName}</div>
                      <div className="text-muted-foreground">{t.path}</div>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>

          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-1.5"
            role="region"
            aria-label="Textual pipeline equivalent"
          >
            <div className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual Pipeline Order
            </div>
            <ol className="list-decimal list-inside text-xs text-foreground/90 space-y-1">
              {STEP_PIPELINE_STAGES.map((st) => (
                <li key={st.id}>
                  <span className="font-semibold">{st.title}</span>: {st.whatHappens}
                </li>
              ))}
            </ol>
          </div>
        </div>
      </div>
    </div>
  );
};

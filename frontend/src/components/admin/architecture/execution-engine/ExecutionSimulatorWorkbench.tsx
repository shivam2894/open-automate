import React, { useEffect, useMemo, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Pause,
  Play,
  RotateCcw,
  Terminal,
} from 'lucide-react';
import {
  SIMULATOR_SCENARIOS,
  type SimulatorScenario,
  type SimulatorStep,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ExecutionSimulatorWorkbenchProps {
  selectedScenarioId: string;
  onSelectScenario: (scenarioId: string) => void;
  reducedMotion: boolean;
}

const SPEED_OPTIONS = [0.5, 1, 2] as const;

export const ExecutionSimulatorWorkbench: React.FC<ExecutionSimulatorWorkbenchProps> = ({
  selectedScenarioId,
  onSelectScenario,
  reducedMotion,
}) => {
  const activeScenario: SimulatorScenario = useMemo(
    () => SIMULATOR_SCENARIOS.find((s) => s.id === selectedScenarioId) ?? SIMULATOR_SCENARIOS[0],
    [selectedScenarioId]
  );

  const [stepIndex, setStepIndex] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);
  const [speed, setSpeed] = useState<(typeof SPEED_OPTIONS)[number]>(1);

  const steps = activeScenario.steps;
  const clampedIdx = Math.min(stepIndex, Math.max(0, steps.length - 1));
  const currentStep: SimulatorStep | undefined = steps[clampedIdx];

  useEffect(() => {
    setStepIndex(0);
    setIsPlaying(false);
  }, [activeScenario.id]);

  useEffect(() => {
    if (!isPlaying || steps.length === 0) return;
    const ms = Math.round(1300 / speed);
    const id = window.setInterval(() => {
      setStepIndex((prev) => {
        if (prev >= steps.length - 1) {
          setIsPlaying(false);
          return prev;
        }
        return prev + 1;
      });
    }, ms);
    return () => window.clearInterval(id);
  }, [isPlaying, speed, steps.length]);

  return (
    <div className="space-y-5">
      {/* Safety Isolation Notice */}
      <div className="rounded-xl border border-emerald-500/30 bg-emerald-500/10 p-3 text-xs text-emerald-800 dark:text-emerald-200 flex flex-wrap items-center justify-between gap-2">
        <span>
          <strong>Deterministic Educational Simulator:</strong> Uses static local TypeScript state only — zero API calls, zero database writes, and zero Playwright browser launches.
        </span>
        <span className="font-mono text-[11px] px-2 py-0.5 rounded bg-background/60 border border-emerald-500/40">
          {activeScenario.groundedStatus}
        </span>
      </div>

      {/* Scenario Selector */}
      <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Simulator scenarios">
        {SIMULATOR_SCENARIOS.map((sc) => (
          <button
            key={sc.id}
            type="button"
            role="tab"
            aria-selected={sc.id === activeScenario.id}
            onClick={() => onSelectScenario(sc.id)}
            className={`rounded-lg border px-2.5 py-1.5 text-xs cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
              sc.id === activeScenario.id
                ? 'border-primary bg-primary/15 text-primary font-semibold'
                : 'border-border/80 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
            }`}
          >
            {sc.title}
          </button>
        ))}
      </div>

      {/* Controls */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <Terminal className="w-4 h-4 text-sky-400" aria-hidden="true" />
            {activeScenario.title}
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">{activeScenario.description}</p>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-border/60">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => {
                if (clampedIdx >= steps.length - 1 && !isPlaying) setStepIndex(0);
                setIsPlaying((p) => !p);
              }}
              aria-label={isPlaying ? 'Pause simulation' : 'Start simulation'}
              className="inline-flex items-center gap-1.5 rounded-lg border border-primary/50 bg-primary/15 px-3 py-1.5 text-xs font-semibold text-primary cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            >
              {isPlaying ? (
                <>
                  <Pause className="w-3.5 h-3.5" aria-hidden="true" />
                  Pause
                </>
              ) : (
                <>
                  <Play className="w-3.5 h-3.5" aria-hidden="true" />
                  Start
                </>
              )}
            </button>
            <button
              type="button"
              onClick={() => {
                setIsPlaying(false);
                setStepIndex((i) => Math.max(0, i - 1));
              }}
              disabled={clampedIdx === 0}
              aria-label="Previous simulation step"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs disabled:opacity-40 cursor-pointer"
            >
              <ChevronLeft className="w-3.5 h-3.5" aria-hidden="true" />
              Previous
            </button>
            <button
              type="button"
              onClick={() => {
                setIsPlaying(false);
                setStepIndex((i) => Math.min(steps.length - 1, i + 1));
              }}
              disabled={clampedIdx >= steps.length - 1}
              aria-label="Next simulation step"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs disabled:opacity-40 cursor-pointer"
            >
              Next
              <ChevronRight className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
            <button
              type="button"
              onClick={() => {
                setIsPlaying(false);
                setStepIndex(0);
              }}
              aria-label="Restart simulation"
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-background/70 px-2.5 py-1.5 text-xs cursor-pointer"
            >
              <RotateCcw className="w-3.5 h-3.5" aria-hidden="true" />
              Restart
            </button>
          </div>

          <div className="flex items-center gap-3">
            <div className="flex items-center gap-1" role="group" aria-label="Simulation speed">
              {SPEED_OPTIONS.map((spd) => (
                <button
                  key={spd}
                  type="button"
                  onClick={() => setSpeed(spd)}
                  aria-pressed={speed === spd}
                  className={`rounded border px-2 py-1 text-[11px] font-mono tabular-nums cursor-pointer ${
                    speed === spd
                      ? 'border-primary bg-primary/15 text-primary font-semibold'
                      : 'border-border/70 bg-background/60 text-muted-foreground'
                  }`}
                >
                  {spd}x
                </button>
              ))}
            </div>
            <span className="text-xs font-mono tabular-nums text-muted-foreground" aria-live="polite">
              Step {clampedIdx + 1} of {steps.length}
            </span>
          </div>
        </div>
      </div>

      {/* Step Context, Variable Inspector, Event/Result Inspector, Source Panel */}
      {currentStep && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-6 space-y-3">
            {steps.map((st, idx) => (
              <button
                key={st.id}
                type="button"
                onClick={() => {
                  setIsPlaying(false);
                  setStepIndex(idx);
                }}
                aria-current={idx === clampedIdx ? 'step' : undefined}
                className={`w-full text-left rounded-xl border p-3 cursor-pointer ${
                  reducedMotion ? '' : 'transition-colors duration-150'
                } ${
                  idx === clampedIdx
                    ? 'border-primary bg-primary/15 ring-1 ring-primary/40'
                    : 'border-border/80 bg-[var(--surface-card-muted)] hover:border-primary/40'
                }`}
              >
                <div className="flex items-center justify-between text-[11px] font-mono">
                  <span className="text-primary font-semibold">
                    #{st.stepNumber} {st.stage}
                  </span>
                  <span className="text-amber-700 dark:text-amber-300">{st.outcome}</span>
                </div>
                <div className="text-xs font-semibold text-foreground mt-1">{st.actionLabel}</div>
                <div className="text-[11px] text-muted-foreground mt-0.5">{st.explanation}</div>
              </button>
            ))}
          </div>

          <div className="lg:col-span-6 space-y-3">
            <div
              className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3 text-xs"
              role="region"
              aria-label="Variable and event inspector"
            >
              <div>
                <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1">
                  Variable Inspector
                </div>
                <div className="space-y-1">
                  {currentStep.variables.map((v) => (
                    <div
                      key={`${v.scope}-${v.name}`}
                      className="flex items-center justify-between rounded border border-border/60 bg-background/60 px-2.5 py-1.5 font-mono text-[11px]"
                    >
                      <span className="text-sky-700 dark:text-sky-300">
                        [{v.scope}] {v.name}
                      </span>
                      <span className="text-emerald-700 dark:text-emerald-300">{v.value}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div>
                <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1">
                  Event & Result Inspector
                </div>
                <div className="rounded border border-border/60 bg-background/60 p-2.5 font-mono text-[11px] text-amber-800 dark:text-amber-200">
                  {currentStep.emittedEvent} ({currentStep.outcome})
                </div>
              </div>

              <div>
                <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1.5">
                  Source Reference Panel
                </div>
                <SourceRefList refs={currentStep.sourceRefs} />
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

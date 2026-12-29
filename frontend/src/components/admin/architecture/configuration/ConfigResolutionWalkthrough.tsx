import React from 'react';
import { Layers, PlayCircle } from 'lucide-react';
import type {
  ConfigPrecedenceModel,
  ConfigResolutionStep,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ConfigResolutionWalkthroughProps {
  steps: readonly ConfigResolutionStep[];
  precedenceModels: readonly ConfigPrecedenceModel[];
}

export const ConfigResolutionWalkthrough: React.FC<ConfigResolutionWalkthroughProps> = ({
  steps,
  precedenceModels,
}) => {
  return (
    <div className="space-y-6" data-testid="stage8-resolution-walkthrough">
      {/* Deterministic Walkthrough */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <PlayCircle className="h-4 w-4 text-sky-400" />
          Configuration Resolution Walkthrough (Explanatory Simulation)
        </div>
        <p className="text-xs text-muted-foreground">
          Deterministic explanation of how OpenAutomate resolves a configuration value at startup.
          Hypothetical examples are labeled explicitly; no live runtime values are inspected.
        </p>
        <ol className="space-y-2.5">
          {steps.map((s) => (
            <li
              key={s.stepNumber}
              className="rounded-lg border border-border bg-surface/80 p-3 space-y-1 text-xs"
            >
              <div className="font-semibold text-sky-700 dark:text-sky-300">
                Step {s.stepNumber}: {s.title}
              </div>
              <div className="text-foreground">{s.mechanism}</div>
              <div className="font-mono text-amber-700 dark:text-amber-300">{s.hypotheticalExample}</div>
              <div className="text-muted-foreground">{s.notes}</div>
            </li>
          ))}
        </ol>
      </div>

      {/* Precedence Models by Subsystem */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <Layers className="h-4 w-4 text-emerald-400" />
          Source Precedence Rules by Subsystem ({precedenceModels.length})
        </div>
        <div className="grid gap-4 lg:grid-cols-2">
          {precedenceModels.map((pm) => (
            <div
              key={pm.id}
              className="rounded-lg border border-border bg-surface/80 p-4 space-y-2 text-xs"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-foreground">{pm.subsystem}</span>
                <div className="flex items-center gap-1.5">
                  <span className="rounded bg-indigo-500/15 px-2 py-0.5 text-[10px] font-mono text-indigo-700 dark:text-indigo-300">
                    {pm.mechanismKind}
                  </span>
                  <span className="rounded bg-surface-raised px-2 py-0.5 uppercase text-[10px] text-sky-700 dark:text-sky-300">
                    {pm.productArea}
                  </span>
                </div>
              </div>
              <ol className="space-y-1 text-foreground/85 font-mono">
                {pm.precedenceOrder.map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ol>
              <p className="text-muted-foreground">{pm.notes}</p>
              <SourceRefList refs={pm.sourceRefs} />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

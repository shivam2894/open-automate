import React, { useMemo } from 'react';
import { AlertTriangle, FileCode2, ShieldAlert } from 'lucide-react';
import { LOAD_TEST_SCRIPTS } from '../../../../data/architecture-guide/performance';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  ExecutionStatusBadge,
  PerformanceCrossStageLinks,
  PerformanceSourceReferences,
} from './PerformanceSharedPrimitives';

interface LoadTestScenarioExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (scriptId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenTroubleshooting?: (scenarioId: string) => void;
  onOpenApis?: (sub: string, itemId?: string) => void;
  onOpenTesting?: (sub: string, itemId?: string) => void;
}

export const LoadTestScenarioExplorer: React.FC<LoadTestScenarioExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenTroubleshooting,
  onOpenApis,
  onOpenTesting,
}) => {
  const activeScript = useMemo(() => {
    if (selectedItemId) {
      const found = LOAD_TEST_SCRIPTS.find((s) => s.id === selectedItemId);
      if (found) return found;
    }
    return LOAD_TEST_SCRIPTS[0];
  }, [selectedItemId]);

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-amber-500/35 bg-amber-500/5 p-3.5 text-xs text-muted-foreground">
        <strong className="text-amber-700 dark:text-amber-300">Static Script Inventory Only (0 Executed Runs):</strong>{' '}
        These 5 scripts exist in <code className="font-mono text-foreground">load-tests/</code>,
        are <strong>not wired into Jenkinsfile</strong>, and have{' '}
        <strong>0 retained benchmark artifacts</strong> in{' '}
        <code className="font-mono text-foreground">load-tests/results/</code>. Configured
        thresholds are unvalidated targets — no live execution button is provided.
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="space-y-2 lg:col-span-5"
          role="list"
          aria-label="Load Test and Preflight Scripts"
        >
          {LOAD_TEST_SCRIPTS.map((script) => {
            const selected = activeScript.id === script.id;
            return (
              <button
                key={script.id}
                type="button"
                role="listitem"
                aria-current={selected ? 'true' : undefined}
                onClick={() => onSelectItem?.(script.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                  selected
                    ? 'border-emerald/55 bg-emerald/10'
                    : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="flex items-center gap-1.5 text-xs font-semibold text-foreground">
                    <FileCode2 className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
                    <span>{script.name}</span>
                  </span>
                  <ExecutionStatusBadge status={script.executionStatus} />
                </div>
                <div className="mt-1 font-mono text-[10px] text-cyan">{script.filePath}</div>
                <div className="mt-1.5 flex flex-wrap gap-1.5 font-mono text-[10px] text-muted-foreground">
                  <span className="rounded bg-muted/50 px-1.5 py-0.5">{script.executionTool}</span>
                  <span className="rounded bg-muted/50 px-1.5 py-0.5">
                    Jenkins: {script.wiredInJenkins ? 'wired' : 'unwired'}
                  </span>
                  <span className="rounded bg-muted/50 px-1.5 py-0.5">
                    Retained runs: {script.retainedResultArtifacts.length}
                  </span>
                </div>
              </button>
            );
          })}
        </div>

        <aside
          aria-label="Load Test Scenario Detail"
          className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
        >
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div>
              <h3 className="text-base font-bold text-foreground">{activeScript.name}</h3>
              <div className="mt-0.5 font-mono text-xs text-cyan">{activeScript.filePath}</div>
            </div>
            <ExecutionStatusBadge status={activeScript.executionStatus} />
          </div>

          <p className="text-xs leading-relaxed text-muted-foreground">{activeScript.purpose}</p>

          <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
            <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
              Scenario Profile &amp; Authentication
            </div>
            <p className="mt-1 text-foreground">{activeScript.profileSummary}</p>
            <p className="mt-1 font-mono text-[11px] text-cyan">
              Auth: {activeScript.authenticationMethod}
            </p>
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Target Endpoints
              </div>
              <ul className="mt-1.5 space-y-1 font-mono text-[11px] text-foreground">
                {activeScript.targetEndpoints.map((ep) => (
                  <li key={ep}>• {ep}</li>
                ))}
              </ul>
            </div>

            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Configured Thresholds (Unbenchmarked)
              </div>
              <ul className="mt-1.5 space-y-1 text-[11px]">
                {activeScript.thresholds.map((t) => (
                  <li key={t.metric}>
                    <code className="font-mono text-emerald">
                      {t.metric} ({t.condition})
                    </code>{' '}
                    — <span className="text-muted-foreground">{t.description}</span>
                  </li>
                ))}
              </ul>
            </div>
          </div>

          <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
            <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
              Required Environment Variables
            </div>
            <div className="mt-1.5 flex flex-wrap gap-1.5">
              {activeScript.requiredEnvVars.map((envVar) => (
                <code
                  key={envVar}
                  className="rounded border border-border/70 bg-muted/40 px-2 py-0.5 font-mono text-[10px] text-foreground"
                >
                  {envVar}
                </code>
              ))}
            </div>
          </div>

          <div className="rounded-lg border border-rose-500/35 bg-rose-500/5 p-3 text-xs">
            <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-rose-700 dark:text-rose-300">
              <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Safety Warnings ({activeScript.findingIds.join(', ')})</span>
            </div>
            <ul className="mt-1.5 space-y-1 text-amber-800 dark:text-amber-200">
              {activeScript.safetyWarnings.map((w) => (
                <li key={w} className="flex items-start gap-1.5">
                  <AlertTriangle className="mt-0.5 h-3 w-3 shrink-0" aria-hidden="true" />
                  <span>{w}</span>
                </li>
              ))}
            </ul>
          </div>

          <PerformanceCrossStageLinks
            links={activeScript.crossStageLinks}
            onOpenStage={onOpenStage}
            onOpenTroubleshooting={onOpenTroubleshooting}
            onOpenApis={onOpenApis}
            onOpenTesting={onOpenTesting}
          />
          <PerformanceSourceReferences refs={activeScript.sourceRefs} />
        </aside>
      </div>
    </div>
  );
};

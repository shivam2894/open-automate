import React, { useMemo, useState } from 'react';
import { ChevronLeft, ChevronRight, Search, Terminal } from 'lucide-react';
import { FRONTEND_WORKFLOW_PLAYBOOKS } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';
import { CrossStageLinkPills, EvidenceBadge, type FrontendOpenStageFn } from './FrontendSharedPrimitives';

export const FrontendWorkflowsView: React.FC<{
  selectedItemId?: string | null;
  onOpenStage?: FrontendOpenStageFn;
}> = ({ selectedItemId, onOpenStage }) => {
  const [query, setQuery] = useState('');
  const [selectedId, setSelectedId] = useState<string>(() => {
    if (selectedItemId && FRONTEND_WORKFLOW_PLAYBOOKS.some((w) => w.id === selectedItemId)) {
      return selectedItemId;
    }
    return FRONTEND_WORKFLOW_PLAYBOOKS[0].id;
  });
  const [activeStepIdx, setActiveStepIdx] = useState(0);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return FRONTEND_WORKFLOW_PLAYBOOKS;
    return FRONTEND_WORKFLOW_PLAYBOOKS.filter(
      (w) =>
        w.title.toLowerCase().includes(q) ||
        w.beginnerFriendlyExplanation.toLowerCase().includes(q) ||
        w.sourceFiles.some((f) => f.toLowerCase().includes(q)) ||
        w.keySymbols.some((s) => s.toLowerCase().includes(q))
    );
  }, [query]);

  const activeWorkflow = useMemo(
    () =>
      FRONTEND_WORKFLOW_PLAYBOOKS.find((w) => w.id === selectedId) ??
      filtered[0] ??
      FRONTEND_WORKFLOW_PLAYBOOKS[0],
    [selectedId, filtered]
  );

  const clampedStepIdx = Math.min(activeStepIdx, Math.max(activeWorkflow.steps.length - 1, 0));
  const currentStep = activeWorkflow.steps[clampedStepIdx];

  const handleSelectWorkflow = (id: string) => {
    setSelectedId(id);
    setActiveStepIdx(0);
  };

  return (
    <div className="space-y-5" data-testid="frontend-workflows-view">
      {/* Search & Workflow Selector */}
      <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-sm font-semibold text-foreground">
              16 Repository-Specific Frontend Developer Workflows
            </h3>
            <p className="text-xs text-muted-foreground">
              Select a workflow below and step through exact source files, tests, verified commands, and pitfalls.
            </p>
          </div>
          <div className="relative w-full sm:w-72">
            <Search
              className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
              aria-hidden="true"
            />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Filter 16 workflows..."
              aria-label="Filter developer workflows"
              className="w-full rounded-lg border border-border bg-background/80 py-1.5 pl-8 pr-3 text-xs text-foreground placeholder:text-muted-foreground focus:border-primary/60 focus:outline-none focus:ring-2 focus:ring-primary/30"
            />
          </div>
        </div>

        {filtered.length === 0 ? (
          <p className="text-xs text-muted-foreground py-3">
            No workflows matched "{query}". Clear the filter to view all 16 workflows.
          </p>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2" role="listbox" aria-label="Developer workflows">
            {filtered.map((wf) => {
              const active = wf.id === activeWorkflow.id;
              return (
                <button
                  key={wf.id}
                  type="button"
                  role="option"
                  aria-selected={active}
                  onClick={() => handleSelectWorkflow(wf.id)}
                  className={`rounded-lg border p-2.5 text-left text-xs transition-colors active:scale-[0.98] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-400 cursor-pointer ${
                    active
                      ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-100 font-semibold'
                      : 'border-border/70 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
                  }`}
                >
                  <span className="font-mono text-[10px] text-cyan-700 dark:text-cyan-300 block">#{wf.order}</span>
                  <span>{wf.title}</span>
                </button>
              );
            })}
          </div>
        )}
      </div>

      {/* Selected Workflow Interactive Stepper */}
      <div className="rounded-xl border border-border/80 bg-card p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div className="space-y-1">
            <span className="font-mono text-[11px] text-cyan-700 dark:text-cyan-300">
              Workflow {activeWorkflow.order} of {FRONTEND_WORKFLOW_PLAYBOOKS.length}
            </span>
            <h4 className="text-base font-semibold text-foreground">{activeWorkflow.title}</h4>
            <p className="text-xs text-muted-foreground leading-relaxed">
              {activeWorkflow.beginnerFriendlyExplanation}
            </p>
          </div>
          <EvidenceBadge status={activeWorkflow.evidenceStatus} />
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-1">
            <strong className="text-foreground">When to use:</strong>
            <p className="text-muted-foreground">{activeWorkflow.whenToUse}</p>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-1">
            <strong className="text-foreground">Prerequisites:</strong>
            <ul className="list-disc list-inside text-muted-foreground">
              {activeWorkflow.prerequisites.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          </div>
        </div>

        {/* Interactive Stepper */}
        <div className="rounded-xl border border-cyan-500/30 bg-[var(--surface-card-muted)] p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-mono text-xs font-semibold text-cyan-700 dark:text-cyan-300">
              Step {clampedStepIdx + 1} of {activeWorkflow.steps.length}: {currentStep?.action}
            </span>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                disabled={clampedStepIdx === 0}
                onClick={() => setActiveStepIdx((i) => Math.max(0, i - 1))}
                className="inline-flex items-center gap-1 rounded-lg border border-border bg-card px-2.5 py-1 text-xs disabled:opacity-40 cursor-pointer"
              >
                <ChevronLeft className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Previous</span>
              </button>
              <button
                type="button"
                disabled={clampedStepIdx >= activeWorkflow.steps.length - 1}
                onClick={() =>
                  setActiveStepIdx((i) => Math.min(activeWorkflow.steps.length - 1, i + 1))
                }
                className="inline-flex items-center gap-1 rounded-lg border border-border bg-card px-2.5 py-1 text-xs disabled:opacity-40 cursor-pointer"
              >
                <span>Next Step</span>
                <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>
          </div>

          <p className="text-xs text-foreground leading-relaxed">{currentStep?.detail}</p>

          <ol className="space-y-1 text-[11px] text-muted-foreground pt-1 border-t border-border/60">
            {activeWorkflow.steps.map((s, idx) => (
              <li
                key={s.order}
                className={idx === clampedStepIdx ? 'text-cyan-800 dark:text-cyan-200 font-semibold' : undefined}
              >
                {s.order}. {s.action} — {s.detail}
              </li>
            ))}
          </ol>
        </div>

        {/* Commands, Files, Tests & Mistakes */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-1.5">
            <strong className="text-foreground flex items-center gap-1.5">
              <Terminal className="h-3.5 w-3.5 text-cyan-700 dark:text-cyan-300" aria-hidden="true" />
              <span>Verified Commands &amp; Tests</span>
            </strong>
            <div className="flex flex-wrap gap-1.5">
              {activeWorkflow.verifiedCommands.map((cmd) => (
                <code
                  key={cmd}
                  className="rounded border border-border bg-background/80 px-2 py-0.5 font-mono text-[11px] text-cyan-700 dark:text-cyan-300"
                >
                  {cmd}
                </code>
              ))}
            </div>
            <p className="text-[11px] text-muted-foreground">
              Tests: {activeWorkflow.testsToAddOrUpdate.join('; ')}
            </p>
          </div>
          <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-1.5">
            <strong className="text-foreground">Common Mistakes to Avoid</strong>
            <ul className="list-disc list-inside text-[11px] text-amber-800 dark:text-amber-200/90 space-y-0.5">
              {activeWorkflow.commonMistakes.map((m) => (
                <li key={m}>{m}</li>
              ))}
            </ul>
          </div>
        </div>

        <SourceRefList refs={activeWorkflow.sourceRefs} />
        <CrossStageLinkPills entityIds={[activeWorkflow.id]} onOpenStage={onOpenStage} />
      </div>
    </div>
  );
};

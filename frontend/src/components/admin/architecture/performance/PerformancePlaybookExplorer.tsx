import React, { useMemo } from 'react';
import { AlertTriangle, CheckCircle2, ShieldAlert, Terminal } from 'lucide-react';
import { PERFORMANCE_PLAYBOOKS } from '../../../../data/architecture-guide/performance';
import {
  CopyCommandButton,
  PerformanceSourceReferences,
  PerformanceVerificationBadge,
} from './PerformanceSharedPrimitives';

interface PerformancePlaybookExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (playbookId: string) => void;
}

export const PerformancePlaybookExplorer: React.FC<PerformancePlaybookExplorerProps> = ({
  selectedItemId,
  onSelectItem,
}) => {
  const activePlaybook = useMemo(() => {
    if (selectedItemId) {
      const found = PERFORMANCE_PLAYBOOKS.find((p) => p.id === selectedItemId);
      if (found) return found;
    }
    return PERFORMANCE_PLAYBOOKS[0];
  }, [selectedItemId]);

  const isReadOnlyCommand = (cmd: string) =>
    cmd.startsWith('curl ') || cmd.startsWith('jq ');

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-amber-500/35 bg-amber-500/5 p-3 text-xs text-muted-foreground">
        <strong className="text-amber-700 dark:text-amber-300">Placeholder-Safe Operational Playbooks:</strong> Commands
        use safe placeholders (<code className="font-mono text-foreground">&lt;STAGING_BASE_URL&gt;</code>,{' '}
        <code className="font-mono text-foreground">&lt;PROMETHEUS_URL&gt;</code>) and never
        auto-execute. Always distinguish read-only observability queries from k6 traffic commands.
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="space-y-2 lg:col-span-5"
          role="list"
          aria-label="Performance Playbooks"
        >
          {PERFORMANCE_PLAYBOOKS.map((pb, idx) => {
            const selected = activePlaybook.id === pb.id;
            return (
              <button
                key={pb.id}
                type="button"
                role="listitem"
                aria-current={selected ? 'true' : undefined}
                onClick={() => onSelectItem?.(pb.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                  selected
                    ? 'border-emerald/55 bg-emerald/10'
                    : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-[10px] text-cyan">Playbook #{idx + 1}</span>
                  <PerformanceVerificationBadge status={pb.verificationStatus} />
                </div>
                <div className="mt-1 text-xs font-semibold text-foreground">{pb.title}</div>
                <p className="mt-1 line-clamp-2 text-[11px] text-muted-foreground">{pb.purpose}</p>
              </button>
            );
          })}
        </div>

        <aside
          aria-label="Performance Playbook Detail"
          className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
        >
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div>
              <div className="font-mono text-[10px] text-cyan">{activePlaybook.id}</div>
              <h3 className="mt-0.5 text-base font-bold text-foreground">
                {activePlaybook.title}
              </h3>
            </div>
            <PerformanceVerificationBadge status={activePlaybook.verificationStatus} />
          </div>

          <p className="text-xs leading-relaxed text-muted-foreground">{activePlaybook.purpose}</p>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase text-muted-foreground">
                Preconditions
              </div>
              <ul className="mt-1.5 space-y-1 text-foreground">
                {activePlaybook.preconditions.map((pre) => (
                  <li key={pre}>• {pre}</li>
                ))}
              </ul>
            </div>

            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase text-muted-foreground">
                Ordered Steps
              </div>
              <ol className="mt-1.5 list-decimal space-y-1 pl-4 text-foreground">
                {activePlaybook.orderedSteps.map((st) => (
                  <li key={st}>{st}</li>
                ))}
              </ol>
            </div>
          </div>

          <div className="space-y-2">
            <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
              <Terminal className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
              <span>Safe Placeholder Commands</span>
            </div>
            {activePlaybook.safePlaceholderCommands.map((cmd) => (
              <div key={cmd} className="space-y-1 rounded-lg border border-border/70 bg-background/90 p-2.5">
                <div className="flex items-center justify-between gap-2">
                  <span
                    className={`rounded px-1.5 py-0.5 font-mono text-[10px] ${
                      isReadOnlyCommand(cmd)
                        ? 'bg-emerald/15 text-emerald'
                        : 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
                    }`}
                  >
                    {isReadOnlyCommand(cmd) ? 'Read-Only Query' : 'Generates Load Traffic (Staging Only)'}
                  </span>
                  <CopyCommandButton text={cmd} />
                </div>
                <pre className="overflow-x-auto font-mono text-[11px] text-emerald">
                  <code>{cmd}</code>
                </pre>
              </div>
            ))}
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="rounded-lg border border-emerald/25 bg-emerald/5 p-3 text-xs">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-emerald">
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Expected Observations</span>
              </div>
              <ul className="mt-1.5 space-y-1 text-foreground">
                {activePlaybook.expectedObservations.map((obs) => (
                  <li key={obs}>• {obs}</li>
                ))}
              </ul>
            </div>

            <div className="rounded-lg border border-amber-500/25 bg-amber-500/5 p-3 text-xs">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-amber-700 dark:text-amber-300">
                <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Failure Symptoms &amp; Cleanup</span>
              </div>
              <ul className="mt-1.5 space-y-1 text-muted-foreground">
                {[...activePlaybook.failureSymptoms, ...activePlaybook.cleanupInstructions].map(
                  (item) => (
                    <li key={item}>• {item}</li>
                  )
                )}
              </ul>
            </div>
          </div>

          <div className="rounded-lg border border-rose-500/30 bg-rose-500/5 p-3 text-xs">
            <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase text-rose-700 dark:text-rose-300">
              <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Safety Notes</span>
            </div>
            <ul className="mt-1 space-y-1 text-amber-800 dark:text-amber-200">
              {activePlaybook.safetyWarnings.map((w) => (
                <li key={w}>• {w}</li>
              ))}
            </ul>
          </div>

          <PerformanceSourceReferences refs={activePlaybook.sourceRefs} />
        </aside>
      </div>
    </div>
  );
};

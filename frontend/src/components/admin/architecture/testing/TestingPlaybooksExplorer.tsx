import React, { useMemo, useState } from 'react';
import { AlertCircle, CheckCircle2, Terminal, Wrench } from 'lucide-react';
import {
  TESTING_PLAYBOOKS,
  type TestingPlaybookEntry,
  type TestingSurfaceId,
} from '../../../../data/architecture-guide/testing';
import { CopyCommandButton, TestingSourceReferences } from './TestingSharedPrimitives';

interface TestingPlaybooksExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (playbookId: string) => void;
}

export const TestingPlaybooksExplorer: React.FC<TestingPlaybooksExplorerProps> = ({
  selectedItemId,
  onSelectItem,
}) => {
  const [audienceFilter, setAudienceFilter] = useState<
    TestingPlaybookEntry['audience'] | 'all'
  >('all');
  const [surfaceFilter, setSurfaceFilter] = useState<TestingSurfaceId | 'all'>('all');

  const filtered = useMemo(() => {
    return TESTING_PLAYBOOKS.filter((p) => {
      if (audienceFilter !== 'all' && p.audience !== audienceFilter) return false;
      if (surfaceFilter !== 'all' && !p.surfaces.includes(surfaceFilter)) return false;
      return true;
    });
  }, [audienceFilter, surfaceFilter]);

  const activePlaybook = useMemo(() => {
    if (selectedItemId) {
      const found = TESTING_PLAYBOOKS.find((p) => p.id === selectedItemId);
      if (found) return found;
    }
    return filtered[0] ?? TESTING_PLAYBOOKS[0];
  }, [selectedItemId, filtered]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border/80 bg-surface/60 p-3">
        <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
          <Wrench className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
          <span className="mr-1 font-mono text-muted-foreground">Audience:</span>
          {(['all', 'developer', 'ci-maintainer', 'release-operator'] as const).map((aud) => (
            <button
              key={aud}
              type="button"
              onClick={() => setAudienceFilter(aud)}
              className={`rounded border px-2 py-0.5 font-mono transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                audienceFilter === aud
                  ? 'border-emerald/55 bg-emerald/15 text-emerald'
                  : 'border-border/70 bg-background/60 text-muted-foreground hover:text-foreground'
              }`}
            >
              {aud}
            </button>
          ))}
        </div>

        <select
          aria-label="Filter playbooks by surface"
          value={surfaceFilter}
          onChange={(e) => setSurfaceFilter(e.target.value as TestingSurfaceId | 'all')}
          className="rounded-lg border border-border bg-background/80 px-2.5 py-1.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <option value="all">All Surfaces</option>
          <option value="backend">backend</option>
          <option value="execution-core">execution-core</option>
          <option value="worker">worker</option>
          <option value="frontend">frontend</option>
          <option value="extension">extension</option>
          <option value="ops-and-load">ops-and-load</option>
        </select>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="max-h-[600px] space-y-2 overflow-y-auto pr-1 lg:col-span-5"
          role="list"
          aria-label="Testing Playbooks"
        >
          {filtered.map((pb, idx) => {
            const selected = activePlaybook?.id === pb.id;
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
                  <span className="rounded bg-muted/50 px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground">
                    {pb.audience}
                  </span>
                </div>
                <div className="mt-1 text-xs font-semibold text-foreground">{pb.title}</div>
                <div className="mt-1.5 flex flex-wrap gap-1 font-mono text-[10px] text-emerald">
                  {pb.surfaces.map((s) => (
                    <span key={s} className="rounded bg-emerald/10 px-1.5 py-0.5">
                      {s}
                    </span>
                  ))}
                </div>
              </button>
            );
          })}
        </div>

        {activePlaybook && (
          <aside
            aria-label="Playbook Instructions"
            className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-7"
          >
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <span className="rounded border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-[10px] uppercase text-cyan">
                  {activePlaybook.audience}
                </span>
                {activePlaybook.surfaces.map((s) => (
                  <span
                    key={s}
                    className="rounded border border-emerald/35 bg-emerald/10 px-2 py-0.5 font-mono text-[10px] text-emerald"
                  >
                    {s}
                  </span>
                ))}
              </div>
              <h3 className="mt-2 text-base font-bold text-foreground">{activePlaybook.title}</h3>
            </div>

            <div className="space-y-1.5 rounded-lg border border-border/70 bg-background/60 p-3">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                1. Preconditions
              </div>
              <ul className="space-y-1 text-xs text-foreground">
                {activePlaybook.preconditions.map((pre, idx) => (
                  <li key={idx}>• {pre}</li>
                ))}
              </ul>
            </div>

            <div className="space-y-2">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                <Terminal className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
                <span>2. Exact Commands (From Catalog)</span>
              </div>
              {activePlaybook.commands.map((cmd) => (
                <div
                  key={cmd}
                  className="flex items-center justify-between gap-2 rounded-lg border border-border/70 bg-background/90 px-3 py-2"
                >
                  <code className="overflow-x-auto font-mono text-[11px] text-emerald">{cmd}</code>
                  <CopyCommandButton text={cmd} />
                </div>
              ))}
            </div>

            <div className="space-y-1.5 rounded-lg border border-emerald/25 bg-emerald/5 p-3">
              <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-emerald">
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                <span>3. Expected Signals</span>
              </div>
              <ul className="space-y-1 text-xs text-foreground">
                {activePlaybook.expectedSignals.map((sig, idx) => (
                  <li key={idx}>• {sig}</li>
                ))}
              </ul>
            </div>

            {activePlaybook.caveats.length > 0 && (
              <div className="space-y-1.5 rounded-lg border border-amber-500/25 bg-amber-500/5 p-3">
                <div className="flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-amber-700 dark:text-amber-300">
                  <AlertCircle className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>4. Caveats &amp; Troubleshooting</span>
                </div>
                <ul className="space-y-1 text-xs text-muted-foreground">
                  {activePlaybook.caveats.map((cav, idx) => (
                    <li key={idx}>• {cav}</li>
                  ))}
                </ul>
              </div>
            )}

            <TestingSourceReferences refs={activePlaybook.sourceRefs} />
          </aside>
        )}
      </div>
    </div>
  );
};

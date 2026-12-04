import React, { useMemo, useState } from 'react';
import { Search } from 'lucide-react';
import type {
  Stage9SubSectionId,
  TroubleshootingScenario,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ObservabilityTroubleshootingExplorerProps {
  scenarios: readonly TroubleshootingScenario[];
  selectedId: string | null;
  onNavigateSub: (sub: Stage9SubSectionId, itemId?: string | null) => void;
}

export const ObservabilityTroubleshootingExplorer: React.FC<
  ObservabilityTroubleshootingExplorerProps
> = ({ scenarios, selectedId, onNavigateSub }) => {
  const [search, setSearch] = useState('');

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return scenarios;
    return scenarios.filter(
      (s) =>
        s.title.toLowerCase().includes(q) ||
        s.symptoms.toLowerCase().includes(q) ||
        s.likelyCauses.some((c) => c.toLowerCase().includes(q))
    );
  }, [scenarios, search]);

  const selected = useMemo(
    () => filtered.find((s) => s.id === selectedId) ?? filtered[0] ?? null,
    [filtered, selectedId]
  );

  return (
    <div className="space-y-4" data-testid="stage9-troubleshooting-explorer">
      <div className="relative">
        <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
        <input
          type="search"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search 16 diagnostic scenarios (metrics, Loki, Tempo, worker, Redis, RabbitMQ)..."
          aria-label="Search troubleshooting scenarios"
          className="w-full rounded-lg border border-slate-700 bg-slate-950/70 pl-9 pr-3 py-2 text-xs text-slate-100 placeholder:text-slate-500 focus:border-sky-400 focus:outline-none"
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="space-y-2 max-h-[540px] overflow-y-auto pr-1">
          {filtered.map((s) => (
            <button
              key={s.id}
              type="button"
              onClick={() => onNavigateSub('troubleshooting', s.id)}
              className={`w-full rounded-xl border p-3 text-left transition-colors ${
                selected?.id === s.id
                  ? 'border-sky-400 bg-sky-500/15'
                  : 'border-slate-800 bg-slate-900/60 hover:bg-slate-800/70'
              }`}
            >
              <div className="text-xs font-semibold text-slate-100">{s.title}</div>
              <div className="mt-0.5 text-[11px] text-slate-400 line-clamp-2">{s.symptoms}</div>
            </button>
          ))}
        </div>

        {selected && (
          <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-3 h-fit">
            <h2 className="text-sm font-semibold text-slate-100">{selected.title}</h2>
            <div className="text-xs text-slate-300">
              <strong>Symptoms:</strong> {selected.symptoms}
            </div>
            <div className="text-xs text-slate-300">
              <strong>Likely Causes:</strong>
              <ul className="mt-1 list-disc pl-4 space-y-0.5">
                {selected.likelyCauses.map((c) => (
                  <li key={c}>{c}</li>
                ))}
              </ul>
            </div>
            <div className="rounded-lg bg-slate-950/70 p-2.5 text-xs text-slate-200 space-y-1">
              <div><strong>1. First Check:</strong> {selected.firstCheck}</div>
              <div><strong>2. Expected Evidence:</strong> {selected.expectedEvidence}</div>
              <div><strong>3. Next Step:</strong> {selected.nextStep}</div>
              <div><strong>4. Safe Guidance:</strong> {selected.safeRecovery}</div>
            </div>
            <div className="flex flex-wrap gap-1.5">
              {selected.relatedDashboardIds.map((dId) => (
                <button
                  key={dId}
                  type="button"
                  onClick={() => onNavigateSub('dashboards', dId)}
                  className="rounded bg-slate-800 px-2 py-0.5 text-[11px] text-sky-300 hover:bg-slate-700"
                >
                  Dashboard {dId} →
                </button>
              ))}
              {selected.relatedAlertIds.map((aId) => (
                <button
                  key={aId}
                  type="button"
                  onClick={() => onNavigateSub('rules-alerts', aId)}
                  className="rounded bg-slate-800 px-2 py-0.5 text-[11px] text-amber-300 hover:bg-slate-700"
                >
                  Alert {aId} →
                </button>
              ))}
            </div>
            <SourceRefList refs={selected.sourceFiles} />
          </div>
        )}
      </div>
    </div>
  );
};

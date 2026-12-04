import React, { useMemo, useState } from 'react';
import { Search } from 'lucide-react';
import type { MetricDefinition, Stage9SubSectionId } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface MetricsExplorerProps {
  metrics: readonly MetricDefinition[];
  selectedId: string | null;
  onNavigateSub: (sub: Stage9SubSectionId, itemId?: string | null) => void;
}

export const MetricsExplorer: React.FC<MetricsExplorerProps> = ({
  metrics,
  selectedId,
  onNavigateSub,
}) => {
  const [search, setSearch] = useState('');
  const [emitterFilter, setEmitterFilter] = useState<string>('all');

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return metrics.filter((m) => {
      if (emitterFilter !== 'all' && m.emitterKind !== emitterFilter) return false;
      if (!q) return true;
      return (
        m.name.toLowerCase().includes(q) ||
        m.displayName.toLowerCase().includes(q) ||
        m.emitterSource.toLowerCase().includes(q) ||
        m.description.toLowerCase().includes(q)
      );
    });
  }, [metrics, search, emitterFilter]);

  const selected = useMemo(
    () => filtered.find((m) => m.id === selectedId) ?? filtered[0] ?? null,
    [filtered, selectedId]
  );

  return (
    <div className="space-y-4" data-testid="stage9-metrics-explorer">
      <div className="flex flex-wrap gap-2 items-center">
        <div className="relative flex-1 min-w-[240px]">
          <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search metric name, emitter class, or description..."
            aria-label="Search metrics"
            className="w-full rounded-lg border border-slate-700 bg-slate-950/70 pl-9 pr-3 py-2 text-xs text-slate-100 placeholder:text-slate-500 focus:border-sky-400 focus:outline-none"
          />
        </div>
        <select
          aria-label="Filter by emitter kind"
          value={emitterFilter}
          onChange={(e) => setEmitterFilter(e.target.value)}
          className="rounded-lg border border-slate-700 bg-slate-950/70 px-3 py-2 text-xs text-slate-200"
        >
          <option value="all">All Emitters ({metrics.length})</option>
          <option value="java-micrometer">Java Micrometer</option>
          <option value="host-textfile">Host Textfile Collector</option>
          <option value="external-exporter">External Exporters</option>
        </select>
      </div>

      <div className="text-xs text-slate-400">
        Showing {filtered.length} of {metrics.length} metric entries
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="space-y-2 max-h-[540px] overflow-y-auto pr-1">
          {filtered.map((m) => (
            <button
              key={m.id}
              type="button"
              onClick={() => onNavigateSub('metrics', m.id)}
              className={`w-full rounded-xl border p-3 text-left transition-colors ${
                selected?.id === m.id
                  ? 'border-sky-400 bg-sky-500/15'
                  : 'border-slate-800 bg-slate-900/60 hover:bg-slate-800/70'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-slate-100 truncate">
                  {m.name}
                </span>
                <span
                  className={`shrink-0 rounded px-1.5 py-0.5 text-[10px] font-mono ${
                    m.exportStatus === 'not-exported'
                      ? 'bg-rose-500/20 text-rose-300 border border-rose-500/40'
                      : 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                  }`}
                >
                  {m.exportStatus}
                </span>
              </div>
              <div className="mt-1 text-[11px] text-slate-400">
                {m.emitterSource} • {m.metricType} • {m.evidenceStatus}
              </div>
            </button>
          ))}
        </div>

        {selected && (
          <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-3 h-fit">
            <div>
              <h2 className="text-sm font-semibold text-slate-100">{selected.displayName}</h2>
              <div className="mt-1 font-mono text-xs text-sky-300 break-all">{selected.name}</div>
            </div>
            <p className="text-xs text-slate-300">{selected.description}</p>
            <div className="grid grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg bg-slate-950/70 p-2">
                <div className="text-[10px] text-slate-400">Emitter Kind</div>
                <div className="font-mono text-slate-200">{selected.emitterKind}</div>
              </div>
              <div className="rounded-lg bg-slate-950/70 p-2">
                <div className="text-[10px] text-slate-400">Export Status</div>
                <div className="font-mono text-slate-200">{selected.exportStatus}</div>
              </div>
            </div>
            <div className="text-xs text-slate-300">
              <strong>Labels:</strong>{' '}
              {selected.labels.length > 0 ? selected.labels.join(', ') : 'None'}
            </div>
            <div className="text-xs text-slate-300">
              <strong>Export Mechanism:</strong> {selected.exportMechanism}
            </div>
            <div className="text-xs text-slate-300">
              <strong>Refresh / Recording:</strong> {selected.refreshOrBehavior}
            </div>
            {selected.dashboardIds.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {selected.dashboardIds.map((dId) => (
                  <button
                    key={dId}
                    type="button"
                    onClick={() => onNavigateSub('dashboards', dId)}
                    className="rounded bg-slate-800 px-2 py-0.5 text-[11px] text-sky-300 hover:bg-slate-700"
                  >
                    Dashboard {dId} →
                  </button>
                ))}
              </div>
            )}
            <SourceRefList refs={selected.sourceFiles} />
          </div>
        )}
      </div>
    </div>
  );
};

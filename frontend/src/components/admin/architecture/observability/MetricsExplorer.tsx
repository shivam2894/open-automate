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
          <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-muted-foreground" />
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search metric name, emitter class, or description..."
            aria-label="Search metrics"
            className="w-full rounded-lg border border-border bg-surface/80 pl-9 pr-3 py-2 text-xs text-foreground placeholder:text-muted-foreground focus:border-sky-400 focus:outline-none"
          />
        </div>
        <select
          aria-label="Filter by emitter kind"
          value={emitterFilter}
          onChange={(e) => setEmitterFilter(e.target.value)}
          className="rounded-lg border border-border bg-surface/80 px-3 py-2 text-xs text-foreground"
        >
          <option value="all">All Emitters ({metrics.length})</option>
          <option value="java-micrometer">Java Micrometer</option>
          <option value="host-textfile">Host Textfile Collector</option>
          <option value="external-exporter">External Exporters</option>
        </select>
      </div>

      <div className="text-xs text-muted-foreground">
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
                  : 'border-border bg-card/85 hover:bg-surface-raised/80'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-foreground truncate">
                  {m.name}
                </span>
                <span
                  className={`shrink-0 rounded px-1.5 py-0.5 text-[10px] font-mono ${
                    m.exportStatus === 'not-exported'
                      ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/40'
                      : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                  }`}
                >
                  {m.exportStatus}
                </span>
              </div>
              <div className="mt-1 text-[11px] text-muted-foreground">
                {m.emitterSource} • {m.metricType} • {m.evidenceStatus}
              </div>
            </button>
          ))}
        </div>

        {selected && (
          <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3 h-fit">
            <div>
              <h2 className="text-sm font-semibold text-foreground">{selected.displayName}</h2>
              <div className="mt-1 font-mono text-xs text-sky-700 dark:text-sky-300 break-all">{selected.name}</div>
            </div>
            <p className="text-xs text-foreground/85">{selected.description}</p>
            <div className="grid grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg bg-surface/80 p-2">
                <div className="text-[10px] text-muted-foreground">Emitter Kind</div>
                <div className="font-mono text-foreground">{selected.emitterKind}</div>
              </div>
              <div className="rounded-lg bg-surface/80 p-2">
                <div className="text-[10px] text-muted-foreground">Export Status</div>
                <div className="font-mono text-foreground">{selected.exportStatus}</div>
              </div>
            </div>
            <div className="text-xs text-foreground/85">
              <strong>Labels:</strong>{' '}
              {selected.labels.length > 0 ? selected.labels.join(', ') : 'None'}
            </div>
            <div className="text-xs text-foreground/85">
              <strong>Export Mechanism:</strong> {selected.exportMechanism}
            </div>
            <div className="text-xs text-foreground/85">
              <strong>Refresh / Recording:</strong> {selected.refreshOrBehavior}
            </div>
            {selected.dashboardIds.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {selected.dashboardIds.map((dId) => (
                  <button
                    key={dId}
                    type="button"
                    onClick={() => onNavigateSub('dashboards', dId)}
                    className="rounded bg-surface-raised px-2 py-0.5 text-[11px] text-sky-700 dark:text-sky-300 hover:bg-surface-raised"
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

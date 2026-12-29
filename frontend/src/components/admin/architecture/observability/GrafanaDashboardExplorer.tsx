import React, { useMemo, useState } from 'react';
import { Search } from 'lucide-react';
import type { DashboardDefinition, Stage9SubSectionId } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface GrafanaDashboardExplorerProps {
  dashboards: readonly DashboardDefinition[];
  selectedId: string | null;
  onNavigateSub: (sub: Stage9SubSectionId, itemId?: string | null) => void;
}

export const GrafanaDashboardExplorer: React.FC<GrafanaDashboardExplorerProps> = ({
  dashboards,
  selectedId,
  onNavigateSub,
}) => {
  const [search, setSearch] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<string>('all');

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return dashboards.filter((d) => {
      if (categoryFilter !== 'all' && d.category !== categoryFilter) return false;
      if (!q) return true;
      return (
        d.title.toLowerCase().includes(q) ||
        d.uid.toLowerCase().includes(q) ||
        d.purpose.toLowerCase().includes(q) ||
        d.jsonPath.toLowerCase().includes(q)
      );
    });
  }, [dashboards, search, categoryFilter]);

  const selected = useMemo(
    () => filtered.find((d) => d.id === selectedId) ?? filtered[0] ?? null,
    [filtered, selectedId]
  );

  return (
    <div className="space-y-4" data-testid="stage9-dashboards-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-3 text-xs text-foreground/85">
        Repository JSON definitions prove dashboard provisioning exists; live panel data depends on
        active Prometheus/Loki/Tempo ingestion and host textfile collectors.
      </div>

      <div className="flex flex-wrap gap-2 items-center">
        <div className="relative flex-1 min-w-[240px]">
          <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-muted-foreground" />
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search dashboard title, UID, JSON path, or purpose..."
            aria-label="Search Grafana dashboards"
            className="w-full rounded-lg border border-border bg-surface/80 pl-9 pr-3 py-2 text-xs text-foreground placeholder:text-muted-foreground focus:border-sky-400 focus:outline-none"
          />
        </div>
        <select
          aria-label="Filter dashboards by category"
          value={categoryFilter}
          onChange={(e) => setCategoryFilter(e.target.value)}
          className="rounded-lg border border-border bg-surface/80 px-3 py-2 text-xs text-foreground"
        >
          <option value="all">All Categories ({dashboards.length})</option>
          <option value="platform-slo">Platform SLO</option>
          <option value="jvm-runtime">JVM Runtime</option>
          <option value="worker-execution">Worker &amp; Execution</option>
          <option value="datastore-messaging">Datastore &amp; Messaging</option>
          <option value="logs-traces">Logs &amp; Traces</option>
          <option value="infrastructure-quotas">Infrastructure &amp; Quotas</option>
        </select>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="space-y-2 max-h-[540px] overflow-y-auto pr-1">
          {filtered.map((d) => (
            <button
              key={d.id}
              type="button"
              onClick={() => onNavigateSub('dashboards', d.id)}
              className={`w-full rounded-xl border p-3 text-left transition-colors ${
                selected?.id === d.id
                  ? 'border-sky-400 bg-sky-500/15'
                  : 'border-border bg-card/85 hover:bg-surface-raised/80'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-semibold text-foreground">{d.title}</span>
                <span className="rounded bg-surface-raised px-1.5 py-0.5 text-[10px] font-mono text-sky-700 dark:text-sky-300">
                  {d.uid}
                </span>
              </div>
              <div className="mt-1 text-[11px] text-muted-foreground">
                {d.panelCount} panels ({d.rowCount} rows) • refresh {d.refreshInterval} • {d.defaultTimeRange}
              </div>
            </button>
          ))}
        </div>

        {selected && (
          <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3 h-fit">
            <div>
              <span className="rounded bg-surface-raised px-2 py-0.5 text-[10px] font-mono text-amber-700 dark:text-amber-300">
                {selected.evidenceStatus}
              </span>
              <h2 className="mt-1.5 text-sm font-semibold text-foreground">{selected.title}</h2>
              <div className="text-xs font-mono text-muted-foreground">{selected.jsonPath}</div>
            </div>
            <p className="text-xs text-foreground/85">{selected.purpose}</p>
            <div className="text-xs text-foreground/85">
              <strong>Datasources:</strong> {selected.datasources.join(', ')}
            </div>
            <div className="text-xs text-foreground/85">
              <strong>Variables:</strong>{' '}
              {selected.variables.length > 0 ? selected.variables.join(', ') : 'None'}
            </div>
            <div className="text-xs text-foreground/85">
              <strong>Key Panels:</strong> {selected.importantPanels.join(' · ')}
            </div>
            <div className="rounded-lg bg-surface/80 p-2.5 text-[11px] font-mono text-sky-800 dark:text-sky-200 space-y-1">
              {selected.importantQueries.map((q) => (
                <div key={q} className="break-all">
                  {q}
                </div>
              ))}
            </div>
            <div className="flex flex-wrap gap-1.5">
              {selected.relatedMetricIds.map((mId) => (
                <button
                  key={mId}
                  type="button"
                  onClick={() => onNavigateSub('metrics', mId)}
                  className="rounded bg-surface-raised px-2 py-0.5 text-[11px] text-emerald-700 dark:text-emerald-300 hover:bg-surface-raised"
                >
                  Metric {mId} →
                </button>
              ))}
              {selected.relatedAlertIds.map((aId) => (
                <button
                  key={aId}
                  type="button"
                  onClick={() => onNavigateSub('rules-alerts', aId)}
                  className="rounded bg-surface-raised px-2 py-0.5 text-[11px] text-amber-700 dark:text-amber-300 hover:bg-surface-raised"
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

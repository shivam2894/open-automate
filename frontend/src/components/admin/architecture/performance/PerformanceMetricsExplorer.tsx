import React, { useMemo, useState } from 'react';
import { Activity, Bell, LayoutDashboard, Radio, Search } from 'lucide-react';
import {
  PERFORMANCE_ALERT_RULES,
  PERFORMANCE_DASHBOARDS,
  PERFORMANCE_METRICS,
  PROMETHEUS_SCRAPE_JOBS,
  type PerformanceMetricEntry,
} from '../../../../data/architecture-guide/performance';
import {
  MetricLifecyclePill,
  PerformanceSourceReferences,
} from './PerformanceSharedPrimitives';

type MetricsSubMode = 'metrics' | 'scrape-jobs' | 'dashboards' | 'alerts';

interface PerformanceMetricsExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (itemId: string) => void;
}

export const PerformanceMetricsExplorer: React.FC<PerformanceMetricsExplorerProps> = ({
  selectedItemId,
  onSelectItem,
}) => {
  const initialMode: MetricsSubMode = useMemo(() => {
    if (!selectedItemId) return 'metrics';
    if (PROMETHEUS_SCRAPE_JOBS.some((j) => j.id === selectedItemId)) return 'scrape-jobs';
    if (PERFORMANCE_DASHBOARDS.some((d) => d.id === selectedItemId)) return 'dashboards';
    if (PERFORMANCE_ALERT_RULES.some((a) => a.id === selectedItemId)) return 'alerts';
    return 'metrics';
  }, [selectedItemId]);

  const [mode, setMode] = useState<MetricsSubMode>(initialMode);
  const [query, setQuery] = useState('');
  const [moduleFilter, setModuleFilter] = useState<'all' | 'backend' | 'worker'>('all');
  const [categoryFilter, setCategoryFilter] = useState<
    PerformanceMetricEntry['category'] | 'all'
  >('all');
  const [scrapeFilter, setScrapeFilter] = useState<'all' | 'scraped' | 'not-scraped'>('all');
  const [dashFilter, setDashFilter] = useState<'all' | 'dashboarded' | 'not-dashboarded'>('all');
  const [alertFilter, setAlertFilter] = useState<'all' | 'alerted' | 'not-alerted'>('all');
  const [alertScopeFilter, setAlertScopeFilter] = useState<
    'all' | 'performance-related' | 'other-reliability'
  >('all');

  const filteredMetrics = useMemo(() => {
    const q = query.trim().toLowerCase();
    return PERFORMANCE_METRICS.filter((m) => {
      if (moduleFilter !== 'all' && m.module !== moduleFilter) return false;
      if (categoryFilter !== 'all' && m.category !== categoryFilter) return false;
      if (scrapeFilter === 'scraped' && !m.scraped) return false;
      if (scrapeFilter === 'not-scraped' && m.scraped) return false;
      if (dashFilter === 'dashboarded' && !m.dashboarded) return false;
      if (dashFilter === 'not-dashboarded' && m.dashboarded) return false;
      if (alertFilter === 'alerted' && !m.alerted) return false;
      if (alertFilter === 'not-alerted' && m.alerted) return false;
      if (!q) return true;
      return `${m.metricName} ${m.category} ${m.dashboardRefs.join(' ')} ${m.alertNames.join(' ')}`
        .toLowerCase()
        .includes(q);
    });
  }, [query, moduleFilter, categoryFilter, scrapeFilter, dashFilter, alertFilter]);

  const activeMetric = useMemo(() => {
    if (selectedItemId) {
      const found = PERFORMANCE_METRICS.find((m) => m.id === selectedItemId);
      if (found) return found;
    }
    return filteredMetrics[0] ?? PERFORMANCE_METRICS[0];
  }, [selectedItemId, filteredMetrics]);

  const filteredAlerts = useMemo(() => {
    return PERFORMANCE_ALERT_RULES.filter((a) => {
      if (alertScopeFilter === 'performance-related') return a.performanceRelated;
      if (alertScopeFilter === 'other-reliability') return !a.performanceRelated;
      return true;
    });
  }, [alertScopeFilter]);

  const perfAlertsCount = PERFORMANCE_ALERT_RULES.filter((a) => a.performanceRelated).length;

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-cyan/30 bg-cyan/5 p-3 text-xs text-muted-foreground">
        <strong className="text-foreground">Static Configuration Inventory (No Live Telemetry):</strong>{' '}
        Metric lifecycle states (<em>instrumented</em>, <em>exported</em>, <em>scraped</em>,{' '}
        <em>dashboarded</em>, <em>alerted</em>) are tracked independently.{' '}
        <code className="font-mono text-cyan">openautomate_worker_telemetry_drops_total</code> is
        emitted via OTLP/Alloy (<code className="font-mono text-amber-700 dark:text-amber-300">scraped: false</code>).
      </div>

      {/* Mode Switcher */}
      <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Observability Inventory Views">
        {(
          [
            {
              id: 'metrics',
              label: `Custom Metrics (${PERFORMANCE_METRICS.length})`,
              Icon: Activity,
            },
            {
              id: 'scrape-jobs',
              label: `Scrape Jobs (${PROMETHEUS_SCRAPE_JOBS.length})`,
              Icon: Radio,
            },
            {
              id: 'dashboards',
              label: `Grafana Dashboards (${PERFORMANCE_DASHBOARDS.length})`,
              Icon: LayoutDashboard,
            },
            {
              id: 'alerts',
              label: `Alert Rules (${perfAlertsCount} perf / ${PERFORMANCE_ALERT_RULES.length} total)`,
              Icon: Bell,
            },
          ] as const
        ).map(({ id, label, Icon }) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={mode === id}
            onClick={() => setMode(id)}
            className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 font-mono text-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
              mode === id
                ? 'border-emerald/55 bg-emerald/15 text-emerald'
                : 'border-border/75 bg-surface/65 text-muted-foreground hover:text-foreground'
            }`}
          >
            <Icon className="h-3.5 w-3.5" aria-hidden="true" />
            <span>{label}</span>
          </button>
        ))}
      </div>

      {/* Mode 1: 42 Custom Micrometer Metrics */}
      {mode === 'metrics' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 gap-2 md:grid-cols-6">
            <label className="relative md:col-span-2">
              <span className="sr-only">Search metrics</span>
              <Search
                className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-muted-foreground"
                aria-hidden="true"
              />
              <input
                type="search"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search metric name, dashboard, alert..."
                className="w-full rounded-lg border border-border bg-background/80 py-2 pl-8 pr-3 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
              />
            </label>

            <select
              aria-label="Filter by module"
              value={moduleFilter}
              onChange={(e) => setModuleFilter(e.target.value as 'all' | 'backend' | 'worker')}
              className="rounded-lg border border-border bg-background/80 px-2 py-2 text-xs text-foreground"
            >
              <option value="all">All Modules</option>
              <option value="backend">backend (41)</option>
              <option value="worker">worker (1)</option>
            </select>

            <select
              aria-label="Filter by metric category"
              value={categoryFilter}
              onChange={(e) =>
                setCategoryFilter(e.target.value as PerformanceMetricEntry['category'] | 'all')
              }
              className="rounded-lg border border-border bg-background/80 px-2 py-2 text-xs text-foreground"
            >
              <option value="all">All Categories</option>
              <option value="virtual-threads">virtual-threads</option>
              <option value="grid-recovery">grid-recovery</option>
              <option value="worker-fleet">worker-fleet</option>
              <option value="execution-dispatch">execution-dispatch</option>
              <option value="playwright-steps">playwright-steps</option>
              <option value="worker-telemetry">worker-telemetry</option>
            </select>

            <select
              aria-label="Filter by scrape status"
              value={scrapeFilter}
              onChange={(e) =>
                setScrapeFilter(e.target.value as 'all' | 'scraped' | 'not-scraped')
              }
              className="rounded-lg border border-border bg-background/80 px-2 py-2 text-xs text-foreground"
            >
              <option value="all">All Scrape States</option>
              <option value="scraped">Scraped (41)</option>
              <option value="not-scraped">Not Scraped (1)</option>
            </select>

            <select
              aria-label="Filter by dashboard or alert status"
              value={`${dashFilter}:${alertFilter}`}
              onChange={(e) => {
                const [d, a] = e.target.value.split(':') as [
                  typeof dashFilter,
                  typeof alertFilter,
                ];
                setDashFilter(d);
                setAlertFilter(a);
              }}
              className="rounded-lg border border-border bg-background/80 px-2 py-2 text-xs text-foreground"
            >
              <option value="all:all">All Dash/Alert</option>
              <option value="dashboarded:all">Dashboarded Only</option>
              <option value="all:alerted">Alerted Only</option>
              <option value="not-dashboarded:not-alerted">Neither Dash nor Alert</option>
            </select>
          </div>

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
            <div
              className="max-h-[540px] space-y-2 overflow-y-auto pr-1 lg:col-span-6"
              role="list"
              aria-label="Custom Java Micrometer Metrics"
            >
              {filteredMetrics.map((m) => {
                const selected = activeMetric?.id === m.id;
                return (
                  <button
                    key={m.id}
                    type="button"
                    role="listitem"
                    aria-current={selected ? 'true' : undefined}
                    onClick={() => onSelectItem?.(m.id)}
                    className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                      selected
                        ? 'border-emerald/55 bg-emerald/10'
                        : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="truncate font-mono text-xs font-semibold text-foreground">
                        {m.metricName}
                      </span>
                      <span className="rounded bg-muted/50 px-1.5 py-0.5 font-mono text-[10px] text-cyan">
                        {m.module} · {m.meterType}
                      </span>
                    </div>
                    <div className="mt-1.5 flex flex-wrap gap-1">
                      <MetricLifecyclePill label="scraped" active={m.scraped} />
                      <MetricLifecyclePill label="dash" active={m.dashboarded} />
                      <MetricLifecyclePill label="alert" active={m.alerted} />
                    </div>
                  </button>
                );
              })}
            </div>

            {activeMetric && (
              <aside
                aria-label="Selected Metric Detail"
                className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-6"
              >
                <div>
                  <div className="font-mono text-[10px] uppercase text-cyan">
                    {activeMetric.module} · {activeMetric.category} · {activeMetric.meterType}
                  </div>
                  <h3 className="mt-1 break-all font-mono text-sm font-bold text-foreground">
                    {activeMetric.metricName}
                  </h3>
                </div>

                <div className="flex flex-wrap gap-1.5">
                  <MetricLifecyclePill label="instrumented" active={activeMetric.instrumented} />
                  <MetricLifecyclePill label="exported" active={activeMetric.exported} />
                  <MetricLifecyclePill label="scraped" active={activeMetric.scraped} />
                  <MetricLifecyclePill label="dashboarded" active={activeMetric.dashboarded} />
                  <MetricLifecyclePill label="alerted" active={activeMetric.alerted} />
                </div>

                <p className="text-xs text-muted-foreground">{activeMetric.transportNote}</p>

                <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                  <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">
                      Grafana Dashboards
                    </div>
                    {activeMetric.dashboardRefs.length === 0 ? (
                      <p className="mt-1 text-[11px] text-muted-foreground">None referenced</p>
                    ) : (
                      <ul className="mt-1 space-y-1 font-mono text-[11px] text-emerald">
                        {activeMetric.dashboardRefs.map((d) => (
                          <li key={d}>• {d}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                  <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">
                      Prometheus Alerts
                    </div>
                    {activeMetric.alertNames.length === 0 ? (
                      <p className="mt-1 text-[11px] text-muted-foreground">None referenced</p>
                    ) : (
                      <ul className="mt-1 space-y-1 font-mono text-[11px] text-amber-700 dark:text-amber-300">
                        {activeMetric.alertNames.map((a) => (
                          <li key={a}>• {a}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                </div>

                <PerformanceSourceReferences refs={activeMetric.sourceRefs} />
              </aside>
            )}
          </div>
        </div>
      )}

      {/* Mode 2: 8 Prometheus Scrape Jobs */}
      {mode === 'scrape-jobs' && (
        <div
          className="grid grid-cols-1 gap-3 md:grid-cols-2"
          role="list"
          aria-label="Prometheus Scrape Jobs"
        >
          {PROMETHEUS_SCRAPE_JOBS.map((job) => (
            <div
              key={job.id}
              role="listitem"
              className="space-y-2 rounded-xl border border-border/80 bg-surface/70 p-4"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-bold text-emerald">{job.jobName}</span>
                <span className="font-mono text-[11px] text-cyan">{job.target}</span>
              </div>
              <p className="text-xs text-muted-foreground">{job.role}</p>
              <PerformanceSourceReferences refs={job.sourceRefs} />
            </div>
          ))}
        </div>
      )}

      {/* Mode 3: 14 Grafana Dashboards */}
      {mode === 'dashboards' && (
        <div
          className="grid grid-cols-1 gap-3 md:grid-cols-2"
          role="list"
          aria-label="Grafana Dashboards"
        >
          {PERFORMANCE_DASHBOARDS.map((dash) => (
            <div
              key={dash.id}
              role="listitem"
              className="space-y-2 rounded-xl border border-border/80 bg-surface/70 p-4"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-bold text-foreground">{dash.title}</span>
                <span className="rounded bg-muted/50 px-1.5 py-0.5 font-mono text-[10px] text-cyan">
                  Static Config
                </span>
              </div>
              <div className="font-mono text-[11px] text-emerald">{dash.fileName}</div>
              <p className="text-xs text-muted-foreground">{dash.primaryFocus}</p>
              <PerformanceSourceReferences refs={dash.sourceRefs} />
            </div>
          ))}
        </div>
      )}

      {/* Mode 4: 20 Alert Rules (13 Performance vs 7 Other) */}
      {mode === 'alerts' && (
        <div className="space-y-3">
          <div className="flex flex-wrap gap-1.5 text-[11px]">
            {(
              [
                { id: 'all', label: `All Alerts (${PERFORMANCE_ALERT_RULES.length})` },
                { id: 'performance-related', label: `Performance & Capacity (${perfAlertsCount})` },
                {
                  id: 'other-reliability',
                  label: `Reliability & Cluster HA (${PERFORMANCE_ALERT_RULES.length - perfAlertsCount})`,
                },
              ] as const
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                onClick={() => setAlertScopeFilter(opt.id)}
                className={`rounded border px-2.5 py-1 font-mono transition-colors ${
                  alertScopeFilter === opt.id
                    ? 'border-emerald/55 bg-emerald/15 text-emerald'
                    : 'border-border/70 bg-background/60 text-muted-foreground hover:text-foreground'
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>

          <div
            className="grid grid-cols-1 gap-3 md:grid-cols-2"
            role="list"
            aria-label="Prometheus Alert Rules"
          >
            {filteredAlerts.map((alert) => (
              <div
                key={alert.id}
                role="listitem"
                className="space-y-2 rounded-xl border border-border/80 bg-surface/70 p-3.5"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-xs font-bold text-foreground">
                    {alert.alertName}
                  </span>
                  <span
                    className={`rounded border px-1.5 py-0.5 font-mono text-[10px] ${
                      alert.severity === 'CRITICAL'
                        ? 'border-rose-500/40 bg-rose-500/15 text-rose-700 dark:text-rose-300'
                        : 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300'
                    }`}
                  >
                    {alert.severity}
                  </span>
                </div>
                <div className="flex flex-wrap gap-1.5 font-mono text-[10px]">
                  <span
                    className={`rounded px-1.5 py-0.5 ${
                      alert.performanceRelated
                        ? 'bg-emerald/15 text-emerald'
                        : 'bg-muted/50 text-muted-foreground'
                    }`}
                  >
                    {alert.performanceRelated ? 'performance-related' : 'reliability / cluster-ha'}
                  </span>
                  <span className="rounded bg-muted/50 px-1.5 py-0.5 text-cyan">
                    {alert.category}
                  </span>
                </div>
                <PerformanceSourceReferences refs={alert.sourceRefs} />
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};

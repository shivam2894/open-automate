import React, { useMemo } from 'react';
import {
  Activity,
  AlertTriangle,
  Cpu,
  FileCode2,
  Gauge,
  Scale,
  ShieldAlert,
  Stethoscope,
  Terminal,
} from 'lucide-react';
import {
  LOAD_TEST_SCRIPTS,
  PERFORMANCE_ALERT_RULES,
  PERFORMANCE_COMPONENTS,
  PERFORMANCE_DASHBOARDS,
  PERFORMANCE_FAILURE_SCENARIOS,
  PERFORMANCE_METRICS,
  PERFORMANCE_PLAYBOOKS,
  PROMETHEUS_SCRAPE_JOBS,
  SCALABILITY_DIMENSIONS,
  STAGE15_FINDINGS,
} from '../../../../data/architecture-guide/performance';
import {
  FINDING_SEVERITY_CLASSES,
  PerformanceSourceReferences,
  Stage15UnknownCapacityBanner,
} from './PerformanceSharedPrimitives';

interface PerformanceOverviewProps {
  selectedItemId?: string | null;
  onSelectFinding?: (findingId: string) => void;
  onNavigateView?: (
    sub: 'architecture' | 'load-tests' | 'metrics' | 'scalability' | 'troubleshooting' | 'playbooks',
    itemId?: string
  ) => void;
}

export const PerformanceOverview: React.FC<PerformanceOverviewProps> = ({
  selectedItemId,
  onSelectFinding,
  onNavigateView,
}) => {
  const perfAlertCount = useMemo(
    () => PERFORMANCE_ALERT_RULES.filter((a) => a.performanceRelated).length,
    []
  );

  const selectedFinding = useMemo(() => {
    if (selectedItemId) {
      const found = STAGE15_FINDINGS.find((f) => f.id === selectedItemId);
      if (found) return found;
    }
    return STAGE15_FINDINGS[0];
  }, [selectedItemId]);

  return (
    <div className="space-y-6">
      <Stage15UnknownCapacityBanner />

      {/* Compact KPI Summary Cards */}
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <button
          type="button"
          onClick={() => onNavigateView?.('architecture')}
          className="rounded-xl border border-border/80 bg-surface/70 p-4 text-left transition-colors hover:border-emerald/45 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <Cpu className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
            <span>Architecture Areas</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-foreground">
            {PERFORMANCE_COMPONENTS.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            Control Plane, Workers, Playwright, Postgres, Dual Redis, RabbitMQ, Telemetry
          </div>
        </button>

        <button
          type="button"
          onClick={() => onNavigateView?.('load-tests')}
          className="rounded-xl border border-border/80 bg-surface/70 p-4 text-left transition-colors hover:border-emerald/45 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <FileCode2 className="h-3.5 w-3.5 text-amber-700 dark:text-amber-300" aria-hidden="true" />
            <span>Load-Test Scripts</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-amber-700 dark:text-amber-300">
            {LOAD_TEST_SCRIPTS.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            4 k6 scenarios + 1 preflight · 0 retained runs
          </div>
        </button>

        <button
          type="button"
          onClick={() => onNavigateView?.('metrics')}
          className="rounded-xl border border-border/80 bg-surface/70 p-4 text-left transition-colors hover:border-emerald/45 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <Activity className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
            <span>Metrics &amp; Observability</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-foreground">
            {PERFORMANCE_METRICS.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            {PROMETHEUS_SCRAPE_JOBS.length} scrape jobs · {PERFORMANCE_DASHBOARDS.length} dashboards ·{' '}
            {perfAlertCount}/{PERFORMANCE_ALERT_RULES.length} perf alerts
          </div>
        </button>

        <button
          type="button"
          onClick={() => onNavigateView?.('scalability')}
          className="rounded-xl border border-border/80 bg-surface/70 p-4 text-left transition-colors hover:border-emerald/45 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <Scale className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
            <span>Scalability &amp; Ops</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-foreground">
            {SCALABILITY_DIMENSIONS.length} / {PERFORMANCE_FAILURE_SCENARIOS.length} /{' '}
            {PERFORMANCE_PLAYBOOKS.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            6 dimensions · 7 failure scenarios · 7 playbooks
          </div>
        </button>
      </div>

      {/* 7 Architecture Components Summary */}
      <div className="space-y-3">
        <div className="flex items-center justify-between gap-2">
          <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-muted-foreground">
            Seven Performance-Sensitive Architecture Areas
          </h3>
          <button
            type="button"
            onClick={() => onNavigateView?.('architecture')}
            className="font-mono text-[11px] text-cyan hover:underline"
          >
            Open Interactive Topology →
          </button>
        </div>
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2 lg:grid-cols-3">
          {PERFORMANCE_COMPONENTS.map((comp) => (
            <div
              key={comp.id}
              className="rounded-xl border border-border/75 bg-surface/65 p-3.5 space-y-2"
            >
              <div className="text-xs font-semibold text-foreground">{comp.name}</div>
              <p className="text-[11px] leading-relaxed text-muted-foreground">{comp.summary}</p>
              <div className="space-y-1">
                {comp.concurrencyControls.slice(0, 2).map((ctrl) => (
                  <div key={ctrl} className="font-mono text-[10px] text-emerald">
                    • {ctrl}
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* Inherited Stage 15A Findings Explorer (F15A-01..F15A-06) */}
      <section aria-label="Stage 15A Performance Findings" className="space-y-3">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <ShieldAlert className="h-4 w-4 text-amber-700 dark:text-amber-300" aria-hidden="true" />
            <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-amber-700 dark:text-amber-300">
              Preserved Stage 15A Findings ({STAGE15_FINDINGS.length})
            </h3>
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => onNavigateView?.('troubleshooting')}
              className="inline-flex items-center gap-1 rounded border border-border bg-surface-elevated px-2.5 py-1 font-mono text-[10px] text-foreground hover:border-cyan/45"
            >
              <Stethoscope className="h-3 w-3 text-cyan" aria-hidden="true" />
              <span>7 Failure Scenarios</span>
            </button>
            <button
              type="button"
              onClick={() => onNavigateView?.('playbooks')}
              className="inline-flex items-center gap-1 rounded border border-border bg-surface-elevated px-2.5 py-1 font-mono text-[10px] text-foreground hover:border-emerald/45"
            >
              <Terminal className="h-3 w-3 text-emerald" aria-hidden="true" />
              <span>7 Playbooks</span>
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
          <div
            className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:col-span-6"
            role="list"
            aria-label="Stage 15A Findings"
          >
            {STAGE15_FINDINGS.map((finding) => {
              const selected = selectedFinding.id === finding.id;
              return (
                <button
                  key={finding.id}
                  type="button"
                  role="listitem"
                  aria-current={selected ? 'true' : undefined}
                  onClick={() => onSelectFinding?.(finding.id)}
                  className={`rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-400/70 ${
                    selected
                      ? 'border-amber-400/70 bg-amber-500/15'
                      : 'border-border/75 bg-surface/65 hover:border-amber-500/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono text-xs font-bold text-foreground">
                      {finding.id}
                    </span>
                    <span
                      className={`rounded border px-1.5 py-0.5 font-mono text-[10px] uppercase ${FINDING_SEVERITY_CLASSES[finding.severity]}`}
                    >
                      {finding.severity}
                    </span>
                  </div>
                  <div className="mt-1 text-xs font-medium text-foreground">{finding.title}</div>
                  <div className="mt-1.5 font-mono text-[10px] text-muted-foreground">
                    Open · {finding.confidence}
                  </div>
                </button>
              );
            })}
          </div>

          <aside
            aria-label="Selected Stage 15A Finding Detail"
            className="space-y-3 rounded-xl border border-amber-500/35 bg-surface/70 p-4 lg:col-span-6"
          >
            <div className="flex items-center justify-between gap-2">
              <span className="flex items-center gap-1.5 font-mono text-xs font-bold text-amber-700 dark:text-amber-300">
                <AlertTriangle className="h-4 w-4" aria-hidden="true" />
                <span>{selectedFinding.id}</span>
              </span>
              <span
                className={`rounded border px-2 py-0.5 font-mono text-[10px] uppercase ${FINDING_SEVERITY_CLASSES[selectedFinding.severity]}`}
              >
                {selectedFinding.severity} · {selectedFinding.confidence}
              </span>
            </div>
            <h4 className="text-sm font-semibold text-foreground">{selectedFinding.title}</h4>
            <p className="text-xs leading-relaxed text-muted-foreground">
              {selectedFinding.summary}
            </p>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <div className="rounded-lg border border-border/70 bg-background/60 p-2.5 text-xs">
                <div className="font-mono text-[10px] uppercase text-muted-foreground">Impact</div>
                <p className="mt-1 text-foreground">{selectedFinding.impact}</p>
              </div>
              <div className="rounded-lg border border-border/70 bg-background/60 p-2.5 text-xs">
                <div className="font-mono text-[10px] uppercase text-muted-foreground">
                  Recommended Action
                </div>
                <p className="mt-1 text-foreground">{selectedFinding.recommendedAction}</p>
              </div>
            </div>
            <PerformanceSourceReferences refs={selectedFinding.sourceRefs} />
          </aside>
        </div>
      </section>

      {/* Explicit Unknown Capacities Quick Summary */}
      <div className="rounded-xl border border-border/80 bg-surface/60 p-4">
        <div className="flex items-center gap-2 font-mono text-xs font-semibold uppercase tracking-wider text-cyan">
          <Gauge className="h-4 w-4" aria-hidden="true" />
          <span>Explicitly Unknown Capacities (Unbenchmarked)</span>
        </div>
        <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3 text-xs text-muted-foreground">
          <div>• Maximum supported concurrent workers: <strong className="text-amber-700 dark:text-amber-300">Unknown</strong></div>
          <div>• Max concurrent Playwright browsers/host: <strong className="text-amber-700 dark:text-amber-300">Unknown</strong></div>
          <div>• Sustained HTTP RPS &amp; p95/p99 latency: <strong className="text-amber-700 dark:text-amber-300">Unknown</strong></div>
          <div>• Production HikariCP saturation point: <strong className="text-amber-700 dark:text-amber-300">Not established</strong></div>
          <div>• Redis STOMP fanout subscriber limit: <strong className="text-amber-700 dark:text-amber-300">Unknown</strong></div>
          <div>• RabbitMQ sustained msg/sec limit: <strong className="text-amber-700 dark:text-amber-300">Unknown</strong></div>
        </div>
      </div>
    </div>
  );
};

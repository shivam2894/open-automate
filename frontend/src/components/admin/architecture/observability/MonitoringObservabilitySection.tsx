import React, { useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  BarChart3,
  FileText,
  GitBranch,
  HeartPulse,
  LayoutDashboard,
  Search,
  ShieldAlert,
  Stethoscope,
  Workflow,
} from 'lucide-react';
import {
  ALERT_ROUTINGS,
  ALERT_RULES,
  CONFIGURATION_ENTRIES,
  EXECUTION_OBSERVABILITY_STAGES,
  GRAFANA_DASHBOARDS,
  HEALTH_CHECKS,
  LOGGING_COMPONENTS,
  METRIC_DEFINITIONS,
  OBSERVABILITY_COMPONENTS,
  OBSERVABILITY_FINDINGS,
  RECORDING_RULES,
  TRACE_BOUNDARIES,
  TRACE_CONFIGURATIONS,
  TROUBLESHOOTING_SCENARIOS,
  validateStage9Metadata,
  type LearningLevel,
  type Stage9SubSectionId,
} from '../../../../data/architecture-guide';
import { ObservabilityOverviewExplorer } from './ObservabilityOverviewExplorer';
import { MetricsExplorer } from './MetricsExplorer';
import { DistributedTracingExplorer } from './DistributedTracingExplorer';
import { LoggingPipelineExplorer } from './LoggingPipelineExplorer';
import { GrafanaDashboardExplorer } from './GrafanaDashboardExplorer';
import { AlertingRulesExplorer } from './AlertingRulesExplorer';
import { HealthReadinessExplorer } from './HealthReadinessExplorer';
import { ExecutionObservabilityExplorer } from './ExecutionObservabilityExplorer';
import { TelemetrySecurityExplorer } from './TelemetrySecurityExplorer';
import { ObservabilityTroubleshootingExplorer } from './ObservabilityTroubleshootingExplorer';

interface MonitoringObservabilitySectionProps {
  activeSubSection: Stage9SubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage9SubSectionId, itemId?: string | null) => void;
  onOpenStage?: (tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config', sub?: string, itemId?: string) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage9SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'Overview', Icon: Activity },
  { id: 'metrics', label: 'Metrics', Icon: BarChart3 },
  { id: 'tracing', label: 'Distributed Tracing', Icon: GitBranch },
  { id: 'logging', label: 'Logging Pipeline', Icon: FileText },
  { id: 'dashboards', label: 'Grafana Dashboards', Icon: LayoutDashboard },
  { id: 'rules-alerts', label: 'Recording & Alerts', Icon: AlertTriangle },
  { id: 'health', label: 'Health & Readiness', Icon: HeartPulse },
  { id: 'execution', label: 'Execution Telemetry', Icon: Workflow },
  { id: 'security', label: 'Telemetry Security', Icon: ShieldAlert },
  { id: 'troubleshooting', label: 'Troubleshooting', Icon: Stethoscope },
];

export const MonitoringObservabilitySection: React.FC<MonitoringObservabilitySectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenStage,
}) => {
  const [learningLevel, setLearningLevel] = useState<LearningLevel>('engineer');
  const [quickSearch, setQuickSearch] = useState('');

  const validation = useMemo(
    () =>
      validateStage9Metadata({
        components: OBSERVABILITY_COMPONENTS,
        metrics: METRIC_DEFINITIONS,
        traceConfigs: TRACE_CONFIGURATIONS,
        traceBoundaries: TRACE_BOUNDARIES,
        loggingComponents: LOGGING_COMPONENTS,
        dashboards: GRAFANA_DASHBOARDS,
        recordingRules: RECORDING_RULES,
        alertRules: ALERT_RULES,
        alertRoutings: ALERT_ROUTINGS,
        healthChecks: HEALTH_CHECKS,
        executionStages: EXECUTION_OBSERVABILITY_STAGES,
        findings: OBSERVABILITY_FINDINGS,
        troubleshootingScenarios: TROUBLESHOOTING_SCENARIOS,
        validConfigIds: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
      }),
    []
  );

  const searchResults = useMemo(() => {
    const q = quickSearch.trim().toLowerCase();
    if (!q) return [];
    const hits: Array<{ id: string; label: string; kind: string; sub: Stage9SubSectionId }> = [];
    for (const m of METRIC_DEFINITIONS) {
      if (m.name.toLowerCase().includes(q) || m.displayName.toLowerCase().includes(q)) {
        hits.push({ id: m.id, label: m.name, kind: 'Metric', sub: 'metrics' });
      }
    }
    for (const d of GRAFANA_DASHBOARDS) {
      if (d.title.toLowerCase().includes(q) || d.uid.toLowerCase().includes(q) || d.jsonPath.toLowerCase().includes(q)) {
        hits.push({ id: d.id, label: `${d.title} (${d.uid})`, kind: 'Dashboard', sub: 'dashboards' });
      }
    }
    for (const r of RECORDING_RULES) {
      if (r.name.toLowerCase().includes(q)) {
        hits.push({ id: r.id, label: r.name, kind: 'Recording Rule', sub: 'rules-alerts' });
      }
    }
    for (const a of ALERT_RULES) {
      if (a.name.toLowerCase().includes(q) || a.summary.toLowerCase().includes(q)) {
        hits.push({ id: a.id, label: `${a.name} [${a.severity}]`, kind: 'Alert Rule', sub: 'rules-alerts' });
      }
    }
    for (const h of HEALTH_CHECKS) {
      if (h.name.toLowerCase().includes(q)) {
        hits.push({ id: h.id, label: h.name, kind: 'Health Check', sub: 'health' });
      }
    }
    for (const t of TROUBLESHOOTING_SCENARIOS) {
      if (t.title.toLowerCase().includes(q) || t.symptoms.toLowerCase().includes(q)) {
        hits.push({ id: t.id, label: t.title, kind: 'Troubleshooting', sub: 'troubleshooting' });
      }
    }
    return hits.slice(0, 12);
  }, [quickSearch]);

  return (
    <div className="space-y-5" data-testid="monitoring-observability-section">
      {/* Header + Learning Level */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-base font-semibold text-slate-100">
              Stage 9 — Monitoring &amp; Observability Explorer
            </h1>
            <p className="text-xs text-slate-400 mt-0.5">
              {validation.counts.components} components • {validation.counts.dashboards} dashboards (
              {validation.counts.totalDashboardPanels} panels) • {validation.counts.recordingRules}{' '}
              recording rules • {validation.counts.alertRules} alerts ({validation.counts.criticalAlerts}{' '}
              CRITICAL, {validation.counts.warningAlerts} WARNING) •{' '}
              {validation.counts.troubleshootingScenarios} diagnostic trees
            </p>
          </div>
          <div
            className="flex items-center gap-1.5"
            role="group"
            aria-label="Observability explanation depth"
          >
            {(['understand', 'explore', 'engineer'] as const).map((lvl) => (
              <button
                key={lvl}
                type="button"
                onClick={() => setLearningLevel(lvl)}
                className={`rounded-lg px-2.5 py-1 text-xs capitalize transition-colors active:scale-[0.97] ${
                  learningLevel === lvl
                    ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                    : 'bg-slate-800/70 border border-slate-700 text-slate-300 hover:bg-slate-800'
                }`}
              >
                {lvl}
              </button>
            ))}
          </div>
        </div>

        {/* Learning-Level Context Banner */}
        <div className="rounded-lg border border-slate-800 bg-slate-950/60 px-3 py-2 text-xs text-slate-300">
          {learningLevel === 'understand' && (
            <span>
              <strong>Understand:</strong> OpenAutomate separates telemetry into{' '}
              <em>Metrics</em> (Prometheus scrapes + host textfiles), <em>Logs</em> (Log4j2/Logback →
              OTLP → Alloy → Loki), and <em>Traces</em> (OpenTelemetry SDK → Alloy tail sampler →
              Tempo).
            </span>
          )}
          {learningLevel === 'explore' && (
            <span>
              <strong>Explore:</strong> Browse all 14 Grafana dashboards, 27 recording rules, 20 alerts,
              and Local vs. Grid execution telemetry stages with source-backed evidence labels.
            </span>
          )}
          {learningLevel === 'engineer' && (
            <span>
              <strong>Engineer:</strong> Inspect exact Java emitters, non-exported worker metrics,
              W3C traceparent/MDC propagation across HTTP, RabbitMQ, and Grid Workers, log-redaction gaps, and 16 diagnostic trees.
            </span>
          )}
        </div>

        {/* Quick Observability Search */}
        <div className="relative">
          <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
          <input
            type="search"
            value={quickSearch}
            onChange={(e) => setQuickSearch(e.target.value)}
            placeholder="Search Stage 9 metrics, dashboards, UIDs, recording rules, alerts, health checks, or scenarios..."
            aria-label="Search observability catalog"
            className="w-full rounded-lg border border-slate-700 bg-slate-950/70 pl-9 pr-3 py-2 text-xs text-slate-100 placeholder:text-slate-500 focus:border-sky-400 focus:outline-none"
          />
          {searchResults.length > 0 && (
            <div
              role="listbox"
              aria-label="Observability search results"
              className="mt-2 max-h-56 overflow-y-auto rounded-lg border border-slate-700 bg-slate-950 p-1.5 space-y-1"
            >
              {searchResults.map((hit) => (
                <button
                  key={`${hit.kind}-${hit.id}`}
                  type="button"
                  onClick={() => {
                    onNavigateSubSection(hit.sub, hit.id);
                    setQuickSearch('');
                  }}
                  className="w-full flex items-center justify-between rounded px-2.5 py-1.5 text-left text-xs text-slate-200 hover:bg-slate-800/80"
                >
                  <span className="truncate font-mono">{hit.label}</span>
                  <span className="ml-2 shrink-0 rounded bg-slate-800 px-1.5 py-0.5 text-[10px] text-sky-300">
                    {hit.kind}
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Sub-Navigation */}
      <nav
        aria-label="Monitoring and observability sub-sections"
        className="flex flex-wrap gap-2 border-b border-slate-800 pb-3"
      >
        {SUB_TABS.map(({ id, label, Icon }) => {
          const active = activeSubSection === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onNavigateSubSection(id, null)}
              aria-current={active ? 'page' : undefined}
              className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition-colors active:scale-[0.97] ${
                active
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                  : 'bg-slate-900/60 border border-slate-800 text-slate-300 hover:bg-slate-800/80'
              }`}
            >
              <Icon className="h-3.5 w-3.5" />
              {label}
            </button>
          );
        })}
      </nav>

      {activeSubSection === 'overview' && (
        <ObservabilityOverviewExplorer
          components={OBSERVABILITY_COMPONENTS}
          selectedId={selectedItemId}
          onSelect={(id) => onNavigateSubSection('overview', id)}
          onOpenStage={onOpenStage}
        />
      )}
      {activeSubSection === 'metrics' && (
        <MetricsExplorer
          metrics={METRIC_DEFINITIONS}
          selectedId={selectedItemId}
          onNavigateSub={onNavigateSubSection}
        />
      )}
      {activeSubSection === 'tracing' && (
        <DistributedTracingExplorer
          configs={TRACE_CONFIGURATIONS}
          boundaries={TRACE_BOUNDARIES}
          onOpenStage={onOpenStage}
        />
      )}
      {activeSubSection === 'logging' && (
        <LoggingPipelineExplorer components={LOGGING_COMPONENTS} />
      )}
      {activeSubSection === 'dashboards' && (
        <GrafanaDashboardExplorer
          dashboards={GRAFANA_DASHBOARDS}
          selectedId={selectedItemId}
          onNavigateSub={onNavigateSubSection}
        />
      )}
      {activeSubSection === 'rules-alerts' && (
        <AlertingRulesExplorer
          recordingRules={RECORDING_RULES}
          alertRules={ALERT_RULES}
          routings={ALERT_ROUTINGS}
          selectedId={selectedItemId}
          onNavigateSub={onNavigateSubSection}
        />
      )}
      {activeSubSection === 'health' && (
        <HealthReadinessExplorer checks={HEALTH_CHECKS} onOpenStage={onOpenStage} />
      )}
      {activeSubSection === 'execution' && (
        <ExecutionObservabilityExplorer
          stages={EXECUTION_OBSERVABILITY_STAGES}
          onNavigateSub={onNavigateSubSection}
          onOpenStage={onOpenStage}
        />
      )}
      {activeSubSection === 'security' && (
        <TelemetrySecurityExplorer findings={OBSERVABILITY_FINDINGS} onOpenStage={onOpenStage} />
      )}
      {activeSubSection === 'troubleshooting' && (
        <ObservabilityTroubleshootingExplorer
          scenarios={TROUBLESHOOTING_SCENARIOS}
          selectedId={selectedItemId}
          onNavigateSub={onNavigateSubSection}
        />
      )}
    </div>
  );
};

export default MonitoringObservabilitySection;

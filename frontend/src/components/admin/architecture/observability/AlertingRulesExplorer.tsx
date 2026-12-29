import React, { useMemo, useState } from 'react';
import type {
  AlertRouting,
  AlertRule,
  RecordingRule,
  Stage9SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface AlertingRulesExplorerProps {
  recordingRules: readonly RecordingRule[];
  alertRules: readonly AlertRule[];
  routings: readonly AlertRouting[];
  selectedId: string | null;
  onNavigateSub: (sub: Stage9SubSectionId, itemId?: string | null) => void;
}

export const AlertingRulesExplorer: React.FC<AlertingRulesExplorerProps> = ({
  recordingRules,
  alertRules,
  routings,
  selectedId,
  onNavigateSub,
}) => {
  const initialMode = selectedId?.startsWith('rr-') ? 'recording' : 'alerts';
  const [mode, setMode] = useState<'alerts' | 'recording'>(initialMode);
  const [severityFilter, setSeverityFilter] = useState<'all' | 'CRITICAL' | 'WARNING'>('all');

  const filteredAlerts = useMemo(
    () => alertRules.filter((a) => severityFilter === 'all' || a.severity === severityFilter),
    [alertRules, severityFilter]
  );

  return (
    <div className="space-y-4" data-testid="stage9-rules-alerts-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-3 text-xs text-foreground/85">
        <strong>Pipeline Distinction:</strong> Rule definition (YAML in Git) ≠ Prometheus evaluation
        (1m interval) ≠ Alert firing (<code>for</code> elapsed) ≠ Alertmanager routing ≠ Verified
        webhook delivery.
      </div>

      {/* Logical Alertmanager Routing */}
      {routings.map((rt) => (
        <div key={rt.id} className="rounded-xl border border-border bg-card/85 p-3.5 space-y-1.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-xs font-semibold text-foreground">{rt.name}</span>
            <span className="rounded bg-amber-500/20 px-2 py-0.5 text-[10px] font-mono text-amber-700 dark:text-amber-300">
              runtime delivery verified: {String(rt.deliveryVerifiedAtRuntime)}
            </span>
          </div>
          <div className="text-xs text-foreground/85">{rt.deliveryPath}</div>
          <div className="text-[11px] text-muted-foreground">
            group_by: [{rt.groupBy.join(', ')}] • wait {rt.groupWait} • interval {rt.groupInterval} • repeat {rt.repeatInterval}
          </div>
          <SourceRefList refs={rt.sourceFiles} />
        </div>
      ))}

      {/* View Switcher */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => setMode('alerts')}
            className={`rounded-lg px-3 py-1.5 text-xs font-medium ${
              mode === 'alerts'
                ? 'bg-sky-500/20 border border-sky-400/50 text-sky-800 dark:text-sky-200'
                : 'bg-card border border-border text-foreground/85'
            }`}
          >
            Alert Rules ({alertRules.length})
          </button>
          <button
            type="button"
            onClick={() => setMode('recording')}
            className={`rounded-lg px-3 py-1.5 text-xs font-medium ${
              mode === 'recording'
                ? 'bg-sky-500/20 border border-sky-400/50 text-sky-800 dark:text-sky-200'
                : 'bg-card border border-border text-foreground/85'
            }`}
          >
            Recording Rules ({recordingRules.length})
          </button>
        </div>

        {mode === 'alerts' && (
          <select
            aria-label="Filter alerts by severity"
            value={severityFilter}
            onChange={(e) => setSeverityFilter(e.target.value as 'all' | 'CRITICAL' | 'WARNING')}
            className="rounded-lg border border-border bg-surface/80 px-3 py-1.5 text-xs text-foreground"
          >
            <option value="all">All Severities ({alertRules.length})</option>
            <option value="CRITICAL">CRITICAL ({alertRules.filter((a) => a.severity === 'CRITICAL').length})</option>
            <option value="WARNING">WARNING ({alertRules.filter((a) => a.severity === 'WARNING').length})</option>
          </select>
        )}
      </div>

      {mode === 'alerts' ? (
        <div className="space-y-2.5">
          {filteredAlerts.map((a) => (
            <div
              key={a.id}
              className={`rounded-xl border p-3.5 space-y-1.5 ${
                selectedId === a.id
                  ? 'border-sky-400 bg-sky-500/10'
                  : 'border-border bg-card/85'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-foreground">{a.name}</span>
                <div className="flex items-center gap-1.5">
                  <span
                    className={`rounded px-1.5 py-0.5 text-[10px] font-mono ${
                      a.severity === 'CRITICAL'
                        ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/40'
                        : 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/40'
                    }`}
                  >
                    {a.severity} · for {a.forDuration}
                  </span>
                </div>
              </div>
              <div className="text-xs text-foreground/85">{a.summary}</div>
              <div className="rounded bg-surface/80 p-2 font-mono text-[11px] text-sky-800 dark:text-sky-200">
                {a.expression}
              </div>
              <div className="text-[11px] text-muted-foreground">{a.plainLanguage}</div>
              <div className="flex flex-wrap gap-1.5">
                {a.dependsOnMetrics.map((mId) => (
                  <button
                    key={mId}
                    type="button"
                    onClick={() => onNavigateSub('metrics', mId)}
                    className="rounded bg-surface-raised px-2 py-0.5 text-[10px] text-emerald-700 dark:text-emerald-300 hover:bg-surface-raised"
                  >
                    Metric {mId} →
                  </button>
                ))}
                {a.dependsOnRules.map((rId) => (
                  <button
                    key={rId}
                    type="button"
                    onClick={() => {
                      setMode('recording');
                      onNavigateSub('rules-alerts', rId);
                    }}
                    className="rounded bg-surface-raised px-2 py-0.5 text-[10px] text-sky-700 dark:text-sky-300 hover:bg-surface-raised"
                  >
                    Rule {rId} →
                  </button>
                ))}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <div className="space-y-2.5">
          {recordingRules.map((r) => (
            <div
              key={r.id}
              className={`rounded-xl border p-3.5 space-y-1.5 ${
                selectedId === r.id
                  ? 'border-sky-400 bg-sky-500/10'
                  : 'border-border bg-card/85'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-foreground">{r.name}</span>
                <span className="rounded bg-surface-raised px-1.5 py-0.5 text-[10px] font-mono text-foreground/85">
                  {r.group}
                </span>
              </div>
              <div className="rounded bg-surface/80 p-2 font-mono text-[11px] text-sky-800 dark:text-sky-200">
                {r.expression}
              </div>
              <div className="text-xs text-foreground/85">{r.plainLanguage}</div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

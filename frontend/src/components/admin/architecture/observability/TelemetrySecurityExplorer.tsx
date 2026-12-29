import React from 'react';
import type { ObservabilityFinding } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface TelemetrySecurityExplorerProps {
  findings: readonly ObservabilityFinding[];
  onOpenStage?: (tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config', sub?: string, itemId?: string) => void;
}

export const TelemetrySecurityExplorer: React.FC<TelemetrySecurityExplorerProps> = ({
  findings,
  onOpenStage,
}) => {
  return (
    <div className="space-y-4" data-testid="stage9-security-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-2 text-xs text-foreground/85">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold text-foreground">
            Telemetry Endpoint Isolation &amp; Nginx Controls
          </h2>
          {onOpenStage && (
            <button
              type="button"
              onClick={() => onOpenStage('security', 'infrastructure')}
              className="text-xs text-sky-400 hover:underline"
            >
              Open Security Architecture (Stage 7) →
            </button>
          )}
        </div>
        <ul className="list-disc pl-4 space-y-1">
          <li>
            <strong>Management Port 8081:</strong> <code>/actuator/prometheus</code> is permitted
            only when <code>request.getLocalPort() == managementServerPort</code>; other{' '}
            <code>/actuator/**</code> require <code>ROLE_ADMIN</code> or <code>ROLE_DEV_ADMIN</code>.
          </li>
          <li>
            <strong>Nginx Ingress:</strong> <code>/grafana/</code> requires{' '}
            <code>auth_request /api/v1/auth/verify-dev-admin</code> and strips spoofed headers;{' '}
            <code>/api/v1/incidents/webhook</code> and non-health <code>/actuator/</code> paths
            return <code>403</code> externally. Prometheus, Loki, Tempo, and Alertmanager have no
            Nginx ingress routes.
          </li>
          <li>
            <strong>Exporter Resilience:</strong> Blank <code>OTEL_EXPORTER_OTLP_ENDPOINT</code>{' '}
            falls back cleanly to <code>OpenTelemetry.noop()</code>; Worker exports use a bounded
            256-item queue with <code>InstrumentedDiscardOldestPolicy</code>.
          </li>
        </ul>
      </div>

      <div className="space-y-3">
        <h2 className="text-sm font-semibold text-foreground">
          Open Observability Findings &amp; Security Gaps ({findings.length})
        </h2>
        {findings.map((f) => (
          <div key={f.id} className="rounded-xl border border-border bg-card/85 p-4 space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs font-semibold text-foreground">{f.title}</span>
              <span
                className={`rounded px-2 py-0.5 text-[10px] font-mono ${
                  f.severity === 'HIGH'
                    ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/40'
                    : 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/40'
                }`}
              >
                {f.severity} · {f.status}
              </span>
            </div>
            <p className="text-xs text-foreground/85">{f.summary}</p>
            <div className="text-[11px] text-muted-foreground">
              <strong>Impact:</strong> {f.impact}
            </div>
            {f.crossLinkStage && onOpenStage && (
              <button
                type="button"
                onClick={() =>
                  onOpenStage(f.crossLinkStage === 'stage-7' ? 'security' : 'config')
                }
                className="text-xs text-sky-400 hover:underline"
              >
                Cross-link {f.crossLinkStage.toUpperCase()} →
              </button>
            )}
            <SourceRefList refs={f.sourceFiles} />
          </div>
        ))}
      </div>
    </div>
  );
};

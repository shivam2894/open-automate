import React from 'react';
import type { LoggingComponent } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface LoggingPipelineExplorerProps {
  components: readonly LoggingComponent[];
}

export const LoggingPipelineExplorer: React.FC<LoggingPipelineExplorerProps> = ({
  components,
}) => {
  return (
    <div className="space-y-4" data-testid="stage9-logging-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-3 text-xs text-foreground/85">
        <strong>Implemented Pipeline:</strong> Application (Log4j2 on Control Plane; Logback on
        Worker) → OTLP Log Appenders (<code>/v1/logs</code>) → Grafana Alloy → Grafana Loki (TSDB
        v13, 14d retention) → Grafana (<code>oam-loki-logs</code>). <strong>No Promtail and no ELK
        stack</strong> exist in the repository.
      </div>

      <div className="space-y-3">
        {components.map((c, idx) => (
          <div key={c.id} className="rounded-xl border border-border bg-card/85 p-4 space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <span className="rounded bg-sky-500/20 px-2 py-0.5 text-[10px] font-mono text-sky-700 dark:text-sky-300">
                  Stage {idx + 1} · {c.stage}
                </span>
                <h2 className="text-sm font-semibold text-foreground">{c.name}</h2>
              </div>
              <span className="rounded bg-surface-raised px-2 py-0.5 text-[10px] font-mono text-emerald-700 dark:text-emerald-300">
                {c.evidenceStatus}
              </span>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs text-foreground/85">
              <div><strong>Format:</strong> {c.logFormat}</div>
              <div><strong>Destination:</strong> {c.destination}</div>
              <div><strong>Rotation / Retention:</strong> {c.retentionOrRotation}</div>
              <div><strong>MDC / Correlation:</strong> {c.mdcSupport}</div>
              <div><strong>Security:</strong> {c.securityNotes}</div>
              <div><strong>Failure Behavior:</strong> {c.failureBehavior}</div>
            </div>
            <SourceRefList refs={c.sourceFiles} />
          </div>
        ))}
      </div>
    </div>
  );
};

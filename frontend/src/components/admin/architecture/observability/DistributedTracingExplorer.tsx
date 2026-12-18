import React from 'react';
import type { TraceBoundary, TraceConfiguration } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DistributedTracingExplorerProps {
  configs: readonly TraceConfiguration[];
  boundaries: readonly TraceBoundary[];
  onOpenStage?: (tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config', sub?: string, itemId?: string) => void;
}

export const DistributedTracingExplorer: React.FC<DistributedTracingExplorerProps> = ({
  configs,
  boundaries,
  onOpenStage,
}) => {
  return (
    <div className="space-y-4" data-testid="stage9-tracing-explorer">
      <div className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 p-3 text-xs text-emerald-800 dark:text-emerald-200">
        <strong>W3C Trace Context Propagation:</strong> Control Plane &amp; Worker propagate W3C{' '}
        <code>traceparent</code> across HTTP ingress (<code>W3CTraceContextPropagator</code>),
        RabbitMQ Outbox/Inbox (<code>PRODUCER</code>/<code>CONSUMER</code> spans),{' '}
        <code>ExecutionAssignmentPackage</code> polling, and outbound Worker HTTPS reporting,
        linking <code>worker.execution</code> and <code>worker.step.*</code> as child spans of the
        Control Plane trace (Local <code>ExecutionService</code> still uses Log4j2 MDC without OTel spans).
      </div>

      {/* Identifier Distinction */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        {[
          { label: 'Trace ID (OTel)', desc: '128-bit W3C trace ID shared end-to-end across Control Plane HTTP ingress, RabbitMQ, and Grid Worker execution.' },
          { label: 'Span ID (OTel)', desc: '64-bit span ID for an HTTP SERVER span, RabbitMQ PRODUCER/CONSUMER span, or worker.step.<ACTION> child span.' },
          { label: 'Execution ID', desc: 'Domain UUID identifying a test execution across Control Plane DB, Worker HTTPS/MDC, Redis Pub/Sub, and STOMP.' },
          { label: 'Correlation ID', desc: 'X-Correlation-ID / LoggingContext ThreadContext token propagated across Control Plane async tasks.' },
        ].map((item) => (
          <div key={item.label} className="rounded-xl border border-border bg-card/85 p-3">
            <div className="text-xs font-semibold text-sky-700 dark:text-sky-300">{item.label}</div>
            <p className="mt-1 text-[11px] text-foreground/85">{item.desc}</p>
          </div>
        ))}
      </div>

      {/* SDK Configurations */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {configs.map((cfg) => (
          <div key={cfg.id} className="rounded-xl border border-border bg-card/85 p-4 space-y-2">
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold text-foreground">{cfg.component}</h2>
              <span className="rounded bg-surface-raised px-2 py-0.5 text-[10px] font-mono text-emerald-700 dark:text-emerald-300">
                {cfg.evidenceStatus}
              </span>
            </div>
            <div className="text-xs text-foreground/85"><strong>SDK:</strong> {cfg.sdk}</div>
            <div className="text-xs text-foreground/85"><strong>Endpoint Property:</strong> <code>{cfg.endpointProperty}</code></div>
            <div className="text-xs text-foreground/85"><strong>Fallback:</strong> {cfg.fallbackBehavior}</div>
            <div className="text-xs text-foreground/85"><strong>Batching:</strong> {cfg.batchConfig}</div>
            <div className="text-xs text-foreground/85"><strong>Sampling:</strong> {cfg.samplingNotes}</div>
            {onOpenStage && (
              <button
                type="button"
                onClick={() => onOpenStage('config', 'inventory', 'cfg-otel-endpoint')}
                className="text-xs text-sky-400 hover:underline"
              >
                Inspect OTLP Endpoint Config →
              </button>
            )}
            <SourceRefList refs={cfg.sourceFiles} />
          </div>
        ))}
      </div>

      {/* Service Boundaries */}
      <div className="space-y-2">
        <h2 className="text-sm font-semibold text-foreground">Boundary Trace Propagation Matrix</h2>
        {boundaries.map((b) => (
          <div key={b.id} className="rounded-xl border border-border bg-card/85 p-3.5 space-y-1.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs font-semibold text-foreground">{b.boundary}</span>
              <span
                className={`rounded px-2 py-0.5 text-[10px] font-mono ${
                  b.propagationStatus === 'missing'
                    ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/40'
                    : 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/40'
                }`}
              >
                propagation: {b.propagationStatus}
              </span>
            </div>
            <div className="text-xs text-foreground/85">
              <strong>Identifiers present:</strong> {b.identifiersPresent.join(', ')}
            </div>
            <div className="text-xs text-rose-800 dark:text-rose-200/90">
              <strong>Verified Gap:</strong> {b.gaps}
            </div>
            <SourceRefList refs={b.sourceFiles} />
          </div>
        ))}
      </div>
    </div>
  );
};

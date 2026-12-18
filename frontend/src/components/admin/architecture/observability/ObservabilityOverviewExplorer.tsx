import React, { useMemo, useState } from 'react';
import { FileText } from 'lucide-react';
import type { ObservabilityComponent } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ObservabilityOverviewExplorerProps {
  components: readonly ObservabilityComponent[];
  selectedId: string | null;
  onSelect: (id: string | null) => void;
  onOpenStage?: (tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config', sub?: string, itemId?: string) => void;
}

export const ObservabilityOverviewExplorer: React.FC<ObservabilityOverviewExplorerProps> = ({
  components,
  selectedId,
  onSelect,
  onOpenStage,
}) => {
  const [showTextual, setShowTextual] = useState(false);

  const selected = useMemo(
    () => components.find((c) => c.id === selectedId) ?? components[0],
    [components, selectedId]
  );

  const prometheusComponents = useMemo(
    () => components.filter((c) => c.ingestionPath === 'prometheus-scrape'),
    [components]
  );
  const otlpComponents = useMemo(
    () => components.filter((c) => c.ingestionPath === 'otlp-alloy' || c.ingestionPath === 'storage-visualization'),
    [components]
  );

  return (
    <div className="space-y-4" data-testid="stage9-overview-explorer">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-xs text-muted-foreground">
          Two distinct ingestion paths: <strong>Prometheus Direct Scrape (15s)</strong> and{' '}
          <strong>OTLP / Grafana Alloy Pipeline (:4317/:4318)</strong>.
        </p>
        <button
          type="button"
          onClick={() => setShowTextual((v) => !v)}
          className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-card px-2.5 py-1 text-xs text-foreground hover:bg-surface-raised"
        >
          <FileText className="h-3.5 w-3.5" />
          {showTextual ? 'Interactive Component Map' : 'Textual Architecture Summary'}
        </button>
      </div>

      {showTextual ? (
        <div className="rounded-xl border border-border bg-surface/80 p-4 space-y-2 text-xs text-foreground/85">
          <h2 className="font-semibold text-foreground">Textual Telemetry Architecture Summary</h2>
          <p>
            <strong>1. Prometheus Scrape Path (15s):</strong> Prometheus (:9090) scrapes Control Plane
            (:8081/actuator/prometheus), RabbitMQ (:15692/metrics/per-object), PostgreSQL exporter
            (:9187), Redis Cache &amp; State exporters (:9121), Alloy (:12345), and host node_exporter
            (:9100).
          </p>
          <p>
            <strong>2. OTLP / Alloy Path (:4317/:4318):</strong> Control Plane and Workers emit OTLP
            HTTP traces and logs to Grafana Alloy. Alloy tail-samples traces (errors, failed
            executions, worker spans, 5% probabilistic) to Tempo (:4317) and forwards logs to Loki
            (:3100).
          </p>
          <p>
            <strong>3. Visualization &amp; Alerting:</strong> Grafana (:3000, protected by Nginx
            auth_request) queries Prometheus, Loki, Tempo, and Alertmanager. Alertmanager (:9093)
            posts alerts to Control Plane /api/v1/incidents/webhook.
          </p>
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
          <div className="lg:col-span-2 space-y-3">
            <div className="rounded-xl border border-border bg-card/85 p-3 space-y-2">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-emerald-700 dark:text-emerald-300">
                Path A — Prometheus Direct Scrape (15s)
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {prometheusComponents.map((c) => (
                  <button
                    key={c.id}
                    type="button"
                    onClick={() => onSelect(c.id)}
                    className={`rounded-lg border p-2.5 text-left transition-colors ${
                      selected?.id === c.id
                        ? 'border-sky-400 bg-sky-500/15 text-foreground'
                        : 'border-border bg-surface/80 text-foreground/85 hover:bg-surface-raised/80'
                    }`}
                  >
                    <div className="text-xs font-medium">{c.name}</div>
                    <div className="text-[11px] text-muted-foreground font-mono truncate">{c.endpointOrPort}</div>
                  </button>
                ))}
              </div>
            </div>

            <div className="rounded-xl border border-border bg-card/85 p-3 space-y-2">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-sky-700 dark:text-sky-300">
                Path B — OTLP / Alloy, Storage &amp; Applications
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {[...components.filter((c) => c.ingestionPath === 'application' || c.ingestionPath === 'alerting'), ...otlpComponents].map((c) => (
                  <button
                    key={c.id}
                    type="button"
                    onClick={() => onSelect(c.id)}
                    className={`rounded-lg border p-2.5 text-left transition-colors ${
                      selected?.id === c.id
                        ? 'border-sky-400 bg-sky-500/15 text-foreground'
                        : 'border-border bg-surface/80 text-foreground/85 hover:bg-surface-raised/80'
                    }`}
                  >
                    <div className="text-xs font-medium">{c.name}</div>
                    <div className="text-[11px] text-muted-foreground font-mono truncate">{c.endpointOrPort}</div>
                  </button>
                ))}
              </div>
            </div>
          </div>

          {/* Detail Inspector */}
          {selected && (
            <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3 h-fit">
              <div>
                <span className="inline-block rounded bg-surface-raised px-2 py-0.5 text-[10px] font-mono text-amber-700 dark:text-amber-300">
                  {selected.evidenceStatus}
                </span>
                <h2 className="mt-1.5 text-sm font-semibold text-foreground">{selected.name}</h2>
                <p className="text-xs text-muted-foreground mt-0.5">{selected.role}</p>
              </div>
              <div className="text-xs text-foreground/85">{selected.description}</div>
              <div className="rounded-lg bg-surface/80 p-2.5 text-[11px] font-mono text-foreground/85">
                Endpoint: {selected.endpointOrPort}
              </div>
              {selected.relatedConfigIds.length > 0 && onOpenStage && (
                <div className="flex flex-wrap gap-1.5">
                  {selected.relatedConfigIds.map((cfgId) => (
                    <button
                      key={cfgId}
                      type="button"
                      onClick={() => onOpenStage('config', 'inventory', cfgId)}
                      className="rounded bg-surface-raised px-2 py-1 text-xs text-sky-400 hover:bg-surface-raised hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-400"
                    >
                      Config: {cfgId} →
                    </button>
                  ))}
                </div>
              )}
              <SourceRefList refs={selected.sourceFiles} />
            </div>
          )}
        </div>
      )}
    </div>
  );
};

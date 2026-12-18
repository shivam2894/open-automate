import React, { Suspense, lazy, useState } from 'react';
import {
  Activity,
  ArrowRight,
  Cpu,
  Database,
  Globe,
  HardDrive,
  Radio,
  Server,
  Shield,
  Workflow,
} from 'lucide-react';
import {
  EXTERNAL_INTEGRATIONS,
  FRONTEND_API_MODULES,
  REALTIME_CHANNELS,
  REST_CONTROLLERS,
  REST_ENDPOINTS,
  STAGE13_RABBITMQ_EXCHANGES,
  STAGE13_RABBITMQ_PLATFORM_QUEUES,
  WORKER_API_ENDPOINTS,
  WORKER_TOKEN_FAMILIES,
} from '../../../../data/architecture-guide/apis';
import type { GraphInspectorItem } from './ApiArchitectureGraph';

const LazyApiArchitectureGraph = lazy(() => import('./ApiArchitectureGraph'));

interface ApiExplorerOverviewProps {
  onNavigateSub: (
    sub: 'rest' | 'worker' | 'websocket' | 'rabbitmq' | 'integrations',
    itemId?: string
  ) => void;
}

const PROTOCOL_LEGEND = [
  { label: 'REST / HTTPS', detail: 'Frontend authFetch (/api/v1/**)', Icon: Globe, badge: 'border-cyan/35 bg-cyan/10 text-cyan' },
  { label: 'Worker HTTP', detail: 'Outbound Worker -> CP (/api/v1/grid/**)', Icon: Cpu, badge: 'border-amber-500/35 bg-amber-500/10 text-amber-700 dark:text-amber-300' },
  { label: 'WebSocket', detail: '/ws/executions (raw WS + SockJS)', Icon: Radio, badge: 'border-emerald/35 bg-emerald/10 text-emerald' },
  { label: 'STOMP', detail: '/topic/executions/*, /topic/admin/**', Icon: Workflow, badge: 'border-emerald/35 bg-emerald/10 text-emerald' },
  { label: 'Redis Pub/Sub', detail: 'Redis State 6380 fan-out', Icon: Server, badge: 'border-teal-500/35 bg-teal-500/10 text-teal-700 dark:text-teal-300' },
  { label: 'SSE', detail: 'EventSource /api/v1/admin/logs/stream', Icon: Activity, badge: 'border-sky-500/35 bg-sky-500/10 text-sky-700 dark:text-sky-300' },
  { label: 'HTTP Polling', detail: '800ms degraded fallback (/sync)', Icon: Shield, badge: 'border-slate-500/35 bg-slate-500/10 text-foreground/85' },
  { label: 'RabbitMQ', detail: 'Control Plane Outbox/Inbox CloudEvents', Icon: Workflow, badge: 'border-pink-500/35 bg-pink-500/10 text-pink-300' },
  { label: 'DB Dispatch', detail: 'execution_dispatch_queue SKIP LOCKED', Icon: Database, badge: 'border-violet-500/35 bg-violet-500/10 text-violet-700 dark:text-violet-300' },
  { label: 'Observability & Artifacts', detail: 'OTLP/HTTP (:4318) & POSIX FS', Icon: HardDrive, badge: 'border-blue-500/35 bg-blue-500/10 text-blue-700 dark:text-blue-300' },
] as const;

export const ApiExplorerOverview: React.FC<ApiExplorerOverviewProps> = ({ onNavigateSub }) => {
  const [inspected, setInspected] = useState<GraphInspectorItem | null>(null);
  const totalFrontendFns = FRONTEND_API_MODULES.reduce((sum, m) => sum + m.functionCount, 0);

  return (
    <div className="space-y-6">
      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
        {[
          { label: 'REST Controllers', count: REST_CONTROLLERS.length, sub: 'rest' as const },
          { label: 'REST Handlers', count: REST_ENDPOINTS.length, sub: 'rest' as const },
          { label: 'Frontend API Fns', count: totalFrontendFns, sub: 'rest' as const },
          { label: 'Worker Endpoints', count: WORKER_API_ENDPOINTS.length, sub: 'worker' as const },
          { label: 'Realtime Channels', count: REALTIME_CHANNELS.length, sub: 'websocket' as const },
          {
            label: 'RMQ Ex / Queues',
            count: `${STAGE13_RABBITMQ_EXCHANGES.length}/${STAGE13_RABBITMQ_PLATFORM_QUEUES.length}`,
            sub: 'rabbitmq' as const,
          },
        ].map((card) => (
          <button
            key={card.label}
            type="button"
            onClick={() => onNavigateSub(card.sub)}
            className="rounded-xl border border-border bg-card p-3 text-left transition-colors hover:border-cyan/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
              {card.label}
            </div>
            <div className="mt-1 font-mono text-xl font-bold text-foreground">{card.count}</div>
          </button>
        ))}
      </div>

      <div className="rounded-xl border border-border bg-card p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-semibold text-foreground">
              OpenAutomate Multi-Plane Communication Architecture
            </h3>
            <p className="text-xs text-muted-foreground mt-0.5">
              Click any node or communication edge to inspect protocols, direction, and jump to its detailed explorer. Workers communicate strictly via outbound HTTPS (never directly to PostgreSQL or RabbitMQ).
            </p>
          </div>
          <span className="rounded border border-emerald/30 bg-emerald/10 px-2 py-0.5 font-mono text-[10px] text-emerald">
            {WORKER_TOKEN_FAMILIES.length} Worker Token Families · {EXTERNAL_INTEGRATIONS.length} Integrations
          </span>
        </div>

        <Suspense
          fallback={
            <div className="h-[390px] rounded-xl border border-border bg-background/60 flex items-center justify-center font-mono text-xs text-muted-foreground">
              Loading Communication Architecture Graph...
            </div>
          }
        >
          <LazyApiArchitectureGraph
            mode="overview"
            selectedId={inspected?.id ?? null}
            onSelectInspect={setInspected}
            onNavigateSub={onNavigateSub}
          />
        </Suspense>

        {inspected && (
          <div className="rounded-xl border border-cyan/35 bg-cyan/5 p-3.5 flex flex-wrap items-start justify-between gap-3">
            <div className="space-y-1 max-w-2xl">
              <div className="flex items-center gap-2">
                <span className="rounded bg-cyan/15 px-1.5 py-0.5 font-mono text-[10px] uppercase text-cyan">
                  {inspected.kind}
                </span>
                <span className="text-xs font-semibold text-foreground">{inspected.title}</span>
                {inspected.protocol && (
                  <span className="font-mono text-[10px] text-muted-foreground">
                    · {inspected.protocol}
                  </span>
                )}
              </div>
              <p className="text-xs text-muted-foreground">{inspected.description}</p>
            </div>
            {inspected.targetSub && (
              <button
                type="button"
                onClick={() => onNavigateSub(inspected.targetSub!, inspected.relatedIds?.[0])}
                className="inline-flex items-center gap-1.5 rounded-lg border border-cyan/40 bg-cyan/15 px-3 py-1.5 font-mono text-[11px] font-medium text-cyan hover:bg-cyan/25 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
              >
                <span>Open in {inspected.targetSub} view</span>
                <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            )}
          </div>
        )}
      </div>

      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <h3 className="text-xs font-mono uppercase tracking-wider text-muted-foreground">
          Communication Protocol Legend
        </h3>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-2">
          {PROTOCOL_LEGEND.map(({ label, detail, Icon, badge }) => (
            <div
              key={label}
              className="rounded-lg border border-border/70 bg-background/50 p-2.5 space-y-1"
            >
              <span className={`inline-flex items-center gap-1 rounded border px-1.5 py-0.5 font-mono text-[10px] font-semibold ${badge}`}>
                <Icon className="h-3 w-3 shrink-0" aria-hidden="true" />
                <span>{label}</span>
              </span>
              <p className="text-[11px] text-muted-foreground leading-snug">{detail}</p>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

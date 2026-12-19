import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  ReactFlow,
  ReactFlowProvider,
  useEdgesState,
  useNodesState,
  useReactFlow,
  type Edge,
  type Node,
} from '@xyflow/react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
} from '../shared/SmartFlowPrimitives';
import '@xyflow/react/dist/style.css';
import { ListTree, Maximize2, RotateCcw } from 'lucide-react';
import {
  STAGE13_RABBITMQ_EXCHANGES,
  STAGE13_RABBITMQ_MESSAGES,
  STAGE13_RABBITMQ_PLATFORM_QUEUES,
} from '../../../../data/architecture-guide/apis';

export type ApiGraphMode = 'overview' | 'rabbitmq';

export interface GraphInspectorItem {
  readonly kind: 'node' | 'edge';
  readonly id: string;
  readonly title: string;
  readonly protocol?: string;
  readonly direction?: string;
  readonly description: string;
  readonly targetSub?: 'rest' | 'worker' | 'websocket' | 'rabbitmq' | 'integrations';
  readonly relatedIds?: readonly string[];
}

interface ApiArchitectureGraphProps {
  mode: ApiGraphMode;
  selectedId?: string | null;
  onSelectInspect?: (item: GraphInspectorItem) => void;
  onNavigateSub?: (sub: 'rest' | 'worker' | 'websocket' | 'rabbitmq' | 'integrations', itemId?: string) => void;
}

const OVERVIEW_ITEMS: { nodes: GraphInspectorItem[]; edges: GraphInspectorItem[] } = {
  nodes: [
    { kind: 'node', id: 'n-frontend', title: 'React Frontend SPA', description: 'api/client.ts (177 methods), 4 domain modules, EventSource SSE, and useExecutionStream STOMP/WS client.', targetSub: 'rest' },
    { kind: 'node', id: 'n-nginx', title: 'Nginx Reverse Proxy', description: 'TLS perimeter routing /api/ (300s), /ws/ (3600s), and auth_request for /grafana/, /rabbitmq/, /portainer/.', targetSub: 'integrations', relatedIds: ['ext-nginx-proxy'] },
    { kind: 'node', id: 'n-control-plane', title: 'Control Plane (Spring Boot)', description: '37 REST/Bridge controllers, 3 Grid Worker controllers, STOMP broker, OutboxRelayService, and InboxConsumer.', targetSub: 'rest' },
    { kind: 'node', id: 'n-worker', title: 'Grid Execution Worker', description: 'Standalone JVM executing WorkerControlPlaneClient outbound HTTPS polling & Playwright browser runs (no direct PG/RabbitMQ connection).', targetSub: 'worker' },
    { kind: 'node', id: 'n-postgres', title: 'PostgreSQL 18.3', description: 'Authoritative state, execution_dispatch_queue (FOR UPDATE SKIP LOCKED), outbox_events, inbox_consumed_events, dlq_archive_records.', targetSub: 'worker', relatedIds: ['wrk-poll'] },
    { kind: 'node', id: 'n-redis-cache', title: 'Redis Cache (6379)', description: 'Session revocation cache and rate-limiting Lua scripts.', targetSub: 'integrations', relatedIds: ['ext-redis-cache'] },
    { kind: 'node', id: 'n-redis-state', title: 'Redis State & Pub/Sub (6380)', description: 'Execution snapshots and openautomate:pubsub:execution:* fan-out.', targetSub: 'websocket', relatedIds: ['rt-redis-pubsub'] },
    { kind: 'node', id: 'n-rabbitmq', title: 'RabbitMQ Quorum Broker', description: '7 durable exchanges & quorum queues for Control Plane CloudEvents (not Worker job dispatch).', targetSub: 'rabbitmq' },
    { kind: 'node', id: 'n-playwright', title: 'Playwright 1.49.0 Engine', description: 'Chromium/Firefox/WebKit browser automation inside execution-core & worker.', targetSub: 'integrations', relatedIds: ['ext-playwright'] },
    { kind: 'node', id: 'n-artifacts', title: 'Local Filesystem Artifacts', description: 'Screenshots, traces, videos, and JSON/HTML reports.', targetSub: 'integrations', relatedIds: ['ext-local-fs-artifacts'] },
    { kind: 'node', id: 'n-observability', title: 'Observability Stack (Alloy/Tempo/Loki/Prom)', description: 'OTLP/HTTP traces/logs, Loki LogQL proxy, Prometheus scrape, Alertmanager webhook.', targetSub: 'integrations', relatedIds: ['ext-otel-otlp', 'ext-loki-query'] },
  ],
  edges: [
    { kind: 'edge', id: 'e-fe-nginx-rest', title: 'Frontend -> Control Plane (REST)', protocol: 'REST / HTTPS', direction: 'Frontend -> Control Plane', description: '241 unique REST endpoints via authFetch (JSESSIONID + X-XSRF-TOKEN or oat_*).', targetSub: 'rest' },
    { kind: 'edge', id: 'e-fe-cp-ws', title: 'Frontend <-> Control Plane (WebSocket/STOMP)', protocol: 'WebSocket / STOMP', direction: 'Control Plane -> Client (Push)', description: '/ws/executions with StompSecurityChannelInterceptor and 800ms polling fallback.', targetSub: 'websocket', relatedIds: ['rt-stomp-execution'] },
    { kind: 'edge', id: 'e-fe-cp-sse', title: 'Frontend -> Control Plane (SSE Logs)', protocol: 'SSE (EventSource)', direction: 'Control Plane -> Client (Push)', description: 'GET /api/v1/admin/logs/stream live tail.', targetSub: 'websocket', relatedIds: ['rt-sse-admin-logs'] },
    { kind: 'edge', id: 'e-wrk-cp-http', title: 'Worker -> Control Plane (Outbound HTTP/HTTPS)', protocol: 'Worker HTTP', direction: 'Worker -> Control Plane', description: '14 /api/v1/grid/** endpoints (owk_boot_*, owk_sess_*, aut_*); 2s poll & 5s heartbeat.', targetSub: 'worker', relatedIds: ['wrk-poll', 'wrk-heartbeat'] },
    { kind: 'edge', id: 'e-cp-pg-dispatch', title: 'Control Plane <-> PostgreSQL Dispatch', protocol: 'Database Dispatch', direction: 'Component -> External Service', description: 'execution_dispatch_queue FOR UPDATE SKIP LOCKED + Policy A lease fencing.', targetSub: 'worker', relatedIds: ['wrk-poll'] },
    { kind: 'edge', id: 'e-cp-rmq', title: 'Control Plane <-> RabbitMQ Outbox/Inbox', protocol: 'RabbitMQ AMQP', direction: 'Control Plane <-> RabbitMQ', description: 'OutboxRelayService publisher confirms & ControlPlaneInboxConsumer manual ACKs.', targetSub: 'rabbitmq', relatedIds: ['msg-worker-register'] },
    { kind: 'edge', id: 'e-cp-redis-pubsub', title: 'Control Plane <-> Redis State Pub/Sub', protocol: 'Redis Pub/Sub', direction: 'Component -> External Service', description: 'ExecutionPubSubBridge distributes execution events across Control Plane instances.', targetSub: 'websocket', relatedIds: ['rt-redis-pubsub'] },
    { kind: 'edge', id: 'e-cp-obs', title: 'Control Plane / Worker -> Observability', protocol: 'OTLP/HTTP & HTTP', direction: 'Component -> External Service', description: 'OTLP traces/logs to Alloy (:4318), Loki LogQL, Prometheus scrape, Alertmanager webhook.', targetSub: 'integrations', relatedIds: ['ext-otel-otlp'] },
    { kind: 'edge', id: 'e-exec-art', title: 'Execution -> Filesystem Artifacts', protocol: 'POSIX I/O / Multipart', direction: 'Component -> External Service', description: 'Local writes directly; Grid Worker uploads via POST /artifacts with aut_* token.', targetSub: 'integrations', relatedIds: ['ext-local-fs-artifacts'] },
  ],
};

function buildOverviewGraph(selectedId?: string | null): { nodes: Node[]; edges: Edge[] } {
  const positions: Record<string, { x: number; y: number }> = {
    'n-frontend': { x: 20, y: 120 },
    'n-nginx': { x: 270, y: 120 },
    'n-control-plane': { x: 540, y: 120 },
    'n-worker': { x: 270, y: 310 },
    'n-playwright': { x: 20, y: 310 },
    'n-postgres': { x: 840, y: 20 },
    'n-redis-cache': { x: 840, y: 120 },
    'n-redis-state': { x: 840, y: 220 },
    'n-rabbitmq': { x: 840, y: 320 },
    'n-artifacts': { x: 540, y: 310 },
    'n-observability': { x: 540, y: -20 },
  };

  const nodes: Node[] = OVERVIEW_ITEMS.nodes.map((n) => {
    const isSel = selectedId === n.id;
    return {
      id: n.id,
      position: positions[n.id],
      data: { label: n.title },
      style: {
        width: 210,
        borderRadius: 10,
        padding: '8px 10px',
        fontSize: 11,
        fontWeight: 600,
        background: isSel ? 'rgba(6, 182, 212, 0.16)' : 'var(--card)',
        color: 'var(--card-foreground)',
        border: isSel ? '2px solid #22d3ee' : '1px solid var(--border)',
      },
    };
  });

  const edgeLinks: Array<[string, string, string, string, string]> = [
    ['e-fe-nginx-rest', 'n-frontend', 'n-nginx', 'REST / HTTPS', '#22d3ee'],
    ['e-fe-cp-ws', 'n-nginx', 'n-control-plane', 'REST + WS/STOMP + SSE', '#10b981'],
    ['e-fe-cp-sse', 'n-frontend', 'n-control-plane', 'SSE Log Stream', '#38bdf8'],
    ['e-wrk-cp-http', 'n-worker', 'n-control-plane', 'Worker HTTPS (14 endpoints)', '#f59e0b'],
    ['e-cp-pg-dispatch', 'n-control-plane', 'n-postgres', 'SKIP LOCKED Dispatch', '#a78bfa'],
    ['e-cp-rmq', 'n-control-plane', 'n-rabbitmq', 'Outbox / Inbox CloudEvents', '#f472b6'],
    ['e-cp-redis-pubsub', 'n-control-plane', 'n-redis-state', 'Redis State Pub/Sub', '#34d399'],
    ['e-cp-obs', 'n-control-plane', 'n-observability', 'OTLP / Loki / Prom', '#94a3b8'],
    ['e-exec-art', 'n-control-plane', 'n-artifacts', 'Artifacts Storage', '#60a5fa'],
  ];

  const edges: Edge[] = edgeLinks.map(([id, source, target, label, stroke]) => ({
    id,
    source,
    target,
    label,
    animated: false,
    markerEnd: { type: MarkerType.ArrowClosed, color: stroke },
    style: { stroke: selectedId === id ? '#ffffff' : stroke, strokeWidth: selectedId === id ? 3 : 1.75 },
    labelStyle: { fill: 'var(--foreground)', fontSize: 10 },
    labelBgStyle: { fill: 'var(--card)', fillOpacity: 0.92 },
  }));

  return { nodes, edges };
}

function buildRabbitMqGraph(selectedId?: string | null): { nodes: Node[]; edges: Edge[] } {
  const nodes: Node[] = [
    {
      id: 'rmq-producer',
      position: { x: 20, y: 150 },
      data: { label: 'OutboxRelayService (outbox_events)' },
      style: { width: 210, borderRadius: 10, padding: '8px 10px', fontSize: 11, fontWeight: 600, background: 'var(--card)', color: 'var(--card-foreground)', border: '1px solid var(--border)' },
    },
    ...STAGE13_RABBITMQ_EXCHANGES.slice(0, 4).map((ex, i) => ({
      id: ex.id,
      position: { x: 290, y: i * 95 },
      data: { label: `${ex.name} (${ex.exchangeType})` },
      style: {
        width: 235,
        borderRadius: 10,
        padding: '8px 10px',
        fontSize: 11,
        background: selectedId === ex.id ? 'rgba(16, 185, 129, 0.16)' : 'var(--card)',
        color: 'var(--card-foreground)',
        border: selectedId === ex.id ? '2px solid #10b981' : '1px solid var(--border)',
      },
    })),
    ...STAGE13_RABBITMQ_PLATFORM_QUEUES.slice(0, 4).map((q, i) => ({
      id: q.id,
      position: { x: 590, y: i * 95 },
      data: { label: `${q.name} (quorum)` },
      style: {
        width: 255,
        borderRadius: 10,
        padding: '8px 10px',
        fontSize: 11,
        background: selectedId === q.id ? 'rgba(6, 182, 212, 0.16)' : 'var(--card)',
        color: 'var(--card-foreground)',
        border: selectedId === q.id ? '2px solid #22d3ee' : '1px solid var(--border)',
      },
    })),
    {
      id: 'rmq-consumer',
      position: { x: 910, y: 150 },
      data: { label: 'ControlPlaneInboxConsumer (MANUAL ACK)' },
      style: { width: 220, borderRadius: 10, padding: '8px 10px', fontSize: 11, fontWeight: 600, background: 'var(--card)', color: 'var(--card-foreground)', border: '1px solid #10b981' },
    },
  ];

  const edges: Edge[] = STAGE13_RABBITMQ_MESSAGES.map((m) => ({
    id: m.id,
    source: m.exchangeId,
    target: m.destinationQueueId,
    label: m.routingKey,
    markerEnd: { type: MarkerType.ArrowClosed, color: '#22d3ee' },
    style: { stroke: selectedId === m.id ? '#ffffff' : '#22d3ee', strokeWidth: selectedId === m.id ? 3 : 1.75 },
    labelStyle: { fill: 'var(--foreground)', fontSize: 10 },
    labelBgStyle: { fill: 'var(--card)', fillOpacity: 0.92 },
  }));

  edges.push(
    { id: 'e-prod-reg', source: 'rmq-producer', target: 'rmq-ex-worker-reg', style: { stroke: '#94a3b8' } },
    { id: 'e-prod-evts', source: 'rmq-producer', target: 'rmq-ex-exec-events', style: { stroke: '#94a3b8' } },
    { id: 'e-q-cons-1', source: 'rmq-q-worker-reg', target: 'rmq-consumer', style: { stroke: '#10b981' } },
    { id: 'e-q-cons-2', source: 'rmq-q-exec-terminal', target: 'rmq-consumer', style: { stroke: '#10b981' } }
  );

  return { nodes, edges };
}

const InnerGraph: React.FC<ApiArchitectureGraphProps> = ({
  mode,
  selectedId,
  onSelectInspect,
  onNavigateSub,
}) => {
  const [textualMode, setTextualMode] = useState(false);
  const { fitView, setViewport } = useReactFlow();

  const graph = useMemo(() => {
    const raw = mode === 'overview' ? buildOverviewGraph(selectedId) : buildRabbitMqGraph(selectedId);
    return {
      nodes: raw.nodes.map((n) => ({
        ...n,
        draggable: true,
        position: {
          x: Math.round(n.position.x * 1.38),
          y: Math.round(n.position.y * 1.3),
        },
      })),
      edges: enhanceSmartEdges(raw.edges, { pathStyle: 'bezier' }),
    };
  }, [mode, selectedId]);

  const [nodes, setNodes, onNodesChange] = useNodesState(graph.nodes);
  const [edges, setEdges, onEdgesChange] = useEdgesState(graph.edges);

  useEffect(() => {
    setNodes(graph.nodes);
    setEdges(graph.edges);
  }, [graph, setNodes, setEdges]);

  const handleFit = useCallback(() => {
    fitView({ padding: 0.2, duration: 150 });
  }, [fitView]);

  const handleReset = useCallback(() => {
    setViewport({ x: 0, y: 0, zoom: 0.9 }, { duration: 150 });
  }, [setViewport]);

  const lookupItem = (id: string, kind: 'node' | 'edge'): GraphInspectorItem | undefined => {
    if (mode === 'overview') {
      return [...OVERVIEW_ITEMS.nodes, ...OVERVIEW_ITEMS.edges].find((x) => x.id === id);
    }
    const msg = STAGE13_RABBITMQ_MESSAGES.find((m) => m.id === id);
    if (msg) {
      return {
        kind: 'edge',
        id: msg.id,
        title: `${msg.eventType} (${msg.routingKey})`,
        protocol: 'RabbitMQ CloudEvent',
        description: `${msg.producerComponent} -> ${msg.consumerComponent}. ${msg.ackBehavior}`,
        targetSub: 'rabbitmq',
      };
    }
    const ex = STAGE13_RABBITMQ_EXCHANGES.find((e) => e.id === id);
    if (ex) {
      return { kind: 'node', id: ex.id, title: ex.name, description: ex.routingBehavior, targetSub: 'rabbitmq' };
    }
    const q = STAGE13_RABBITMQ_PLATFORM_QUEUES.find((pq) => pq.id === id);
    if (q) {
      return { kind: 'node', id: q.id, title: q.name, description: `${q.messagePurpose} Consumer: ${q.consumerComponent}`, targetSub: 'rabbitmq' };
    }
    return { kind, id, title: id, description: 'RabbitMQ messaging component.' };
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleFit}
            aria-label="Fit API graph to view"
            className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-background/80 px-2.5 py-1 text-[11px] font-mono text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Fit</span>
          </button>
          <button
            type="button"
            onClick={handleReset}
            aria-label="Reset API graph viewport"
            className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-background/80 px-2.5 py-1 text-[11px] font-mono text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Reset</span>
          </button>
        </div>

        <button
          type="button"
          onClick={() => setTextualMode((v) => !v)}
          aria-pressed={textualMode}
          className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-[11px] font-mono transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
            textualMode
              ? 'border-cyan/40 bg-cyan/15 text-cyan'
              : 'border-border bg-background/80 text-muted-foreground hover:text-foreground'
          }`}
        >
          <ListTree className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Textual Equivalent</span>
        </button>
      </div>

      {textualMode ? (
        <div
          role="region"
          aria-label={mode === 'overview' ? 'Textual communication architecture equivalent' : 'Textual RabbitMQ flow equivalent'}
          className="rounded-xl border border-border bg-background/70 p-4 space-y-2"
        >
          <p className="font-mono text-[11px] uppercase tracking-wider text-cyan">
            Accessible Textual Equivalent ({mode === 'overview' ? 'Communication Planes' : 'RabbitMQ Message Flow'})
          </p>
          <ul className="grid grid-cols-1 md:grid-cols-2 gap-2">
            {(mode === 'overview' ? [...OVERVIEW_ITEMS.nodes, ...OVERVIEW_ITEMS.edges] : STAGE13_RABBITMQ_MESSAGES.map((m) => lookupItem(m.id, 'edge')!)).map(
              (item) => (
                <li key={item.id}>
                  <button
                    type="button"
                    onClick={() => {
                      onSelectInspect?.(item);
                      if (item.targetSub && item.relatedIds?.[0]) {
                        onNavigateSub?.(item.targetSub, item.relatedIds[0]);
                      }
                    }}
                    className="w-full text-left rounded-lg border border-border/80 bg-card px-3 py-2 text-xs hover:border-cyan/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                  >
                    <div className="font-semibold text-foreground">{item.title}</div>
                    <div className="text-[11px] text-muted-foreground mt-0.5">{item.description}</div>
                  </button>
                </li>
              )
            )}
          </ul>
        </div>
      ) : (
        <div className="h-[460px] w-full rounded-xl border border-border bg-background/80 overflow-hidden">
          <ReactFlow
            nodes={nodes}
            edges={edges}
            edgeTypes={SMART_EDGE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            nodesDraggable
            onNodeClick={(_e, node) => {
              const info = lookupItem(node.id, 'node');
              if (info) onSelectInspect?.(info);
            }}
            onEdgeClick={(_e, edge) => {
              const info = lookupItem(edge.id, 'edge');
              if (info) onSelectInspect?.(info);
            }}
            fitView
            proOptions={{ hideAttribution: true }}
          >
            <Background variant={BackgroundVariant.Dots} color="#334155" gap={22} size={1.2} />
            <Controls showInteractive={false} />
            <DarkMiniMap />
          </ReactFlow>
        </div>
      )}
    </div>
  );
};

export const ApiArchitectureGraph: React.FC<ApiArchitectureGraphProps> = (props) => (
  <ReactFlowProvider>
    <InnerGraph {...props} />
  </ReactFlowProvider>
);

export default ApiArchitectureGraph;

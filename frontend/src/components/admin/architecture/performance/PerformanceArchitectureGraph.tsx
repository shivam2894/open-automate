import React, { useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  ReactFlow,
  ReactFlowProvider,
  useReactFlow,
  type Edge,
  type Node,
  type NodeMouseHandler,
} from '@xyflow/react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
  useDraggableFlowState,
} from '../shared/SmartFlowPrimitives';
import '@xyflow/react/dist/style.css';
import { ListTree, Network, RotateCcw } from 'lucide-react';
import {
  PERFORMANCE_COMPONENTS,
  type PerformanceComponentEntry,
} from '../../../../data/architecture-guide/performance';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  PerformanceCrossStageLinks,
  PerformanceSourceReferences,
} from './PerformanceSharedPrimitives';

interface PerfNodeData extends Record<string, unknown> {
  component: PerformanceComponentEntry;
}

interface VerifiedEdgeSpec {
  readonly id: string;
  readonly source: string;
  readonly target: string;
  readonly label: string;
  readonly description: string;
  readonly color: string;
}

const VERIFIED_PERF_EDGES: readonly VerifiedEdgeSpec[] = [
  {
    id: 'e-cp-pg',
    source: 'perf-comp-control-plane',
    target: 'perf-comp-postgresql',
    label: 'FOR UPDATE SKIP LOCKED + Outbox',
    description: 'Control Plane claims dispatch assignments and outbox rows atomically via PostgreSQL SKIP LOCKED.',
    color: '#10b981',
  },
  {
    id: 'e-cp-redis',
    source: 'perf-comp-control-plane',
    target: 'perf-comp-dual-redis',
    label: 'Cache (6379) & State/STOMP (6380)',
    description: 'Control Plane uses isolated Lettuce pools (max-active=64, max-wait=200ms) for cache and pub/sub state.',
    color: '#06b6d4',
  },
  {
    id: 'e-cp-rmq',
    source: 'perf-comp-control-plane',
    target: 'perf-comp-rabbitmq',
    label: 'Correlated Publisher Confirms',
    description: 'Outbox relay publishes CloudEvents to RabbitMQ with correlated publisher confirms and mandatory routing.',
    color: '#8b5cf6',
  },
  {
    id: 'e-wrk-cp',
    source: 'perf-comp-grid-workers',
    target: 'perf-comp-control-plane',
    label: 'Poll (2s) & Heartbeat (5s)',
    description: 'Workers poll Control Plane every 2s and emit heartbeats every 5s.',
    color: '#10b981',
  },
  {
    id: 'e-wrk-pw',
    source: 'perf-comp-grid-workers',
    target: 'perf-comp-playwright-runtime',
    label: 'FixedThreadPool(maxConcurrency=2)',
    description: 'Worker execution pool bounds concurrent Playwright browser sessions inside 2gb /dev/shm containers.',
    color: '#f59e0b',
  },
  {
    id: 'e-tel-cp',
    source: 'perf-comp-telemetry-pipeline',
    target: 'perf-comp-control-plane',
    label: 'Prometheus Scrape (/actuator/prometheus)',
    description: 'Prometheus scrapes Control Plane custom Micrometer metrics and VirtualThreadMetrics.',
    color: '#06b6d4',
  },
  {
    id: 'e-wrk-tel',
    source: 'perf-comp-grid-workers',
    target: 'perf-comp-telemetry-pipeline',
    label: 'OTLP / Alloy (No Direct Scrape)',
    description: 'Workers emit telemetry via OTLP/Alloy with bounded discard-oldest backpressure (no direct Prometheus scrape).',
    color: '#f59e0b',
  },
];

const POSITIONS: Record<string, { x: number; y: number }> = {
  'perf-comp-control-plane': { x: 410, y: 20 },
  'perf-comp-postgresql': { x: 20, y: 210 },
  'perf-comp-dual-redis': { x: 410, y: 210 },
  'perf-comp-rabbitmq': { x: 800, y: 210 },
  'perf-comp-grid-workers': { x: 20, y: 410 },
  'perf-comp-playwright-runtime': { x: 410, y: 410 },
  'perf-comp-telemetry-pipeline': { x: 800, y: 410 },
};

interface PerformanceArchitectureGraphProps {
  selectedItemId?: string | null;
  onSelectItem?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
  onOpenTroubleshooting?: (scenarioId: string) => void;
  onOpenApis?: (sub: string, itemId?: string) => void;
  onOpenTesting?: (sub: string, itemId?: string) => void;
}

const PerformanceArchitectureGraphInner: React.FC<PerformanceArchitectureGraphProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenTroubleshooting,
  onOpenApis,
  onOpenTesting,
}) => {
  const [showTextEquivalent, setShowTextEquivalent] = useState(true);
  const [localSelectedId, setLocalSelectedId] = useState<string>('perf-comp-control-plane');
  const { fitView } = useReactFlow();

  const activeId =
    selectedItemId && PERFORMANCE_COMPONENTS.some((c) => c.id === selectedItemId)
      ? selectedItemId
      : localSelectedId;

  const activeComp = useMemo(
    () => PERFORMANCE_COMPONENTS.find((c) => c.id === activeId) ?? PERFORMANCE_COMPONENTS[0],
    [activeId]
  );

  const computedNodes: Node<PerfNodeData>[] = useMemo(
    () =>
      PERFORMANCE_COMPONENTS.map((comp) => {
        const isSelected = comp.id === activeId;
        const basePos = POSITIONS[comp.id] ?? { x: 0, y: 0 };
        return {
          id: comp.id,
          draggable: true,
          position: {
            x: Math.round(basePos.x * 1.42),
            y: Math.round(basePos.y * 1.32),
          },
          data: { component: comp, label: comp.name },
          style: {
            background: isSelected ? 'rgba(16, 185, 129, 0.14)' : 'var(--card)',
            color: 'var(--card-foreground)',
            border: isSelected ? '2px solid #10b981' : '1.5px solid #06b6d4',
            borderRadius: 10,
            padding: '10px 12px',
            cursor: 'grab',
            width: 240,
            fontSize: 11,
            fontWeight: 600,
          },
        };
      }),
    [activeId]
  );

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        VERIFIED_PERF_EDGES.map((e) => ({
          id: e.id,
          source: e.source,
          target: e.target,
          label: e.label,
          markerEnd: { type: MarkerType.ArrowClosed, color: e.color },
          style: { stroke: e.color, strokeWidth: 1.7 },
          data: { fullLabel: e.label },
        })),
        { pathStyle: 'smoothstep' }
      ),
    []
  );

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } =
    useDraggableFlowState(computedNodes, computedEdges, 'perf-arch');

  const handleNodeClick: NodeMouseHandler = (_evt, node) => {
    setLocalSelectedId(node.id);
    onSelectItem?.(node.id);
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Network className="h-4 w-4 text-emerald" aria-hidden="true" />
          <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-foreground">
            Performance Architecture Topology (7 Components · Verified Paths Only)
          </h3>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => {
              resetPositions();
              window.setTimeout(() => fitView({ padding: 0.2 }), 30);
            }}
            className="inline-flex items-center gap-1 rounded-lg border border-border bg-surface-elevated px-2.5 py-1.5 font-mono text-[11px] text-foreground hover:border-emerald/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
          >
            <RotateCcw className="h-3 w-3 text-emerald" aria-hidden="true" />
            <span>Reset View</span>
          </button>
          <button
            type="button"
            onClick={() => setShowTextEquivalent((v) => !v)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-surface-elevated px-3 py-1.5 font-mono text-[11px] text-foreground hover:border-emerald/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
          >
            <ListTree className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
            <span>{showTextEquivalent ? 'Hide' : 'Show'} Textual Equivalent</span>
          </button>
        </div>
      </div>

      <div className="space-y-4">
        <div
          className="h-[500px] w-full rounded-xl border border-border/80 bg-background/80"
          role="region"
          aria-label="Interactive Performance Architecture Graph"
        >
          <ReactFlow
            nodes={nodes}
            edges={edges}
            edgeTypes={SMART_EDGE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            onNodeClick={handleNodeClick}
            fitView
            nodesDraggable
            proOptions={{ hideAttribution: true }}
          >
            <Background variant={BackgroundVariant.Dots} color="#334155" gap={22} size={1.2} />
            <Controls showInteractive={false} />
            <DarkMiniMap />
          </ReactFlow>
        </div>

        <aside
          aria-label="Selected Performance Component Detail"
          className="w-full space-y-3 rounded-xl border border-border/80 bg-surface/70 p-4"
        >
          <div className="font-mono text-[10px] uppercase tracking-wider text-cyan">
            {activeComp.area}
          </div>
          <h4 className="text-sm font-bold text-foreground">{activeComp.name}</h4>
          <p className="text-xs leading-relaxed text-muted-foreground">{activeComp.summary}</p>

          <div className="space-y-1 rounded-lg border border-border/70 bg-background/60 p-2.5 text-xs">
            <div className="font-mono text-[10px] uppercase text-emerald">Concurrency Controls</div>
            {activeComp.concurrencyControls.map((c) => (
              <div key={c} className="text-[11px] text-foreground">
                • {c}
              </div>
            ))}
          </div>

          <div className="space-y-1 rounded-lg border border-border/70 bg-background/60 p-2.5 text-xs">
            <div className="font-mono text-[10px] uppercase text-amber-700 dark:text-amber-300">
              Potential Bottlenecks &amp; Limitations
            </div>
            {[...activeComp.potentialBottlenecks, ...activeComp.knownLimitations].map((b) => (
              <div key={b} className="text-[11px] text-muted-foreground">
                • {b}
              </div>
            ))}
          </div>

          <PerformanceCrossStageLinks
            links={activeComp.crossStageLinks}
            onOpenStage={onOpenStage}
            onOpenTroubleshooting={onOpenTroubleshooting}
            onOpenApis={onOpenApis}
            onOpenTesting={onOpenTesting}
          />
          <PerformanceSourceReferences refs={activeComp.sourceRefs} />
        </aside>
      </div>

      {showTextEquivalent && (
        <section
          aria-label="Performance Architecture Textual Equivalent"
          className="space-y-3 rounded-xl border border-border/80 bg-surface/60 p-4"
        >
          <h4 className="font-mono text-xs font-semibold uppercase tracking-wider text-cyan">
            Accessible Textual Equivalent — Verified Component Relationships
          </h4>
          <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
            {VERIFIED_PERF_EDGES.map((edge) => (
              <button
                key={edge.id}
                type="button"
                onClick={() => {
                  setLocalSelectedId(edge.source);
                  onSelectItem?.(edge.source);
                }}
                className="rounded-lg border border-border/70 bg-background/60 p-3 text-left text-xs transition-colors hover:border-emerald/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
              >
                <div className="font-mono text-[11px] font-semibold text-emerald">{edge.label}</div>
                <div className="mt-1 text-[11px] text-muted-foreground">{edge.description}</div>
              </button>
            ))}
          </div>
        </section>
      )}
    </div>
  );
};

export const PerformanceArchitectureGraph: React.FC<PerformanceArchitectureGraphProps> = (
  props
) => (
  <ReactFlowProvider>
    <PerformanceArchitectureGraphInner {...props} />
  </ReactFlowProvider>
);

export default PerformanceArchitectureGraph;

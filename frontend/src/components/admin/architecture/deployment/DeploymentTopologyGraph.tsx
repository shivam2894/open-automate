import React, { useCallback, useMemo, useRef, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  Handle,
  Position,
  ReactFlow,
  type Edge,
  type Node,
  type NodeProps,
  type ReactFlowInstance,
} from '@xyflow/react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
  useDraggableFlowState,
} from '../shared/SmartFlowPrimitives';
import '@xyflow/react/dist/style.css';
import { useReducedMotion } from 'framer-motion';
import {
  Activity,
  Box,
  Database,
  HardDrive,
  ListTree,
  Maximize2,
  Network as NetworkIcon,
  RotateCcw,
  Server,
  Shield,
  Terminal,
} from 'lucide-react';
import {
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  PERSISTENT_VOLUMES,
  type DeploymentServiceDefinition,
} from '../../../../data/architecture-guide';

export type DeploymentGraphMode = 'topology' | 'network' | 'storage' | 'dependencies';

interface DeploymentGraphNodeData extends Record<string, unknown> {
  label: string;
  sublabel: string;
  kind: 'service' | 'network' | 'volume';
  tier?: DeploymentServiceDefinition['tier'] | 'internal-net' | 'external-net' | 'volume';
  isSelected: boolean;
}

const TIER_BADGE_CLASSES: Record<string, string> = {
  edge: 'border-cyan/60 bg-cyan/10 text-cyan',
  application: 'border-primary/60 bg-primary/10 text-primary',
  worker: 'border-emerald-400/50 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300',
  datastore: 'border-amber-400/50 bg-amber-500/10 text-amber-700 dark:text-amber-300',
  observability: 'border-violet-400/50 bg-violet-500/10 text-violet-700 dark:text-violet-300',
  management: 'border-rose-400/50 bg-rose-500/10 text-rose-700 dark:text-rose-300',
  'internal-net': 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300',
  'external-net': 'border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300',
  volume: 'border-cyan/50 bg-cyan/10 text-cyan',
};

const NODE_ICON: Record<string, React.ComponentType<{ className?: string }>> = {
  edge: Shield,
  application: Server,
  worker: Terminal,
  datastore: Database,
  observability: Activity,
  management: Box,
  'internal-net': NetworkIcon,
  'external-net': NetworkIcon,
  volume: HardDrive,
};

const DeploymentNodeRenderer: React.FC<NodeProps<Node<DeploymentGraphNodeData>>> = ({ data }) => {
  const Icon = NODE_ICON[data.tier ?? 'application'] ?? Box;
  const tone = TIER_BADGE_CLASSES[data.tier ?? 'application'] ?? TIER_BADGE_CLASSES.application;

  return (
    <div
      className={`w-[205px] rounded-xl border px-3 py-2 shadow-md transition-colors ${
        data.isSelected
          ? 'border-primary bg-card ring-2 ring-primary/40'
          : 'border-border bg-card hover:border-cyan/60'
      }`}
    >
      <Handle type="target" position={Position.Left} className="!bg-cyan !w-2 !h-2" />
      <div className="flex items-start gap-2">
        <div className={`p-1.5 rounded-lg border shrink-0 ${tone}`}>
          <Icon className="w-3.5 h-3.5" aria-hidden="true" />
        </div>
        <div className="min-w-0">
          <div className="text-xs font-semibold text-foreground leading-tight truncate">
            {data.label}
          </div>
          <div className="text-[10px] font-mono text-muted-foreground truncate mt-0.5">
            {data.sublabel}
          </div>
        </div>
      </div>
      <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
    </div>
  );
};

const nodeTypes = { deploymentNode: DeploymentNodeRenderer };

interface DeploymentTopologyGraphProps {
  mode: DeploymentGraphMode;
  selectedId?: string | null;
  onSelectNode?: (kind: 'service' | 'network' | 'volume', id: string) => void;
  title?: string;
  description?: string;
}

const TIER_COLUMN: Record<DeploymentServiceDefinition['tier'], number> = {
  edge: 0,
  application: 1,
  worker: 2,
  datastore: 2,
  observability: 3,
  management: 0,
};

export const DeploymentTopologyGraph: React.FC<DeploymentTopologyGraphProps> = ({
  mode,
  selectedId,
  onSelectNode,
  title,
  description,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const rfInstanceRef = useRef<ReactFlowInstance<Node<DeploymentGraphNodeData>, Edge> | null>(null);
  const [showTextualView, setShowTextualView] = useState(false);

  const { nodes, edges, textSummary } = useMemo(() => {
    const builtNodes: Node<DeploymentGraphNodeData>[] = [];
    const builtEdges: Edge[] = [];
    const summaryEdges: Array<{ id: string; from: string; to: string; label: string }> = [];

    if (mode === 'topology' || mode === 'dependencies') {
      const tierCounters: Record<number, number> = { 0: 0, 1: 0, 2: 0, 3: 0 };
      DEPLOYMENT_SERVICES.forEach((svc) => {
        const col = TIER_COLUMN[svc.tier] ?? 1;
        const row = tierCounters[col] ?? 0;
        tierCounters[col] = row + 1;
        builtNodes.push({
          id: svc.id,
          type: 'deploymentNode',
          position: { x: col * 255, y: row * 82 },
          data: {
            label: svc.serviceName.replace('openautomate-', ''),
            sublabel: `${svc.tier} · ${svc.internalPorts[0] ? `:${svc.internalPorts[0]}` : 'outbound'}`,
            kind: 'service',
            tier: svc.tier,
            isSelected: selectedId === svc.id,
          },
        });
      });

      DEPLOYMENT_SERVICES.forEach((svc) => {
        svc.dependsOnServiceIds.forEach((depId) => {
          const isHighlighted = selectedId === svc.id || selectedId === depId;
          const edgeId = `e-${svc.id}-${depId}`;
          builtEdges.push({
            id: edgeId,
            source: depId,
            target: svc.id,
            animated: !shouldReduceMotion && isHighlighted,
            style: {
              stroke: isHighlighted ? 'oklch(0.75 0.16 175)' : 'rgba(148, 163, 184, 0.35)',
              strokeWidth: isHighlighted ? 2.2 : 1.2,
            },
          });
          summaryEdges.push({
            id: edgeId,
            from: depId,
            to: svc.id,
            label: 'service_healthy dependency',
          });
        });
      });
    } else if (mode === 'network') {
      DOCKER_NETWORKS.forEach((net, idx) => {
        builtNodes.push({
          id: net.id,
          type: 'deploymentNode',
          position: { x: 0, y: idx * 82 },
          data: {
            label: net.name,
            sublabel: net.internal ? 'internal-only' : 'external-bridge',
            kind: 'network',
            tier: net.internal ? 'internal-net' : 'external-net',
            isSelected: selectedId === net.id,
          },
        });
      });

      const relevantServices = selectedId && selectedId.startsWith('net-')
        ? DEPLOYMENT_SERVICES.filter((s) => s.networkIds.includes(selectedId))
        : DEPLOYMENT_SERVICES;

      relevantServices.forEach((svc, idx) => {
        builtNodes.push({
          id: svc.id,
          type: 'deploymentNode',
          position: { x: 340, y: idx * 78 },
          data: {
            label: svc.serviceName.replace('openautomate-', ''),
            sublabel: svc.tier,
            kind: 'service',
            tier: svc.tier,
            isSelected: selectedId === svc.id,
          },
        });
        svc.networkIds.forEach((netId) => {
          if (selectedId && selectedId.startsWith('net-') && netId !== selectedId) return;
          const isHighlighted = selectedId === netId || selectedId === svc.id;
          const edgeId = `e-${netId}-${svc.id}`;
          builtEdges.push({
            id: edgeId,
            source: netId,
            target: svc.id,
            animated: !shouldReduceMotion && isHighlighted,
            style: {
              stroke: isHighlighted ? 'oklch(0.75 0.16 175)' : 'rgba(148, 163, 184, 0.3)',
              strokeWidth: isHighlighted ? 2.2 : 1.2,
            },
          });
          summaryEdges.push({
            id: edgeId,
            from: netId,
            to: svc.id,
            label: 'attaches to network',
          });
        });
      });
    } else if (mode === 'storage') {
      PERSISTENT_VOLUMES.forEach((vol, idx) => {
        builtNodes.push({
          id: vol.id,
          type: 'deploymentNode',
          position: { x: 0, y: idx * 82 },
          data: {
            label: vol.name,
            sublabel: `${vol.selinuxLabel} · ${vol.containerMountPath}`,
            kind: 'volume',
            tier: 'volume',
            isSelected: selectedId === vol.id,
          },
        });
      });

      const mountingServices = DEPLOYMENT_SERVICES.filter((s) => s.volumeIds.length > 0);
      mountingServices.forEach((svc, idx) => {
        builtNodes.push({
          id: svc.id,
          type: 'deploymentNode',
          position: { x: 340, y: idx * 88 },
          data: {
            label: svc.serviceName.replace('openautomate-', ''),
            sublabel: `${svc.volumeIds.length} volume(s)`,
            kind: 'service',
            tier: svc.tier,
            isSelected: selectedId === svc.id,
          },
        });
        svc.volumeIds.forEach((volId) => {
          const isHighlighted = selectedId === volId || selectedId === svc.id;
          const edgeId = `e-${volId}-${svc.id}`;
          builtEdges.push({
            id: edgeId,
            source: volId,
            target: svc.id,
            animated: !shouldReduceMotion && isHighlighted,
            style: {
              stroke: isHighlighted ? 'oklch(0.75 0.16 175)' : 'rgba(148, 163, 184, 0.35)',
              strokeWidth: isHighlighted ? 2.2 : 1.2,
            },
          });
          summaryEdges.push({
            id: edgeId,
            from: volId,
            to: svc.id,
            label: 'mounted by',
          });
        });
      });
    }

    const scaledNodes: Node<DeploymentGraphNodeData>[] = builtNodes.map((n) => ({
      ...n,
      draggable: true,
      position: {
        x: Math.round(n.position.x * 1.38),
        y: Math.round(n.position.y * 1.3),
      },
    }));

    return {
      nodes: scaledNodes,
      edges: enhanceSmartEdges(builtEdges, { pathStyle: 'bezier' }),
      textSummary: summaryEdges,
    };
  }, [mode, selectedId, shouldReduceMotion]);

  const {
    nodes: rfNodes,
    edges: rfEdges,
    onNodesChange,
    onEdgesChange,
    resetPositions,
  } = useDraggableFlowState(nodes, edges, mode);

  const handleFitView = useCallback(() => {
    rfInstanceRef.current?.fitView({ padding: 0.16, duration: shouldReduceMotion ? 0 : 220 });
  }, [shouldReduceMotion]);

  const handleReset = useCallback(() => {
    resetPositions();
    window.setTimeout(() => {
      rfInstanceRef.current?.fitView({ padding: 0.16, duration: shouldReduceMotion ? 0 : 220 });
    }, 30);
  }, [resetPositions, shouldReduceMotion]);

  return (
    <section
      aria-label={title ?? 'Deployment interactive graph'}
      className="rounded-xl border border-border/80 bg-card/80 overflow-hidden"
    >
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-2.5 border-b border-border/70 bg-surface/60">
        <div>
          <h3 className="text-xs font-semibold text-foreground">
            {title ?? 'Interactive Deployment Graph'}
          </h3>
          {description && (
            <p className="text-[11px] text-muted-foreground">{description}</p>
          )}
        </div>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={handleFitView}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-[11px] text-muted-foreground hover:text-foreground hover:border-cyan/50 transition-colors cursor-pointer"
            aria-label="Fit graph to view"
          >
            <Maximize2 className="w-3 h-3" aria-hidden="true" />
            <span>Fit View</span>
          </button>
          <button
            type="button"
            onClick={handleReset}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-[11px] text-muted-foreground hover:text-foreground hover:border-cyan/50 transition-colors cursor-pointer"
            aria-label="Reset graph viewport"
          >
            <RotateCcw className="w-3 h-3" aria-hidden="true" />
            <span>Reset</span>
          </button>
          <button
            type="button"
            onClick={() => setShowTextualView((prev) => !prev)}
            aria-pressed={showTextualView}
            className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] transition-colors cursor-pointer ${
              showTextualView
                ? 'border-primary/60 bg-primary/15 text-primary font-medium'
                : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
            }`}
          >
            <ListTree className="w-3 h-3" aria-hidden="true" />
            <span>{showTextualView ? 'Graph View' : 'Textual Equivalent'}</span>
          </button>
        </div>
      </div>

      {showTextualView ? (
        <div className="p-4 space-y-4 max-h-[420px] overflow-y-auto" role="region" aria-label="Textual graph equivalent">
          <div>
            <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
              Nodes ({nodes.length}) — Keyboard Selectable
            </div>
            <div className="flex flex-wrap gap-1.5">
              {nodes.map((node) => (
                <button
                  key={node.id}
                  type="button"
                  onClick={() => onSelectNode?.(node.data.kind, node.id)}
                  className={`rounded-lg border px-2.5 py-1 text-left text-xs transition-colors cursor-pointer ${
                    node.data.isSelected
                      ? 'border-primary bg-primary/15 text-primary font-semibold'
                      : 'border-border/70 bg-surface text-foreground hover:border-cyan/50'
                  }`}
                >
                  <span className="font-mono">{node.data.label}</span>
                  <span className="ml-1.5 text-[10px] text-muted-foreground">({node.data.sublabel})</span>
                </button>
              ))}
            </div>
          </div>
          <div>
            <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mb-2">
              Edges ({textSummary.length})
            </div>
            <ul className="space-y-1 text-xs font-mono text-muted-foreground">
              {textSummary.map((edge) => (
                <li key={edge.id} className="flex items-center gap-2">
                  <span className="text-foreground">{edge.from}</span>
                  <span aria-hidden="true">→</span>
                  <span className="text-cyan">{edge.to}</span>
                  <span className="text-[11px] text-muted-foreground">({edge.label})</span>
                </li>
              ))}
            </ul>
          </div>
        </div>
      ) : (
        <div className="h-[460px] w-full bg-background/60">
          <ReactFlow
            nodes={rfNodes}
            edges={rfEdges}
            nodeTypes={nodeTypes}
            edgeTypes={SMART_EDGE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            nodesDraggable
            onInit={(inst) => {
              rfInstanceRef.current = inst;
            }}
            onNodeClick={(_, node) => {
              const data = node.data as DeploymentGraphNodeData;
              onSelectNode?.(data.kind, node.id);
            }}
            fitView
            fitViewOptions={{ padding: 0.16 }}
            minZoom={0.3}
            maxZoom={1.8}
            proOptions={{ hideAttribution: true }}
          >
            <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} color="#334155" />
            <Controls showInteractive={false} className="!bg-card !border-border !text-foreground" />
            <DarkMiniMap />
          </ReactFlow>
        </div>
      )}
    </section>
  );
};

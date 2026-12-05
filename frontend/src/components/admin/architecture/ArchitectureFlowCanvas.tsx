import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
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
  useDraggableFlowState,
} from './shared/SmartFlowPrimitives';
import '@xyflow/react/dist/style.css';
import {
  Activity,
  Box,
  Cpu,
  Database,
  Globe,
  Layers,
  Maximize2,
  RotateCcw,
  Server,
  Shield,
  Terminal,
  User,
  X,
} from 'lucide-react';
import {
  buildReactFlowGraph,
  type ArchitectureComponent,
  type ArchitectureComponentCategory,
  type ArchitectureNodeData,
  type DiagramViewDefinition,
  type GroupNodeData,
  type Relationship,
} from '../../../data/architecture-guide';

const CATEGORY_ICON: Record<
  ArchitectureComponentCategory,
  React.ComponentType<{ className?: string }>
> = {
  actor: User,
  frontend: Globe,
  backend: Server,
  'execution-core': Cpu,
  worker: Terminal,
  extension: Layers,
  datastore: Database,
  messaging: Layers,
  edge: Shield,
  observability: Activity,
  external: Box,
};

const GROUP_TONE_CLASSES: Record<string, string> = {
  emerald: 'border-emerald-500/35 bg-emerald-500/[0.04]',
  cyan: 'border-cyan/35 bg-cyan/[0.04]',
  slate: 'border-border/80 bg-surface/40',
  amber: 'border-amber-500/35 bg-amber-500/[0.04]',
};

const ArchitectureNodeRenderer: React.FC<NodeProps<Node<ArchitectureNodeData>>> = ({
  data,
}) => {
  const { component, isSelected } = data;
  const Icon = CATEGORY_ICON[component.category] ?? Box;

  return (
    <div
      className={`w-[242px] cursor-grab active:cursor-grabbing rounded-xl border px-3.5 py-2.5 shadow-md transition-colors ${
        isSelected
          ? 'border-primary bg-card ring-2 ring-primary/40'
          : 'border-border bg-card hover:border-cyan/60'
      }`}
    >
      <Handle type="target" position={Position.Left} className="!bg-cyan !w-2.5 !h-2.5" />
      <div className="flex items-start gap-2.5">
        <div className="p-1.5 rounded-lg bg-primary/10 border border-primary/25 text-primary shrink-0 mt-0.5">
          <Icon className="w-3.5 h-3.5" aria-hidden="true" />
        </div>
        <div className="min-w-0">
          <div className="text-xs font-semibold text-foreground leading-snug break-words">
            {component.displayName}
          </div>
          <div className="text-[10px] font-mono text-muted-foreground leading-tight mt-0.5">
            {component.kindLabel}
          </div>
        </div>
      </div>
      <Handle type="source" position={Position.Right} className="!bg-primary !w-2.5 !h-2.5" />
    </div>
  );
};

const ArchitectureGroupRenderer: React.FC<NodeProps<Node<GroupNodeData>>> = ({
  data,
}) => {
  const { group } = data;
  const toneClass = GROUP_TONE_CLASSES[group.tone] ?? GROUP_TONE_CLASSES.slate;
  return (
    <div
      className={`w-full h-full rounded-2xl border border-dashed px-3 py-2 pointer-events-none ${toneClass}`}
    >
      <span className="font-mono text-[10.5px] uppercase tracking-wider text-muted-foreground">
        {group.label}
      </span>
    </div>
  );
};

const nodeTypes = {
  architectureNode: ArchitectureNodeRenderer,
  architectureGroup: ArchitectureGroupRenderer,
};

interface ArchitectureFlowCanvasProps {
  view: DiagramViewDefinition;
  components: readonly ArchitectureComponent[];
  relationships: readonly Relationship[];
  selectedComponentId: string | null;
  selectedRelationshipId: string | null;
  onSelectComponent: (id: string) => void;
  onSelectRelationship: (id: string) => void;
  onClearSelection: () => void;
}

export const ArchitectureFlowCanvas: React.FC<ArchitectureFlowCanvasProps> = ({
  view,
  components,
  relationships,
  selectedComponentId,
  selectedRelationshipId,
  onSelectComponent,
  onSelectRelationship,
  onClearSelection,
}) => {
  const rfInstance = useRef<ReactFlowInstance | null>(null);
  const [prefersReducedMotion, setPrefersReducedMotion] = useState<boolean>(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
      return false;
    }
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  });

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const mql = window.matchMedia('(prefers-reduced-motion: reduce)');
    const handleChange = (e: MediaQueryListEvent) => setPrefersReducedMotion(e.matches);
    mql.addEventListener?.('change', handleChange);
    return () => mql.removeEventListener?.('change', handleChange);
  }, []);

  const { nodes: computedNodes, edges: computedEdges } = useMemo(() => {
    const graph = buildReactFlowGraph(
      view,
      components,
      relationships,
      selectedComponentId,
      selectedRelationshipId
    );
    if (!prefersReducedMotion) return graph;
    return {
      nodes: graph.nodes,
      edges: graph.edges.map((edge) => ({ ...edge, animated: false })),
    };
  }, [view, components, relationships, selectedComponentId, selectedRelationshipId, prefersReducedMotion]);

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } =
    useDraggableFlowState(computedNodes, computedEdges, view.id);

  const handleFitView = useCallback(() => {
    rfInstance.current?.fitView({
      padding: 0.14,
      duration: prefersReducedMotion ? 0 : 200,
    });
  }, [prefersReducedMotion]);

  const handleReset = useCallback(() => {
    resetPositions();
    window.setTimeout(() => {
      rfInstance.current?.fitView({
        padding: 0.14,
        duration: prefersReducedMotion ? 0 : 200,
      });
    }, 30);
  }, [resetPositions, prefersReducedMotion]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      rfInstance.current?.fitView({ padding: 0.16, duration: 0 });
    }, 40);
    return () => window.clearTimeout(timer);
  }, [view.id]);

  const handleNodeClick = useCallback(
    (_: React.MouseEvent, node: Node) => {
      if (node.type === 'architectureNode') {
        onSelectComponent(node.id);
      }
    },
    [onSelectComponent]
  );

  const handleEdgeClick = useCallback(
    (_: React.MouseEvent, edge: Edge) => {
      onSelectRelationship(edge.id);
    },
    [onSelectRelationship]
  );

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-3 text-[11px] font-mono text-muted-foreground">
          <span className="inline-flex items-center gap-1.5">
            <span className="w-2.5 h-0.5 bg-cyan inline-block" aria-hidden="true" />
            Sync / Direct
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="w-2.5 h-0.5 bg-cyan inline-block border-b border-dashed" aria-hidden="true" />
            Async / Stream (animated)
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="w-2.5 h-2.5 rounded border border-primary inline-block" aria-hidden="true" />
            Selected
          </span>
        </div>

        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={handleFitView}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-xs text-foreground hover:bg-surface-raised focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
          >
            <Maximize2 className="w-3 h-3" aria-hidden="true" />
            <span>Fit View</span>
          </button>
          <button
            type="button"
            onClick={handleReset}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-xs text-foreground hover:bg-surface-raised focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
          >
            <RotateCcw className="w-3 h-3" aria-hidden="true" />
            <span>Reset</span>
          </button>
          {(selectedComponentId || selectedRelationshipId) && (
            <button
              type="button"
              onClick={onClearSelection}
              className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-xs text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              <X className="w-3 h-3" aria-hidden="true" />
              <span>Clear</span>
            </button>
          )}
        </div>
      </div>

      <div
        className="h-[460px] sm:h-[600px] w-full rounded-xl border border-border/80 bg-background/80 overflow-hidden"
        role="region"
        aria-label={`${view.title} interactive diagram`}
      >
        <ReactFlow
          nodes={nodes}
          edges={edges}
          nodeTypes={nodeTypes}
          edgeTypes={SMART_EDGE_TYPES}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          nodesDraggable
          onInit={(instance) => {
            rfInstance.current = instance;
          }}
          onNodeClick={handleNodeClick}
          onEdgeClick={handleEdgeClick}
          fitView
          minZoom={0.28}
          maxZoom={2}
          proOptions={{ hideAttribution: true }}
        >
          <Background variant={BackgroundVariant.Dots} color="rgba(148, 163, 184, 0.2)" gap={24} size={1.2} />
          <Controls showInteractive={false} />
          <DarkMiniMap nodeColor={(n) => (n.type === 'architectureGroup' ? 'rgba(56, 189, 248, 0.2)' : '#38bdf8')} />
        </ReactFlow>
      </div>
    </div>
  );
};

export default ArchitectureFlowCanvas;

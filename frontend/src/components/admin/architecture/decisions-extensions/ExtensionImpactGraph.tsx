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
import { ListTree, Maximize2, RotateCcw, Wrench } from 'lucide-react';
import {
  EXTENSION_IMPACT_EDGES,
  EXTENSION_PLAYBOOKS,
  type ImpactGraphEvidenceKind,
} from '../../../../data/architecture-guide';

interface ImpactNodeData extends Record<string, unknown> {
  label: string;
  sublabel: string;
  isPlaybook: boolean;
  isSelected: boolean;
}

const EDGE_STYLE: Record<ImpactGraphEvidenceKind, { stroke: string; dash?: string; badge: string }> = {
  'verified-source': { stroke: 'oklch(0.75 0.16 175)', badge: 'Verified Source' },
  'documented-architecture': { stroke: 'oklch(0.78 0.14 210)', dash: '5 3', badge: 'Documented Architecture' },
  'inferred-conceptual': { stroke: 'oklch(0.75 0.15 75)', dash: '2 4', badge: 'Inferred / Conceptual' },
};

const ImpactNodeRenderer: React.FC<NodeProps<Node<ImpactNodeData>>> = ({ data }) => (
  <div
    className={`w-[210px] rounded-xl border px-3 py-2 shadow-md transition-colors ${
      data.isSelected
        ? 'border-primary bg-card ring-2 ring-primary/40'
        : 'border-border bg-card hover:border-cyan/60'
    }`}
  >
    <Handle type="target" position={Position.Left} className="!bg-cyan !w-2 !h-2" />
    <div className="flex items-start gap-2">
      <div className="p-1.5 rounded-lg border border-primary/40 bg-primary/10 text-primary shrink-0">
        <Wrench className="w-3.5 h-3.5" aria-hidden="true" />
      </div>
      <div className="min-w-0">
        <div className="text-xs font-semibold text-foreground leading-tight truncate">{data.label}</div>
        <div className="text-[10px] font-mono text-muted-foreground truncate mt-0.5">{data.sublabel}</div>
      </div>
    </div>
    <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
  </div>
);

const nodeTypes = { impactNode: ImpactNodeRenderer };

interface ExtensionImpactGraphProps {
  selectedPlaybookId?: string | null;
  onSelectPlaybook?: (playbookId: string) => void;
}

export const ExtensionImpactGraph: React.FC<ExtensionImpactGraphProps> = ({
  selectedPlaybookId,
  onSelectPlaybook,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const rfRef = useRef<ReactFlowInstance<Node<ImpactNodeData>, Edge> | null>(null);
  const [showTextual, setShowTextual] = useState(false);

  const { nodes: computedNodes, edges: computedEdges } = useMemo(() => {
    const builtNodes: Node<ImpactNodeData>[] = [];
    const targetIds = Array.from(new Set(EXTENSION_IMPACT_EDGES.map((e) => e.to))).filter(
      (id) => !EXTENSION_PLAYBOOKS.some((p) => p.id === id)
    );

    EXTENSION_PLAYBOOKS.forEach((pb, idx) => {
      builtNodes.push({
        id: pb.id,
        type: 'impactNode',
        draggable: true,
        position: { x: 0, y: idx * 105 },
        data: {
          label: pb.title.replace(/^\d+\.\s*/, ''),
          sublabel: pb.affectedModules.join(', '),
          isPlaybook: true,
          isSelected: selectedPlaybookId === pb.id,
        },
      });
    });

    targetIds.forEach((tid, idx) => {
      builtNodes.push({
        id: tid,
        type: 'impactNode',
        draggable: true,
        position: { x: 740, y: idx * 145 + 40 },
        data: {
          label: tid,
          sublabel: 'Target Architecture Component',
          isPlaybook: false,
          isSelected: false,
        },
      });
    });

    const builtEdges: Edge[] = enhanceSmartEdges(
      EXTENSION_IMPACT_EDGES.map((edge) => {
        const styleCfg = EDGE_STYLE[edge.evidenceKind];
        const isHighlighted = selectedPlaybookId === edge.from;
        const fullLabel = `${edge.label} [${styleCfg.badge}]`;
        return {
          id: edge.id,
          source: edge.from,
          target: edge.to,
          label: fullLabel,
          animated: !shouldReduceMotion && isHighlighted,
          style: {
            stroke: styleCfg.stroke,
            strokeDasharray: styleCfg.dash,
            strokeWidth: isHighlighted ? 2.4 : 1.5,
          },
          data: { fullLabel, isSelected: isHighlighted },
        };
      }),
      { pathStyle: 'bezier' }
    );

    return { nodes: builtNodes, edges: builtEdges };
  }, [selectedPlaybookId, shouldReduceMotion]);

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } =
    useDraggableFlowState(computedNodes, computedEdges, 'extension-impact');

  const handleFitView = useCallback(() => {
    rfRef.current?.fitView({ padding: 0.16, duration: shouldReduceMotion ? 0 : 220 });
  }, [shouldReduceMotion]);

  const handleReset = useCallback(() => {
    resetPositions();
    window.setTimeout(() => {
      rfRef.current?.fitView({ padding: 0.16, duration: shouldReduceMotion ? 0 : 220 });
    }, 30);
  }, [resetPositions, shouldReduceMotion]);

  return (
    <section
      aria-label="Extension Impact Graph"
      className="rounded-xl border border-border/80 bg-card/80 overflow-hidden"
    >
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-2.5 border-b border-border/70 bg-surface/60">
        <div>
          <h3 className="text-xs font-semibold text-foreground">
            Extension Impact Graph (Evidence-Classified Edges)
          </h3>
          <p className="text-[11px] text-muted-foreground">
            Distinguishes Verified Source (solid), Documented Architecture (dashed), and Inferred Conceptual (dotted) edges.
          </p>
        </div>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={handleFitView}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-[11px] text-muted-foreground hover:text-foreground cursor-pointer"
            aria-label="Fit impact graph to view"
          >
            <Maximize2 className="w-3 h-3" aria-hidden="true" />
            <span>Fit View</span>
          </button>
          <button
            type="button"
            onClick={handleReset}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-[11px] text-muted-foreground hover:text-foreground cursor-pointer"
            aria-label="Reset impact graph viewport"
          >
            <RotateCcw className="w-3 h-3" aria-hidden="true" />
            <span>Reset</span>
          </button>
          <button
            type="button"
            onClick={() => setShowTextual((prev) => !prev)}
            aria-pressed={showTextual}
            className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] cursor-pointer ${
              showTextual
                ? 'border-primary/60 bg-primary/15 text-primary font-medium'
                : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
            }`}
          >
            <ListTree className="w-3 h-3" aria-hidden="true" />
            <span>{showTextual ? 'Graph View' : 'Textual Equivalent'}</span>
          </button>
        </div>
      </div>

      {showTextual ? (
        <div className="p-4 space-y-3 max-h-[380px] overflow-y-auto" role="region" aria-label="Textual impact graph equivalent">
          <div className="flex flex-wrap gap-1.5">
            {EXTENSION_PLAYBOOKS.map((pb) => (
              <button
                key={pb.id}
                type="button"
                onClick={() => onSelectPlaybook?.(pb.id)}
                className={`rounded-lg border px-2.5 py-1 text-xs font-mono cursor-pointer ${
                  selectedPlaybookId === pb.id
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-surface text-foreground hover:border-cyan/50'
                }`}
              >
                {pb.title}
              </button>
            ))}
          </div>
          <ul className="space-y-1.5 text-xs font-mono">
            {EXTENSION_IMPACT_EDGES.map((e) => (
              <li key={e.id} className="flex flex-wrap items-center gap-2 text-muted-foreground">
                <span className="text-foreground">{e.from}</span>
                <span aria-hidden="true">→</span>
                <span className="text-cyan">{e.to}</span>
                <span>({e.label})</span>
                <span className="rounded border border-border px-1.5 py-0.5 text-[10px]">
                  {EDGE_STYLE[e.evidenceKind].badge}
                </span>
              </li>
            ))}
          </ul>
        </div>
      ) : (
        <div className="h-[460px] w-full bg-background/60">
          <ReactFlow
            nodes={nodes}
            edges={edges}
            nodeTypes={nodeTypes}
            edgeTypes={SMART_EDGE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            nodesDraggable
            onInit={(inst) => {
              rfRef.current = inst;
            }}
            onNodeClick={(_, node) => {
              const data = node.data as ImpactNodeData;
              if (data.isPlaybook) onSelectPlaybook?.(node.id);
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

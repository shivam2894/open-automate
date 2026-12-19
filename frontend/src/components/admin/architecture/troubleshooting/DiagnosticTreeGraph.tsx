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
import { CheckCircle2, Compass, GitBranch, ListTree, Maximize2, RotateCcw } from 'lucide-react';
import type { DiagnosticScenario, DiagnosticStepNode } from '../../../../data/architecture-guide';

interface DiagnosticGraphNodeData extends Record<string, unknown> {
  label: string;
  kind: 'root' | 'decision' | 'terminal';
  component: string;
  state: 'current' | 'visited' | 'unvisited';
}

const NODE_STYLE_BY_STATE: Record<'current' | 'visited' | 'unvisited', string> = {
  current: 'border-primary bg-primary/15 ring-2 ring-primary/40 text-foreground',
  visited: 'border-emerald-500/50 bg-emerald-500/10 text-foreground',
  unvisited: 'border-border bg-card text-muted-foreground hover:border-cyan/60',
};

const DiagnosticNodeRenderer: React.FC<NodeProps<Node<DiagnosticGraphNodeData>>> = ({ data }) => {
  const Icon =
    data.kind === 'root' ? Compass : data.kind === 'terminal' ? CheckCircle2 : GitBranch;
  const kindLabel =
    data.kind === 'root' ? 'START' : data.kind === 'terminal' ? 'OUTCOME' : 'CHECK';

  return (
    <div
      className={`w-[220px] rounded-xl border px-3 py-2.5 shadow-sm transition-colors duration-150 ${
        NODE_STYLE_BY_STATE[data.state]
      }`}
    >
      {data.kind !== 'root' && (
        <Handle type="target" position={Position.Left} className="!bg-cyan !w-2 !h-2" />
      )}
      <div className="flex items-start gap-2">
        <div className="p-1.5 rounded-lg border border-border/70 bg-background/70 text-primary shrink-0">
          <Icon className="w-3.5 h-3.5" aria-hidden="true" />
        </div>
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-1.5">
            <span className="font-mono text-[9px] uppercase tracking-wider px-1.5 py-0.5 rounded bg-background/80 border border-border/60 text-foreground">
              {kindLabel}
            </span>
            {data.state === 'current' && (
              <span className="font-mono text-[9px] uppercase tracking-wider px-1.5 py-0.5 rounded bg-primary/20 text-primary font-semibold">
                Current
              </span>
            )}
            {data.state === 'visited' && (
              <span className="font-mono text-[9px] uppercase tracking-wider px-1.5 py-0.5 rounded bg-emerald-500/20 text-emerald-700 dark:text-emerald-300">
                Visited
              </span>
            )}
          </div>
          <div className="text-xs font-semibold text-foreground leading-snug mt-1 line-clamp-2">
            {data.label}
          </div>
          <div className="text-[10px] font-mono text-muted-foreground truncate mt-0.5">
            {data.component}
          </div>
        </div>
      </div>
      {data.kind !== 'terminal' && (
        <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
      )}
    </div>
  );
};

const nodeTypes = { diagnosticNode: DiagnosticNodeRenderer };

export interface DiagnosticTreeGraphProps {
  scenario: DiagnosticScenario;
  currentNodeId: string;
  visitedNodeIds: ReadonlySet<string>;
  selectedBranchEdgeIds: ReadonlySet<string>;
  onSelectNode: (nodeId: string) => void;
}

function computeDagLayout(scenario: DiagnosticScenario): Map<string, { x: number; y: number }> {
  const depthMap = new Map<string, number>();
  const nodeMap = new Map<string, DiagnosticStepNode>(scenario.nodes.map((n) => [n.id, n]));
  const queue: string[] = [scenario.rootNodeId];
  depthMap.set(scenario.rootNodeId, 0);

  while (queue.length > 0) {
    const id = queue.shift()!;
    const depth = depthMap.get(id) ?? 0;
    const node = nodeMap.get(id);
    if (node?.kind === 'decision') {
      for (const br of node.branches) {
        const nextDepth = depth + 1;
        if (!depthMap.has(br.nextNodeId) || (depthMap.get(br.nextNodeId) ?? 0) < nextDepth) {
          depthMap.set(br.nextNodeId, nextDepth);
          queue.push(br.nextNodeId);
        }
      }
    }
  }

  const byLayer = new Map<number, string[]>();
  for (const node of scenario.nodes) {
    const d = depthMap.get(node.id) ?? 0;
    const list = byLayer.get(d) ?? [];
    list.push(node.id);
    byLayer.set(d, list);
  }

  const positions = new Map<string, { x: number; y: number }>();
  for (const [layer, ids] of byLayer.entries()) {
    ids.forEach((id, idx) => {
      positions.set(id, {
        x: layer * 340,
        y: idx * 135,
      });
    });
  }
  return positions;
}

export const DiagnosticTreeGraph: React.FC<DiagnosticTreeGraphProps> = ({
  scenario,
  currentNodeId,
  visitedNodeIds,
  selectedBranchEdgeIds,
  onSelectNode,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const rfRef = useRef<ReactFlowInstance<Node<DiagnosticGraphNodeData>, Edge> | null>(null);
  const [showTextual, setShowTextual] = useState(false);

  const { nodes: computedNodes, edges: computedEdges } = useMemo(() => {
    const positions = computeDagLayout(scenario);
    const builtNodes: Node<DiagnosticGraphNodeData>[] = scenario.nodes.map((n) => {
      const pos = positions.get(n.id) ?? { x: 0, y: 0 };
      const kind: DiagnosticGraphNodeData['kind'] =
        n.id === scenario.rootNodeId ? 'root' : n.kind === 'terminal' ? 'terminal' : 'decision';
      const state: DiagnosticGraphNodeData['state'] =
        n.id === currentNodeId ? 'current' : visitedNodeIds.has(n.id) ? 'visited' : 'unvisited';
      return {
        id: n.id,
        type: 'diagnosticNode',
        draggable: true,
        position: {
          x: Math.round(pos.x * 1.35),
          y: Math.round(pos.y * 1.3),
        },
        data: {
          label: n.title,
          kind,
          component: n.responsibleComponent,
          state,
        },
      };
    });

    const builtEdges: Edge[] = [];
    for (const n of scenario.nodes) {
      if (n.kind === 'decision') {
        for (const br of n.branches) {
          const edgeId = `${n.id}::${br.id}->${br.nextNodeId}`;
          const isSelected = selectedBranchEdgeIds.has(edgeId);
          builtEdges.push({
            id: edgeId,
            source: n.id,
            target: br.nextNodeId,
            label: br.label,
            animated: !shouldReduceMotion && isSelected,
            style: {
              stroke: isSelected ? 'oklch(0.75 0.16 175)' : 'oklch(0.45 0.03 250)',
              strokeWidth: isSelected ? 2.5 : 1.5,
              strokeDasharray: isSelected ? undefined : '4 3',
            },
            data: { fullLabel: br.label, isSelected },
          });
        }
      }
    }

    return { nodes: builtNodes, edges: enhanceSmartEdges(builtEdges, { pathStyle: 'smoothstep' }) };
  }, [scenario, currentNodeId, visitedNodeIds, selectedBranchEdgeIds, shouldReduceMotion]);

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } =
    useDraggableFlowState(computedNodes, computedEdges, scenario.id);

  const handleFitView = useCallback(() => {
    rfRef.current?.fitView({ padding: 0.2, duration: shouldReduceMotion ? 0 : 200 });
  }, [shouldReduceMotion]);

  const handleReset = useCallback(() => {
    resetPositions();
    window.setTimeout(() => {
      rfRef.current?.fitView({ padding: 0.2, duration: shouldReduceMotion ? 0 : 200 });
    }, 30);
  }, [resetPositions, shouldReduceMotion]);

  return (
    <div className="rounded-xl border border-border bg-card overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border px-4 py-2.5 bg-[var(--surface-card-muted)]">
        <div>
          <h3 className="text-xs font-semibold text-foreground">Interactive Diagnostic Tree (DAG)</h3>
          <p className="text-[11px] text-muted-foreground">
            Green = visited path · Cyan ring = current step · Dashed = unselected branch
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-1.5">
          <button
            type="button"
            onClick={handleFitView}
            aria-label="Fit diagnostic graph to view"
            className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1 text-[11px] font-mono text-foreground hover:border-primary cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <Maximize2 className="w-3 h-3" aria-hidden="true" />
            <span>Fit</span>
          </button>
          <button
            type="button"
            onClick={handleReset}
            aria-label="Reset diagnostic graph viewport"
            className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1 text-[11px] font-mono text-foreground hover:border-primary cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <RotateCcw className="w-3 h-3" aria-hidden="true" />
            <span>Reset</span>
          </button>
          <button
            type="button"
            onClick={() => setShowTextual((v) => !v)}
            aria-expanded={showTextual}
            className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1 text-[11px] font-mono text-foreground hover:border-cyan cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <ListTree className="w-3 h-3" aria-hidden="true" />
            <span>{showTextual ? 'Hide Textual Tree' : 'Textual Equivalent'}</span>
          </button>
        </div>
      </div>

      {showTextual ? (
        <div
          role="region"
          aria-label="Textual diagnostic tree equivalent"
          className="p-4 space-y-2.5 max-h-[380px] overflow-y-auto bg-background/50"
        >
          {scenario.nodes.map((node) => {
            const isCurrent = node.id === currentNodeId;
            const isVisited = visitedNodeIds.has(node.id);
            return (
              <div
                key={node.id}
                className={`rounded-lg border p-3 text-xs ${
                  isCurrent
                    ? 'border-primary bg-primary/10'
                    : isVisited
                    ? 'border-emerald-500/40 bg-emerald-500/5'
                    : 'border-border bg-card'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <button
                    type="button"
                    onClick={() => onSelectNode(node.id)}
                    className="font-semibold text-left text-foreground hover:text-primary cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary rounded"
                  >
                    [{node.id === scenario.rootNodeId ? 'START' : node.kind.toUpperCase()}] {node.title}
                  </button>
                  <span className="font-mono text-[10px] text-muted-foreground">
                    {isCurrent ? 'Current' : isVisited ? 'Visited' : 'Unvisited'} · {node.responsibleComponent}
                  </span>
                </div>
                <p className="mt-1 text-[11px] text-muted-foreground">{node.questionOrObservation}</p>
                {node.kind === 'decision' && (
                  <ul className="mt-2 space-y-1 pl-4 list-disc text-[11px] text-foreground">
                    {node.branches.map((br) => {
                      const edgeId = `${node.id}::${br.id}->${br.nextNodeId}`;
                      return (
                        <li key={br.id}>
                          <span className={selectedBranchEdgeIds.has(edgeId) ? 'text-emerald-700 dark:text-emerald-300 font-semibold' : ''}>
                            {br.label} → <code>{br.nextNodeId}</code>
                          </span>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </div>
            );
          })}
        </div>
      ) : (
        <div className="h-[520px] w-full bg-background/70">
          <ReactFlow
            nodes={nodes}
            edges={edges}
            nodeTypes={nodeTypes}
            edgeTypes={SMART_EDGE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            onInit={(inst) => {
              rfRef.current = inst;
            }}
            onNodeClick={(_, node) => onSelectNode(node.id)}
            fitView
            fitViewOptions={{ padding: 0.18 }}
            nodesDraggable
            nodesConnectable={false}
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

export default DiagnosticTreeGraph;

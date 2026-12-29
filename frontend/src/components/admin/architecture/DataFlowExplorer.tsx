import React, { useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  Handle,
  MarkerType,
  Position,
  ReactFlow,
  type Edge,
  type Node,
  type NodeProps,
} from '@xyflow/react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
  useDraggableFlowState,
} from './shared/SmartFlowPrimitives';
import {
  ArrowRight,
  Database,
  FileText,
  GitBranch,
  Layers,
  Network,
  Server,
} from 'lucide-react';
import {
  DATA_FLOWS,
  type DataFlow,
  type DataFlowEdge,
  type DataFlowNode,
  type LearningLevel,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface DataFlowExplorerProps {
  selectedFlowId: string;
  onSelectFlow: (flowId: string) => void;
  learningLevel: LearningLevel;
  reducedMotion: boolean;
  onOpenSequence: (sequenceId: string) => void;
  onOpenFeature: (featureId: string) => void;
  onOpenArchitectureComponent: (componentId: string) => void;
}

type FlowNodeData = {
  flowNode: DataFlowNode;
  isSelected: boolean;
};

const FlowNodeCard: React.FC<NodeProps<Node<FlowNodeData>>> = ({ data }) => {
  const { flowNode, isSelected } = data;
  return (
    <div
      className={`rounded-xl border px-3.5 py-2.5 min-w-[210px] max-w-[250px] text-left transition-colors ${
        isSelected
          ? 'border-primary bg-primary/15 shadow-md ring-2 ring-primary/40'
          : 'border-border/90 bg-surface hover:border-primary/50'
      }`}
    >
      <Handle type="target" position={Position.Left} className="!bg-primary !w-2 !h-2" />
      <div className="flex items-center justify-between gap-2 mb-1">
        <span className="text-[10px] font-mono uppercase tracking-wider px-1.5 py-0.5 rounded bg-background/80 text-muted-foreground border border-border/60">
          {flowNode.category}
        </span>
        <span className="text-[10px] font-mono text-emerald-400">
          {flowNode.evidenceStatus}
        </span>
      </div>
      <div className="text-xs font-semibold text-foreground leading-snug">
        {flowNode.label}
      </div>
      <div className="text-[11px] text-muted-foreground mt-1 line-clamp-2">
        {flowNode.responsibility}
      </div>
      <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
    </div>
  );
};

const nodeTypes = { flowNode: FlowNodeCard };

export const DataFlowExplorer: React.FC<DataFlowExplorerProps> = ({
  selectedFlowId,
  onSelectFlow,
  learningLevel,
  reducedMotion,
  onOpenSequence,
  onOpenFeature,
  onOpenArchitectureComponent,
}) => {
  const activeFlow: DataFlow = useMemo(
    () => DATA_FLOWS.find((f) => f.id === selectedFlowId) ?? DATA_FLOWS[0],
    [selectedFlowId]
  );

  const [selectedNodeId, setSelectedNodeId] = useState<string>(activeFlow.nodes[0]?.id ?? '');
  const [selectedEdgeId, setSelectedEdgeId] = useState<string | null>(null);
  const [showTextualOnly, setShowTextualOnly] = useState(false);

  const resolvedNodeId = activeFlow.nodes.some((n) => n.id === selectedNodeId)
    ? selectedNodeId
    : activeFlow.nodes[0]?.id ?? '';

  const selectedNode = activeFlow.nodes.find((n) => n.id === resolvedNodeId) ?? activeFlow.nodes[0];
  const selectedEdge: DataFlowEdge | undefined = activeFlow.edges.find(
    (e) => e.id === selectedEdgeId
  );

  const computedNodes: Node<FlowNodeData>[] = useMemo(
    () =>
      activeFlow.nodes.map((n) => ({
        id: n.id,
        type: 'flowNode',
        draggable: true,
        position: {
          x: Math.round(n.position.x * 1.38),
          y: Math.round(n.position.y * 1.32),
        },
        data: {
          flowNode: n,
          isSelected: n.id === resolvedNodeId,
        },
      })),
    [activeFlow, resolvedNodeId]
  );

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        activeFlow.edges.map((e) => {
          const isHighlighted =
            e.id === selectedEdgeId ||
            e.fromNodeId === resolvedNodeId ||
            e.toNodeId === resolvedNodeId;
          const fullLabel = `${e.label} [${e.syncMode}]`;
          return {
            id: e.id,
            source: e.fromNodeId,
            target: e.toNodeId,
            label: fullLabel,
            animated: !reducedMotion && isHighlighted,
            markerEnd: {
              type: MarkerType.ArrowClosed,
              color: isHighlighted ? '#38bdf8' : '#64748b',
            },
            style: {
              stroke: isHighlighted ? '#38bdf8' : '#64748b',
              strokeWidth: isHighlighted ? 2.2 : 1.5,
            },
            data: { fullLabel, isSelected: e.id === selectedEdgeId },
          };
        }),
        { pathStyle: 'bezier' }
      ),
    [activeFlow, selectedEdgeId, resolvedNodeId, reducedMotion]
  );

  const { nodes: rfNodes, edges: rfEdges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(computedNodes, computedEdges, activeFlow.id);

  const levelSummary =
    learningLevel === 'understand'
      ? activeFlow.understandSummary
      : learningLevel === 'explore'
        ? activeFlow.exploreSummary
        : activeFlow.engineerSummary;

  return (
    <div className="space-y-5">
      {/* Flow Selector */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2" role="tablist" aria-label="Data Flows">
          {DATA_FLOWS.map((flow) => {
            const active = flow.id === activeFlow.id;
            return (
              <button
                key={flow.id}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => {
                  onSelectFlow(flow.id);
                  setSelectedNodeId(flow.nodes[0]?.id ?? '');
                  setSelectedEdgeId(null);
                }}
                className={`rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                  active
                    ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                    : 'border-border/80 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
                }`}
              >
                {flow.title}
              </button>
            );
          })}
        </div>

        <button
          type="button"
          onClick={() => setShowTextualOnly((v) => !v)}
          className="inline-flex items-center gap-1.5 rounded-lg border border-border/80 bg-[var(--surface-card-muted)] px-3 py-1.5 text-xs font-medium text-foreground hover:border-primary/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
        >
          <FileText className="w-3.5 h-3.5" aria-hidden="true" />
          {showTextualOnly ? 'Show Interactive Graph' : 'Textual View Only'}
        </button>
      </div>

      {/* Flow Summary Banner */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-base font-semibold text-foreground">{activeFlow.title}</h3>
            <p className="text-xs font-mono text-muted-foreground mt-0.5">{activeFlow.subtitle}</p>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {activeFlow.relatedSequenceIds.map((seqId) => (
              <button
                key={seqId}
                type="button"
                onClick={() => onOpenSequence(seqId)}
                className="inline-flex items-center gap-1 rounded-md border border-sky-500/40 bg-sky-500/10 px-2 py-1 text-[11px] font-medium text-sky-700 dark:text-sky-300 hover:bg-sky-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                <GitBranch className="w-3 h-3" aria-hidden="true" />
                Sequence: {seqId.replace('seq-', '')}
              </button>
            ))}
            {activeFlow.relatedFeatureIds.map((featId) => (
              <button
                key={featId}
                type="button"
                onClick={() => onOpenFeature(featId)}
                className="inline-flex items-center gap-1 rounded-md border border-emerald-500/40 bg-emerald-500/10 px-2 py-1 text-[11px] font-medium text-emerald-700 dark:text-emerald-300 hover:bg-emerald-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                <Layers className="w-3 h-3" aria-hidden="true" />
                Feature: {featId.replace('feat-', '')}
              </button>
            ))}
          </div>
        </div>
        <p className="text-sm text-foreground/90 leading-relaxed">{levelSummary}</p>
      </div>

      {/* Full-Width Interactive Graph + Below-Graph Inspector */}
      <div className="space-y-4">
        <div className="w-full space-y-3">
          {!showTextualOnly && (
            <div
              className="h-[460px] w-full rounded-xl border border-border/80 bg-background/70 overflow-hidden"
              aria-label={`${activeFlow.title} interactive diagram`}
            >
              <ReactFlow
                key={activeFlow.id}
                nodes={rfNodes}
                edges={rfEdges}
                nodeTypes={nodeTypes}
                edgeTypes={SMART_EDGE_TYPES}
                onNodesChange={onNodesChange}
                onEdgesChange={onEdgesChange}
                nodesDraggable
                fitView
                fitViewOptions={{ padding: 0.2 }}
                onNodeClick={(_, node) => {
                  setSelectedNodeId(node.id);
                  setSelectedEdgeId(null);
                }}
                onEdgeClick={(_, edge) => setSelectedEdgeId(edge.id)}
                proOptions={{ hideAttribution: true }}
              >
                <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} color="#334155" />
                <Controls showInteractive={false} />
                <DarkMiniMap />
              </ReactFlow>
            </div>
          )}

          {/* Keyboard-accessible Component & Edge Selector */}
          <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-3 space-y-2">
            <div className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Flow Nodes (Keyboard Accessible)
            </div>
            <div className="flex flex-wrap gap-1.5">
              {activeFlow.nodes.map((n) => (
                <button
                  key={n.id}
                  type="button"
                  onClick={() => {
                    setSelectedNodeId(n.id);
                    setSelectedEdgeId(null);
                  }}
                  aria-pressed={n.id === resolvedNodeId}
                  className={`rounded-md border px-2.5 py-1 text-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                    n.id === resolvedNodeId
                      ? 'border-primary bg-primary/15 text-primary font-semibold'
                      : 'border-border/70 bg-background/60 text-foreground/80 hover:border-primary/40'
                  }`}
                >
                  {n.label}
                </button>
              ))}
            </div>
          </div>

          {/* Complete Textual Equivalent */}
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2"
            role="region"
            aria-label="Textual equivalent of data flow"
          >
            <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual Equivalent (Ordered Runtime Steps)
            </h4>
            <ol className="space-y-1.5 text-xs text-foreground/90 list-decimal list-inside">
              {activeFlow.textualFlow.map((line, idx) => (
                <li key={idx} className="leading-relaxed">
                  {line.replace(/^\d+\.\s*/, '')}
                </li>
              ))}
            </ol>
          </div>
        </div>

        {/* Component / Edge Inspector (below graph) */}
        <div className="w-full">
          {selectedEdge ? (
            <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-mono uppercase text-sky-400">
                  Edge Step {selectedEdge.stepOrder} • {selectedEdge.mechanism} ({selectedEdge.syncMode})
                </span>
                <button
                  type="button"
                  onClick={() => setSelectedEdgeId(null)}
                  className="text-xs text-muted-foreground hover:text-foreground cursor-pointer"
                >
                  Back to Node
                </button>
              </div>
              <h4 className="text-sm font-semibold text-foreground">{selectedEdge.label}</h4>
              <p className="text-xs text-foreground/90">{selectedEdge.payloadSummary}</p>
              <div>
                <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                  Source Evidence
                </div>
                <SourceRefList refs={selectedEdge.sourceRefs} />
              </div>
            </div>
          ) : selectedNode ? (
            <div
              className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3.5"
              role="region"
              aria-label="Selected component inspector"
            >
              <div className="flex items-start justify-between gap-2">
                <div>
                  <span className="text-[10px] font-mono uppercase tracking-wider text-primary">
                    {selectedNode.category} • {selectedNode.evidenceStatus}
                  </span>
                  <h4 className="text-base font-semibold text-foreground mt-0.5">
                    {selectedNode.label}
                  </h4>
                </div>
                {selectedNode.componentId && (
                  <button
                    type="button"
                    onClick={() => onOpenArchitectureComponent(selectedNode.componentId!)}
                    className="inline-flex items-center gap-1 rounded-md border border-border bg-background/70 px-2 py-1 text-[11px] text-foreground hover:border-primary/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
                  >
                    <Network className="w-3 h-3" aria-hidden="true" />
                    Architecture Node
                  </button>
                )}
              </div>

              <p className="text-xs text-foreground/90 leading-relaxed">
                {selectedNode.responsibility}
              </p>

              <div className="grid grid-cols-1 gap-2 text-xs">
                <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                  <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1 flex items-center gap-1">
                    <ArrowRight className="w-3 h-3 text-emerald-400" aria-hidden="true" />
                    Incoming Data
                  </div>
                  <div className="text-foreground/90">{selectedNode.incomingData}</div>
                </div>
                <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                  <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1 flex items-center gap-1">
                    <ArrowRight className="w-3 h-3 text-sky-400" aria-hidden="true" />
                    Outgoing Data
                  </div>
                  <div className="text-foreground/90">{selectedNode.outgoingData}</div>
                </div>
              </div>

              {selectedNode.classesAndMethods.length > 0 && (
                <div>
                  <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                    Classes & Methods
                  </div>
                  <div className="flex flex-wrap gap-1">
                    {selectedNode.classesAndMethods.map((sym) => (
                      <code
                        key={sym}
                        className="rounded bg-background/80 border border-border/60 px-1.5 py-0.5 text-[11px] font-mono text-sky-700 dark:text-sky-300"
                      >
                        {sym}
                      </code>
                    ))}
                  </div>
                </div>
              )}

              {selectedNode.relatedApis.length > 0 && (
                <div>
                  <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1 flex items-center gap-1">
                    <Server className="w-3 h-3" aria-hidden="true" />
                    Related APIs
                  </div>
                  <ul className="space-y-1">
                    {selectedNode.relatedApis.map((apiPath) => (
                      <li
                        key={apiPath}
                        className="text-[11px] font-mono text-foreground/90 bg-background/60 rounded px-2 py-1 border border-border/50"
                      >
                        {apiPath}
                      </li>
                    ))}
                  </ul>
                </div>
              )}

              {selectedNode.relatedDbTables.length > 0 && (
                <div>
                  <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1 flex items-center gap-1">
                    <Database className="w-3 h-3" aria-hidden="true" />
                    Database Tables
                  </div>
                  <div className="flex flex-wrap gap-1">
                    {selectedNode.relatedDbTables.map((tbl) => (
                      <span
                        key={tbl}
                        className="rounded bg-amber-500/10 border border-amber-500/30 px-2 py-0.5 text-[11px] font-mono text-amber-700 dark:text-amber-300"
                      >
                        {tbl}
                      </span>
                    ))}
                  </div>
                </div>
              )}

              <div>
                <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                  Source Code References
                </div>
                <SourceRefList refs={selectedNode.sourceRefs} />
              </div>

              {selectedNode.testRefs.length > 0 && (
                <div>
                  <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                    Related Tests
                  </div>
                  <ul className="space-y-1 text-[11px]">
                    {selectedNode.testRefs.map((t) => (
                      <li key={t.path} className="rounded border border-border/60 bg-background/60 p-2">
                        <div className="font-mono text-emerald-700 dark:text-emerald-300">{t.suiteName}</div>
                        <div className="text-muted-foreground">{t.path}</div>
                        <div className="text-foreground/80 mt-0.5">{t.verifies}</div>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          ) : null}
        </div>
      </div>
    </div>
  );
};

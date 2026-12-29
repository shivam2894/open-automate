import React, { useEffect, useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  ReactFlow,
  type Edge,
  type Node,
  type ReactFlowInstance,
} from '@xyflow/react';
import type { FrontendDiagramSpec } from '../../../../data/architecture-guide';
import { FullWidthDiagramContainer } from '../shared/FullWidthDiagramContainer';
import {
  DarkMiniMap,
  SmartFlowEdge,
  useDraggableFlowState,
} from '../shared/SmartFlowPrimitives';
import { SourceRefList } from '../SourceRefList';
import { EvidenceBadge } from './FrontendSharedPrimitives';

interface FrontendArchitectureGraphProps {
  diagram: FrontendDiagramSpec;
}

const edgeTypes = { smart: SmartFlowEdge };

export const FrontendArchitectureGraph: React.FC<FrontendArchitectureGraphProps> = ({ diagram }) => {
  const [selectedNodeId, setSelectedNodeId] = useState<string>(diagram.nodes[0]?.id ?? '');
  const [activeScenario, setActiveScenario] = useState<string>('All');
  const [rfInstance, setRfInstance] = useState<ReactFlowInstance<Node, Edge> | null>(null);
  const [prefersReducedMotion, setPrefersReducedMotion] = useState(false);

  useEffect(() => {
    setSelectedNodeId(diagram.nodes[0]?.id ?? '');
    setActiveScenario('All');
  }, [diagram]);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    setPrefersReducedMotion(mq.matches);
    const onChange = (e: MediaQueryListEvent) => setPrefersReducedMotion(e.matches);
    mq.addEventListener?.('change', onChange);
    return () => mq.removeEventListener?.('change', onChange);
  }, []);

  const computedNodes = useMemo<Node[]>(
    () =>
      diagram.nodes.map((n, index) => {
        const isSelected = n.id === selectedNodeId;
        const col = index % 3;
        const row = Math.floor(index / 3);
        return {
          id: n.id,
          position: { x: 40 + col * 310, y: 40 + row * 170 },
          data: {
            label: (
              <div className="space-y-0.5 text-left">
                <div className="text-[10px] font-mono uppercase tracking-wider text-cyan-700 dark:text-cyan-300">
                  {n.role}
                </div>
                <div className="text-xs font-semibold text-foreground leading-snug">{n.label}</div>
              </div>
            ),
          },
          style: {
            width: 240,
            borderRadius: 12,
            padding: '10px 12px',
            background: isSelected ? 'rgba(6, 182, 212, 0.14)' : 'var(--card, #0f172a)',
            border: isSelected ? '2px solid #22d3ee' : '1px solid rgba(148, 163, 184, 0.35)',
            color: '#f8fafc',
          },
        };
      }),
    [diagram.nodes, selectedNodeId]
  );

  const computedEdges = useMemo<Edge[]>(
    () =>
      diagram.edges.map((e, idx) => {
        const isHighlighted =
          e.source === selectedNodeId || e.target === selectedNodeId || activeScenario !== 'All';
        return {
          id: e.id,
          source: e.source,
          target: e.target,
          type: 'smart',
          animated: !prefersReducedMotion && isHighlighted,
          markerEnd: { type: MarkerType.ArrowClosed, color: isHighlighted ? '#22d3ee' : '#64748b' },
          data: {
            fullLabel: `${e.label} (${e.protocolOrMechanism})`,
            shortLabel: e.label,
            pathStyle: 'smoothstep',
            staggerIndex: idx,
            staggerTotal: diagram.edges.length,
            isSelected: isHighlighted,
          },
          style: {
            stroke: isHighlighted ? '#22d3ee' : '#64748b',
            strokeWidth: isHighlighted ? 2 : 1.5,
          },
        };
      }),
    [diagram.edges, selectedNodeId, activeScenario, prefersReducedMotion]
  );

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } = useDraggableFlowState(
    computedNodes,
    computedEdges,
    diagram.id
  );

  const selectedNode = useMemo(
    () => diagram.nodes.find((n) => n.id === selectedNodeId) ?? diagram.nodes[0],
    [diagram.nodes, selectedNodeId]
  );

  const handleFit = () => {
    rfInstance?.fitView?.({ padding: 0.2, duration: prefersReducedMotion ? 0 : 250 });
  };

  const handleReset = () => {
    resetPositions();
    setSelectedNodeId(diagram.nodes[0]?.id ?? '');
    setActiveScenario('All');
    rfInstance?.fitView?.({ padding: 0.2, duration: prefersReducedMotion ? 0 : 250 });
  };

  return (
    <div data-testid={`frontend-diagram-${diagram.id}`} className="space-y-3">
      <FullWidthDiagramContainer
        title={diagram.title}
        subtitle={diagram.plainLanguagePurpose}
        onFitView={handleFit}
        onResetView={handleReset}
        toolbarExtra={
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={() => setActiveScenario('All')}
              className={`rounded-lg border px-2 py-1 text-[11px] font-medium cursor-pointer ${
                activeScenario === 'All'
                  ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-800 dark:text-cyan-200'
                  : 'border-border bg-card text-muted-foreground hover:text-foreground'
              }`}
            >
              All
            </button>
            {diagram.scenarioFilters.map((filter) => (
              <button
                key={filter}
                type="button"
                onClick={() => setActiveScenario(filter)}
                className={`rounded-lg border px-2 py-1 text-[11px] font-medium cursor-pointer ${
                  activeScenario === filter
                    ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-800 dark:text-cyan-200'
                    : 'border-border bg-card text-muted-foreground hover:text-foreground'
                }`}
              >
                {filter}
              </button>
            ))}
          </div>
        }
        textualAlternative={
          <div className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <p className="text-xs font-semibold text-foreground">
                Ordered Textual Equivalent ({diagram.textualEquivalent.length} steps)
              </p>
              <EvidenceBadge status={diagram.evidenceStatus} />
            </div>
            <p className="text-xs text-muted-foreground">{diagram.accessibilityDescription}</p>
            <ol className="space-y-1.5 text-xs text-foreground list-decimal list-inside">
              {diagram.textualEquivalent.map((step, i) => (
                <li key={i} className="leading-relaxed">
                  {step}
                </li>
              ))}
            </ol>
          </div>
        }
        detailsPanel={
          <div className="rounded-xl border border-border/80 bg-card p-4 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="space-y-0.5">
                <p className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                  Keyboard Node Selector &amp; Inspector
                </p>
                <p className="text-xs text-muted-foreground">{diagram.questionAnswered}</p>
              </div>
              <EvidenceBadge status={diagram.evidenceStatus} />
            </div>

            <div className="flex flex-wrap gap-1.5" role="group" aria-label="Diagram nodes">
              {diagram.nodes.map((node) => {
                const active = node.id === selectedNode?.id;
                return (
                  <button
                    key={node.id}
                    type="button"
                    onClick={() => setSelectedNodeId(node.id)}
                    aria-pressed={active}
                    className={`rounded-lg border px-2.5 py-1 text-xs font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-400 cursor-pointer ${
                      active
                        ? 'border-cyan-400/60 bg-cyan-500/15 text-cyan-800 dark:text-cyan-200'
                        : 'border-border bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    {node.order}. {node.label}
                  </button>
                );
              })}
            </div>

            {selectedNode ? (
              <div className="rounded-lg border border-border/70 bg-[var(--surface-card-muted)] p-3 space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-foreground">{selectedNode.label}</span>
                  <span className="rounded-full border border-border px-2 py-0.5 font-mono text-[10px] text-cyan-700 dark:text-cyan-300">
                    {selectedNode.role} · layer: {selectedNode.layer}
                  </span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">
                  {selectedNode.description}
                </p>
                <SourceRefList refs={selectedNode.sourceRefs} />
              </div>
            ) : null}
          </div>
        }
      >
        <div
          className="h-[460px] w-full"
          aria-label={diagram.accessibilityDescription}
          data-reduced-motion={prefersReducedMotion ? 'true' : 'false'}
        >
          <ReactFlow
            nodes={nodes}
            edges={edges}
            edgeTypes={edgeTypes}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            onInit={setRfInstance}
            onNodeClick={(_event, node) => setSelectedNodeId(node.id)}
            fitView
            minZoom={0.4}
            maxZoom={1.8}
            proOptions={{ hideAttribution: true }}
          >
            <Background variant={BackgroundVariant.Dots} color="#334155" gap={18} size={1} />
            <Controls showInteractive={false} />
            <DarkMiniMap />
          </ReactFlow>
        </div>
      </FullWidthDiagramContainer>
    </div>
  );
};

export default FrontendArchitectureGraph;

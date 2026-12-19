import React, { useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  ReactFlow,
  ReactFlowProvider,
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
import { ListTree, Network } from 'lucide-react';
import {
  CI_QUALITY_GATE_STAGES,
  TESTING_SURFACES,
  TEST_INFRASTRUCTURE_CATALOG,
} from '../../../../data/architecture-guide/testing';
import type { SourceReference } from '../../../../data/architecture-guide/types';
import { TestingSourceReferences } from './TestingSharedPrimitives';

interface ArchNodeData extends Record<string, unknown> {
  label: string;
  subtitle: string;
  kind: 'surface' | 'runner' | 'infra' | 'ci';
  description: string;
  sourceRefs: readonly SourceReference[];
}

interface TestArchitectureGraphProps {
  selectedItemId?: string | null;
  onSelectItem?: (itemId: string) => void;
}

const KIND_STYLES: Record<ArchNodeData['kind'], string> = {
  surface: '#10b981',
  runner: '#06b6d4',
  infra: '#f59e0b',
  ci: '#8b5cf6',
};

const TestArchitectureGraphInner: React.FC<TestArchitectureGraphProps> = ({
  selectedItemId,
  onSelectItem,
}) => {
  const [showTextEquivalent, setShowTextEquivalent] = useState(true);

  const { nodes, edges, nodeMap } = useMemo(() => {
    const graphNodes: Node<ArchNodeData>[] = [];
    const graphEdges: Edge[] = [];
    const map = new Map<string, ArchNodeData>();

    // Column 1: 6 Testing Surfaces
    TESTING_SURFACES.forEach((surface, idx) => {
      const id = `surface-${surface.id}`;
      const data: ArchNodeData = {
        label: surface.name.split(' (')[0],
        subtitle: `${surface.totalTestFiles} files · ${surface.directory}`,
        kind: 'surface',
        description: surface.keyNotes.join(' ') || surface.buildTool,
        sourceRefs: surface.sourceRefs,
      };
      map.set(id, data);
      graphNodes.push({
        id,
        position: { x: 20, y: idx * 105 },
        data,
        style: {
          background: 'var(--card)',
          color: 'var(--card-foreground)',
          border: `1.5px solid ${KIND_STYLES.surface}`,
          borderRadius: 10,
          padding: '8px 12px',
          width: 230,
          fontSize: 11,
        },
      });
    });

    // Column 2: Runners
    const runnerDefs: Array<{
      id: string;
      label: string;
      subtitle: string;
      description: string;
      surfaces: string[];
      ciStageId?: string;
    }> = [
      {
        id: 'runner-surefire',
        label: 'Maven Surefire',
        subtitle: 'mvn test (*Test.java)',
        description: 'Executes Backend unit/slices + 27 @SpringBootTest + Execution Core (39) + Worker (16).',
        surfaces: ['backend', 'execution-core', 'worker'],
        ciStageId: 'ci-stage-03-surefire',
      },
      {
        id: 'runner-failsafe',
        label: 'Maven Failsafe',
        subtitle: 'mvn failsafe:verify (*IntegrationTest)',
        description: 'Executes 85 Backend *IntegrationTest.java. Execution Core omits Failsafe plugin (F14A-02).',
        surfaces: ['backend'],
        ciStageId: 'ci-stage-04-failsafe',
      },
      {
        id: 'runner-vitest-jsdom',
        label: 'Vitest (jsdom)',
        subtitle: 'frontend npm test -- --run',
        description: 'Executes 79 Frontend React/metadata suites in jsdom.',
        surfaces: ['frontend'],
        ciStageId: 'ci-stage-05-frontend-vitest',
      },
      {
        id: 'runner-vitest-node',
        label: 'Vitest (Node)',
        subtitle: 'extension npm test (unwired)',
        description: 'Executes 11 Chrome Extension suites in Node; not wired in Jenkinsfile.',
        surfaces: ['extension'],
      },
      {
        id: 'runner-python-k6',
        label: 'Python unittest & k6',
        subtitle: 'Deployment & Load (unwired)',
        description: 'Runs 2 Python deployment unittest suites (71 methods) and 4 manual k6 scripts.',
        surfaces: ['ops-and-load'],
      },
    ];

    runnerDefs.forEach((runner, idx) => {
      const data: ArchNodeData = {
        label: runner.label,
        subtitle: runner.subtitle,
        kind: 'runner',
        description: runner.description,
        sourceRefs: [],
      };
      map.set(runner.id, data);
      graphNodes.push({
        id: runner.id,
        position: { x: 310, y: idx * 120 + 20 },
        data,
        style: {
          background: 'var(--card)',
          color: 'var(--card-foreground)',
          border: `1.5px solid ${KIND_STYLES.runner}`,
          borderRadius: 10,
          padding: '8px 12px',
          width: 220,
          fontSize: 11,
        },
      });
      for (const sId of runner.surfaces) {
        graphEdges.push({
          id: `e-${sId}-${runner.id}`,
          source: `surface-${sId}`,
          target: runner.id,
          markerEnd: { type: MarkerType.ArrowClosed, color: '#06b6d4' },
          style: { stroke: '#06b6d4', strokeWidth: 1.5 },
        });
      }
      if (runner.ciStageId) {
        graphEdges.push({
          id: `e-${runner.id}-${runner.ciStageId}`,
          source: runner.id,
          target: runner.ciStageId,
          markerEnd: { type: MarkerType.ArrowClosed, color: '#8b5cf6' },
          style: { stroke: '#8b5cf6', strokeWidth: 1.5 },
        });
      }
    });

    // Column 3: Infrastructure & Jenkins CI Stages
    const selectedInfra = TEST_INFRASTRUCTURE_CATALOG.slice(0, 5);
    selectedInfra.forEach((infra, idx) => {
      const data: ArchNodeData = {
        label: infra.name.split(' (')[0],
        subtitle: infra.category,
        kind: 'infra',
        description: infra.summary,
        sourceRefs: infra.sourceRefs,
      };
      map.set(infra.id, data);
      graphNodes.push({
        id: infra.id,
        position: { x: 600, y: idx * 95 },
        data,
        style: {
          background: 'var(--card)',
          color: 'var(--card-foreground)',
          border: `1.5px solid ${KIND_STYLES.infra}`,
          borderRadius: 10,
          padding: '8px 12px',
          width: 220,
          fontSize: 11,
        },
      });
      for (const sId of infra.surfaces) {
        graphEdges.push({
          id: `e-${sId}-${infra.id}`,
          source: `surface-${sId}`,
          target: infra.id,
          animated: false,
          style: { stroke: '#f59e0b', strokeDasharray: '4 4', strokeWidth: 1.2 },
        });
      }
    });

    const ciTestStages = CI_QUALITY_GATE_STAGES.filter((s) =>
      ['ci-stage-03-surefire', 'ci-stage-04-failsafe', 'ci-stage-05-frontend-vitest'].includes(
        s.id
      )
    );
    ciTestStages.forEach((stage, idx) => {
      const data: ArchNodeData = {
        label: `CI Stage ${stage.stageNumber}: ${stage.stageName}`,
        subtitle: stage.commands[0] ?? '',
        kind: 'ci',
        description: stage.summary,
        sourceRefs: stage.sourceRefs,
      };
      map.set(stage.id, data);
      graphNodes.push({
        id: stage.id,
        position: { x: 600, y: 490 + idx * 90 },
        data,
        style: {
          background: 'var(--card)',
          color: 'var(--card-foreground)',
          border: `1.5px solid ${KIND_STYLES.ci}`,
          borderRadius: 10,
          padding: '8px 12px',
          width: 240,
          fontSize: 11,
        },
      });
    });

    return {
      nodes: graphNodes.map((n) => ({
        ...n,
        draggable: true,
        position: {
          x: Math.round(n.position.x * 1.38),
          y: Math.round(n.position.y * 1.28),
        },
      })),
      edges: enhanceSmartEdges(graphEdges, { pathStyle: 'bezier' }),
      nodeMap: map,
    };
  }, []);

  const { nodes: rfNodes, edges: rfEdges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(nodes, edges, 'test-arch');

  const [localSelectedId, setLocalSelectedId] = useState<string>('surface-backend');
  const activeNodeId =
    selectedItemId && nodeMap.has(selectedItemId) ? selectedItemId : localSelectedId;
  const activeNode = nodeMap.get(activeNodeId) ?? nodeMap.get('surface-backend');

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
            Test Architecture Topology (Surfaces → Runners → Infrastructure &amp; CI)
          </h3>
        </div>
        <button
          type="button"
          onClick={() => setShowTextEquivalent((v) => !v)}
          className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-surface-elevated px-3 py-1.5 font-mono text-[11px] text-foreground transition-colors hover:border-emerald/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
        >
          <ListTree className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
          <span>{showTextEquivalent ? 'Hide' : 'Show'} Textual Equivalent</span>
        </button>
      </div>

      <div className="space-y-4">
        <div
          className="h-[520px] w-full rounded-xl border border-border/80 bg-background/80"
          role="region"
          aria-label="Interactive Test Architecture Graph"
        >
          <ReactFlow
            nodes={rfNodes}
            edges={rfEdges}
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

        {/* Node Detail Panel */}
        <aside
          aria-label="Selected Architecture Node Details"
          className="space-y-3 rounded-xl border border-border/80 bg-surface/70 p-4"
        >
          <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            Selected Node Inspector
          </div>
          {activeNode ? (
            <div className="space-y-3">
              <div>
                <span className="rounded border border-emerald/35 bg-emerald/10 px-1.5 py-0.5 font-mono text-[10px] uppercase text-emerald">
                  {activeNode.kind}
                </span>
                <h4 className="mt-1.5 text-sm font-semibold text-foreground">
                  {activeNode.label}
                </h4>
                <div className="mt-0.5 font-mono text-[11px] text-cyan">
                  {activeNode.subtitle}
                </div>
              </div>
              <p className="text-xs leading-relaxed text-muted-foreground">
                {activeNode.description}
              </p>
              <TestingSourceReferences refs={activeNode.sourceRefs} />
            </div>
          ) : (
            <p className="text-xs text-muted-foreground">Click a node in the graph to inspect.</p>
          )}
        </aside>
      </div>

      {/* Accessible Complete Textual Equivalent */}
      {showTextEquivalent && (
        <section
          aria-label="Test Architecture Textual Equivalent"
          className="space-y-3 rounded-xl border border-border/80 bg-surface/60 p-4"
        >
          <h4 className="font-mono text-xs font-semibold uppercase tracking-wider text-cyan">
            Accessible Textual Equivalent — Test Execution &amp; Runner Wiring
          </h4>
          <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
            {TESTING_SURFACES.map((s) => (
              <button
                key={s.id}
                type="button"
                onClick={() => {
                  setLocalSelectedId(`surface-${s.id}`);
                  onSelectItem?.(`surface-${s.id}`);
                }}
                className="rounded-lg border border-border/70 bg-background/60 p-3 text-left text-xs transition-colors hover:border-emerald/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
              >
                <div className="font-semibold text-foreground">
                  {s.name} ({s.totalTestFiles} files)
                </div>
                <div className="mt-0.5 font-mono text-[11px] text-cyan">
                  Runners: {s.runners.join(', ')}
                </div>
                <div className="mt-1 text-[11px] text-muted-foreground">
                  {s.primaryCategories.map((c) => `${c.label}: ${c.fileCount}`).join(' · ')}
                </div>
              </button>
            ))}
          </div>
        </section>
      )}
    </div>
  );
};

export const TestArchitectureGraph: React.FC<TestArchitectureGraphProps> = (props) => (
  <ReactFlowProvider>
    <TestArchitectureGraphInner {...props} />
  </ReactFlowProvider>
);
export default TestArchitectureGraph;

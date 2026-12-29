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
} from '../shared/SmartFlowPrimitives';
import { Cpu, FileText, GitBranch, Search } from 'lucide-react';
import {
  ENGINE_COMPONENTS,
  ENGINE_DEPENDENCIES,
  LOCAL_VS_GRID_COMPARISON,
  type ExecutionEngineComponent,
  type LearningLevel,
  type Stage4SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ExecutionEngineArchitectureExplorerProps {
  selectedComponentId: string;
  onSelectComponent: (componentId: string) => void;
  learningLevel: LearningLevel;
  reducedMotion: boolean;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

type EngineNodeData = {
  comp: ExecutionEngineComponent;
  isSelected: boolean;
};

const EngineNodeCard: React.FC<NodeProps<Node<EngineNodeData>>> = ({ data }) => {
  const { comp, isSelected } = data;
  return (
    <div
      className={`rounded-xl border px-3 py-2 min-w-[205px] max-w-[245px] text-left transition-colors ${
        isSelected
          ? 'border-primary bg-primary/15 shadow-md ring-2 ring-primary/40'
          : 'border-border/80 bg-surface hover:border-primary/50'
      }`}
    >
      <Handle type="target" position={Position.Left} className="!bg-primary !w-2 !h-2" />
      <div className="flex items-center justify-between gap-2 text-[10px] font-mono">
        <span className="uppercase text-sky-400">{comp.module}</span>
        <span className="text-emerald-400">{comp.evidenceStatus}</span>
      </div>
      <div className="text-xs font-semibold text-foreground mt-0.5">{comp.name}</div>
      <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
    </div>
  );
};

const nodeTypes = { engineNode: EngineNodeCard };

export const ExecutionEngineArchitectureExplorer: React.FC<
  ExecutionEngineArchitectureExplorerProps
> = ({
  selectedComponentId,
  onSelectComponent,
  learningLevel,
  reducedMotion,
  onOpenStage4,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [moduleFilter, setModuleFilter] = useState<string>('all');

  const filteredComponents = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return ENGINE_COMPONENTS.filter((c) => {
      if (moduleFilter !== 'all' && c.module !== moduleFilter) return false;
      if (!q) return true;
      return (
        c.name.toLowerCase().includes(q) ||
        c.role.toLowerCase().includes(q) ||
        c.classesAndMethods.some((m) => m.toLowerCase().includes(q))
      );
    });
  }, [searchQuery, moduleFilter]);

  const activeComp: ExecutionEngineComponent =
    filteredComponents.find((c) => c.id === selectedComponentId) ??
    filteredComponents[0] ??
    ENGINE_COMPONENTS[0];

  const filteredIds = useMemo(
    () => new Set(filteredComponents.map((c) => c.id)),
    [filteredComponents]
  );

  const computedNodes: Node<EngineNodeData>[] = useMemo(
    () =>
      filteredComponents.map((c) => ({
        id: c.id,
        type: 'engineNode',
        draggable: true,
        position: {
          x: Math.round(c.position.x * 1.38),
          y: Math.round(c.position.y * 1.32),
        },
        data: { comp: c, isSelected: c.id === activeComp.id },
      })),
    [filteredComponents, activeComp.id]
  );

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        ENGINE_DEPENDENCIES.filter(
          (d) => filteredIds.has(d.fromComponentId) && filteredIds.has(d.toComponentId)
        ).map((d) => {
          const highlighted =
            d.fromComponentId === activeComp.id || d.toComponentId === activeComp.id;
          return {
            id: d.id,
            source: d.fromComponentId,
            target: d.toComponentId,
            label: d.label,
            animated: !reducedMotion && highlighted,
            markerEnd: {
              type: MarkerType.ArrowClosed,
              color: highlighted ? '#38bdf8' : '#64748b',
            },
            style: {
              stroke: highlighted ? '#38bdf8' : '#64748b',
              strokeWidth: highlighted ? 2.2 : 1.5,
            },
            data: { fullLabel: d.label, isSelected: highlighted },
          };
        }),
        { pathStyle: 'bezier' }
      ),
    [filteredIds, activeComp.id, reducedMotion]
  );

  const { nodes: rfNodes, edges: rfEdges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(computedNodes, computedEdges, moduleFilter);

  return (
    <div className="space-y-5">
      {/* Search & Module Filter */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <Cpu className="w-4 h-4 text-sky-400" aria-hidden="true" />
            Shared execution-core & Local/Grid Callers
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            Both Local (ExecutionService) and Grid (RemoteExecutionRunner) share the exact same{' '}
            <code className="font-mono text-sky-700 dark:text-sky-300">execution-core</code> library; callers own{' '}
            <code className="font-mono text-sky-700 dark:text-sky-300">Playwright.create()</code> and browser teardown.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 min-w-[200px]">
            <Search
              className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2"
              aria-hidden="true"
            />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search engine components, classes, methods..."
              aria-label="Search execution engine components"
              className="w-full rounded-lg border border-border/80 bg-background/80 pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            />
          </div>

          <select
            value={moduleFilter}
            onChange={(e) => setModuleFilter(e.target.value)}
            aria-label="Filter engine components by module"
            className="rounded-lg border border-border/80 bg-background/80 px-2.5 py-1.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <option value="all">All Modules ({ENGINE_COMPONENTS.length})</option>
            <option value="execution-core">execution-core</option>
            <option value="backend">backend (Local Caller)</option>
            <option value="worker">worker (Grid Caller)</option>
            <option value="playwright">Playwright Runtime</option>
          </select>
        </div>
      </div>

      {/* Full-Width Graph + Below-Graph Inspector */}
      <div className="space-y-4">
        <div className="w-full space-y-3">
          <div
            className="h-[420px] w-full rounded-xl border border-border/80 bg-background/70 overflow-hidden"
            aria-label="Execution engine dependency graph"
          >
            <ReactFlow
              nodes={rfNodes}
              edges={rfEdges}
              nodeTypes={nodeTypes}
              edgeTypes={SMART_EDGE_TYPES}
              onNodesChange={onNodesChange}
              onEdgesChange={onEdgesChange}
              nodesDraggable
              fitView
              onNodeClick={(_, node) => onSelectComponent(node.id)}
              proOptions={{ hideAttribution: true }}
            >
              <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} color="#334155" />
              <Controls showInteractive={false} />
              <DarkMiniMap />
            </ReactFlow>
          </div>

          <div className="flex flex-wrap gap-1.5">
            {filteredComponents.map((c) => (
              <button
                key={c.id}
                type="button"
                onClick={() => onSelectComponent(c.id)}
                aria-pressed={c.id === activeComp.id}
                className={`rounded-md border px-2.5 py-1 text-xs cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  c.id === activeComp.id
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-[var(--surface-card-muted)] text-foreground/80 hover:border-primary/40'
                }`}
              >
                {c.name}
              </button>
            ))}
          </div>

          {/* Textual Architecture Equivalent */}
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2"
            role="region"
            aria-label="Textual engine architecture equivalent"
          >
            <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual Dependency Graph
            </h4>
            <ul className="space-y-1 text-xs text-foreground/90 list-disc list-inside">
              {ENGINE_DEPENDENCIES.map((dep) => {
                const fromName = ENGINE_COMPONENTS.find((c) => c.id === dep.fromComponentId)?.name;
                const toName = ENGINE_COMPONENTS.find((c) => c.id === dep.toComponentId)?.name;
                return (
                  <li key={dep.id}>
                    <span className="font-mono text-sky-700 dark:text-sky-300">
                      {fromName} → {toName}
                    </span>{' '}
                    [{dep.kind}]: {dep.label}
                  </li>
                );
              })}
            </ul>
          </div>
        </div>

        {/* Component Inspector (below graph) */}
        <div className="w-full">
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3.5"
            role="region"
            aria-label="Selected engine component inspector"
          >
            <div className="flex items-start justify-between gap-2">
              <div>
                <span className="text-[10px] font-mono uppercase text-primary">
                  {activeComp.module} • {activeComp.evidenceStatus}
                </span>
                <h4 className="text-base font-semibold text-foreground mt-0.5">{activeComp.name}</h4>
              </div>
              {activeComp.relatedStage4Sub && (
                <button
                  type="button"
                  onClick={() =>
                    onOpenStage4(activeComp.relatedStage4Sub!, activeComp.relatedStage4ItemId)
                  }
                  className="inline-flex items-center gap-1 rounded border border-sky-500/40 bg-sky-500/10 px-2 py-1 text-[11px] text-sky-700 dark:text-sky-300 hover:bg-sky-500/20 cursor-pointer"
                >
                  <GitBranch className="w-3 h-3" aria-hidden="true" />
                  Stage 4 Flow
                </button>
              )}
            </div>

            <p className="text-xs text-foreground/90 leading-relaxed">
              {learningLevel === 'understand' ? activeComp.understandSummary : activeComp.role}
            </p>

            <div className="grid grid-cols-1 gap-2 text-xs">
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Incoming Inputs
                </div>
                <div className="text-foreground/90 mt-0.5">{activeComp.incomingInputs}</div>
              </div>
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Outgoing Results
                </div>
                <div className="text-foreground/90 mt-0.5">{activeComp.outgoingResults}</div>
              </div>
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  Lifecycle & Errors
                </div>
                <div className="text-foreground/90 mt-0.5">{activeComp.lifecycle}</div>
                <div className="text-[11px] text-amber-700 dark:text-amber-300 mt-1">
                  Errors: {activeComp.errorConditions.join(', ')}
                </div>
              </div>
            </div>

            <div>
              <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                Classes & Methods
              </div>
              <div className="flex flex-wrap gap-1">
                {activeComp.classesAndMethods.map((sym) => (
                  <code
                    key={sym}
                    className="rounded bg-background/80 border border-border/60 px-1.5 py-0.5 text-[11px] font-mono text-sky-700 dark:text-sky-300"
                  >
                    {sym}
                  </code>
                ))}
              </div>
            </div>

            <div>
              <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                Source References
              </div>
              <SourceRefList refs={activeComp.sourceRefs} />
            </div>
          </div>
        </div>
      </div>

      {/* Local vs Grid Caller Comparison Table */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <h4 className="text-sm font-semibold text-foreground">
          Local vs. Grid Execution Caller Comparison (Shared execution-core)
        </h4>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-border/60 text-muted-foreground">
                <th className="py-2 pr-4">Dimension</th>
                <th className="py-2 pr-4">Local Caller (ExecutionService)</th>
                <th className="py-2 pr-4">Grid Caller (RemoteExecutionRunner)</th>
                <th className="py-2">Shared execution-core</th>
              </tr>
            </thead>
            <tbody>
              {LOCAL_VS_GRID_COMPARISON.map((row) => (
                <tr key={row.dimension} className="border-b border-border/40 align-top">
                  <td className="py-2 pr-4 font-semibold text-foreground">{row.dimension}</td>
                  <td className="py-2 pr-4 text-foreground/85">{row.localCaller}</td>
                  <td className="py-2 pr-4 text-foreground/85">{row.gridCaller}</td>
                  <td className="py-2 text-sky-700 dark:text-sky-300">{row.sharedCoreRole}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};

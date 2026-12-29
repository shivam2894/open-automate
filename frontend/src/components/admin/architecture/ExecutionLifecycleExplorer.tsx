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
import { Activity, ArrowRight, FileText, GitBranch } from 'lucide-react';
import {
  EXECUTION_STATES,
  EXECUTION_TRANSITIONS,
  type ExecutionModeScope,
  type ExecutionState,
  type ExecutionTransition,
  type LearningLevel,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface ExecutionLifecycleExplorerProps {
  selectedStateId: string;
  onSelectState: (stateId: string) => void;
  learningLevel: LearningLevel;
  reducedMotion: boolean;
  onOpenSequence: (sequenceId: string) => void;
}

type StateNodeData = {
  state: ExecutionState;
  isSelected: boolean;
};

const StateNodeCard: React.FC<NodeProps<Node<StateNodeData>>> = ({ data }) => {
  const { state, isSelected } = data;
  return (
    <div
      className={`rounded-xl border px-3 py-2 min-w-[160px] text-left transition-colors ${
        isSelected
          ? 'border-primary bg-primary/15 shadow-md ring-2 ring-primary/40'
          : state.isTerminal
            ? 'border-emerald-500/40 bg-surface hover:border-primary/50'
            : 'border-border/80 bg-surface hover:border-primary/50'
      }`}
    >
      <Handle type="target" position={Position.Left} className="!bg-primary !w-2 !h-2" />
      <div className="flex items-center justify-between gap-2 text-[10px] font-mono">
        <span className="uppercase text-sky-400">{state.modeScope}</span>
        <span className={state.isTerminal ? 'text-emerald-400' : 'text-amber-700 dark:text-amber-300'}>
          {state.isTerminal ? 'terminal' : 'active'}
        </span>
      </div>
      <div className="text-xs font-bold font-mono text-foreground mt-0.5">
        {state.enumValue}
      </div>
      <Handle type="source" position={Position.Right} className="!bg-primary !w-2 !h-2" />
    </div>
  );
};

const nodeTypes = { lifecycleState: StateNodeCard };

export const ExecutionLifecycleExplorer: React.FC<ExecutionLifecycleExplorerProps> = ({
  selectedStateId,
  onSelectState,
  learningLevel,
  reducedMotion,
  onOpenSequence,
}) => {
  const [modeFilter, setModeFilter] = useState<'all' | ExecutionModeScope>('all');
  const [selectedTransitionId, setSelectedTransitionId] = useState<string | null>(null);

  const visibleStates = useMemo(() => {
    if (modeFilter === 'all') return EXECUTION_STATES;
    return EXECUTION_STATES.filter(
      (s) => s.modeScope === 'both' || s.modeScope === modeFilter
    );
  }, [modeFilter]);

  const visibleStateIds = useMemo(
    () => new Set(visibleStates.map((s) => s.id)),
    [visibleStates]
  );

  const visibleTransitions = useMemo(
    () =>
      EXECUTION_TRANSITIONS.filter(
        (t) =>
          visibleStateIds.has(t.fromStateId) &&
          visibleStateIds.has(t.toStateId) &&
          (modeFilter === 'all' || t.modeScope === 'both' || t.modeScope === modeFilter)
      ),
    [visibleStateIds, modeFilter]
  );

  const activeState: ExecutionState =
    visibleStates.find((s) => s.id === selectedStateId) ??
    visibleStates[0] ??
    EXECUTION_STATES[0];

  const outgoingTransitions = useMemo(
    () => visibleTransitions.filter((t) => t.fromStateId === activeState.id),
    [visibleTransitions, activeState.id]
  );

  const selectedTransition: ExecutionTransition | undefined = visibleTransitions.find(
    (t) => t.id === selectedTransitionId
  );

  const computedNodes: Node<StateNodeData>[] = useMemo(
    () =>
      visibleStates.map((st) => ({
        id: st.id,
        type: 'lifecycleState',
        draggable: true,
        position: {
          x: Math.round(st.position.x * 1.38),
          y: Math.round(st.position.y * 1.32),
        },
        data: {
          state: st,
          isSelected: st.id === activeState.id,
        },
      })),
    [visibleStates, activeState.id]
  );

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        visibleTransitions.map((tr) => {
          const highlighted =
            tr.id === selectedTransitionId || tr.fromStateId === activeState.id;
          const fullLabel = `${tr.outcomeKind}: ${tr.trigger}`;
          return {
            id: tr.id,
            source: tr.fromStateId,
            target: tr.toStateId,
            label: fullLabel,
            animated: !reducedMotion && highlighted,
            markerEnd: {
              type: MarkerType.ArrowClosed,
              color: highlighted ? '#38bdf8' : '#64748b',
            },
            style: {
              stroke: highlighted ? '#38bdf8' : '#64748b',
              strokeWidth: highlighted ? 2.2 : 1.5,
            },
            data: { fullLabel, isSelected: tr.id === selectedTransitionId },
          };
        }),
        { pathStyle: 'bezier' }
      ),
    [visibleTransitions, selectedTransitionId, activeState.id, reducedMotion]
  );

  const { nodes: rfNodes, edges: rfEdges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(computedNodes, computedEdges, modeFilter);

  return (
    <div className="space-y-5">
      {/* Header & Mode Filter */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <Activity className="w-4 h-4 text-emerald-400" aria-hidden="true" />
            Execution Lifecycle State Machine (Local vs. Grid)
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            {learningLevel === 'understand'
              ? 'Local runs start directly in RUNNING, while Grid runs pass through QUEUED and DISPATCHED while waiting for a worker.'
              : 'ExecutionStatus enum transitions across Local (ExecutionService) and Grid (ExecutionDispatchService, CanonicalExecutionCoordinationService, StaleExecutionAssignmentSweeperTask).'}
          </p>
        </div>

        <div className="flex items-center gap-1.5" role="group" aria-label="Execution mode filter">
          {(['all', 'local', 'grid'] as const).map((mode) => (
            <button
              key={mode}
              type="button"
              onClick={() => {
                setModeFilter(mode);
                setSelectedTransitionId(null);
              }}
              aria-pressed={modeFilter === mode}
              className={`rounded-lg border px-3 py-1.5 text-xs font-medium capitalize cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                modeFilter === mode
                  ? 'border-primary bg-primary/15 text-primary font-semibold'
                  : 'border-border/80 bg-background/70 text-muted-foreground hover:text-foreground'
              }`}
            >
              {mode === 'all' ? 'All Modes' : `${mode} Path`}
            </button>
          ))}
        </div>
      </div>

      {/* Full-Width State Graph + Below-Graph Inspector */}
      <div className="space-y-4">
        <div className="w-full space-y-3">
          <div
            className="h-[440px] w-full rounded-xl border border-border/80 bg-background/70 overflow-hidden"
            aria-label="Execution lifecycle state graph"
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
              onNodeClick={(_, node) => {
                onSelectState(node.id);
                setSelectedTransitionId(null);
              }}
              onEdgeClick={(_, edge) => setSelectedTransitionId(edge.id)}
              proOptions={{ hideAttribution: true }}
            >
              <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} color="#334155" />
              <Controls showInteractive={false} />
              <DarkMiniMap />
            </ReactFlow>
          </div>

          {/* Keyboard-accessible State Buttons */}
          <div className="flex flex-wrap gap-1.5">
            {visibleStates.map((st) => (
              <button
                key={st.id}
                type="button"
                onClick={() => {
                  onSelectState(st.id);
                  setSelectedTransitionId(null);
                }}
                aria-pressed={st.id === activeState.id}
                className={`rounded-md border px-2.5 py-1 text-xs font-mono cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                  st.id === activeState.id
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-[var(--surface-card-muted)] text-foreground/80 hover:border-primary/40'
                }`}
              >
                {st.enumValue}
              </button>
            ))}
          </div>

          {/* Textual Equivalent */}
          <div
            className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-2"
            role="region"
            aria-label="Textual execution lifecycle transitions"
          >
            <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <FileText className="w-3.5 h-3.5" aria-hidden="true" />
              Textual State Transitions ({modeFilter})
            </h4>
            <ul className="space-y-1 text-xs text-foreground/90 list-disc list-inside">
              {visibleTransitions.map((tr) => {
                const fromEnum = EXECUTION_STATES.find((s) => s.id === tr.fromStateId)?.enumValue;
                const toEnum = EXECUTION_STATES.find((s) => s.id === tr.toStateId)?.enumValue;
                return (
                  <li key={tr.id}>
                    <span className="font-mono text-sky-700 dark:text-sky-300">
                      {fromEnum} → {toEnum}
                    </span>{' '}
                    [{tr.modeScope} / {tr.outcomeKind}] — {tr.trigger}
                  </li>
                );
              })}
            </ul>
          </div>
        </div>

        {/* State / Transition Inspector (below graph) */}
        <div className="w-full">
          {selectedTransition ? (
            <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
              <div className="flex items-center justify-between">
                <span className="text-xs font-mono uppercase text-sky-400">
                  Transition • {selectedTransition.modeScope} • {selectedTransition.outcomeKind}
                </span>
                <button
                  type="button"
                  onClick={() => setSelectedTransitionId(null)}
                  className="text-xs text-muted-foreground hover:text-foreground cursor-pointer"
                >
                  Back to State
                </button>
              </div>
              <h4 className="text-sm font-semibold text-foreground">{selectedTransition.trigger}</h4>
              <p className="text-xs text-foreground/90">
                Performed by: <span className="font-mono">{selectedTransition.performedBy}</span>
              </p>
              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5 text-xs font-mono text-amber-800 dark:text-amber-200">
                {selectedTransition.databaseEffect}
              </div>
              {selectedTransition.relatedSequenceId && (
                <button
                  type="button"
                  onClick={() => onOpenSequence(selectedTransition.relatedSequenceId!)}
                  className="inline-flex items-center gap-1 rounded-md border border-sky-500/40 bg-sky-500/10 px-2.5 py-1 text-xs text-sky-700 dark:text-sky-300 hover:bg-sky-500/20 cursor-pointer"
                >
                  <GitBranch className="w-3.5 h-3.5" aria-hidden="true" />
                  Open Sequence: {selectedTransition.relatedSequenceId.replace('seq-', '')}
                </button>
              )}
              <SourceRefList refs={selectedTransition.sourceRefs} />
            </div>
          ) : (
            <div
              className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3.5"
              role="region"
              aria-label="Execution state inspector"
            >
              <div>
                <span className="text-[10px] font-mono uppercase text-primary">
                  {activeState.enumType} • {activeState.modeScope} •{' '}
                  {activeState.isTerminal ? 'Terminal State' : 'Non-Terminal State'}
                </span>
                <h4 className="text-lg font-bold font-mono text-foreground mt-0.5">
                  {activeState.enumValue}
                </h4>
              </div>

              <p className="text-xs text-foreground/90 leading-relaxed">{activeState.meaning}</p>

              <div className="rounded-lg border border-border/60 bg-background/60 p-2.5 text-xs space-y-1">
                <div className="text-[10px] font-semibold uppercase text-muted-foreground">
                  How Entered ({activeState.performedBy})
                </div>
                <div className="text-foreground/90">{activeState.howEntered}</div>
              </div>

              {/* Outgoing Transitions (Path Traversal) */}
              <div>
                <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                  Valid Outgoing Transitions ({outgoingTransitions.length})
                </div>
                {outgoingTransitions.length === 0 ? (
                  <p className="text-xs text-emerald-700 dark:text-emerald-300/90 rounded border border-emerald-500/30 bg-emerald-500/10 p-2.5">
                    Terminal state: no valid outgoing transitions exist.
                  </p>
                ) : (
                  <div className="space-y-1.5">
                    {outgoingTransitions.map((tr) => {
                      const targetState = EXECUTION_STATES.find((s) => s.id === tr.toStateId);
                      return (
                        <div
                          key={tr.id}
                          className="rounded-lg border border-border/70 bg-background/60 p-2.5 space-y-1.5"
                        >
                          <div className="flex items-center justify-between gap-2">
                            <span className="text-xs font-mono font-semibold text-sky-700 dark:text-sky-300 flex items-center gap-1">
                              <ArrowRight className="w-3 h-3" aria-hidden="true" />
                              {targetState?.enumValue}
                            </span>
                            <div className="flex items-center gap-1">
                              {tr.relatedSequenceId && (
                                <button
                                  type="button"
                                  onClick={() => onOpenSequence(tr.relatedSequenceId!)}
                                  className="rounded border border-sky-500/40 bg-sky-500/10 px-1.5 py-0.5 text-[10px] text-sky-700 dark:text-sky-300 cursor-pointer"
                                >
                                  Sequence
                                </button>
                              )}
                              {targetState && (
                                <button
                                  type="button"
                                  onClick={() => onSelectState(targetState.id)}
                                  className="rounded border border-primary/40 bg-primary/10 px-1.5 py-0.5 text-[10px] text-primary cursor-pointer"
                                >
                                  Traverse →
                                </button>
                              )}
                            </div>
                          </div>
                          <div className="text-[11px] text-foreground/85">{tr.trigger}</div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>

              {activeState.databaseUpdates.length > 0 && (
                <div>
                  <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1">
                    Database Updates
                  </div>
                  <ul className="space-y-1 text-[11px] font-mono text-amber-800 dark:text-amber-200">
                    {activeState.databaseUpdates.map((u) => (
                      <li key={u} className="rounded bg-background/60 border border-border/50 px-2 py-1">
                        {u}
                      </li>
                    ))}
                  </ul>
                </div>
              )}

              <div>
                <div className="text-[11px] font-semibold uppercase text-muted-foreground mb-1.5">
                  Source References
                </div>
                <SourceRefList refs={activeState.sourceRefs} />
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

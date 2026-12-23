import React, { useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  GitBranch,
  Layers,
  MinusCircle,
  Repeat,
} from 'lucide-react';
import {
  ActionNode,
  CallComponentNode,
  ConditionalBranch,
  ConditionalNode,
  LoopNode,
  StepExecutionResult,
  TestNode,
} from '../../types';

interface ExecutionTreeViewerProps {
  nodes: TestNode[];
  stepResults: StepExecutionResult[];
  hideBranchNotTaken?: boolean;
  showFailurePathOnly?: boolean;
  loopIterationPageSize?: number;
  renderInvocationRow: (
    step: StepExecutionResult,
    idx: number,
    depthOverride?: number
  ) => React.ReactNode;
}

export const ExecutionTreeViewer: React.FC<ExecutionTreeViewerProps> = ({
  nodes,
  stepResults,
  hideBranchNotTaken = false,
  showFailurePathOnly = false,
  loopIterationPageSize = 10,
  renderInvocationRow,
}) => {
  const [expandedNodes, setExpandedNodes] = useState<Record<string, boolean>>({});
  const [expandedSkippedBranches, setExpandedSkippedBranches] = useState<Record<string, boolean>>({});
  const [loopPages, setLoopPages] = useState<Record<string, number>>({});

  const hasFailureInSubtree = (invId?: string): boolean => {
    if (!invId) return false;
    return stepResults.some((s) => {
      if (s.invocationId === invId) {
        return s.status === 'FAILED' || s.status === 'ERROR';
      }
      if (s.parentInvocationId === invId) {
        return s.status === 'FAILED' || s.status === 'ERROR' || hasFailureInSubtree(s.invocationId);
      }
      return false;
    });
  };

  const toggleNode = (key: string, defaultExpanded: boolean) => {
    setExpandedNodes((prev) => ({
      ...prev,
      [key]: !(prev[key] ?? defaultExpanded),
    }));
  };

  const toggleSkippedBranch = (key: string) => {
    setExpandedSkippedBranches((prev) => ({
      ...prev,
      [key]: !prev[key],
    }));
  };

  const matchedInvocationIds = new Set<string>();

  const findInvocation = (
    authoredNodeId: string,
    parentInvocationId?: string
  ): { step: StepExecutionResult; idx: number } | undefined => {
    const idx = stepResults.findIndex((s) => {
      if (s.skipReason === 'BRANCH_NOT_TAKEN') return false;
      const matchesNode = s.authoredNodeId === authoredNodeId || s.stepId === authoredNodeId;
      if (!matchesNode) return false;
      if (parentInvocationId !== undefined) {
        return s.parentInvocationId === parentInvocationId;
      }
      return !s.parentInvocationId;
    });
    if (idx === -1) return undefined;
    const step = stepResults[idx];
    if (step.invocationId) {
      matchedInvocationIds.add(step.invocationId);
    }
    return { step, idx };
  };

  const findBranchSkipMarker = (
    parentInvocationId: string | undefined,
    branchKey: string
  ): StepExecutionResult | undefined => {
    if (!parentInvocationId) return undefined;
    const marker = stepResults.find(
      (s) =>
        s.skipReason === 'BRANCH_NOT_TAKEN' &&
        s.parentInvocationId === parentInvocationId &&
        s.branchKey === branchKey
    );
    if (marker?.invocationId) {
      matchedInvocationIds.add(marker.invocationId);
    }
    return marker;
  };

  const renderAuthoredUnexecutedSubtree = (
    subNodes: TestNode[],
    depth: number,
    keyPrefix: string
  ): React.ReactNode => {
    if (!subNodes || subNodes.length === 0) {
      return (
        <div
          style={{ paddingLeft: `${16 + depth * 18}px` }}
          className="py-2 pr-3 text-[11px] italic text-muted-foreground"
        >
          No authored steps in this branch.
        </div>
      );
    }

    return subNodes.map((child, i) => {
      const childKey = `${keyPrefix}-${child.id || i}`;
      if (child.nodeType === 'CONDITIONAL') {
        const cond = child as ConditionalNode;
        return (
          <div key={childKey} className="opacity-60">
            <div
              style={{ paddingLeft: `${14 + depth * 18}px` }}
              className="py-2 pr-3 flex items-center gap-2 text-xs text-muted-foreground"
            >
              <GitBranch className="w-3.5 h-3.5 text-muted-foreground shrink-0" />
              <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-surface-raised border border-border text-muted-foreground">
                CONDITIONAL
              </span>
              <span className="truncate">{cond.name || cond.id}</span>
              <span className="text-[10px] text-muted-foreground italic">(not executed)</span>
            </div>
            {(cond.branches || []).map((b, bIdx) => (
              <div key={`${childKey}-b-${bIdx}`}>
                {renderAuthoredUnexecutedSubtree(b.nodes || [], depth + 1, `${childKey}-${b.branchKey}`)}
              </div>
            ))}
            {cond.elseNodes &&
              renderAuthoredUnexecutedSubtree(cond.elseNodes, depth + 1, `${childKey}-else`)}
          </div>
        );
      }

      const act = child as ActionNode;
      return (
        <div
          key={childKey}
          style={{ paddingLeft: `${14 + depth * 18}px` }}
          className="py-2 pr-3 flex items-center gap-2 text-xs text-muted-foreground opacity-60"
        >
          <MinusCircle className="w-3.5 h-3.5 text-muted-foreground shrink-0" />
          <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-[var(--surface-card)] border border-border text-muted-foreground">
            {act.action}
          </span>
          <span className="truncate">{act.name || act.id}</span>
          <span className="text-[10px] text-muted-foreground italic">(not executed)</span>
        </div>
      );
    });
  };

  const markSubtreeInvocationsMatched = (parentInvId?: string) => {
    if (!parentInvId) return;
    for (const s of stepResults) {
      if (s.parentInvocationId === parentInvId && s.invocationId && !matchedInvocationIds.has(s.invocationId)) {
        matchedInvocationIds.add(s.invocationId);
        markSubtreeInvocationsMatched(s.invocationId);
      }
    }
  };

  const renderNodeList = (
    list: TestNode[],
    depth: number,
    parentInvocationId?: string,
    keyPrefix = 'root'
  ): React.ReactNode => {
    return list.map((node, i) => {
      const nodeKey = `${keyPrefix}-${node.id || i}`;

      if (node.nodeType === 'ACTION' || node.nodeType === 'LOOP_CONTROL' || node.nodeType === 'VARIABLE' || node.nodeType === 'WAIT') {
        const match = findInvocation(node.id, parentInvocationId);
        if (match) {
          if (hideBranchNotTaken && match.step.skipReason === 'BRANCH_NOT_TAKEN') {
            return null;
          }
          if (showFailurePathOnly && match.step.status !== 'FAILED' && match.step.status !== 'ERROR') {
            return null;
          }
          return (
            <React.Fragment key={match.step.invocationId || nodeKey}>
              {renderInvocationRow(match.step, match.idx, depth)}
            </React.Fragment>
          );
        }
        if (hideBranchNotTaken || showFailurePathOnly) {
          return null;
        }
        return renderAuthoredUnexecutedSubtree([node], depth, nodeKey);
      }

      if (node.nodeType === 'CALL_COMPONENT') {
        const call = node as CallComponentNode;
        const match = findInvocation(call.id, parentInvocationId);
        const callInv = match?.step;
        const isExpanded = expandedNodes[nodeKey] ?? true;
        const childSteps = callInv?.invocationId
          ? stepResults
              .map((step, idx) => ({ step, idx }))
              .filter(({ step }) => step.parentInvocationId === callInv.invocationId)
          : [];
        childSteps.forEach(({ step }) => {
          if (step.invocationId) matchedInvocationIds.add(step.invocationId);
        });

        return (
          <div key={callInv?.invocationId || nodeKey} className="bg-[var(--surface-card-muted)]">
            <div
              style={depth > 0 ? { paddingLeft: `${12 + depth * 18}px` } : undefined}
              className="p-3 flex items-center justify-between gap-3 hover:bg-surface-raised"
            >
              <div className="flex items-center gap-2 min-w-0">
                <button
                  type="button"
                  onClick={() => toggleNode(nodeKey, true)}
                  aria-label={isExpanded ? `Collapse ${call.name || call.id}` : `Expand ${call.name || call.id}`}
                  className="p-0.5 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                >
                  {isExpanded ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}
                </button>
                <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-bold uppercase bg-sky-500/20 text-sky-700 dark:text-sky-300 border border-sky-500/30">
                  <Layers className="w-3 h-3" />
                  COMPONENT
                </span>
                <span className="text-xs font-medium text-foreground truncate">
                  {call.name || call.componentId || call.id}
                </span>
                {childSteps.length > 0 && (
                  <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-surface-raised text-foreground border border-border">
                    {childSteps.length} step(s)
                  </span>
                )}
              </div>
              {callInv && (
                <span className={`text-[10px] font-bold uppercase ${
                  callInv.status === 'PASSED' ? 'text-emerald-400' : callInv.status === 'FAILED' ? 'text-red-400' : 'text-amber-400'
                }`}>
                  {callInv.status}
                </span>
              )}
            </div>
            {isExpanded && childSteps.length > 0 && (
              <div className="border-t border-border divide-y divide-border">
                {childSteps.map(({ step, idx }) => (
                  <React.Fragment key={step.invocationId || `${nodeKey}-${idx}`}>
                    {renderInvocationRow(step, idx, depth + 1)}
                  </React.Fragment>
                ))}
              </div>
            )}
          </div>
        );
      }

      if (node.nodeType === 'LOOP') {
        const loop = node as LoopNode;
        const match = findInvocation(loop.id, parentInvocationId);
        const loopInv = match?.step;
        const isExpanded = expandedNodes[nodeKey] ?? true;
        const childSteps = loopInv?.invocationId
          ? stepResults
              .map((step, idx) => ({ step, idx }))
              .filter(({ step }) => step.parentInvocationId === loopInv.invocationId)
          : [];
        childSteps.forEach(({ step }) => {
          if (step.invocationId) matchedInvocationIds.add(step.invocationId);
        });

        const iterationsMap = new Map<number, Array<{ step: StepExecutionResult; idx: number }>>();
        childSteps.forEach((entry) => {
          const iter = entry.step.loopIteration ?? 1;
          const list = iterationsMap.get(iter) || [];
          list.push(entry);
          iterationsMap.set(iter, list);
        });
        const sortedIters = Array.from(iterationsMap.keys()).sort((a, b) => a - b);
        const filteredIters = showFailurePathOnly
          ? sortedIters.filter((iterNum) =>
              (iterationsMap.get(iterNum) || []).some(
                ({ step }) => step.status === 'FAILED' || step.status === 'ERROR' || hasFailureInSubtree(step.invocationId)
              )
            )
          : sortedIters;
        if (showFailurePathOnly && loopInv && loopInv.status !== 'FAILED' && loopInv.status !== 'ERROR' && filteredIters.length === 0) {
          return null;
        }
        const totalIterPages = Math.max(1, Math.ceil(filteredIters.length / loopIterationPageSize));
        const currentIterPage = Math.min(loopPages[nodeKey] ?? 0, totalIterPages - 1);
        const visibleIters =
          filteredIters.length > loopIterationPageSize
            ? filteredIters.slice(currentIterPage * loopIterationPageSize, (currentIterPage + 1) * loopIterationPageSize)
            : filteredIters;

        return (
          <div key={loopInv?.invocationId || nodeKey} className="bg-[var(--surface-card-muted)]">
            <div
              style={depth > 0 ? { paddingLeft: `${12 + depth * 18}px` } : undefined}
              className="p-3 flex items-center justify-between gap-3 hover:bg-surface-raised"
            >
              <div className="flex items-center gap-2 min-w-0">
                <button
                  type="button"
                  onClick={() => toggleNode(nodeKey, true)}
                  aria-label={isExpanded ? `Collapse ${loop.name || loop.id}` : `Expand ${loop.name || loop.id}`}
                  className="p-0.5 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                >
                  {isExpanded ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}
                </button>
                <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-bold uppercase bg-lime-500/20 text-lime-700 dark:text-lime-300 border border-lime-500/30">
                  <Repeat className="w-3 h-3" />
                  LOOP ({loop.loopType})
                </span>
                <span className="text-xs font-medium text-foreground truncate">
                  {loop.name || loop.id}
                </span>
                {loopInv?.loopIteration !== undefined && (
                  <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-surface-raised text-foreground border border-border">
                    {loopInv.loopIteration} iter(s)
                  </span>
                )}
              </div>
              {loopInv && (
                <span className={`text-[10px] font-bold uppercase ${
                  loopInv.status === 'PASSED' ? 'text-emerald-400' : loopInv.status === 'FAILED' ? 'text-red-400' : 'text-amber-400'
                }`}>
                  {loopInv.status}
                </span>
              )}
            </div>
            {isExpanded && (
              <div className="border-t border-border divide-y divide-border">
                {filteredIters.length > loopIterationPageSize && (
                  <div className="px-4 py-1.5 bg-[var(--surface-card)] flex items-center justify-between text-[11px] text-muted-foreground">
                    <span>
                      Showing iterations {currentIterPage * loopIterationPageSize + 1}–
                      {Math.min((currentIterPage + 1) * loopIterationPageSize, filteredIters.length)} of {filteredIters.length}
                    </span>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        disabled={currentIterPage === 0}
                        onClick={() => setLoopPages((p) => ({ ...p, [nodeKey]: Math.max(0, currentIterPage - 1) }))}
                        className="px-2 py-0.5 rounded bg-surface-raised hover:bg-surface-raised disabled:opacity-40 text-foreground"
                      >
                        Prev
                      </button>
                      <button
                        type="button"
                        disabled={currentIterPage >= totalIterPages - 1}
                        onClick={() => setLoopPages((p) => ({ ...p, [nodeKey]: Math.min(totalIterPages - 1, currentIterPage + 1) }))}
                        className="px-2 py-0.5 rounded bg-surface-raised hover:bg-surface-raised disabled:opacity-40 text-foreground"
                      >
                        Next
                      </button>
                    </div>
                  </div>
                )}
                {visibleIters.map((iterNum) => {
                  const iterKey = `${nodeKey}-iter-${iterNum}`;
                  const iterExpanded = expandedNodes[iterKey] ?? true;
                  const entries = iterationsMap.get(iterNum) || [];
                  return (
                    <div key={iterKey} className="bg-[var(--surface-card-muted)]">
                      <button
                        type="button"
                        onClick={() => toggleNode(iterKey, true)}
                        className="w-full px-4 py-1.5 flex items-center gap-2 text-left text-[11px] font-semibold text-lime-700 dark:text-lime-300 hover:bg-surface-raised/70"
                        style={{ paddingLeft: `${20 + depth * 18}px` }}
                      >
                        {iterExpanded ? <ChevronDown className="w-3.5 h-3.5" /> : <ChevronRight className="w-3.5 h-3.5" />}
                        <span>Iteration #{iterNum}</span>
                        <span className="text-muted-foreground font-normal">({entries.length} step(s))</span>
                      </button>
                      {iterExpanded && (
                        <div>
                          {entries.map(({ step, idx }) => (
                            <React.Fragment key={step.invocationId || `${iterKey}-${idx}`}>
                              {renderInvocationRow(step, idx, depth + 2)}
                            </React.Fragment>
                          ))}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        );
      }

      if (node.nodeType === 'CONDITIONAL') {
        const cond = node as ConditionalNode;
        const match = findInvocation(cond.id, parentInvocationId);
        const condInv = match?.step;
        const isCondError = condInv?.status === 'ERROR';
        const isExpanded = expandedNodes[nodeKey] ?? true;
        if (!isExpanded && condInv?.invocationId) {
          markSubtreeInvocationsMatched(condInv.invocationId);
        }

        return (
          <div key={condInv?.invocationId || nodeKey} className="bg-[var(--surface-card-muted)]">
            {/* Conditional Block Header */}
            <div
              style={depth > 0 ? { paddingLeft: `${12 + depth * 18}px` } : undefined}
              className={`p-3 flex items-start justify-between gap-3 transition-colors ${
                isCondError
                  ? 'bg-amber-500/10 dark:bg-amber-950/20 border-l-4 border-amber-500'
                  : 'hover:bg-surface-raised'
              }`}
            >
              <div className="flex items-start gap-2 min-w-0">
                <button
                  type="button"
                  onClick={() => toggleNode(nodeKey, true)}
                  aria-label={isExpanded ? `Collapse ${cond.name || cond.id}` : `Expand ${cond.name || cond.id}`}
                  className="p-0.5 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised mt-0.5"
                >
                  {isExpanded ? (
                    <ChevronDown className="w-4 h-4" />
                  ) : (
                    <ChevronRight className="w-4 h-4" />
                  )}
                </button>

                <div className="min-w-0">
                  <div className="flex items-center gap-2 flex-wrap">
                    {condInv?.executionSeq && (
                      <span className="text-[11px] font-mono font-bold text-muted-foreground">
                        #{condInv.executionSeq}
                      </span>
                    )}
                    {condInv?.status === 'PASSED' && (
                      <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
                    )}
                    {condInv?.status === 'FAILED' && (
                      <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
                    )}
                    {isCondError && (
                      <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
                    )}

                    <span className="px-2 py-0.5 rounded text-[10px] font-mono font-semibold bg-indigo-500/10 dark:bg-indigo-950/70 text-indigo-700 dark:text-indigo-300 border border-indigo-700/60">
                      CONDITIONAL
                    </span>
                    <span className="text-xs font-semibold text-foreground truncate">
                      {cond.name || condInv?.stepName || cond.id}
                    </span>

                    {isCondError && (
                      <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-rose-500/10 dark:bg-rose-950/70 text-rose-700 dark:text-rose-300 border border-rose-700/60">
                        Condition Evaluation Error
                      </span>
                    )}
                    {!isCondError && condInv?.conditionOutcome === true && (
                      <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-emerald-500/10 dark:bg-emerald-950/70 text-emerald-700 dark:text-emerald-300 border border-emerald-700/60">
                        TRUE
                      </span>
                    )}
                    {!isCondError && condInv?.conditionOutcome === false && (
                      <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-surface-raised text-foreground border border-border">
                        FALSE
                      </span>
                    )}
                    {condInv?.branchKey && (
                      <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-indigo-500/10 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 border border-indigo-700/50">
                        Branch: {condInv.branchKey}
                      </span>
                    )}
                  </div>

                  {(condInv?.conditionSummary || isCondError) && (
                    <div
                      className={`mt-1 text-[11px] font-mono ${
                        isCondError ? 'text-amber-800 dark:text-amber-300' : 'text-muted-foreground'
                      }`}
                    >
                      {isCondError
                        ? `Evaluation error (ELSE not entered): ${condInv?.errorMessage || condInv?.conditionSummary}`
                        : condInv?.conditionSummary}
                    </div>
                  )}
                </div>
              </div>

              {condInv?.durationMs !== undefined && (
                <span className="text-[11px] font-mono text-muted-foreground shrink-0">
                  {condInv.durationMs}ms
                </span>
              )}
            </div>

            {/* Branches */}
            {isExpanded && (
              <div className="divide-y divide-border border-t border-border">
                {(cond.branches || []).map((branch: ConditionalBranch, bIdx: number) => {
                  const branchUiKey = `${nodeKey}-branch-${branch.branchKey}`;
                  const skipMarker = findBranchSkipMarker(condInv?.invocationId, branch.branchKey);
                  const isSelected = !isCondError && condInv?.branchKey === branch.branchKey;
                  const isSkipped = Boolean(skipMarker) || (!isSelected && Boolean(condInv));
                  if ((hideBranchNotTaken || showFailurePathOnly) && isSkipped) {
                    return null;
                  }
                  const isSkippedExpanded = Boolean(expandedSkippedBranches[branchUiKey]);
                  const branchTag = bIdx === 0 ? 'IF' : 'ELSE IF';

                  return (
                    <div
                      key={branchUiKey}
                      data-testid={`exec-branch-${cond.id}-${branch.branchKey}`}
                      className={isSkipped ? 'opacity-65 bg-[var(--surface-card-muted)]' : 'bg-[var(--surface-card-muted)]'}
                    >
                      <div
                        style={{ paddingLeft: `${18 + (depth + 1) * 16}px` }}
                        className="py-2 pr-3 flex items-center justify-between gap-2 text-xs"
                      >
                        <div className="flex items-center gap-2 min-w-0">
                          {isSkipped && (
                            <button
                              type="button"
                              onClick={() => toggleSkippedBranch(branchUiKey)}
                              aria-label={
                                isSkippedExpanded
                                  ? `Collapse skipped branch ${branch.branchKey}`
                                  : `Expand skipped branch ${branch.branchKey}`
                              }
                              className="p-0.5 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                            >
                              {isSkippedExpanded ? (
                                <ChevronDown className="w-3.5 h-3.5" />
                              ) : (
                                <ChevronRight className="w-3.5 h-3.5" />
                              )}
                            </button>
                          )}
                          <span
                            className={`px-1.5 py-0.5 rounded text-[10px] font-bold uppercase ${
                              isSelected
                                ? 'bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                                : 'bg-surface-raised text-muted-foreground border border-border'
                            }`}
                          >
                            {branchTag}
                          </span>
                          <span className="font-mono text-[11px] text-foreground truncate">
                            {branch.label || branch.branchKey}
                          </span>
                          {skipMarker && (
                            <span className="px-1.5 py-0.5 rounded text-[9px] font-mono bg-[var(--surface-card)] text-foreground border border-border">
                              BRANCH_NOT_TAKEN
                            </span>
                          )}
                          {isSelected && (
                            <span className="px-1.5 py-0.5 rounded text-[9px] font-mono bg-emerald-500/10 dark:bg-emerald-950/70 text-emerald-700 dark:text-emerald-300 border border-emerald-700/50">
                              SELECTED
                            </span>
                          )}
                        </div>
                      </div>

                      {isSelected &&
                        renderNodeList(
                          branch.nodes || [],
                          depth + 1,
                          condInv?.invocationId,
                          branchUiKey
                        )}

                      {isSkipped &&
                        isSkippedExpanded &&
                        renderAuthoredUnexecutedSubtree(branch.nodes || [], depth + 2, branchUiKey)}
                    </div>
                  );
                })}

                {cond.elseNodes !== undefined && (() => {
                  const elseUiKey = `${nodeKey}-else`;
                  const elseSkipMarker = findBranchSkipMarker(condInv?.invocationId, 'else');
                  const isElseSelected = !isCondError && condInv?.branchKey === 'else';
                  const isElseSkipped = !isElseSelected;
                  if ((hideBranchNotTaken || showFailurePathOnly) && isElseSkipped) {
                    return null;
                  }
                  const isElseExpanded = Boolean(expandedSkippedBranches[elseUiKey]);

                  return (
                    <div
                      key={elseUiKey}
                      data-testid={`exec-branch-${cond.id}-else`}
                      className={isElseSkipped ? 'opacity-65 bg-[var(--surface-card-muted)]' : 'bg-[var(--surface-card-muted)]'}
                    >
                      <div
                        style={{ paddingLeft: `${18 + (depth + 1) * 16}px` }}
                        className="py-2 pr-3 flex items-center gap-2 text-xs"
                      >
                        {isElseSkipped && (
                          <button
                            type="button"
                            onClick={() => toggleSkippedBranch(elseUiKey)}
                            aria-label={
                              isElseExpanded
                                ? 'Collapse skipped branch else'
                                : 'Expand skipped branch else'
                            }
                            className="p-0.5 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                          >
                            {isElseExpanded ? (
                              <ChevronDown className="w-3.5 h-3.5" />
                            ) : (
                              <ChevronRight className="w-3.5 h-3.5" />
                            )}
                          </button>
                        )}
                        <span
                          className={`px-1.5 py-0.5 rounded text-[10px] font-bold uppercase ${
                            isElseSelected
                              ? 'bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/30'
                              : 'bg-surface-raised text-muted-foreground border border-border'
                          }`}
                        >
                          ELSE
                        </span>
                        {elseSkipMarker && (
                          <span className="px-1.5 py-0.5 rounded text-[9px] font-mono bg-[var(--surface-card)] text-foreground border border-border">
                            BRANCH_NOT_TAKEN
                          </span>
                        )}
                        {isCondError && (
                          <span className="px-1.5 py-0.5 rounded text-[9px] font-mono bg-rose-500/10 dark:bg-rose-950/70 text-rose-700 dark:text-rose-300 border border-rose-700/50">
                            NOT_ENTERED_EVALUATION_ERROR
                          </span>
                        )}
                        {isElseSelected && (
                          <span className="px-1.5 py-0.5 rounded text-[9px] font-mono bg-amber-500/10 dark:bg-amber-950/70 text-amber-800 dark:text-amber-300 border border-amber-700/50">
                            SELECTED
                          </span>
                        )}
                      </div>

                      {isElseSelected &&
                        renderNodeList(
                          cond.elseNodes,
                          depth + 1,
                          condInv?.invocationId,
                          elseUiKey
                        )}

                      {isElseSkipped &&
                        isElseExpanded &&
                        renderAuthoredUnexecutedSubtree(cond.elseNodes, depth + 2, elseUiKey)}
                    </div>
                  );
                })()}
              </div>
            )}
          </div>
        );
      }

      return null;
    });
  };

  const renderedTree = renderNodeList(nodes, 0);
  const unmatched = stepResults.filter(
    (s) => !s.invocationId || !matchedInvocationIds.has(s.invocationId)
  );

  return (
    <div
      data-testid="execution-tree-viewer"
      className="border border-border rounded-xl overflow-hidden divide-y divide-border bg-[var(--surface-card-muted)]"
    >
      {renderedTree}
      {unmatched.map((step, idx) => renderInvocationRow(step, idx, step.depth ?? 0))}
    </div>
  );
};

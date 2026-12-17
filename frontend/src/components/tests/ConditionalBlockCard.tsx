import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  GitBranch,
  Plus,
  Trash2,
} from 'lucide-react';
import {
  ActionNode,
  ConditionalBranch,
  ConditionalNode,
  FlowComponent,
  TestNode,
  TestCaseValidationResult,
  ValidationIssue,
} from '../../types';
import {
  listTargetContainers,
  MAX_CONDITIONAL_DEPTH,
} from '../../utils/testNodeTree';
import { ConditionClauseBuilder } from './ConditionClauseBuilder';
import type { ActionNodeRenderMeta } from './TestNodeTreeEditor';
import { TestNodeTreeEditor } from './TestNodeTreeEditor';

interface ConditionalBlockCardProps {
  node: ConditionalNode;
  allNodes: TestNode[];
  parentCondId: string | null;
  branchKey: string | null;
  siblingIndex: number;
  siblingCount: number;
  depth: number;
  nodePath: string;
  availableObjects: Array<{ id: string; name: string }>;
  availableComponents?: FlowComponent[];
  validationResult: TestCaseValidationResult | null;
  collapsedNodeIds: Record<string, boolean>;
  focusedNodeId: string | null;
  nodeRefs: React.MutableRefObject<Record<string, HTMLDivElement | null>>;
  insideLoop?: boolean;
  onToggleCollapse: (nodeId: string) => void;
  onAddActionNode: (parentCondId: string | null, branchKey: string | null) => void;
  onAddConditionalNode: (parentCondId: string | null, branchKey: string | null) => void;
  onAddVariableNode?: (parentCondId: string | null, branchKey: string | null) => void;
  onAddWaitNode?: (parentCondId: string | null, branchKey: string | null) => void;
  onAddRetryNode?: (parentCondId: string | null, branchKey: string | null) => void;
  onAddTryCatchNode?: (parentCondId: string | null, branchKey: string | null) => void;
  onAddLoopNode?: (parentCondId: string | null, branchKey: string | null) => void;
  onAddLoopControlNode?: (parentCondId: string | null, branchKey: string | null, controlType?: 'BREAK' | 'CONTINUE') => void;
  onAddCallComponentNode?: (parentCondId: string | null, branchKey: string | null) => void;
  onUpdateNode: (nodeId: string, updater: (node: TestNode) => TestNode) => void;
  onDeleteNode: (nodeId: string) => void;
  onReorderNode: (
    parentCondId: string | null,
    branchKey: string | null,
    index: number,
    direction: 'up' | 'down'
  ) => void;
  onMoveNode: (
    nodeId: string,
    targetParentCondId: string | null,
    targetBranchKey: string | null
  ) => void;
  renderActionNode: (node: ActionNode, meta: ActionNodeRenderMeta) => React.ReactNode;
}

export const ConditionalBlockCard: React.FC<ConditionalBlockCardProps> = ({
  node,
  allNodes,
  parentCondId,
  branchKey,
  siblingIndex,
  siblingCount,
  depth,
  nodePath,
  availableObjects,
  availableComponents = [],
  validationResult,
  collapsedNodeIds,
  focusedNodeId,
  nodeRefs,
  insideLoop = false,
  onToggleCollapse,
  onAddActionNode,
  onAddConditionalNode,
  onAddVariableNode,
  onAddWaitNode,
  onAddRetryNode,
  onAddTryCatchNode,
  onAddLoopNode,
  onAddLoopControlNode,
  onAddCallComponentNode,
  onUpdateNode,
  onDeleteNode,
  onReorderNode,
  onMoveNode,
  renderActionNode,
}) => {
  const isCollapsed = Boolean(collapsedNodeIds[node.id]);
  const isFocused = focusedNodeId === node.id;

  const allIssues = validationResult?.issues || [];
  const nodeIssues = allIssues.filter(
    (i) =>
      i.authoredNodeId === node.id ||
      i.nodePath === nodePath ||
      (i.nodePath && i.nodePath.startsWith(`${nodePath}.`) && !i.nodePath.includes('.nodes['))
  );
  const directErrors = nodeIssues.filter((i) => i.severity === 'ERROR');

  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  const handleAddElseIf = () => {
    onUpdateNode(node.id, (curr) => {
      const cond = curr as ConditionalNode;
      const existingBranches = cond.branches || [];
      let nextIdx = existingBranches.length;
      let candidateKey = `else_if_${nextIdx}`;
      const existingKeys = new Set(existingBranches.map((b) => b.branchKey));
      while (existingKeys.has(candidateKey)) {
        nextIdx += 1;
        candidateKey = `else_if_${nextIdx}`;
      }
      const newBranch: ConditionalBranch = {
        branchKey: candidateKey,
        label: `ELSE IF ${existingBranches.length}`,
        condition: {
          operator: 'AND',
          clauses: [
            {
              conditionType: 'ELEMENT_VISIBLE',
              objectId: availableObjects[0]?.id || '',
            },
          ],
        },
        nodes: [],
      };
      return {
        ...cond,
        branches: [...existingBranches, newBranch],
      };
    });
  };

  const handleRemoveBranch = (targetBranchKey: string) => {
    onUpdateNode(node.id, (curr) => {
      const cond = curr as ConditionalNode;
      if ((cond.branches || []).length <= 1) return cond;
      return {
        ...cond,
        branches: (cond.branches || []).filter((b) => b.branchKey !== targetBranchKey),
      };
    });
  };

  const handleEnableElse = () => {
    onUpdateNode(node.id, (curr) => {
      const cond = curr as ConditionalNode;
      if (cond.elseNodes !== undefined) return cond;
      return { ...cond, elseNodes: [] };
    });
  };

  const handleRemoveElse = () => {
    onUpdateNode(node.id, (curr) => {
      const cond = curr as ConditionalNode;
      const next = { ...cond };
      delete next.elseNodes;
      return next;
    });
  };

  const getBranchIssues = (bIdx: number): ValidationIssue[] => {
    const prefix = `${nodePath}.branches[${bIdx}]`;
    return allIssues.filter(
      (i) =>
        i.nodePath === prefix ||
        i.nodePath === `${prefix}.condition` ||
        i.nodePath === `${prefix}.branchKey`
    );
  };

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`conditional-block-${node.id}`}
      className={`rounded-xl border transition-all duration-300 ${
        isFocused
          ? 'bg-indigo-950/35 border-indigo-400 ring-2 ring-indigo-500/40'
          : directErrors.length > 0
          ? 'bg-red-950/20 border-red-500/80 shadow-[0_0_15px_rgba(239,68,68,0.15)]'
          : 'bg-card/85 border-indigo-500/40 hover:border-indigo-400/70'
      }`}
    >
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-border bg-indigo-950/25 rounded-t-xl">
        <div className="flex items-center gap-2.5 flex-wrap">
          <button
            type="button"
            onClick={() => onToggleCollapse(node.id)}
            aria-label={isCollapsed ? `Expand ${node.name || node.id}` : `Collapse ${node.name || node.id}`}
            className="p-1 rounded-md text-indigo-300 hover:text-white hover:bg-indigo-500/20 transition-colors"
            title={isCollapsed ? 'Expand conditional block' : 'Collapse conditional block'}
          >
            {isCollapsed ? (
              <ChevronRight className="w-4 h-4" />
            ) : (
              <ChevronDown className="w-4 h-4" />
            )}
          </button>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-indigo-500/20 text-indigo-300 border border-indigo-500/30">
            <GitBranch className="w-3 h-3" />
            IF / ELSE
          </span>

          <input
            type="text"
            aria-label="Conditional Block Name"
            value={node.name || ''}
            onChange={(e) =>
              onUpdateNode(node.id, (curr) => ({ ...curr, name: e.target.value }))
            }
            placeholder="Conditional Block Name..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-indigo-400 font-medium w-52"
          />

          <span className="px-2 py-0.5 rounded bg-surface-raised border border-border text-[10px] font-mono text-foreground/85">
            Depth {depth + 1}/{MAX_CONDITIONAL_DEPTH}
          </span>

          {directErrors.length > 0 && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-red-500/20 text-red-300 border border-red-500/30">
              <AlertCircle className="w-3 h-3 text-red-400" />
              <span>
                {directErrors.length} {directErrors.length === 1 ? 'Error' : 'Errors'}
              </span>
            </span>
          )}
        </div>

        <div className="flex items-center gap-1.5">
          <select
            aria-label={`Move conditional ${node.name || node.id} to container`}
            value={currentTargetValue}
            onChange={(e) => {
              const [pId, bKey] = e.target.value.split('::');
              onMoveNode(
                node.id,
                pId === '__ROOT__' ? null : pId,
                bKey === '__ROOT__' ? null : bKey
              );
            }}
            className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-indigo-400 max-w-[190px]"
            title="Move conditional block to another container"
          >
            {moveOptions.map((opt) => {
              const val = `${opt.parentCondId ?? '__ROOT__'}::${opt.branchKey ?? '__ROOT__'}`;
              return (
                <option
                  key={val}
                  value={val}
                  disabled={!opt.allowed}
                >
                  {opt.allowed ? `Move: ${opt.label}` : `Disabled: ${opt.label} (${opt.reason})`}
                </option>
              );
            })}
          </select>

          <button
            type="button"
            onClick={() => onReorderNode(parentCondId, branchKey, siblingIndex, 'up')}
            disabled={siblingIndex === 0}
            className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-20 transition-colors"
            title="Move block up"
            aria-label={`Move block ${node.name || node.id} up`}
          >
            <ChevronUp className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onReorderNode(parentCondId, branchKey, siblingIndex, 'down')}
            disabled={siblingIndex === siblingCount - 1}
            className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-20 transition-colors"
            title="Move block down"
            aria-label={`Move block ${node.name || node.id} down`}
          >
            <ChevronDown className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onDeleteNode(node.id)}
            className="p-1 rounded text-muted-foreground hover:text-red-400 hover:bg-red-500/10 transition-colors ml-1"
            title="Delete conditional block and all nested steps"
            aria-label={`Delete conditional block ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Body */}
      {!isCollapsed && (
        <div className="p-4 space-y-4">
          {directErrors.length > 0 && (
            <div className="space-y-1">
              {directErrors
                .filter((i) => !i.nodePath?.includes('.branches['))
                .map((issue, idx) => (
                  <div
                    key={idx}
                    className="flex items-center gap-1.5 text-xs text-red-200 bg-red-950/50 border border-red-700/50 rounded-lg px-3 py-1.5"
                  >
                    <AlertCircle className="w-3.5 h-3.5 text-red-400 flex-shrink-0" />
                    <span>{issue.message}</span>
                  </div>
                ))}
            </div>
          )}

          {/* IF / ELSE IF Branches */}
          {(node.branches || []).map((branch, bIdx) => {
            const isPrimaryIf = bIdx === 0;
            const branchIssues = getBranchIssues(bIdx);
            return (
              <div
                key={branch.branchKey}
                data-testid={`branch-${node.id}-${branch.branchKey}`}
                className="rounded-lg border border-border bg-surface/60 p-3 space-y-3"
              >
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span
                      className={`px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider ${
                        isPrimaryIf
                          ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
                          : 'bg-sky-500/20 text-sky-300 border border-sky-500/30'
                      }`}
                    >
                      {isPrimaryIf ? 'IF' : 'ELSE IF'}
                    </span>
                    <input
                      type="text"
                      aria-label={`${isPrimaryIf ? 'IF' : 'ELSE IF'} Branch Label`}
                      value={branch.label || ''}
                      onChange={(e) =>
                        onUpdateNode(node.id, (curr) => {
                          const cond = curr as ConditionalNode;
                          return {
                            ...cond,
                            branches: (cond.branches || []).map((b) =>
                              b.branchKey === branch.branchKey
                                ? { ...b, label: e.target.value }
                                : b
                            ),
                          };
                        })
                      }
                      placeholder={isPrimaryIf ? 'IF condition label...' : 'ELSE IF label...'}
                      className="px-2 py-0.5 bg-card border border-border rounded text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-indigo-400 w-44"
                    />
                  </div>

                  {!isPrimaryIf && (
                    <button
                      type="button"
                      onClick={() => handleRemoveBranch(branch.branchKey)}
                      className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[11px] text-muted-foreground hover:text-red-300 hover:bg-red-500/10 transition-colors"
                      aria-label={`Remove branch ${branch.branchKey}`}
                    >
                      <Trash2 className="w-3 h-3" />
                      <span>Remove ELSE IF</span>
                    </button>
                  )}
                </div>

                <ConditionClauseBuilder
                  condition={branch.condition}
                  availableObjects={availableObjects}
                  issues={branchIssues}
                  onChange={(nextCondition) =>
                    onUpdateNode(node.id, (curr) => {
                      const cond = curr as ConditionalNode;
                      return {
                        ...cond,
                        branches: (cond.branches || []).map((b) =>
                          b.branchKey === branch.branchKey
                            ? { ...b, condition: nextCondition }
                            : b
                        ),
                      };
                    })
                  }
                />

                <div className="pl-3 border-l-2 border-indigo-500/30">
                  <TestNodeTreeEditor
                    nodes={branch.nodes || []}
                    allNodes={allNodes}
                    parentCondId={node.id}
                    branchKey={branch.branchKey}
                    depth={depth + 1}
                    containerPath={`${nodePath}.branches[${bIdx}].nodes`}
                    availableObjects={availableObjects}
                    availableComponents={availableComponents}
                    validationResult={validationResult}
                    collapsedNodeIds={collapsedNodeIds}
                    focusedNodeId={focusedNodeId}
                    nodeRefs={nodeRefs}
                    onToggleCollapse={onToggleCollapse}
                    onAddActionNode={onAddActionNode}
                    onAddConditionalNode={onAddConditionalNode}
                    onAddVariableNode={onAddVariableNode}
                    onAddWaitNode={onAddWaitNode}
                    onAddRetryNode={onAddRetryNode}
                    onAddTryCatchNode={onAddTryCatchNode}
                    onAddLoopNode={onAddLoopNode}
                    onAddLoopControlNode={onAddLoopControlNode}
                    onAddCallComponentNode={onAddCallComponentNode}
                    insideLoop={insideLoop}
                    onUpdateNode={onUpdateNode}
                    onDeleteNode={onDeleteNode}
                    onReorderNode={onReorderNode}
                    onMoveNode={onMoveNode}
                    renderActionNode={renderActionNode}
                  />
                </div>
              </div>
            );
          })}

          {/* ELSE Branch */}
          {node.elseNodes !== undefined && (
            <div
              data-testid={`branch-${node.id}-else`}
              className="rounded-lg border border-amber-500/30 bg-surface/60 p-3 space-y-3"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-amber-500/20 text-amber-300 border border-amber-500/30">
                  ELSE
                </span>
                <button
                  type="button"
                  onClick={handleRemoveElse}
                  className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[11px] text-muted-foreground hover:text-red-300 hover:bg-red-500/10 transition-colors"
                  aria-label={`Remove ELSE branch from ${node.name || node.id}`}
                >
                  <Trash2 className="w-3 h-3" />
                  <span>Remove ELSE</span>
                </button>
              </div>

              <div className="pl-3 border-l-2 border-amber-500/30">
                <TestNodeTreeEditor
                  nodes={node.elseNodes}
                  allNodes={allNodes}
                  parentCondId={node.id}
                  branchKey="else"
                  depth={depth + 1}
                  containerPath={`${nodePath}.elseNodes`}
                  availableObjects={availableObjects}
                  availableComponents={availableComponents}
                  validationResult={validationResult}
                  collapsedNodeIds={collapsedNodeIds}
                  focusedNodeId={focusedNodeId}
                  nodeRefs={nodeRefs}
                  onToggleCollapse={onToggleCollapse}
                  onAddActionNode={onAddActionNode}
                  onAddConditionalNode={onAddConditionalNode}
                  onAddVariableNode={onAddVariableNode}
                  onAddWaitNode={onAddWaitNode}
                  onAddRetryNode={onAddRetryNode}
                  onAddTryCatchNode={onAddTryCatchNode}
                  onAddLoopNode={onAddLoopNode}
                  onAddLoopControlNode={onAddLoopControlNode}
                  onAddCallComponentNode={onAddCallComponentNode}
                  insideLoop={insideLoop}
                  onUpdateNode={onUpdateNode}
                  onDeleteNode={onDeleteNode}
                  onReorderNode={onReorderNode}
                  onMoveNode={onMoveNode}
                  renderActionNode={renderActionNode}
                />
              </div>
            </div>
          )}

          {/* Branch Footer Controls */}
          <div className="flex items-center gap-2 pt-1">
            <button
              type="button"
              onClick={handleAddElseIf}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-sky-500/15 hover:bg-sky-500/25 border border-sky-500/30 text-sky-300 text-xs font-semibold transition-colors"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Add ELSE IF</span>
            </button>

            {node.elseNodes === undefined && (
              <button
                type="button"
                onClick={handleEnableElse}
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-amber-500/15 hover:bg-amber-500/25 border border-amber-500/30 text-amber-300 text-xs font-semibold transition-colors"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Add ELSE</span>
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

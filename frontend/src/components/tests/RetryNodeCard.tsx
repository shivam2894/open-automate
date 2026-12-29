import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  RotateCcw,
  Trash2,
} from 'lucide-react';
import {
  ActionNode,
  FlowComponent,
  RetryNode,
  TestCaseValidationResult,
  TestNode,
} from '../../types';
import { listTargetContainers } from '../../utils/testNodeTree';
import type { ActionNodeRenderMeta } from './TestNodeTreeEditor';
import { TestNodeTreeEditor } from './TestNodeTreeEditor';

interface RetryNodeCardProps {
  node: RetryNode;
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

export const RetryNodeCard: React.FC<RetryNodeCardProps> = ({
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
  const policy = node.policy || { maxAttempts: 2, backoffMs: 500, exponentialBackoff: false };
  const issues =
    validationResult?.issues?.filter(
      (i) =>
        i.authoredNodeId === node.id ||
        (i.nodePath && i.nodePath.startsWith(`${nodePath}.`) && !i.nodePath.includes('.nodes['))
    ) || [];
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  const updatePolicy = (patch: Partial<NonNullable<RetryNode['policy']>>) => {
    onUpdateNode(node.id, (curr) => {
      const r = curr as RetryNode;
      return {
        ...r,
        policy: { ...(r.policy || { maxAttempts: 2, backoffMs: 500 }), ...patch },
      };
    });
  };

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`retry-node-${node.id}`}
      className={`rounded-xl border transition-all duration-300 ${
        isFocused
          ? 'bg-orange-950/35 border-orange-400 ring-2 ring-orange-500/40'
          : errors.length > 0
          ? 'bg-red-950/20 border-red-500/80 shadow-[0_0_15px_rgba(239,68,68,0.15)]'
          : 'bg-card/85 border-orange-500/40 hover:border-orange-400/70'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-border bg-orange-950/25 rounded-t-xl">
        <div className="flex items-center gap-2.5 flex-wrap">
          <button
            type="button"
            onClick={() => onToggleCollapse(node.id)}
            aria-label={isCollapsed ? `Expand ${node.name || node.id}` : `Collapse ${node.name || node.id}`}
            className="p-1 rounded-md text-orange-300 hover:text-white hover:bg-orange-500/20"
          >
            {isCollapsed ? <ChevronRight className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </button>
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-orange-500/20 text-orange-300 border border-orange-500/30">
            <RotateCcw className="w-3 h-3" />
            RETRY
          </span>
          <input
            type="text"
            aria-label="Retry Block Name"
            value={node.name || ''}
            onChange={(e) => onUpdateNode(node.id, (curr) => ({ ...curr, name: e.target.value }))}
            placeholder="Retry block name..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-orange-400 font-medium w-48"
          />
          {errors.length > 0 && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-red-500/20 text-red-300 border border-red-500/30">
              <AlertCircle className="w-3 h-3 text-red-400" />
              <span>{errors.length} {errors.length === 1 ? 'Error' : 'Errors'}</span>
            </span>
          )}
        </div>

        <div className="flex items-center gap-1.5">
          {moveOptions.length > 1 && (
            <select
              aria-label={`Move retry ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-orange-400 max-w-[170px]"
            >
              {moveOptions.map((opt) => {
                const val = `${opt.parentCondId ?? '__ROOT__'}::${opt.branchKey ?? '__ROOT__'}`;
                return (
                  <option key={val} value={val} disabled={!opt.allowed}>
                    {opt.allowed ? `Move: ${opt.label}` : `Disabled: ${opt.label}`}
                  </option>
                );
              })}
            </select>
          )}
          <button
            type="button"
            onClick={() => onReorderNode(parentCondId, branchKey, siblingIndex, 'up')}
            disabled={siblingIndex === 0}
            className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-20"
            title="Move up"
          >
            <ChevronUp className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onReorderNode(parentCondId, branchKey, siblingIndex, 'down')}
            disabled={siblingIndex === siblingCount - 1}
            className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-20"
            title="Move down"
          >
            <ChevronDown className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onDeleteNode(node.id)}
            className="p-1 rounded text-muted-foreground hover:text-red-400 hover:bg-red-500/10 ml-1"
            title="Delete retry block"
            aria-label={`Delete retry ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {!isCollapsed && (
        <div className="p-4 space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
            <div>
              <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                Max Attempts
              </label>
              <input
                type="number"
                aria-label="Retry Max Attempts"
                value={policy.maxAttempts ?? 2}
                onChange={(e) => updatePolicy({ maxAttempts: Number(e.target.value) })}
                min={1}
                max={10}
                className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-orange-400"
              />
            </div>
            <div>
              <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                Backoff (ms)
              </label>
              <input
                type="number"
                aria-label="Retry Backoff (ms)"
                value={policy.backoffMs ?? 500}
                onChange={(e) => updatePolicy({ backoffMs: Number(e.target.value) })}
                min={0}
                max={30000}
                className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-orange-400"
              />
            </div>
            <div>
              <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                Retry Reasons (optional)
              </label>
              <input
                type="text"
                aria-label="Retry On Reasons"
                value={(policy.retryOnReasons || []).join(', ')}
                onChange={(e) =>
                  updatePolicy({
                    retryOnReasons: e.target.value
                      .split(',')
                      .map((s) => s.trim())
                      .filter(Boolean),
                  })
                }
                placeholder="e.g. ELEMENT_NOT_FOUND"
                className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-orange-400"
              />
            </div>
            <div className="flex items-end pb-1.5">
              <label className="inline-flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                <input
                  type="checkbox"
                  aria-label="Exponential Backoff"
                  checked={Boolean(policy.exponentialBackoff)}
                  onChange={(e) => updatePolicy({ exponentialBackoff: e.target.checked })}
                  className="rounded border-border bg-card text-orange-500"
                />
                <span>Exponential Backoff</span>
              </label>
            </div>
          </div>

          {issues.length > 0 && (
            <div className="space-y-1">
              {issues.map((issue, idx) => (
                <div
                  key={idx}
                  className="flex items-center gap-1.5 text-xs text-red-200 bg-red-950/40 border border-red-500/30 rounded-lg px-2.5 py-1"
                >
                  <AlertCircle className="w-3.5 h-3.5 text-red-400 shrink-0" />
                  <span>{issue.message}</span>
                </div>
              ))}
            </div>
          )}

          <div className="pl-3 border-l-2 border-orange-500/30">
            <TestNodeTreeEditor
              nodes={node.nodes || []}
              allNodes={allNodes}
              parentCondId={node.id}
              branchKey="retry_body"
              depth={depth + 1}
              containerPath={`${nodePath}.nodes`}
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
    </div>
  );
};

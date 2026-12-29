import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  ShieldAlert,
  Trash2,
} from 'lucide-react';
import {
  ActionNode,
  FlowComponent,
  TestCaseValidationResult,
  TestNode,
  TryCatchNode,
} from '../../types';
import { listTargetContainers } from '../../utils/testNodeTree';
import type { ActionNodeRenderMeta } from './TestNodeTreeEditor';
import { TestNodeTreeEditor } from './TestNodeTreeEditor';

interface TryCatchNodeCardProps {
  node: TryCatchNode;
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

export const TryCatchNodeCard: React.FC<TryCatchNodeCardProps> = ({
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
  const issues =
    validationResult?.issues?.filter(
      (i) =>
        i.authoredNodeId === node.id ||
        (i.nodePath &&
          (i.nodePath === `${nodePath}.tryNodes` ||
            i.nodePath === `${nodePath}.errorVariableName`))
    ) || [];
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`try-catch-node-${node.id}`}
      className={`rounded-xl border transition-all duration-300 ${
        isFocused
          ? 'bg-rose-950/35 border-rose-400 ring-2 ring-rose-500/40'
          : errors.length > 0
          ? 'bg-red-950/20 border-red-500/80 shadow-[0_0_15px_rgba(239,68,68,0.15)]'
          : 'bg-card/85 border-rose-500/40 hover:border-rose-400/70'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-border bg-rose-950/20 rounded-t-xl">
        <div className="flex items-center gap-2.5 flex-wrap">
          <button
            type="button"
            onClick={() => onToggleCollapse(node.id)}
            aria-label={isCollapsed ? `Expand ${node.name || node.id}` : `Collapse ${node.name || node.id}`}
            className="p-1 rounded-md text-rose-300 hover:text-white hover:bg-rose-500/20"
          >
            {isCollapsed ? <ChevronRight className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </button>
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-rose-500/20 text-rose-300 border border-rose-500/30">
            <ShieldAlert className="w-3 h-3" />
            TRY / CATCH / FINALLY
          </span>
          <input
            type="text"
            aria-label="TryCatch Block Name"
            value={node.name || ''}
            onChange={(e) => onUpdateNode(node.id, (curr) => ({ ...curr, name: e.target.value }))}
            placeholder="Recovery block name..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-rose-400 font-medium w-48"
          />
          <input
            type="text"
            aria-label="Error Variable Name"
            value={node.errorVariableName ?? '_error'}
            onChange={(e) =>
              onUpdateNode(node.id, (curr) => ({
                ...(curr as TryCatchNode),
                errorVariableName: e.target.value,
              }))
            }
            placeholder="_error"
            title="Variable name exposed in CATCH block"
            className="px-2 py-1 bg-card/85 border border-border rounded-md text-xs font-mono text-amber-300 placeholder:text-muted-foreground focus:outline-none focus:border-rose-400 w-28"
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
              aria-label={`Move try-catch ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-rose-400 max-w-[170px]"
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
            title="Delete recovery block"
            aria-label={`Delete try-catch ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {!isCollapsed && (
        <div className="p-4 space-y-4">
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

          {/* TRY Block */}
          <div data-testid={`try-block-${node.id}`} className="rounded-lg border border-emerald-500/30 bg-surface/60 p-3 space-y-2">
            <span className="inline-block px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-emerald-500/20 text-emerald-300 border border-emerald-500/30">
              TRY
            </span>
            <div className="pl-3 border-l-2 border-emerald-500/30">
              <TestNodeTreeEditor
                nodes={node.tryNodes || []}
                allNodes={allNodes}
                parentCondId={node.id}
                branchKey="try"
                depth={depth + 1}
                containerPath={`${nodePath}.tryNodes`}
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

          {/* CATCH Block */}
          <div data-testid={`catch-block-${node.id}`} className="rounded-lg border border-rose-500/30 bg-surface/60 p-3 space-y-2">
            <div className="flex items-center gap-2">
              <span className="inline-block px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-rose-500/20 text-rose-300 border border-rose-500/30">
                CATCH
              </span>
              <span className="text-[11px] font-mono text-muted-foreground">
                Exposes ${`{${node.errorVariableName || '_error'}}`}
              </span>
            </div>
            <div className="pl-3 border-l-2 border-rose-500/30">
              <TestNodeTreeEditor
                nodes={node.catchNodes || []}
                allNodes={allNodes}
                parentCondId={node.id}
                branchKey="catch"
                depth={depth + 1}
                containerPath={`${nodePath}.catchNodes`}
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

          {/* FINALLY Block */}
          <div data-testid={`finally-block-${node.id}`} className="rounded-lg border border-sky-500/30 bg-surface/60 p-3 space-y-2">
            <span className="inline-block px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-sky-500/20 text-sky-300 border border-sky-500/30">
              FINALLY
            </span>
            <div className="pl-3 border-l-2 border-sky-500/30">
              <TestNodeTreeEditor
                nodes={node.finallyNodes || []}
                allNodes={allNodes}
                parentCondId={node.id}
                branchKey="finally"
                depth={depth + 1}
                containerPath={`${nodePath}.finallyNodes`}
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
        </div>
      )}
    </div>
  );
};

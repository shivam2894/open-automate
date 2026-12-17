import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Repeat,
  Trash2,
} from 'lucide-react';
import {
  ActionNode,
  FlowComponent,
  LoopNode,
  TestCaseValidationResult,
  TestNode,
} from '../../types';
import { listTargetContainers } from '../../utils/testNodeTree';
import { ConditionClauseBuilder } from './ConditionClauseBuilder';
import type { ActionNodeRenderMeta } from './TestNodeTreeEditor';
import { TestNodeTreeEditor } from './TestNodeTreeEditor';

interface LoopNodeCardProps {
  node: LoopNode;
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

export const LoopNodeCard: React.FC<LoopNodeCardProps> = ({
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
  const issues = allIssues.filter(
    (i) => i.authoredNodeId === node.id || (i.nodePath && i.nodePath.startsWith(nodePath) && !i.nodePath.includes('.bodyNodes['))
  );
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  const updateLoop = (patch: Partial<LoopNode>) => {
    onUpdateNode(node.id, (curr) => ({
      ...(curr as LoopNode),
      ...patch,
    }));
  };

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`loop-node-${node.id}`}
      className={`rounded-xl border transition-all ${
        isFocused
          ? 'border-lime-400 ring-2 ring-lime-500/30 bg-surface-raised/80'
          : errors.length > 0
          ? 'border-red-500/60 bg-surface-raised/80'
          : 'border-lime-500/40 bg-surface-raised/80'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 border-b border-border bg-lime-950/20 rounded-t-xl">
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => onToggleCollapse(node.id)}
            aria-label={isCollapsed ? `Expand ${node.name || node.id}` : `Collapse ${node.name || node.id}`}
            className="p-1 rounded-md text-lime-300 hover:text-foreground hover:bg-lime-500/20"
          >
            {isCollapsed ? <ChevronRight className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </button>
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-lime-500/20 text-lime-300 border border-lime-500/30">
            <Repeat className="w-3 h-3" />
            LOOP ({node.loopType || 'WHILE'})
          </span>
          <input
            type="text"
            aria-label="Loop Block Name"
            value={node.name || ''}
            onChange={(e) => updateLoop({ name: e.target.value })}
            placeholder="Loop block name..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-lime-400 font-medium w-44"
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
              aria-label={`Move loop ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-lime-400 max-w-[170px]"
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
            title="Delete loop block"
            aria-label={`Delete loop ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {!isCollapsed && (
        <div className="p-4 space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                Loop Type
              </label>
              <select
                aria-label="Loop Type"
                value={node.loopType || 'WHILE'}
                onChange={(e) =>
                  updateLoop({
                    loopType: e.target.value as LoopNode['loopType'],
                  })
                }
                className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-lime-400"
              >
                <option value="WHILE">WHILE (Pre-condition)</option>
                <option value="REPEAT_UNTIL">REPEAT_UNTIL (Post-condition)</option>
                <option value="FOR_EACH">FOR_EACH (Collection)</option>
                <option value="FOR_COUNT">FOR_COUNT (Fixed Count)</option>
              </select>
            </div>
            <div>
              <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                Max Iterations (1..1000)
              </label>
              <input
                type="number"
                aria-label="Loop Max Iterations"
                value={node.maxIterations ?? 100}
                onChange={(e) => updateLoop({ maxIterations: Number(e.target.value) })}
                min={1}
                max={1000}
                className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-lime-400"
              />
            </div>
            {node.loopType === 'FOR_COUNT' && (
              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                  Iteration Count
                </label>
                <input
                  type="number"
                  aria-label="Loop Count"
                  value={node.count ?? 1}
                  onChange={(e) => updateLoop({ count: Number(e.target.value) })}
                  min={0}
                  max={1000}
                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-lime-400"
                />
              </div>
            )}
          </div>

          {node.loopType === 'FOR_EACH' && (
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                  Collection Variable
                </label>
                <input
                  type="text"
                  aria-label="Loop Collection Variable"
                  value={node.collectionVariable || ''}
                  onChange={(e) => updateLoop({ collectionVariable: e.target.value })}
                  placeholder="e.g. rows or ${items}"
                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-lime-400"
                />
              </div>
              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                  Item Variable
                </label>
                <input
                  type="text"
                  aria-label="Loop Item Variable"
                  value={node.itemVariable || ''}
                  onChange={(e) => updateLoop({ itemVariable: e.target.value })}
                  placeholder="e.g. item"
                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-lime-400"
                />
              </div>
              <div>
                <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                  Index Variable (Optional)
                </label>
                <input
                  type="text"
                  aria-label="Loop Index Variable"
                  value={node.indexVariable || ''}
                  onChange={(e) => updateLoop({ indexVariable: e.target.value })}
                  placeholder="e.g. idx"
                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-lime-400"
                />
              </div>
            </div>
          )}

          {(node.loopType === 'WHILE' || node.loopType === 'REPEAT_UNTIL' || !node.loopType) && (
            <div className="rounded-lg border border-border bg-surface/60 p-3">
              <div className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-2">
                {node.loopType === 'REPEAT_UNTIL' ? 'Exit Condition (Repeat Until TRUE)' : 'Continue Condition (While TRUE)'}
              </div>
              <ConditionClauseBuilder
                condition={node.condition}
                availableObjects={availableObjects}
                issues={issues}
                onChange={(nextCondition) => updateLoop({ condition: nextCondition })}
              />
            </div>
          )}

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

          <div className="pl-3 border-l-2 border-lime-500/30">
            <TestNodeTreeEditor
              nodes={node.bodyNodes || []}
              allNodes={allNodes}
              parentCondId={node.id}
              branchKey="loop_body"
              depth={depth + 1}
              containerPath={`${nodePath}.bodyNodes`}
              availableObjects={availableObjects}
              availableComponents={availableComponents}
              validationResult={validationResult}
              collapsedNodeIds={collapsedNodeIds}
              focusedNodeId={focusedNodeId}
              nodeRefs={nodeRefs}
              insideLoop={true}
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

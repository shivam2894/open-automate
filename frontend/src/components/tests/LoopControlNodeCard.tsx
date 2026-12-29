import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronUp,
  CornerDownRight,
  OctagonX,
  Trash2,
} from 'lucide-react';
import {
  LoopControlNode,
  TestCaseValidationResult,
  TestNode,
} from '../../types';
import { listTargetContainers } from '../../utils/testNodeTree';

interface LoopControlNodeCardProps {
  node: LoopControlNode;
  allNodes: TestNode[];
  parentCondId: string | null;
  branchKey: string | null;
  siblingIndex: number;
  siblingCount: number;
  nodePath: string;
  validationResult: TestCaseValidationResult | null;
  focusedNodeId: string | null;
  nodeRefs: React.MutableRefObject<Record<string, HTMLDivElement | null>>;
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
}

export const LoopControlNodeCard: React.FC<LoopControlNodeCardProps> = ({
  node,
  allNodes,
  parentCondId,
  branchKey,
  siblingIndex,
  siblingCount,
  nodePath,
  validationResult,
  focusedNodeId,
  nodeRefs,
  onUpdateNode,
  onDeleteNode,
  onReorderNode,
  onMoveNode,
}) => {
  const isFocused = focusedNodeId === node.id;
  const isBreak = node.controlType === 'BREAK';
  const allIssues = validationResult?.issues || [];
  const issues = allIssues.filter(
    (i) => i.authoredNodeId === node.id || (i.nodePath && i.nodePath.startsWith(nodePath))
  );
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`loop-control-node-${node.id}`}
      className={`rounded-xl border transition-all p-3 ${
        isFocused
          ? 'border-fuchsia-400 ring-2 ring-fuchsia-500/30 bg-surface-raised/80'
          : errors.length > 0
          ? 'border-red-500/60 bg-surface-raised/80'
          : 'border-fuchsia-500/40 bg-surface-raised/80'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-fuchsia-500/20 text-fuchsia-300 border border-fuchsia-500/30">
            {isBreak ? <OctagonX className="w-3 h-3" /> : <CornerDownRight className="w-3 h-3" />}
            {node.controlType || 'BREAK'}
          </span>
          <select
            aria-label="Loop Control Type"
            value={node.controlType || 'BREAK'}
            onChange={(e) =>
              onUpdateNode(node.id, (curr) => ({
                ...(curr as LoopControlNode),
                controlType: e.target.value as 'BREAK' | 'CONTINUE',
              }))
            }
            className="px-2 py-1 bg-card border border-border rounded-md text-xs text-foreground focus:outline-none focus:border-fuchsia-400"
          >
            <option value="BREAK">BREAK (Exit nearest loop)</option>
            <option value="CONTINUE">CONTINUE (Next iteration)</option>
          </select>
          <input
            type="text"
            aria-label="Loop Control Name"
            value={node.name || ''}
            onChange={(e) => onUpdateNode(node.id, (curr) => ({ ...curr, name: e.target.value }))}
            placeholder="Optional label..."
            className="px-2 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-fuchsia-400 w-40"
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
              aria-label={`Move loop control ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-fuchsia-400 max-w-[170px]"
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
            title="Delete loop control"
            aria-label={`Delete loop control ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {issues.length > 0 && (
        <div className="mt-2 space-y-1">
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
    </div>
  );
};

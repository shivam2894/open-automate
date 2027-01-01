import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronUp,
  Clock,
  Trash2,
} from 'lucide-react';
import {
  TestCaseValidationResult,
  TestNode,
  WaitNode,
} from '../../types';
import { listTargetContainers } from '../../utils/testNodeTree';
import { ConditionClauseBuilder } from './ConditionClauseBuilder';

interface WaitNodeCardProps {
  node: WaitNode;
  allNodes: TestNode[];
  parentCondId: string | null;
  branchKey: string | null;
  siblingIndex: number;
  siblingCount: number;
  nodePath: string;
  availableObjects: Array<{ id: string; name: string }>;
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

export const WaitNodeCard: React.FC<WaitNodeCardProps> = ({
  node,
  allNodes,
  parentCondId,
  branchKey,
  siblingIndex,
  siblingCount,
  nodePath,
  availableObjects,
  validationResult,
  focusedNodeId,
  nodeRefs,
  onUpdateNode,
  onDeleteNode,
  onReorderNode,
  onMoveNode,
}) => {
  const isFocused = focusedNodeId === node.id;
  const issues =
    validationResult?.issues?.filter(
      (i) =>
        i.authoredNodeId === node.id ||
        (i.nodePath && (i.nodePath === nodePath || i.nodePath.startsWith(`${nodePath}.`)))
    ) || [];
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  const updateWait = (patch: Partial<WaitNode>) => {
    onUpdateNode(node.id, (curr) => ({ ...curr, ...patch } as WaitNode));
  };

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`wait-node-${node.id}`}
      className={`p-4 rounded-xl border transition-all duration-300 ${
        isFocused
          ? 'bg-cyan-950/40 border-cyan-400 ring-2 ring-cyan-500/30'
          : errors.length > 0
          ? 'bg-red-950/20 border-red-500/80 shadow-[0_0_15px_rgba(239,68,68,0.15)]'
          : 'bg-surface-raised/80 border-cyan-500/40 hover:border-cyan-400/70'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-border">
        <div className="flex items-center gap-2.5 flex-wrap">
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-cyan-500/20 text-cyan-300 border border-cyan-500/30">
            <Clock className="w-3 h-3" />
            WAIT_UNTIL
          </span>
          <input
            type="text"
            aria-label="Wait Step Name"
            value={node.name || ''}
            onChange={(e) => updateWait({ name: e.target.value })}
            placeholder="Wait step name..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-cyan-400 font-medium w-48"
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
              aria-label={`Move wait ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-cyan-400 max-w-[170px]"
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
            title="Delete wait step"
            aria-label={`Delete wait ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      <div className="mt-3 space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
              Timeout (ms)
            </label>
            <input
              type="number"
              aria-label="Wait Timeout (ms)"
              value={node.timeoutMs ?? 10000}
              onChange={(e) => updateWait({ timeoutMs: Number(e.target.value) })}
              min={1}
              max={3600000}
              className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-cyan-400"
            />
          </div>
          <div>
            <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
              Poll Interval (ms)
            </label>
            <input
              type="number"
              aria-label="Wait Poll Interval (ms)"
              value={node.pollIntervalMs ?? 250}
              onChange={(e) => updateWait({ pollIntervalMs: Number(e.target.value) })}
              min={50}
              max={5000}
              className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-cyan-400"
            />
          </div>
        </div>

        <ConditionClauseBuilder
          condition={node.condition}
          availableObjects={availableObjects}
          onChange={(nextCondition) => updateWait({ condition: nextCondition })}
        />
      </div>

      {issues.length > 0 && (
        <div className="mt-3 pt-2 border-t border-border space-y-1">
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

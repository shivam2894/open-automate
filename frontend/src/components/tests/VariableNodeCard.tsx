import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronUp,
  Lock,
  Trash2,
  Variable,
} from 'lucide-react';
import {
  TestCaseValidationResult,
  TestNode,
  VariableNode,
  VariableOperation,
} from '../../types';
import { listTargetContainers, VARIABLE_OPERATIONS } from '../../utils/testNodeTree';

interface VariableNodeCardProps {
  node: VariableNode;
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

function normalizeOp(op?: string): VariableOperation {
  switch (op) {
    case 'SET':
    case 'SET_VARIABLE':
      return 'SET_VARIABLE';
    case 'EXTRACT_TEXT':
    case 'CAPTURE_TEXT':
      return 'CAPTURE_TEXT';
    case 'EXTRACT_ATTRIBUTE':
    case 'CAPTURE_ATTRIBUTE':
      return 'CAPTURE_ATTRIBUTE';
    case 'EXTRACT_VALUE':
    case 'CAPTURE_VALUE':
      return 'CAPTURE_VALUE';
    case 'EXTRACT_COUNT':
    case 'COUNT_ELEMENTS':
      return 'COUNT_ELEMENTS';
    default:
      return 'SET_VARIABLE';
  }
}

export const VariableNodeCard: React.FC<VariableNodeCardProps> = ({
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
  const op = normalizeOp(node.operation);
  const opDef = VARIABLE_OPERATIONS.find((o) => o.value === op) || VARIABLE_OPERATIONS[0];
  const issues =
    validationResult?.issues?.filter(
      (i) =>
        i.authoredNodeId === node.id ||
        (i.nodePath && (i.nodePath === nodePath || i.nodePath.startsWith(`${nodePath}.`)))
    ) || [];
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  const updateVar = (patch: Partial<VariableNode>) => {
    onUpdateNode(node.id, (curr) => ({ ...curr, ...patch } as VariableNode));
  };

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`variable-node-${node.id}`}
      className={`p-4 rounded-xl border transition-all duration-300 ${
        isFocused
          ? 'bg-teal-950/40 border-teal-400 ring-2 ring-teal-500/30'
          : errors.length > 0
          ? 'bg-red-950/20 border-red-500/80 shadow-[0_0_15px_rgba(239,68,68,0.15)]'
          : 'bg-surface-raised/80 border-teal-500/40 hover:border-teal-400/70'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-border">
        <div className="flex items-center gap-2.5 flex-wrap">
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-teal-500/20 text-teal-300 border border-teal-500/30">
            <Variable className="w-3 h-3" />
            VARIABLE
          </span>
          <input
            type="text"
            aria-label="Variable Step Name"
            value={node.name || ''}
            onChange={(e) => updateVar({ name: e.target.value })}
            placeholder="Variable step name..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-400 font-medium w-48"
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
              aria-label={`Move variable ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-teal-400 max-w-[170px]"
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
            title="Delete variable step"
            aria-label={`Delete variable ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      <div className="mt-3 grid grid-cols-1 md:grid-cols-4 gap-3">
        <div>
          <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
            Operation
          </label>
          <select
            aria-label="Variable Operation"
            value={op}
            onChange={(e) => {
              const nextOp = e.target.value as VariableOperation;
              const nextDef = VARIABLE_OPERATIONS.find((o) => o.value === nextOp);
              updateVar({
                operation: nextOp,
                objectId: nextDef?.requiresObject
                  ? node.objectId || availableObjects[0]?.id || ''
                  : undefined,
                attributeName: nextDef?.requiresAttribute ? node.attributeName || '' : undefined,
                value: nextDef?.requiresValue ? node.value ?? '' : undefined,
              });
            }}
            className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-teal-400"
          >
            {VARIABLE_OPERATIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
            Variable Name
          </label>
          <input
            type="text"
            aria-label="Variable Name"
            value={node.variableName || ''}
            onChange={(e) => updateVar({ variableName: e.target.value })}
            placeholder="e.g. orderStatus"
            className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-400"
          />
        </div>

        {opDef.requiresValue && (
          <div>
            <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
              Value
            </label>
            <input
              type="text"
              aria-label="Variable Value"
              value={node.value ?? ''}
              onChange={(e) => updateVar({ value: e.target.value })}
              placeholder="Literal or ${data.col}..."
              className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-400"
            />
          </div>
        )}

        {opDef.requiresObject && (
          <div>
            <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
              Target Object
            </label>
            <select
              aria-label="Variable Target Object"
              value={node.objectId || ''}
              onChange={(e) => updateVar({ objectId: e.target.value })}
              className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-teal-400"
            >
              <option value="">-- Select Object --</option>
              {availableObjects.map((obj) => (
                <option key={obj.id} value={obj.id}>
                  {obj.name}
                </option>
              ))}
            </select>
          </div>
        )}

        {opDef.requiresAttribute && (
          <div>
            <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
              Attribute Name
            </label>
            <input
              type="text"
              aria-label="Variable Attribute Name"
              value={node.attributeName || ''}
              onChange={(e) => updateVar({ attributeName: e.target.value })}
              placeholder="e.g. data-status, href"
              className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-400"
            />
          </div>
        )}

        <div>
          <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
            Scope &amp; Sensitivity
          </label>
          <div className="flex items-center gap-2">
            <select
              aria-label="Variable Scope"
              value={node.scope || 'FLOW'}
              onChange={(e) => updateVar({ scope: e.target.value as VariableNode['scope'] })}
              className="px-2 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-teal-400"
            >
              <option value="FLOW">FLOW</option>
              <option value="LOCAL">LOCAL</option>
              <option value="ITERATION">ITERATION</option>
            </select>

            <label className="inline-flex items-center gap-1 text-[11px] text-foreground/85 cursor-pointer">
              <input
                type="checkbox"
                aria-label="Sensitive Variable"
                checked={Boolean(node.sensitive)}
                onChange={(e) => updateVar({ sensitive: e.target.checked })}
                className="rounded border-border bg-card text-teal-500"
              />
              <Lock className="w-3 h-3 text-amber-400" />
              <span>Mask</span>
            </label>
          </div>
        </div>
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

import React from 'react';
import {
  AlertCircle,
  Boxes,
  ChevronDown,
  ChevronUp,
  Trash2,
} from 'lucide-react';
import {
  CallComponentNode,
  FlowComponent,
  TestCaseValidationResult,
  TestNode,
} from '../../types';
import { listTargetContainers } from '../../utils/testNodeTree';

interface CallComponentNodeCardProps {
  node: CallComponentNode;
  allNodes: TestNode[];
  parentCondId: string | null;
  branchKey: string | null;
  siblingIndex: number;
  siblingCount: number;
  nodePath: string;
  availableComponents: FlowComponent[];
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

export const CallComponentNodeCard: React.FC<CallComponentNodeCardProps> = ({
  node,
  allNodes,
  parentCondId,
  branchKey,
  siblingIndex,
  siblingCount,
  nodePath,
  availableComponents,
  validationResult,
  focusedNodeId,
  nodeRefs,
  onUpdateNode,
  onDeleteNode,
  onReorderNode,
  onMoveNode,
}) => {
  const isFocused = focusedNodeId === node.id;
  const selectedComponent = availableComponents.find((c) => c.id === node.componentId);
  const allIssues = validationResult?.issues || [];
  const issues = allIssues.filter(
    (i) => i.authoredNodeId === node.id || (i.nodePath && i.nodePath.startsWith(nodePath))
  );
  const errors = issues.filter((i) => i.severity === 'ERROR');
  const moveOptions = listTargetContainers(allNodes, node);
  const currentTargetValue = `${parentCondId ?? '__ROOT__'}::${branchKey ?? '__ROOT__'}`;

  const updateCall = (patch: Partial<CallComponentNode>) => {
    onUpdateNode(node.id, (curr) => ({
      ...(curr as CallComponentNode),
      ...patch,
    }));
  };

  const setInputBinding = (paramName: string, val: string) => {
    const next = { ...(node.inputBindings || {}) };
    if (val === '') {
      delete next[paramName];
    } else {
      next[paramName] = val;
    }
    updateCall({ inputBindings: next });
  };

  const setOutputBinding = (outName: string, callerVar: string) => {
    const next = { ...(node.outputBindings || {}) };
    if (callerVar.trim() === '') {
      delete next[outName];
    } else {
      next[outName] = callerVar;
    }
    updateCall({ outputBindings: next });
  };

  return (
    <div
      ref={(el) => {
        nodeRefs.current[node.id] = el;
      }}
      data-testid={`call-component-node-${node.id}`}
      className={`rounded-xl border transition-all p-4 ${
        isFocused
          ? 'border-sky-400 ring-2 ring-sky-500/30 bg-surface-raised/80'
          : errors.length > 0
          ? 'border-red-500/60 bg-surface-raised/80'
          : 'border-sky-500/40 bg-surface-raised/80'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold uppercase tracking-wider bg-sky-500/20 text-sky-300 border border-sky-500/30">
            <Boxes className="w-3 h-3" />
            CALL_COMPONENT
          </span>
          <select
            aria-label="Target Component"
            value={node.componentId || ''}
            onChange={(e) => {
              const comp = availableComponents.find((c) => c.id === e.target.value);
              updateCall({
                componentId: e.target.value,
                componentName: comp?.name || '',
              });
            }}
            className="px-2.5 py-1 bg-card border border-border rounded-md text-xs text-foreground focus:outline-none focus:border-sky-400"
          >
            <option value="">-- Select Component --</option>
            {availableComponents.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name} ({c.id})
              </option>
            ))}
          </select>
          <input
            type="text"
            aria-label="Call Component Label"
            value={node.name || ''}
            onChange={(e) => updateCall({ name: e.target.value })}
            placeholder="Step label..."
            className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-sky-400 w-40"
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
              aria-label={`Move call component ${node.name || node.id} to container`}
              value={currentTargetValue}
              onChange={(e) => {
                const [pId, bKey] = e.target.value.split('::');
                onMoveNode(
                  node.id,
                  pId === '__ROOT__' ? null : pId,
                  bKey === '__ROOT__' ? null : bKey
                );
              }}
              className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-sky-400 max-w-[170px]"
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
            title="Delete component call"
            aria-label={`Delete call component ${node.name || node.id}`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {selectedComponent && (
        <div className="mt-3 space-y-3">
          {selectedComponent.inputParameters.length > 0 && (
            <div className="rounded-lg border border-border bg-surface/60 p-3 space-y-2">
              <div className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground">
                Input Arguments
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {selectedComponent.inputParameters.map((param) => (
                  <div key={param.name}>
                    <label className="block text-[11px] text-foreground/85 mb-1">
                      {param.name}
                      {param.required && <span className="text-red-400 ml-0.5">*</span>}
                      <span className="text-muted-foreground ml-1">({param.type})</span>
                    </label>
                    <input
                      type={param.type === 'SECRET' ? 'password' : 'text'}
                      aria-label={`Input ${param.name}`}
                      value={String(node.inputBindings?.[param.name] ?? '')}
                      onChange={(e) => setInputBinding(param.name, e.target.value)}
                      placeholder={param.defaultValue ? `Default: ${param.defaultValue}` : 'Value or ${var}'}
                      className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-sky-400"
                    />
                  </div>
                ))}
              </div>
            </div>
          )}

          {selectedComponent.outputParameters.length > 0 && (
            <div className="rounded-lg border border-border bg-surface/60 p-3 space-y-2">
              <div className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground">
                Output Mappings (Component Output → Caller Variable)
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {selectedComponent.outputParameters.map((out) => (
                  <div key={out.name}>
                    <label className="block text-[11px] text-foreground/85 mb-1">
                      {out.name} <span className="text-muted-foreground">({out.type})</span>
                    </label>
                    <input
                      type="text"
                      aria-label={`Output ${out.name}`}
                      value={node.outputBindings?.[out.name] ?? ''}
                      onChange={(e) => setOutputBinding(out.name, e.target.value)}
                      placeholder="Target caller variable name"
                      className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs font-mono text-emerald-300 placeholder:text-muted-foreground focus:outline-none focus:border-sky-400"
                    />
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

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

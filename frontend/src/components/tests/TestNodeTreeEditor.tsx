import React from 'react';
import { Clock, CornerDownRight, GitBranch, Layers, OctagonX, Plus, Repeat, RotateCcw, ShieldAlert, Variable } from 'lucide-react';
import {
  ActionNode,
  CallComponentNode,
  ConditionalNode,
  FlowComponent,
  LoopControlNode,
  LoopNode,
  RetryNode,
  TestCaseValidationResult,
  TestNode,
  TryCatchNode,
  VariableNode,
  WaitNode,
} from '../../types';
import { MAX_CONDITIONAL_DEPTH } from '../../utils/testNodeTree';
import { CallComponentNodeCard } from './CallComponentNodeCard';
import { ConditionalBlockCard } from './ConditionalBlockCard';
import { LoopControlNodeCard } from './LoopControlNodeCard';
import { LoopNodeCard } from './LoopNodeCard';
import { RetryNodeCard } from './RetryNodeCard';
import { TryCatchNodeCard } from './TryCatchNodeCard';
import { VariableNodeCard } from './VariableNodeCard';
import { WaitNodeCard } from './WaitNodeCard';

export interface ActionNodeRenderMeta {
  parentCondId: string | null;
  branchKey: string | null;
  siblingIndex: number;
  siblingCount: number;
  depth: number;
  nodePath: string;
}

interface TestNodeTreeEditorProps {
  nodes: TestNode[];
  allNodes: TestNode[];
  parentCondId: string | null;
  branchKey: string | null;
  depth: number;
  containerPath: string;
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

export const TestNodeTreeEditor: React.FC<TestNodeTreeEditorProps> = ({
  nodes,
  allNodes,
  parentCondId,
  branchKey,
  depth,
  containerPath,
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
  const canNestConditional = depth < MAX_CONDITIONAL_DEPTH;

  return (
    <div className="space-y-3">
      {nodes.length === 0 ? (
        <div className="p-4 text-center rounded-xl bg-card/85 border border-border border-dashed text-xs text-muted-foreground">
          No steps in this {parentCondId ? 'branch' : 'test case'} yet.
        </div>
      ) : (
        nodes.map((node, idx) => {
          const nodePath = `${containerPath}[${idx}]`;
          if (node.nodeType === 'CONDITIONAL') {
            return (
              <ConditionalBlockCard
                key={node.id || nodePath}
                node={node as ConditionalNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                depth={depth}
                nodePath={nodePath}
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
            );
          }

          if (node.nodeType === 'ACTION') {
            return (
              <React.Fragment key={node.id || nodePath}>
                {renderActionNode(node as ActionNode, {
                  parentCondId,
                  branchKey,
                  siblingIndex: idx,
                  siblingCount: nodes.length,
                  depth,
                  nodePath,
                })}
              </React.Fragment>
            );
          }

          if (node.nodeType === 'VARIABLE') {
            return (
              <VariableNodeCard
                key={node.id || nodePath}
                node={node as VariableNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                nodePath={nodePath}
                availableObjects={availableObjects}
                validationResult={validationResult}
                focusedNodeId={focusedNodeId}
                nodeRefs={nodeRefs}
                onUpdateNode={onUpdateNode}
                onDeleteNode={onDeleteNode}
                onReorderNode={onReorderNode}
                onMoveNode={onMoveNode}
              />
            );
          }

          if (node.nodeType === 'WAIT') {
            return (
              <WaitNodeCard
                key={node.id || nodePath}
                node={node as WaitNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                nodePath={nodePath}
                availableObjects={availableObjects}
                validationResult={validationResult}
                focusedNodeId={focusedNodeId}
                nodeRefs={nodeRefs}
                onUpdateNode={onUpdateNode}
                onDeleteNode={onDeleteNode}
                onReorderNode={onReorderNode}
                onMoveNode={onMoveNode}
              />
            );
          }

          if (node.nodeType === 'RETRY') {
            return (
              <RetryNodeCard
                key={node.id || nodePath}
                node={node as RetryNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                depth={depth}
                nodePath={nodePath}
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
            );
          }

          if (node.nodeType === 'TRY_CATCH') {
            return (
              <TryCatchNodeCard
                key={node.id || nodePath}
                node={node as TryCatchNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                depth={depth}
                nodePath={nodePath}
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
            );
          }

          if (node.nodeType === 'LOOP') {
            return (
              <LoopNodeCard
                key={node.id || nodePath}
                node={node as LoopNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                depth={depth}
                nodePath={nodePath}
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
                onUpdateNode={onUpdateNode}
                onDeleteNode={onDeleteNode}
                onReorderNode={onReorderNode}
                onMoveNode={onMoveNode}
                renderActionNode={renderActionNode}
              />
            );
          }

          if (node.nodeType === 'LOOP_CONTROL') {
            return (
              <LoopControlNodeCard
                key={node.id || nodePath}
                node={node as LoopControlNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                nodePath={nodePath}
                validationResult={validationResult}
                focusedNodeId={focusedNodeId}
                nodeRefs={nodeRefs}
                onUpdateNode={onUpdateNode}
                onDeleteNode={onDeleteNode}
                onReorderNode={onReorderNode}
                onMoveNode={onMoveNode}
              />
            );
          }

          if (node.nodeType === 'CALL_COMPONENT') {
            return (
              <CallComponentNodeCard
                key={node.id || nodePath}
                node={node as CallComponentNode}
                allNodes={allNodes}
                parentCondId={parentCondId}
                branchKey={branchKey}
                siblingIndex={idx}
                siblingCount={nodes.length}
                nodePath={nodePath}
                availableComponents={availableComponents}
                validationResult={validationResult}
                focusedNodeId={focusedNodeId}
                nodeRefs={nodeRefs}
                onUpdateNode={onUpdateNode}
                onDeleteNode={onDeleteNode}
                onReorderNode={onReorderNode}
                onMoveNode={onMoveNode}
              />
            );
          }

          const fallbackNode = node as TestNode;
          return (
            <div
              key={fallbackNode.id || nodePath}
              className="p-3 rounded-xl border border-amber-500/40 bg-amber-950/20 text-xs text-amber-200"
            >
              Unsupported node type: {fallbackNode.nodeType}
            </div>
          );
        })
      )}

      {parentCondId !== null && (
        <div className="flex items-center gap-2 pt-1">
          <button
            type="button"
            onClick={() => onAddActionNode(parentCondId, branchKey)}
            className="inline-flex items-center gap-1 px-2.5 py-1 bg-brand-600/80 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors"
          >
            <Plus className="w-3.5 h-3.5" />
            <span>Add Step</span>
          </button>
          <button
            type="button"
            onClick={() => onAddConditionalNode(parentCondId, branchKey)}
            disabled={!canNestConditional}
            title={
              canNestConditional
                ? 'Add nested IF/ELSE conditional block'
                : `Maximum conditional nesting depth (${MAX_CONDITIONAL_DEPTH}) reached`
            }
            className="inline-flex items-center gap-1 px-2.5 py-1 bg-indigo-600/80 hover:bg-indigo-500 disabled:opacity-40 disabled:cursor-not-allowed text-white rounded-lg text-xs font-semibold transition-colors"
          >
            <GitBranch className="w-3.5 h-3.5" />
            <span>Add IF Block</span>
          </button>
          {onAddVariableNode && (
            <button
              type="button"
              onClick={() => onAddVariableNode(parentCondId, branchKey)}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-teal-600/80 hover:bg-teal-500 text-white rounded-lg text-xs font-semibold transition-colors"
            >
              <Variable className="w-3.5 h-3.5" />
              <span>Add Variable</span>
            </button>
          )}
          {onAddWaitNode && (
            <button
              type="button"
              onClick={() => onAddWaitNode(parentCondId, branchKey)}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-cyan-600/80 hover:bg-cyan-500 text-white rounded-lg text-xs font-semibold transition-colors"
            >
              <Clock className="w-3.5 h-3.5" />
              <span>Add Wait</span>
            </button>
          )}
          {onAddRetryNode && (
            <button
              type="button"
              onClick={() => onAddRetryNode(parentCondId, branchKey)}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-orange-600/80 hover:bg-orange-500 text-white rounded-lg text-xs font-semibold transition-colors"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Add Retry</span>
            </button>
          )}
          {onAddTryCatchNode && (
            <button
              type="button"
              onClick={() => onAddTryCatchNode(parentCondId, branchKey)}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-violet-600/80 hover:bg-violet-500 text-foreground rounded-lg text-xs font-semibold transition-colors"
            >
              <ShieldAlert className="w-3.5 h-3.5" />
              <span>Add Try/Catch</span>
            </button>
          )}
          {onAddLoopNode && (
            <button
              type="button"
              onClick={() => onAddLoopNode(parentCondId, branchKey)}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-lime-600/80 hover:bg-lime-500 text-foreground rounded-lg text-xs font-semibold transition-colors"
            >
              <Repeat className="w-3.5 h-3.5" />
              <span>Add Loop</span>
            </button>
          )}
          {onAddCallComponentNode && (
            <button
              type="button"
              onClick={() => onAddCallComponentNode(parentCondId, branchKey)}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-sky-600/80 hover:bg-sky-500 text-white rounded-lg text-xs font-semibold transition-colors"
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Call Component</span>
            </button>
          )}
          {insideLoop && onAddLoopControlNode && (
            <>
              <button
                type="button"
                onClick={() => onAddLoopControlNode(parentCondId, branchKey, 'BREAK')}
                className="inline-flex items-center gap-1 px-2.5 py-1 bg-fuchsia-600/80 hover:bg-fuchsia-500 text-foreground rounded-lg text-xs font-semibold transition-colors"
              >
                <OctagonX className="w-3.5 h-3.5" />
                <span>Add Break</span>
              </button>
              <button
                type="button"
                onClick={() => onAddLoopControlNode(parentCondId, branchKey, 'CONTINUE')}
                className="inline-flex items-center gap-1 px-2.5 py-1 bg-pink-600/80 hover:bg-pink-500 text-foreground rounded-lg text-xs font-semibold transition-colors"
              >
                <CornerDownRight className="w-3.5 h-3.5" />
                <span>Add Continue</span>
              </button>
            </>
          )}
        </div>
      )}
    </div>
  );
};

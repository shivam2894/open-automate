import React, { useEffect, useRef, useState } from 'react';
import {
  Boxes,
  Plus,
  Save,
  Trash2,
  Edit2,
  ArrowLeft,
  AlertCircle,
  GitBranch,
  ChevronUp,
  ChevronDown,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  ActionNode,
  ActionType,
  ComponentParameterDefinition,
  FlowComponent,
  TestNode,
} from '../../types';
import { TestNodeTreeEditor, ActionNodeRenderMeta } from './TestNodeTreeEditor';
import {
  createDefaultActionNode,
  createDefaultCallComponentNode,
  createDefaultConditionalNode,
  createDefaultLoopControlNode,
  createDefaultLoopNode,
  createDefaultRetryNode,
  createDefaultTryCatchNode,
  createDefaultVariableNode,
  createDefaultWaitNode,
  deleteNodeById,
  insertNodeInContainer,
  listTargetContainers,
  moveNodeToContainer,
  reorderNodeInContainer,
  updateNodeById,
} from '../../utils/testNodeTree';

const COMPONENT_ACTION_OPTIONS: Array<{ value: ActionType; label: string }> = [
  { value: 'OPEN_URL', label: 'Open URL' },
  { value: 'CLICK', label: 'Click Element' },
  { value: 'DOUBLE_CLICK', label: 'Double Click' },
  { value: 'RIGHT_CLICK', label: 'Right Click' },
  { value: 'HOVER', label: 'Hover Element' },
  { value: 'SET_TEXT', label: 'Set Text' },
  { value: 'CLEAR_TEXT', label: 'Clear Text' },
  { value: 'SELECT_OPTION', label: 'Select Option' },
  { value: 'PRESS_KEY', label: 'Press Key' },
  { value: 'CHECK', label: 'Check Checkbox' },
  { value: 'UNCHECK', label: 'Uncheck Checkbox' },
  { value: 'SCROLL_PAGE', label: 'Scroll Page' },
  { value: 'WAIT_FOR_ELEMENT_VISIBLE', label: 'Wait For Visible' },
  { value: 'WAIT_FOR_ELEMENT_HIDDEN', label: 'Wait For Hidden' },
  { value: 'VERIFY_TEXT', label: 'Verify Text' },
  { value: 'VERIFY_ELEMENT_VISIBLE', label: 'Verify Visible' },
  { value: 'VERIFY_URL', label: 'Verify URL' },
];

const nextComponentNodeId = (prefix: string) =>
  `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;

interface ComponentLibrarySectionProps {
  projectId: string;
}

export const ComponentLibrarySection: React.FC<ComponentLibrarySectionProps> = ({ projectId }) => {
  const [components, setComponents] = useState<FlowComponent[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [editing, setEditing] = useState<FlowComponent | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [availableObjects, setAvailableObjects] = useState<Array<{ id: string; name: string }>>([]);
  const [collapsedNodeIds, setCollapsedNodeIds] = useState<Record<string, boolean>>({});
  const nodeRefs = useRef<Record<string, HTMLDivElement | null>>({});

  useEffect(() => {
    let mounted = true;
    if (typeof api.listObjects === 'function') {
      api
        .listObjects(projectId)
        .then((objs) => {
          if (mounted && Array.isArray(objs)) {
            setAvailableObjects(objs.map((o) => ({ id: o.id, name: o.name })));
          }
        })
        .catch(() => {
          if (mounted) setAvailableObjects([]);
        });
    }
    return () => {
      mounted = false;
    };
  }, [projectId]);

  const updateEditingNodes = (updater: (prev: TestNode[]) => TestNode[]) => {
    setEditing((prev) => (prev ? { ...prev, nodes: updater(prev.nodes || []) } : prev));
  };

  const handleToggleCollapse = (nodeId: string) => {
    setCollapsedNodeIds((prev) => ({ ...prev, [nodeId]: !prev[nodeId] }));
  };

  const handleAddActionNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultActionNode(nextComponentNodeId('step'));
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddConditionalNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultConditionalNode(
      nextComponentNodeId('cond'),
      availableObjects[0]?.id || ''
    );
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddVariableNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultVariableNode(nextComponentNodeId('var'));
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddWaitNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultWaitNode(
      nextComponentNodeId('wait'),
      availableObjects[0]?.id || ''
    );
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddRetryNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultRetryNode(nextComponentNodeId('retry'));
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddTryCatchNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultTryCatchNode(nextComponentNodeId('try'));
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddLoopNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultLoopNode(
      nextComponentNodeId('loop'),
      availableObjects[0]?.id || ''
    );
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddLoopControlNode = (
    parentCondId: string | null,
    branchKey: string | null,
    controlType: 'BREAK' | 'CONTINUE' = 'BREAK'
  ) => {
    const newNode = createDefaultLoopControlNode(nextComponentNodeId('loopctl'), controlType);
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const handleAddCallComponentNode = (parentCondId: string | null, branchKey: string | null) => {
    const newNode = createDefaultCallComponentNode(nextComponentNodeId('call'));
    const otherComponents = components.filter((c) => c.id !== editing?.id);
    if (otherComponents.length > 0) {
      newNode.componentId = otherComponents[0].id;
    }
    updateEditingNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newNode));
  };

  const loadComponents = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listComponents(projectId);
      setComponents(data);
    } catch (err) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load reusable components. Please try again.', 'ComponentLibrarySection.loadComponents'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    loadComponents();
  }, [projectId]);

  const handleNew = () => {
    setEditing({
      schemaVersion: '2.0',
      id: '',
      name: '',
      description: '',
      inputParameters: [],
      outputParameters: [],
      nodes: [],
    });
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editing || !editing.name.trim()) {
      setErrorMessage('Component name is required');
      return;
    }
    setIsSaving(true);
    setErrorMessage(null);
    try {
      if (editing.id) {
        await api.updateComponent(projectId, editing.id, editing);
      } else {
        await api.createComponent(projectId, editing);
      }
      setEditing(null);
      await loadComponents();
    } catch (err) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to save reusable component. Please check the fields and try again.', 'ComponentLibrarySection.saveComponent'),
      );
    } finally {
      setIsSaving(false);
    }
  };

  const handleDelete = async (componentId: string) => {
    setErrorMessage(null);
    try {
      await api.deleteComponent(projectId, componentId);
      await loadComponents();
    } catch (err) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to delete reusable component. Please try again.', 'ComponentLibrarySection.deleteComponent'),
      );
    }
  };

  const addParam = (kind: 'inputParameters' | 'outputParameters') => {
    if (!editing) return;
    const next: ComponentParameterDefinition = {
      name: '',
      type: 'STRING',
      required: kind === 'inputParameters',
      defaultValue: '',
    };
    setEditing({
      ...editing,
      [kind]: [...(editing[kind] || []), next],
    });
  };

  if (editing) {
    return (
      <form onSubmit={handleSave} className="space-y-4">
        <div className="flex items-center justify-between">
          <button
            type="button"
            onClick={() => setEditing(null)}
            className="inline-flex items-center gap-1.5 text-xs text-foreground/85 hover:text-foreground"
          >
            <ArrowLeft className="w-4 h-4" />
            <span>Back to Components</span>
          </button>
          <button
            type="submit"
            disabled={isSaving}
            className="inline-flex items-center gap-1.5 px-4 py-2 bg-sky-600 hover:bg-sky-500 text-white rounded-lg text-xs font-semibold"
          >
            <Save className="w-3.5 h-3.5" />
            <span>Save Component</span>
          </button>
        </div>

        {errorMessage && (
          <div className="p-3 rounded-lg bg-red-950/50 border border-red-500/40 text-xs text-red-200 flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-red-400" />
            <span>{errorMessage}</span>
          </div>
        )}

        <div className="p-4 rounded-xl bg-surface-raised/80 border border-border space-y-3">
          <div>
            <label className="block text-xs font-semibold text-foreground/85 mb-1">Component Name *</label>
            <input
              type="text"
              aria-label="Component Name"
              value={editing.name}
              onChange={(e) => setEditing({ ...editing, name: e.target.value })}
              placeholder="e.g. Login Component"
              className="w-full px-3 py-2 bg-card border border-border rounded-lg text-xs text-foreground"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-foreground/85 mb-1">Description</label>
            <input
              type="text"
              aria-label="Component Description"
              value={editing.description || ''}
              onChange={(e) => setEditing({ ...editing, description: e.target.value })}
              className="w-full px-3 py-2 bg-card border border-border rounded-lg text-xs text-foreground"
            />
          </div>
        </div>

        <div className="p-4 rounded-xl bg-surface-raised/80 border border-border space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground">Input Parameters</span>
            <button
              type="button"
              onClick={() => addParam('inputParameters')}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-surface-raised hover:bg-slate-600 rounded text-xs text-foreground"
            >
              <Plus className="w-3 h-3" />
              <span>Add Input</span>
            </button>
          </div>
          {editing.inputParameters.map((p, idx) => (
            <div key={idx} className="grid grid-cols-4 gap-2 items-center">
              <input
                type="text"
                placeholder="paramName"
                value={p.name}
                onChange={(e) => {
                  const list = [...editing.inputParameters];
                  list[idx] = { ...p, name: e.target.value };
                  setEditing({ ...editing, inputParameters: list });
                }}
                className="px-2 py-1 bg-card border border-border rounded text-xs text-foreground"
              />
              <select
                value={p.type}
                onChange={(e) => {
                  const list = [...editing.inputParameters];
                  list[idx] = { ...p, type: e.target.value as ComponentParameterDefinition['type'] };
                  setEditing({ ...editing, inputParameters: list });
                }}
                className="px-2 py-1 bg-card border border-border rounded text-xs text-foreground"
              >
                <option value="STRING">STRING</option>
                <option value="NUMBER">NUMBER</option>
                <option value="BOOLEAN">BOOLEAN</option>
                <option value="JSON">JSON</option>
                <option value="SECRET">SECRET</option>
              </select>
              <label className="inline-flex items-center gap-1 text-xs text-foreground/85">
                <input
                  type="checkbox"
                  checked={p.required}
                  onChange={(e) => {
                    const list = [...editing.inputParameters];
                    list[idx] = { ...p, required: e.target.checked };
                    setEditing({ ...editing, inputParameters: list });
                  }}
                />
                Required
              </label>
              <input
                type="text"
                placeholder="Default value"
                value={p.defaultValue || ''}
                onChange={(e) => {
                  const list = [...editing.inputParameters];
                  list[idx] = { ...p, defaultValue: e.target.value };
                  setEditing({ ...editing, inputParameters: list });
                }}
                className="px-2 py-1 bg-card border border-border rounded text-xs text-foreground"
              />
            </div>
          ))}
        </div>

        <div className="p-4 rounded-xl bg-surface-raised/80 border border-border space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-foreground">Output Parameters</span>
            <button
              type="button"
              onClick={() => addParam('outputParameters')}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-surface-raised hover:bg-slate-600 rounded text-xs text-foreground"
            >
              <Plus className="w-3 h-3" />
              <span>Add Output</span>
            </button>
          </div>
          {editing.outputParameters.map((p, idx) => (
            <div key={idx} className="grid grid-cols-3 gap-2 items-center">
              <input
                type="text"
                placeholder="outputName"
                value={p.name}
                onChange={(e) => {
                  const list = [...editing.outputParameters];
                  list[idx] = { ...p, name: e.target.value };
                  setEditing({ ...editing, outputParameters: list });
                }}
                className="px-2 py-1 bg-card border border-border rounded text-xs text-foreground"
              />
              <select
                value={p.type}
                onChange={(e) => {
                  const list = [...editing.outputParameters];
                  list[idx] = { ...p, type: e.target.value as ComponentParameterDefinition['type'] };
                  setEditing({ ...editing, outputParameters: list });
                }}
                className="px-2 py-1 bg-card border border-border rounded text-xs text-foreground"
              >
                <option value="STRING">STRING</option>
                <option value="NUMBER">NUMBER</option>
                <option value="BOOLEAN">BOOLEAN</option>
                <option value="JSON">JSON</option>
              </select>
              <input
                type="text"
                placeholder="Default value"
                value={p.defaultValue || ''}
                onChange={(e) => {
                  const list = [...editing.outputParameters];
                  list[idx] = { ...p, defaultValue: e.target.value };
                  setEditing({ ...editing, outputParameters: list });
                }}
                className="px-2 py-1 bg-card border border-border rounded text-xs text-foreground"
              />
            </div>
          ))}
        </div>

        <div className="p-4 rounded-xl bg-surface-raised/80 border border-border space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <span className="text-xs font-semibold text-foreground">Component Steps</span>
              <p className="text-[11px] text-muted-foreground">
                Author the reusable steps executed whenever this component is called. Use <code className="font-mono text-sky-300">${'{paramName}'}</code> to reference input parameters.
              </p>
            </div>
            {editing.nodes && editing.nodes.length > 0 && (
              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => handleAddActionNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Step</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddConditionalNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <GitBranch className="w-3.5 h-3.5" />
                  <span>Add IF Block</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddVariableNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-teal-600 hover:bg-teal-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Variable</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddWaitNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-surface-raised hover:bg-slate-600 text-foreground rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Wait</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddRetryNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-orange-600 hover:bg-orange-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Retry</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddTryCatchNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-violet-600 hover:bg-violet-500 text-foreground rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Try/Catch</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddLoopNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-lime-600 hover:bg-lime-500 text-slate-950 rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Loop</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddCallComponentNode(null, null)}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-sky-600 hover:bg-sky-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Call Component</span>
                </button>
              </div>
            )}
          </div>

          {(!editing.nodes || editing.nodes.length === 0) ? (
            <div className="p-5 rounded-xl border border-dashed border-border bg-card/85 text-center space-y-3">
              <p className="text-xs text-muted-foreground">No steps in this component yet. Add your first step or control block:</p>
              <div className="flex items-center justify-center gap-2">
                <button
                  type="button"
                  onClick={() => handleAddActionNode(null, null)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Add Step</span>
                </button>
                <button
                  type="button"
                  onClick={() => handleAddConditionalNode(null, null)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-semibold transition-colors"
                >
                  <GitBranch className="w-3.5 h-3.5" />
                  <span>Add IF Block</span>
                </button>
              </div>
            </div>
          ) : (
            <TestNodeTreeEditor
              nodes={editing.nodes}
              allNodes={editing.nodes}
              parentCondId={null}
              branchKey={null}
              depth={0}
              containerPath="nodes"
              availableObjects={availableObjects}
              availableComponents={components.filter((c) => c.id !== editing.id)}
              validationResult={null}
              collapsedNodeIds={collapsedNodeIds}
              focusedNodeId={null}
              nodeRefs={nodeRefs}
              onToggleCollapse={handleToggleCollapse}
              onAddActionNode={handleAddActionNode}
              onAddConditionalNode={handleAddConditionalNode}
              onAddVariableNode={handleAddVariableNode}
              onAddWaitNode={handleAddWaitNode}
              onAddRetryNode={handleAddRetryNode}
              onAddTryCatchNode={handleAddTryCatchNode}
              onAddLoopNode={handleAddLoopNode}
              onAddLoopControlNode={handleAddLoopControlNode}
              onAddCallComponentNode={handleAddCallComponentNode}
              onUpdateNode={(nodeId, updater) =>
                updateEditingNodes((prev) => updateNodeById(prev, nodeId, updater))
              }
              onDeleteNode={(nodeId) =>
                updateEditingNodes((prev) => deleteNodeById(prev, nodeId))
              }
              onReorderNode={(parentCondId, branchKey, index, direction) =>
                updateEditingNodes((prev) =>
                  reorderNodeInContainer(prev, parentCondId, branchKey, index, direction)
                )
              }
              onMoveNode={(nodeId, targetParentCondId, targetBranchKey) =>
                updateEditingNodes((prev) =>
                  moveNodeToContainer(prev, nodeId, targetParentCondId, targetBranchKey)
                )
              }
              renderActionNode={(step: ActionNode, meta: ActionNodeRenderMeta) => {
                const moveTargets = listTargetContainers(editing.nodes || [], step);
                const currentTargetValue = meta.parentCondId
                  ? `${meta.parentCondId}::${meta.branchKey || ''}`
                  : 'ROOT';
                const params = (step.parameters || {}) as Record<string, unknown>;
                const setParam = (key: string, value: string) =>
                  updateEditingNodes((prev) =>
                    updateNodeById(prev, step.id, (n) =>
                      n.nodeType === 'ACTION'
                        ? { ...n, parameters: { ...(n.parameters || {}), [key]: value } }
                        : n
                    )
                  );
                const needsTargetObject =
                  step.action !== 'OPEN_URL' &&
                  step.action !== 'SCROLL_PAGE' &&
                  step.action !== 'VERIFY_URL';

                return (
                  <div
                    key={step.id}
                    ref={(el) => {
                      nodeRefs.current[step.id] = el;
                    }}
                    className="p-3 rounded-xl bg-card/85 border border-border space-y-2.5"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-2 flex-1 min-w-0">
                        <span className="w-5 h-5 rounded-full bg-surface-raised border border-border text-[10px] font-mono text-foreground/85 flex items-center justify-center shrink-0">
                          {meta.siblingIndex + 1}
                        </span>
                        <input
                          type="text"
                          value={step.name || ''}
                          onChange={(e) =>
                            updateEditingNodes((prev) =>
                              updateNodeById(prev, step.id, (n) => ({ ...n, name: e.target.value }))
                            )
                          }
                          placeholder="Step name"
                          className="flex-1 min-w-0 px-2.5 py-1 bg-surface border border-border rounded text-xs text-foreground"
                        />
                      </div>

                      <div className="flex items-center gap-1 shrink-0">
                        {moveTargets.length > 1 && (
                          <select
                            aria-label="Move step to container"
                            value={currentTargetValue}
                            onChange={(e) => {
                              const val = e.target.value;
                              if (val === 'ROOT') {
                                updateEditingNodes((prev) => moveNodeToContainer(prev, step.id, null, null));
                              } else {
                                const [pid, bkey] = val.split('::');
                                updateEditingNodes((prev) => moveNodeToContainer(prev, step.id, pid, bkey));
                              }
                            }}
                            className="px-2 py-1 bg-surface border border-border rounded text-[11px] text-foreground/85"
                          >
                            {moveTargets.map((t) => (
                              <option
                                key={`${t.parentCondId || 'ROOT'}::${t.branchKey || ''}`}
                                value={t.parentCondId ? `${t.parentCondId}::${t.branchKey || ''}` : 'ROOT'}
                              >
                                Move: {t.label}
                              </option>
                            ))}
                          </select>
                        )}
                        <button
                          type="button"
                          disabled={meta.siblingIndex === 0}
                          onClick={() =>
                            updateEditingNodes((prev) =>
                              reorderNodeInContainer(prev, meta.parentCondId, meta.branchKey, meta.siblingIndex, 'up')
                            )
                          }
                          className="p-1 text-muted-foreground hover:text-foreground disabled:opacity-30"
                          title="Move Up"
                        >
                          <ChevronUp className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          disabled={meta.siblingIndex >= meta.siblingCount - 1}
                          onClick={() =>
                            updateEditingNodes((prev) =>
                              reorderNodeInContainer(prev, meta.parentCondId, meta.branchKey, meta.siblingIndex, 'down')
                            )
                          }
                          className="p-1 text-muted-foreground hover:text-foreground disabled:opacity-30"
                          title="Move Down"
                        >
                          <ChevronDown className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          onClick={() =>
                            updateEditingNodes((prev) => deleteNodeById(prev, step.id))
                          }
                          className="p-1 text-muted-foreground hover:text-red-400"
                          title="Delete Step"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>

                    <div className="grid grid-cols-1 md:grid-cols-3 gap-2">
                      <div>
                        <label className="block text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                          Action
                        </label>
                        <select
                          aria-label="Step Action"
                          value={step.action}
                          onChange={(e) => {
                            const nextAction = e.target.value as ActionType;
                            updateEditingNodes((prev) =>
                              updateNodeById(prev, step.id, (n) =>
                                n.nodeType === 'ACTION' ? { ...n, action: nextAction } : n
                              )
                            );
                          }}
                          className="w-full px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground"
                        >
                          {COMPONENT_ACTION_OPTIONS.map((opt) => (
                            <option key={opt.value} value={opt.value}>
                              {opt.label}
                            </option>
                          ))}
                        </select>
                      </div>

                      {needsTargetObject && (
                        <div>
                          <label className="block text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                            Target Object
                          </label>
                          <select
                            aria-label="Target Object"
                            value={step.objectId || ''}
                            onChange={(e) =>
                              updateEditingNodes((prev) =>
                                updateNodeById(prev, step.id, (n) =>
                                  n.nodeType === 'ACTION' ? { ...n, objectId: e.target.value } : n
                                )
                              )
                            }
                            className="w-full px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground"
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

                      {step.action === 'OPEN_URL' && (
                        <div className="md:col-span-2">
                          <label className="block text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                            URL
                          </label>
                          <input
                            type="text"
                            value={String(params.url ?? '')}
                            onChange={(e) => setParam('url', e.target.value)}
                            placeholder="https://example.com or ${baseUrl}"
                            className="w-full px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground font-mono"
                          />
                        </div>
                      )}

                      {(step.action === 'SET_TEXT' ||
                        step.action === 'VERIFY_TEXT' ||
                        step.action === 'VERIFY_URL') && (
                        <div>
                          <label className="block text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                            {step.action === 'SET_TEXT' ? 'Input Text' : 'Expected Text / URL'}
                          </label>
                          <input
                            type="text"
                            value={String(params.text ?? params.expected ?? '')}
                            onChange={(e) => setParam('text', e.target.value)}
                            placeholder="Value or ${paramName}"
                            className="w-full px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground font-mono"
                          />
                        </div>
                      )}

                      {step.action === 'SELECT_OPTION' && (
                        <div>
                          <label className="block text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                            Option Value / Label
                          </label>
                          <input
                            type="text"
                            value={String(params.value ?? params.label ?? '')}
                            onChange={(e) => setParam('value', e.target.value)}
                            placeholder="Option or ${paramName}"
                            className="w-full px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground font-mono"
                          />
                        </div>
                      )}

                      {step.action === 'PRESS_KEY' && (
                        <div>
                          <label className="block text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                            Key
                          </label>
                          <input
                            type="text"
                            value={String(params.key ?? '')}
                            onChange={(e) => setParam('key', e.target.value)}
                            placeholder="Enter, Tab, Escape..."
                            className="w-full px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground font-mono"
                          />
                        </div>
                      )}
                    </div>
                  </div>
                );
              }}
            />
          )}
        </div>
      </form>
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2">
          <Boxes className="w-5 h-5 text-sky-400" />
          <h3 className="text-base font-bold text-foreground">Reusable Components</h3>
        </div>
        <button
          type="button"
          onClick={handleNew}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-sky-600 hover:bg-sky-500 text-white rounded-lg text-xs font-semibold"
        >
          <Plus className="w-3.5 h-3.5" />
          <span>New Component</span>
        </button>
      </div>

      {errorMessage && (
        <div className="p-3 rounded-lg bg-red-950/50 border border-red-500/40 text-xs text-red-200 flex items-center gap-2">
          <AlertCircle className="w-4 h-4 text-red-400" />
          <span>{errorMessage}</span>
        </div>
      )}

      {isLoading ? (
        <div className="text-xs text-muted-foreground">Loading reusable components...</div>
      ) : components.length === 0 ? (
        <div className="p-6 text-center rounded-xl border border-dashed border-border text-xs text-muted-foreground">
          No reusable components defined yet.
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {components.map((comp) => (
            <div key={comp.id} className="p-4 rounded-xl bg-surface-raised/80 border border-border flex items-start justify-between gap-3">
              <div>
                <div className="text-sm font-semibold text-foreground">{comp.name}</div>
                <div className="text-[11px] font-mono text-muted-foreground">{comp.id}</div>
                <div className="text-xs text-muted-foreground mt-1">
                  {comp.inputParameters.length} input(s) · {comp.outputParameters.length} output(s) · {comp.nodes.length} step(s)
                </div>
              </div>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => setEditing(comp)}
                  className="p-1.5 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                  aria-label={`Edit component ${comp.name}`}
                >
                  <Edit2 className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={() => handleDelete(comp.id)}
                  className="p-1.5 rounded text-muted-foreground hover:text-red-400 hover:bg-red-500/10"
                  aria-label={`Delete component ${comp.name}`}
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

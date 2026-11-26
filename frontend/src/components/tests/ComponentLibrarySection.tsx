import React, { useEffect, useState } from 'react';
import { Boxes, Plus, Save, Trash2, Edit2, ArrowLeft, AlertCircle } from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import { ComponentParameterDefinition, FlowComponent } from '../../types';

interface ComponentLibrarySectionProps {
  projectId: string;
}

export const ComponentLibrarySection: React.FC<ComponentLibrarySectionProps> = ({ projectId }) => {
  const [components, setComponents] = useState<FlowComponent[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [editing, setEditing] = useState<FlowComponent | null>(null);
  const [isSaving, setIsSaving] = useState(false);

  const loadComponents = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listComponents(projectId);
      setComponents(data);
    } catch (err) {
      setErrorMessage(err instanceof ApiClientError || err instanceof Error ? err.message : 'Failed to load components');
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
      setErrorMessage(err instanceof ApiClientError || err instanceof Error ? err.message : 'Failed to save component');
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
      setErrorMessage(err instanceof ApiClientError || err instanceof Error ? err.message : 'Failed to delete component');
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
            className="inline-flex items-center gap-1.5 text-xs text-slate-300 hover:text-white"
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

        <div className="p-4 rounded-xl bg-slate-800/80 border border-slate-700 space-y-3">
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Component Name *</label>
            <input
              type="text"
              aria-label="Component Name"
              value={editing.name}
              onChange={(e) => setEditing({ ...editing, name: e.target.value })}
              placeholder="e.g. Login Component"
              className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-300 mb-1">Description</label>
            <input
              type="text"
              aria-label="Component Description"
              value={editing.description || ''}
              onChange={(e) => setEditing({ ...editing, description: e.target.value })}
              className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white"
            />
          </div>
        </div>

        <div className="p-4 rounded-xl bg-slate-800/80 border border-slate-700 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-slate-200">Input Parameters</span>
            <button
              type="button"
              onClick={() => addParam('inputParameters')}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-slate-700 hover:bg-slate-600 rounded text-xs text-white"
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
                className="px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white"
              />
              <select
                value={p.type}
                onChange={(e) => {
                  const list = [...editing.inputParameters];
                  list[idx] = { ...p, type: e.target.value as ComponentParameterDefinition['type'] };
                  setEditing({ ...editing, inputParameters: list });
                }}
                className="px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white"
              >
                <option value="STRING">STRING</option>
                <option value="NUMBER">NUMBER</option>
                <option value="BOOLEAN">BOOLEAN</option>
                <option value="JSON">JSON</option>
                <option value="SECRET">SECRET</option>
              </select>
              <label className="inline-flex items-center gap-1 text-xs text-slate-300">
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
                className="px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white"
              />
            </div>
          ))}
        </div>

        <div className="p-4 rounded-xl bg-slate-800/80 border border-slate-700 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-slate-200">Output Parameters</span>
            <button
              type="button"
              onClick={() => addParam('outputParameters')}
              className="inline-flex items-center gap-1 px-2.5 py-1 bg-slate-700 hover:bg-slate-600 rounded text-xs text-white"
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
                className="px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white"
              />
              <select
                value={p.type}
                onChange={(e) => {
                  const list = [...editing.outputParameters];
                  list[idx] = { ...p, type: e.target.value as ComponentParameterDefinition['type'] };
                  setEditing({ ...editing, outputParameters: list });
                }}
                className="px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white"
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
                className="px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white"
              />
            </div>
          ))}
        </div>
      </form>
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2">
          <Boxes className="w-5 h-5 text-sky-400" />
          <h3 className="text-base font-bold text-white">Reusable Components</h3>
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
        <div className="text-xs text-slate-400">Loading reusable components...</div>
      ) : components.length === 0 ? (
        <div className="p-6 text-center rounded-xl border border-dashed border-slate-700 text-xs text-slate-400">
          No reusable components defined yet.
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {components.map((comp) => (
            <div key={comp.id} className="p-4 rounded-xl bg-slate-800/80 border border-slate-700 flex items-start justify-between gap-3">
              <div>
                <div className="text-sm font-semibold text-white">{comp.name}</div>
                <div className="text-[11px] font-mono text-slate-400">{comp.id}</div>
                <div className="text-xs text-slate-400 mt-1">
                  {comp.inputParameters.length} input(s) · {comp.outputParameters.length} output(s) · {comp.nodes.length} step(s)
                </div>
              </div>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => setEditing(comp)}
                  className="p-1.5 rounded text-slate-400 hover:text-white hover:bg-slate-700"
                  aria-label={`Edit component ${comp.name}`}
                >
                  <Edit2 className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={() => handleDelete(comp.id)}
                  className="p-1.5 rounded text-slate-400 hover:text-red-400 hover:bg-red-500/10"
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

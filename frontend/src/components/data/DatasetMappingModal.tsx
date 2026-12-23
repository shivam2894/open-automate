import React, { useState, useEffect } from 'react';
import {
  X,
  Plus,
  Trash2,
  Star,
  RefreshCw,
  AlertCircle,
  Link2,
  Sparkles,
  Edit2,
  Save,
} from 'lucide-react';
import { api } from '../../api/client';
import {
  DatasetMetadata,
  DatasetVariableMapping,
  CreateMappingRequest,
} from '../../types';
import { TopCardHighlight } from '../../styles/design-system';

interface DatasetMappingModalProps {
  projectId: string;
  dataset: DatasetMetadata;
  isOpen: boolean;
  onClose: () => void;
}

export const DatasetMappingModal: React.FC<DatasetMappingModalProps> = ({
  projectId,
  dataset,
  isOpen,
  onClose,
}) => {
  const [mappings, setMappings] = useState<DatasetVariableMapping[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  // Editor state for creating / editing a profile
  const [editingProfileId, setEditingProfileId] = useState<string | null>(null);
  const [profileName, setProfileName] = useState<string>('');
  const [profileDescription, setProfileDescription] = useState<string>('');
  const [isDefault, setIsDefault] = useState<boolean>(false);
  const [rules, setRules] = useState<{ variable: string; column: string }[]>([
    { variable: '', column: dataset.columns[0] || '' },
  ]);
  const [isSaving, setIsSaving] = useState<boolean>(false);
  const [isAutoMatching, setIsAutoMatching] = useState<boolean>(false);

  const fetchMappings = async () => {
    setIsLoading(true);
    setError(null);
    try {
      const list = await api.listDatasetMappings(projectId, dataset.id);
      setMappings(list);
    } catch (err: any) {
      setError(err.apiError?.message || err.message || 'Failed to load mapping profiles');
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    if (isOpen) {
      fetchMappings();
      resetForm();
    }
  }, [isOpen, projectId, dataset.id]);

  const resetForm = () => {
    setEditingProfileId(null);
    setProfileName('');
    setProfileDescription('');
    setIsDefault(false);
    setRules([{ variable: '', column: dataset.columns[0] || '' }]);
  };

  const startEditProfile = (profile: DatasetVariableMapping) => {
    setEditingProfileId(profile.id);
    setProfileName(profile.name);
    setProfileDescription(profile.description || '');
    setIsDefault(profile.isDefault);
    const rawRules: Record<string, string> = profile.mappings || profile.mappingRules || profile.rules || {};
    const ruleList: { variable: string; column: string }[] = Object.entries(rawRules).map(([variable, column]) => ({
      variable,
      column: String(column),
    }));
    setRules(ruleList.length > 0 ? ruleList : [{ variable: '', column: dataset.columns[0] || '' }]);
  };

  const handleAddRule = () => {
    setRules([...rules, { variable: '', column: dataset.columns[0] || '' }]);
  };

  const handleRemoveRule = (index: number) => {
    setRules(rules.filter((_, idx) => idx !== index));
  };

  const handleRuleChange = (index: number, field: 'variable' | 'column', val: string) => {
    const updated = [...rules];
    updated[index] = { ...updated[index], [field]: val };
    setRules(updated);
  };

  const handleAutoMatch = async () => {
    const variables = rules.map((r) => r.variable.trim()).filter(Boolean);
    if (variables.length === 0) {
      setError('Please add at least one variable name to auto-match');
      return;
    }
    setError(null);
    setIsAutoMatching(true);
    try {
      const matched = await api.autoMatchDatasetColumns(projectId, dataset.id, variables);
      setRules((prev) =>
        prev.map((r) => {
          const varName = r.variable.trim();
          if (matched[varName]) {
            return { ...r, column: matched[varName] };
          }
          return r;
        })
      );
    } catch (err: any) {
      setError('Auto-match failed: ' + (err.apiError?.message || err.message || 'Unknown error'));
    } finally {
      setIsAutoMatching(false);
    }
  };

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profileName.trim()) {
      setError('Profile name is required');
      return;
    }

    const mappingMap: Record<string, string> = {};
    for (const rule of rules) {
      const v = rule.variable.trim();
      const c = rule.column.trim();
      if (v && c) {
        mappingMap[v] = c;
      }
    }

    if (Object.keys(mappingMap).length === 0) {
      setError('At least one valid variable-to-column mapping is required');
      return;
    }

    setIsSaving(true);
    setError(null);

    const payload: CreateMappingRequest = {
      name: profileName.trim(),
      description: profileDescription.trim() || undefined,
      isDefault,
      mappings: mappingMap,
      mappingRules: mappingMap,
    };

    try {
      if (editingProfileId) {
        await api.updateDatasetMapping(projectId, dataset.id, editingProfileId, payload);
      } else {
        await api.createDatasetMapping(projectId, dataset.id, payload);
      }
      await fetchMappings();
      resetForm();
    } catch (err: any) {
      setError(err.apiError?.message || err.message || 'Failed to save mapping profile');
    } finally {
      setIsSaving(false);
    }
  };

  const handleDeleteProfile = async (mappingId: string) => {
    if (!confirm('Are you sure you want to delete this mapping profile?')) return;
    try {
      await api.deleteDatasetMapping(projectId, dataset.id, mappingId);
      await fetchMappings();
      if (editingProfileId === mappingId) {
        resetForm();
      }
    } catch (err: any) {
      setError(err.apiError?.message || err.message || 'Failed to delete mapping profile');
    }
  };

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-in fade-in duration-150">
      <div className="relative bg-card/95 backdrop-blur-xl border border-border rounded-2xl shadow-2xl w-full max-w-3xl max-h-[90vh] flex flex-col text-foreground overflow-hidden">
        <TopCardHighlight />
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-card/60">
          <div className="flex items-center gap-2.5">
            <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/20">
              <Link2 className="w-5 h-5" />
            </div>
            <h2 className="text-base font-bold text-foreground">
              Variable Mappings for <span className="text-primary font-mono">{dataset.name}</span>
            </h2>
          </div>
          <button
            onClick={onClose}
            className="text-muted-foreground hover:text-foreground p-1.5 rounded-lg hover:bg-card transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {error && (
          <div className="flex items-center gap-2 px-6 py-2.5 bg-destructive/10 border-b border-destructive/30 text-destructive text-xs">
            <AlertCircle className="w-4 h-4 shrink-0 text-destructive" />
            <span>{error}</span>
          </div>
        )}

        <div className="flex-1 overflow-y-auto p-6 space-y-6">
          {/* Profile List */}
          <div>
            <div className="flex items-center justify-between mb-3">
              <h3 className="text-xs font-mono font-semibold text-muted-foreground uppercase tracking-wider">
                Existing Profiles ({mappings.length})
              </h3>
              {editingProfileId && (
                <button
                  type="button"
                  onClick={resetForm}
                  className="text-xs font-mono text-primary hover:underline font-medium"
                >
                  + New Profile
                </button>
              )}
            </div>

            {isLoading ? (
              <div className="flex items-center justify-center py-6 text-muted-foreground gap-2 font-mono text-xs">
                <RefreshCw className="w-4 h-4 animate-spin text-primary" />
                <span>Loading profiles...</span>
              </div>
            ) : mappings.length === 0 ? (
              <div className="p-4 bg-[var(--surface-card-muted)] border border-border rounded-lg text-center text-xs text-muted-foreground">
                No mapping profiles created yet. By default, suites perform case-insensitive auto-matching.
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {mappings.map((m) => {
                  const isEditing = editingProfileId === m.id;
                  const ruleCount = Object.keys(m.mappings || {}).length;
                  return (
                    <div
                      key={m.id}
                      className={`p-3.5 rounded-lg border transition-all ${
                        isEditing
                          ? 'border-indigo-500 bg-indigo-500/10 shadow-md shadow-indigo-500/10'
                          : 'border-border bg-[var(--surface-card-muted)] hover:border-border'
                      }`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <div className="flex items-center gap-1.5">
                            <span className="font-semibold text-sm text-foreground truncate">
                              {m.name}
                            </span>
                            {m.isDefault && (
                              <span className="flex items-center gap-0.5 px-1.5 py-0.2 rounded text-[10px] font-bold bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/40">
                                <Star className="w-2.5 h-2.5 fill-amber-300" />
                                DEFAULT
                              </span>
                            )}
                          </div>
                          {m.description && (
                            <p className="text-xs text-muted-foreground mt-0.5 truncate">
                              {m.description}
                            </p>
                          )}
                          <p className="text-[11px] text-muted-foreground mt-1">
                            {ruleCount} {ruleCount === 1 ? 'variable rule' : 'variable rules'}
                          </p>
                        </div>
                        <div className="flex items-center gap-1 shrink-0">
                          <button
                            type="button"
                            onClick={() => startEditProfile(m)}
                            className="p-1 text-muted-foreground hover:text-foreground rounded hover:bg-surface-raised"
                            title="Edit Profile"
                          >
                            <Edit2 className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleDeleteProfile(m.id)}
                            className="p-1 text-muted-foreground hover:text-rose-400 rounded hover:bg-surface-raised"
                            title="Delete Profile"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* Profile Form (Create or Edit) */}
          <form onSubmit={handleSaveProfile} className="p-4 bg-[var(--surface-card-muted)] border border-border rounded-xl space-y-4">
            <div className="flex items-center justify-between">
              <h4 className="text-xs font-semibold text-foreground uppercase tracking-wider">
                {editingProfileId ? 'Edit Mapping Profile' : 'Create New Mapping Profile'}
              </h4>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">
                  Profile Name *
                </label>
                <input
                  type="text"
                  value={profileName}
                  onChange={(e) => setProfileName(e.target.value)}
                  placeholder="e.g. Default User Mapping, Smoke Test Profile"
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-1 focus:ring-indigo-500"
                  required
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-foreground mb-1">
                  Description (Optional)
                </label>
                <input
                  type="text"
                  value={profileDescription}
                  onChange={(e) => setProfileDescription(e.target.value)}
                  placeholder="Optional brief description"
                  className="w-full px-3 py-1.5 bg-surface-raised border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-1 focus:ring-indigo-500"
                />
              </div>
            </div>

            <div className="flex items-center gap-2">
              <input
                id="is-default-checkbox"
                type="checkbox"
                checked={isDefault}
                onChange={(e) => setIsDefault(e.target.checked)}
                className="rounded bg-surface-raised border-border text-indigo-600 focus:ring-indigo-500 w-3.5 h-3.5"
              />
              <label htmlFor="is-default-checkbox" className="text-xs text-foreground select-none cursor-pointer">
                Set as default mapping profile for this dataset
              </label>
            </div>

            {/* Rules Table */}
            <div className="space-y-2 pt-2 border-t border-border">
              <div className="flex items-center justify-between">
                <span className="text-xs font-medium text-foreground">
                  Variable to Column Rules
                </span>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={handleAutoMatch}
                    disabled={isAutoMatching}
                    className="flex items-center gap-1 px-2.5 py-1 text-[11px] font-medium text-indigo-700 dark:text-indigo-300 bg-indigo-500/10 hover:bg-indigo-500/20 border border-indigo-500/30 rounded"
                    title="Auto-match typed variable names against dataset columns"
                  >
                    <Sparkles className="w-3 h-3 text-indigo-400" />
                    <span>Auto-Match</span>
                  </button>
                  <button
                    type="button"
                    onClick={handleAddRule}
                    className="flex items-center gap-1 px-2.5 py-1 text-[11px] font-medium text-foreground bg-surface-raised hover:bg-surface-raised rounded border border-border"
                  >
                    <Plus className="w-3 h-3 text-emerald-400" />
                    <span>Add Variable</span>
                  </button>
                </div>
              </div>

              <div className="space-y-2 max-h-48 overflow-y-auto pr-1">
                {rules.map((rule, idx) => (
                  <div key={idx} className="flex items-center gap-2">
                    <input
                      type="text"
                      value={rule.variable}
                      onChange={(e) => handleRuleChange(idx, 'variable', e.target.value)}
                      placeholder="TestCase Variable (e.g. username)"
                      className="flex-1 px-2.5 py-1.5 bg-surface-raised border border-border rounded text-xs text-foreground font-mono placeholder:text-muted-foreground focus:outline-none focus:ring-1 focus:ring-indigo-500"
                    />
                    <span className="text-xs text-muted-foreground font-mono">→</span>
                    <select
                      value={rule.column}
                      onChange={(e) => handleRuleChange(idx, 'column', e.target.value)}
                      className="flex-1 px-2.5 py-1.5 bg-surface-raised border border-border rounded text-xs text-foreground font-mono focus:outline-none focus:ring-1 focus:ring-indigo-500"
                    >
                      {dataset.columns.map((col) => (
                        <option key={col} value={col}>
                          {col}
                        </option>
                      ))}
                    </select>
                    <button
                      type="button"
                      onClick={() => handleRemoveRule(idx)}
                      disabled={rules.length === 1}
                      className="p-1 text-muted-foreground hover:text-rose-400 rounded disabled:opacity-30"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-border">
              {editingProfileId && (
                <button
                  type="button"
                  onClick={resetForm}
                  className="px-3 py-1.5 text-xs text-muted-foreground hover:text-foreground"
                >
                  Cancel Edit
                </button>
              )}
              <button
                type="submit"
                disabled={isSaving}
                className="flex items-center gap-1.5 px-4 py-1.5 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-500 rounded-lg shadow-sm transition-colors"
              >
                {isSaving ? (
                  <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                ) : (
                  <Save className="w-3.5 h-3.5" />
                )}
                <span>{editingProfileId ? 'Update Profile' : 'Save Profile'}</span>
              </button>
            </div>
          </form>
        </div>
      </div>
    </div>
  );
};

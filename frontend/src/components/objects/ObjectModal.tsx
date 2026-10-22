import React, { useState, useEffect } from 'react';
import {
  X,
  Target,
  Plus,
  Trash2,
  ChevronUp,
  ChevronDown,
  AlertCircle,
  Check,
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import {
  TestObject,
  TestObjectLocator,
  LocatorStrategy,
  CreateTestObjectPayload,
  UpdateTestObjectPayload,
} from '../../types';

interface ObjectModalProps {
  isOpen: boolean;
  projectId: string;
  initialObject?: TestObject | null;
  onClose: () => void;
  onSaved: (saved: TestObject) => void;
}

const STRATEGIES: { value: LocatorStrategy; label: string; desc: string; supportsExact: boolean }[] = [
  { value: 'TEST_ID', label: 'Test ID', desc: 'data-testid or data-test attribute', supportsExact: false },
  { value: 'ROLE', label: 'Role', desc: 'Accessibility role (button, link, textbox)', supportsExact: true },
  { value: 'LABEL', label: 'Label', desc: 'Associated form label text', supportsExact: true },
  { value: 'PLACEHOLDER', label: 'Placeholder', desc: 'Input placeholder attribute text', supportsExact: true },
  { value: 'TEXT', label: 'Text Content', desc: 'Exact or partial visible element text', supportsExact: true },
  { value: 'ALT_TEXT', label: 'Alt Text', desc: 'Image alt attribute text', supportsExact: true },
  { value: 'CSS', label: 'CSS Selector', desc: 'Standard CSS selector expression', supportsExact: false },
  { value: 'XPATH', label: 'XPath', desc: 'Document XPath query expression', supportsExact: false },
];

export const ObjectModal: React.FC<ObjectModalProps> = ({
  isOpen,
  projectId,
  initialObject,
  onClose,
  onSaved,
}) => {
  const isEditing = !!initialObject;

  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [category, setCategory] = useState('');
  const [locators, setLocators] = useState<TestObjectLocator[]>([]);

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  useEffect(() => {
    if (isOpen) {
      setErrorMessage(null);
      setFieldErrors({});

      if (initialObject) {
        setName(initialObject.name);
        setDescription(initialObject.description || '');
        setCategory(initialObject.category || '');
        setLocators(
          initialObject.locators.map((l, idx) => ({
            ...l,
            priority: l.priority || idx + 1,
            enabled: l.enabled !== false,
          }))
        );
      } else {
        setName('');
        setDescription('');
        setCategory('');
        setLocators([
          {
            id: 'temp-1',
            strategy: 'TEST_ID',
            value: '',
            priority: 1,
            enabled: true,
            exact: false,
          },
        ]);
      }
    }
  }, [isOpen, initialObject]);

  if (!isOpen) return null;

  const handleAddLocator = () => {
    const nextPriority = locators.length + 1;
    setLocators((prev) => [
      ...prev,
      {
        id: `temp-${Date.now()}`,
        strategy: 'CSS',
        value: '',
        priority: nextPriority,
        enabled: true,
        exact: false,
      },
    ]);
  };

  const handleRemoveLocator = (index: number) => {
    if (locators.length <= 1) return;
    const updated = locators.filter((_, i) => i !== index).map((loc, i) => ({
      ...loc,
      priority: i + 1,
    }));
    setLocators(updated);
  };

  const handleMoveLocator = (index: number, direction: 'up' | 'down') => {
    const targetIndex = direction === 'up' ? index - 1 : index + 1;
    if (targetIndex < 0 || targetIndex >= locators.length) return;

    const copy = [...locators];
    const [moved] = copy.splice(index, 1);
    copy.splice(targetIndex, 0, moved);

    // Re-index priorities sequentially 1..N
    const reindexed = copy.map((loc, idx) => ({
      ...loc,
      priority: idx + 1,
    }));
    setLocators(reindexed);
  };

  const handleUpdateLocator = (index: number, updates: Partial<TestObjectLocator>) => {
    setLocators((prev) => {
      const copy = [...prev];
      copy[index] = { ...copy[index], ...updates };
      return copy;
    });
  };

  const validate = (): boolean => {
    const errors: Record<string, string> = {};
    const trimmed = name.trim();

    if (!trimmed) {
      errors.name = 'Object name is required';
    } else if (trimmed.length > 64) {
      errors.name = 'Object name cannot exceed 64 characters';
    } else if (!/^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$/.test(trimmed)) {
      errors.name = 'Object name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space';
    }

    if (locators.length === 0) {
      errors.locators = 'At least one locator strategy is required';
    } else {
      locators.forEach((loc, idx) => {
        if (!loc.value || !loc.value.trim()) {
          errors[`locator_${idx}`] = `Locator #${idx + 1} value cannot be blank`;
        }
      });
    }

    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!validate()) {
      return;
    }

    setIsSubmitting(true);
    try {
      const payload: CreateTestObjectPayload | UpdateTestObjectPayload = {
        name: name.trim(),
        description: description.trim() ? description.trim() : undefined,
        category: category.trim() ? category.trim() : undefined,
        locators: locators.map((l, idx) => ({
          id: l.id && !l.id.startsWith('temp-') ? l.id : undefined,
          strategy: l.strategy,
          value: l.value.trim(),
          priority: idx + 1,
          enabled: l.enabled,
          exact: l.exact,
        })),
      };

      let saved: TestObject;
      if (isEditing && initialObject) {
        saved = await api.updateObject(projectId, initialObject.id, payload);
      } else {
        saved = await api.createObject(projectId, payload);
      }

      onSaved(saved);
      onClose();
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
        if (err.apiError?.validationErrors) {
          setFieldErrors(err.apiError.validationErrors);
        }
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to save test object');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-2xl bg-slate-800 border border-slate-700 rounded-xl shadow-2xl p-6 text-slate-100 max-h-[90vh] flex flex-col">
        <button
          onClick={onClose}
          disabled={isSubmitting}
          className="absolute top-4 right-4 p-1 rounded-lg text-slate-400 hover:text-slate-200 hover:bg-slate-700/50 transition-colors"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </button>

        <div className="flex items-center gap-3 mb-5">
          <div className="p-2.5 rounded-lg bg-brand-500/10 text-brand-400 border border-brand-500/20">
            <Target className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-white">
              {isEditing ? 'Edit Web Object' : 'New Web Object'}
            </h2>
            <p className="text-xs text-slate-400">
              Define multiple prioritized locator strategies with fallback resolution.
            </p>
          </div>
        </div>

        {errorMessage && (
          <div className="mb-4 p-3 rounded-lg bg-red-500/10 border border-red-500/20 text-red-300 text-sm flex items-start gap-2.5">
            <AlertCircle className="w-5 h-5 flex-shrink-0 text-red-400 mt-0.5" />
            <div>
              <span className="font-semibold">Error: </span>
              {errorMessage}
            </div>
          </div>
        )}

        <form onSubmit={handleSubmit} className="flex-1 overflow-y-auto space-y-4 pr-1">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label htmlFor="objectName" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                Object Name <span className="text-red-400">*</span>
              </label>
              <input
                id="objectName"
                type="text"
                value={name}
                onChange={(e) => {
                  setName(e.target.value);
                  if (fieldErrors.name) setFieldErrors({ ...fieldErrors, name: '' });
                }}
                placeholder="e.g. Login_Button"
                disabled={isSubmitting}
                className={`w-full px-3.5 py-2 bg-slate-900 border rounded-lg text-sm text-white placeholder-slate-500 focus:outline-none transition-colors ${
                  fieldErrors.name
                    ? 'border-red-500 focus:border-red-500'
                    : 'border-slate-700 focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20'
                }`}
              />
              {fieldErrors.name && (
                <p className="mt-1 text-xs text-red-400">{fieldErrors.name}</p>
              )}
            </div>

            <div>
              <label htmlFor="objectCategory" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                Page / Category <span className="text-slate-500 font-normal lowercase">(optional)</span>
              </label>
              <input
                id="objectCategory"
                type="text"
                value={category}
                onChange={(e) => setCategory(e.target.value)}
                placeholder="e.g. Authentication, Header"
                disabled={isSubmitting}
                className="w-full px-3.5 py-2 bg-slate-900 border border-slate-700 rounded-lg text-sm text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
              />
            </div>
          </div>

          <div>
            <label htmlFor="objectDescription" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
              Description <span className="text-slate-500 font-normal lowercase">(optional)</span>
            </label>
            <input
              id="objectDescription"
              type="text"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="e.g. Primary call-to-action button on user sign-in page"
              disabled={isSubmitting}
              className="w-full px-3.5 py-2 bg-slate-900 border border-slate-700 rounded-lg text-sm text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
            />
          </div>

          {/* Locators Section */}
          <div className="pt-2">
            <div className="flex items-center justify-between mb-2">
              <div>
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-200">
                  Prioritized Locator Strategies <span className="text-red-400">*</span>
                </h3>
                <p className="text-[11px] text-slate-400">
                  Evaluated in priority order (1 = highest). Lower priorities act as automated fallbacks.
                </p>
              </div>

              <button
                type="button"
                onClick={handleAddLocator}
                className="inline-flex items-center gap-1.5 px-2.5 py-1.5 bg-brand-600/20 hover:bg-brand-600/30 text-brand-300 rounded-lg text-xs font-semibold transition-colors border border-brand-500/30"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Add Locator</span>
              </button>
            </div>

            {fieldErrors.locators && (
              <p className="mb-2 text-xs text-red-400">{fieldErrors.locators}</p>
            )}

            <div className="space-y-2.5">
              {locators.map((loc, idx) => {
                const currentStrategy = STRATEGIES.find((s) => s.value === loc.strategy);
                const hasValueError = !!fieldErrors[`locator_${idx}`];

                return (
                  <div
                    key={loc.id || idx}
                    className={`p-3 rounded-xl border transition-all ${
                      loc.enabled
                        ? 'bg-slate-900/90 border-slate-700'
                        : 'bg-slate-900/40 border-slate-800 opacity-60'
                    }`}
                  >
                    <div className="flex items-center gap-2 mb-2">
                      <span className="w-5 h-5 rounded-full bg-slate-800 border border-slate-700 flex items-center justify-center text-[10px] font-bold text-slate-300">
                        {idx + 1}
                      </span>

                      {/* Strategy Dropdown */}
                      <select
                        value={loc.strategy}
                        onChange={(e) =>
                          handleUpdateLocator(idx, {
                            strategy: e.target.value as LocatorStrategy,
                          })
                        }
                        className="px-2.5 py-1 bg-slate-800 border border-slate-700 rounded-lg text-xs text-white focus:outline-none focus:border-brand-500 font-medium"
                      >
                        {STRATEGIES.map((s) => (
                          <option key={s.value} value={s.value}>
                            {s.label} ({s.value})
                          </option>
                        ))}
                      </select>

                      {/* Enabled Checkbox */}
                      <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer ml-auto">
                        <input
                          type="checkbox"
                          checked={loc.enabled}
                          onChange={(e) =>
                            handleUpdateLocator(idx, { enabled: e.target.checked })
                          }
                          className="w-3.5 h-3.5 accent-brand-500 rounded bg-slate-800 border-slate-700"
                        />
                        <span className="text-[11px] font-medium">Enabled</span>
                      </label>

                      {/* Reorder Buttons */}
                      <div className="flex items-center gap-0.5 border-l border-slate-700/80 pl-1.5">
                        <button
                          type="button"
                          onClick={() => handleMoveLocator(idx, 'up')}
                          disabled={idx === 0}
                          className="p-1 text-slate-400 hover:text-slate-200 disabled:opacity-20 transition-colors"
                          title="Move priority up"
                          aria-label={`Move locator ${idx + 1} up`}
                        >
                          <ChevronUp className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          onClick={() => handleMoveLocator(idx, 'down')}
                          disabled={idx === locators.length - 1}
                          className="p-1 text-slate-400 hover:text-slate-200 disabled:opacity-20 transition-colors"
                          title="Move priority down"
                          aria-label={`Move locator ${idx + 1} down`}
                        >
                          <ChevronDown className="w-4 h-4" />
                        </button>
                      </div>

                      {/* Delete Locator */}
                      <button
                        type="button"
                        onClick={() => handleRemoveLocator(idx)}
                        disabled={locators.length <= 1}
                        className="p-1 text-slate-400 hover:text-red-400 disabled:opacity-20 transition-colors"
                        title="Remove locator"
                        aria-label={`Remove locator ${idx + 1}`}
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>

                    {/* Value Input */}
                    <div className="space-y-1.5">
                      <div className="flex items-center gap-2">
                        <input
                          type="text"
                          value={loc.value}
                          onChange={(e) => {
                            handleUpdateLocator(idx, { value: e.target.value });
                            if (fieldErrors[`locator_${idx}`]) {
                              const errs = { ...fieldErrors };
                              delete errs[`locator_${idx}`];
                              setFieldErrors(errs);
                            }
                          }}
                          placeholder={`Enter ${currentStrategy?.desc || 'locator expression'}...`}
                          className={`flex-1 px-3 py-1.5 bg-slate-950 border rounded-lg text-xs font-mono text-slate-200 placeholder-slate-600 focus:outline-none transition-colors ${
                            hasValueError
                              ? 'border-red-500 focus:border-red-500'
                              : 'border-slate-800 focus:border-brand-500'
                          }`}
                        />
                      </div>

                      {hasValueError && (
                        <p className="text-[11px] text-red-400">
                          {fieldErrors[`locator_${idx}`]}
                        </p>
                      )}

                      {/* Strategy-specific options */}
                      {currentStrategy?.supportsExact && (
                        <div className="flex items-center gap-2 pt-1 text-[11px] text-slate-400">
                          <label className="flex items-center gap-1.5 cursor-pointer">
                            <input
                              type="checkbox"
                              checked={!!loc.exact}
                              onChange={(e) =>
                                handleUpdateLocator(idx, { exact: e.target.checked })
                              }
                              className="w-3 h-3 accent-brand-500 rounded bg-slate-800"
                            />
                            <span>Exact match (case-sensitive)</span>
                          </label>
                        </div>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          <div className="flex items-center justify-end gap-3 pt-4 border-t border-slate-700/80">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-4 py-2 text-xs font-medium text-slate-300 bg-slate-700/40 hover:bg-slate-700 rounded-lg transition-colors border border-slate-600/50 disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-5 py-2 text-xs font-semibold text-white bg-brand-600 hover:bg-brand-500 rounded-lg transition-colors shadow-sm disabled:opacity-50 flex items-center gap-2"
            >
              {isSubmitting ? (
                <>
                  <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                  <span>Saving...</span>
                </>
              ) : (
                <>
                  <Check className="w-3.5 h-3.5" />
                  <span>{isEditing ? 'Save Changes' : 'Create Object'}</span>
                </>
              )}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

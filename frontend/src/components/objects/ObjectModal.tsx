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
import { getUserFriendlyError, logUserError } from '../../utils/errorHandler';
import {
  TestObject,
  TestObjectLocator,
  LocatorStrategy,
  TargetScope,
  FrameAncestryEntry,
  CreateTestObjectPayload,
  UpdateTestObjectPayload,
} from '../../types';
import { ds, TopCardHighlight } from '../../styles/design-system';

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
  const [targetScope, setTargetScope] = useState<TargetScope>('ROOT_DOCUMENT');
  const [isIframeContainer, setIsIframeContainer] = useState(false);
  const [frameAncestry, setFrameAncestry] = useState<FrameAncestryEntry[]>([]);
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
        setTargetScope(initialObject.targetScope || 'ROOT_DOCUMENT');
        setIsIframeContainer(initialObject.isIframeContainer || false);
        setFrameAncestry(
          initialObject.frameAncestry
            ? initialObject.frameAncestry.map((fa, fIdx) => ({
                ...fa,
                level: fa.level || fIdx + 1,
                locators: (fa.locators || []).map((l, lIdx) => ({
                  ...l,
                  priority: l.priority || lIdx + 1,
                  enabled: l.enabled !== false,
                })),
              }))
            : []
        );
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
        setTargetScope('ROOT_DOCUMENT');
        setIsIframeContainer(false);
        setFrameAncestry([]);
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
    if (locators.length <= 1) return; // Keep at least one locator
    const copy = locators.filter((_, idx) => idx !== index);
    // Re-index priorities sequentially 1..N
    const reindexed = copy.map((loc, idx) => ({
      ...loc,
      priority: idx + 1,
    }));
    setLocators(reindexed);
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

  const handleAddFrameLevel = () => {
    const nextLevel = frameAncestry.length + 1;
    setFrameAncestry((prev) => [
      ...prev,
      {
        level: nextLevel,
        frameName: '',
        expectedUrlPattern: '',
        locators: [
          {
            id: `frame-temp-${Date.now()}`,
            strategy: 'CSS',
            value: '',
            priority: 1,
            enabled: true,
            exact: false,
          },
        ],
      },
    ]);
  };

  const handleRemoveFrameLevel = (levelIndex: number) => {
    const filtered = frameAncestry.filter((_, idx) => idx !== levelIndex);
    const reindexed = filtered.map((fa, idx) => ({ ...fa, level: idx + 1 }));
    setFrameAncestry(reindexed);
  };

  const handleUpdateFrameField = (levelIndex: number, field: 'frameName' | 'expectedUrlPattern', val: string) => {
    setFrameAncestry((prev) => {
      const copy = [...prev];
      copy[levelIndex] = { ...copy[levelIndex], [field]: val };
      return copy;
    });
  };

  const handleAddFrameLocator = (levelIndex: number) => {
    setFrameAncestry((prev) => {
      const copy = [...prev];
      const target = copy[levelIndex];
      const nextPriority = target.locators.length + 1;
      target.locators = [
        ...target.locators,
        {
          id: `frame-loc-${Date.now()}`,
          strategy: 'CSS',
          value: '',
          priority: nextPriority,
          enabled: true,
          exact: false,
        },
      ];
      return copy;
    });
  };

  const handleRemoveFrameLocator = (levelIndex: number, locatorIndex: number) => {
    setFrameAncestry((prev) => {
      const copy = [...prev];
      const target = copy[levelIndex];
      if (target.locators.length <= 1) return prev;
      target.locators = target.locators
        .filter((_, idx) => idx !== locatorIndex)
        .map((l, idx) => ({ ...l, priority: idx + 1 }));
      return copy;
    });
  };

  const handleUpdateFrameLocator = (levelIndex: number, locatorIndex: number, updates: Partial<TestObjectLocator>) => {
    setFrameAncestry((prev) => {
      const copy = [...prev];
      const target = copy[levelIndex];
      const locs = [...target.locators];
      locs[locatorIndex] = { ...locs[locatorIndex], ...updates };
      target.locators = locs;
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

    if (targetScope === 'EXPLICIT_FRAME_ANCESTRY') {
      if (frameAncestry.length === 0) {
        errors.frameAncestry = 'At least one frame level is required when targeting an iframe ancestry';
      } else {
        frameAncestry.forEach((fa, fIdx) => {
          if (!fa.locators || fa.locators.length === 0) {
            errors[`frame_${fIdx}_locators`] = `Frame Level ${fIdx + 1} requires at least one locator`;
          } else {
            fa.locators.forEach((fl, lIdx) => {
              if (!fl.value || !fl.value.trim()) {
                errors[`frame_${fIdx}_loc_${lIdx}`] = `Frame Level ${fIdx + 1} Locator #${lIdx + 1} value cannot be blank`;
              }
            });
          }
          if (fa.expectedUrlPattern && fa.expectedUrlPattern.trim()) {
            try {
              new RegExp(fa.expectedUrlPattern.trim());
            } catch (err: unknown) {
              errors[`frame_${fIdx}_url`] = logUserError(
                'Invalid regular expression pattern. Please check the URL pattern syntax.',
                err,
                'ObjectModal.validateFrameUrlRegex',
              );
            }
          }
        });
      }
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
        targetScope,
        isIframeContainer,
        frameAncestry: targetScope === 'EXPLICIT_FRAME_ANCESTRY' ? frameAncestry.map((fa, fIdx) => ({
          level: fIdx + 1,
          frameName: fa.frameName?.trim() || undefined,
          expectedUrlPattern: fa.expectedUrlPattern?.trim() || undefined,
          locators: fa.locators.map((l, lIdx) => ({
            id: l.id && !l.id.startsWith('temp-') && !l.id.startsWith('frame-') ? l.id : undefined,
            strategy: l.strategy,
            value: l.value.trim(),
            priority: lIdx + 1,
            enabled: l.enabled,
            exact: l.exact,
          })),
        })) : [],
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
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to save test object. Please check the fields and try again.', 'ObjectModal.saveObject'),
      );
      if (err instanceof ApiClientError && err.apiError?.validationErrors) {
        setFieldErrors(err.apiError.validationErrors);
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-background/80 backdrop-blur-md animate-fadeIn">
      <div className="relative w-full max-w-2xl bg-card/95 border border-border/80 rounded-2xl shadow-[0_32px_80px_-24px_var(--shadow-ink)] p-6 text-foreground max-h-[90vh] flex flex-col backdrop-blur-xl overflow-hidden">
        <TopCardHighlight />

        <button
          onClick={onClose}
          disabled={isSubmitting}
          className="absolute top-4 right-4 p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors cursor-pointer"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </button>

        <div className="flex items-center gap-3 mb-5">
          <div className="p-2.5 rounded-xl bg-primary/10 text-primary border border-primary/25 shrink-0">
            <Target className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-foreground tracking-tight">
              {isEditing ? 'Edit Web Object' : 'New Web Object'}
            </h2>
            <p className="text-xs text-muted-foreground mt-0.5">
              Define multiple prioritized locator strategies with fallback resolution.
            </p>
          </div>
        </div>

        {errorMessage && (
          <div className="mb-4 p-3.5 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive text-sm flex items-start gap-2.5">
            <AlertCircle className="w-5 h-5 flex-shrink-0 text-destructive mt-0.5" />
            <div>
              <span className="font-semibold text-foreground">Error: </span>
              {errorMessage}
            </div>
          </div>
        )}

        <form onSubmit={handleSubmit} className="flex-1 overflow-y-auto space-y-4 pr-1">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label htmlFor="objectName" className="block text-xs font-mono font-semibold uppercase tracking-wider text-muted-foreground mb-1.5">
                Object Name <span className="text-destructive">*</span>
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
                className={`w-full ${ds.input.base} ${
                  fieldErrors.name ? 'border-destructive focus:border-destructive' : ''
                }`}
              />
              {fieldErrors.name && (
                <p className="mt-1 text-xs text-destructive">{fieldErrors.name}</p>
              )}
            </div>

            <div>
              <label htmlFor="objectCategory" className="block text-xs font-mono font-semibold uppercase tracking-wider text-muted-foreground mb-1.5">
                Page / Category <span className="text-muted-foreground/60 font-normal lowercase">(optional)</span>
              </label>
              <input
                id="objectCategory"
                type="text"
                value={category}
                onChange={(e) => setCategory(e.target.value)}
                placeholder="e.g. Authentication, Header"
                disabled={isSubmitting}
                className={ds.input.base}
              />
            </div>
          </div>

          <div>
            <label htmlFor="objectDescription" className="block text-xs font-mono font-semibold uppercase tracking-wider text-muted-foreground mb-1.5">
              Description <span className="text-muted-foreground/60 font-normal lowercase">(optional)</span>
            </label>
            <input
              id="objectDescription"
              type="text"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="e.g. Primary call-to-action button on user sign-in page"
              disabled={isSubmitting}
              className={ds.input.base}
            />
          </div>

          {/* Target Scope & Frame Context */}
          <div className="p-3 bg-muted/40 rounded-xl border border-border/60 space-y-3">
            <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-2">
              <div>
                <label className="block text-xs font-mono font-semibold uppercase tracking-wider text-foreground">
                  Target Scope
                </label>
                <p className="text-[11px] text-muted-foreground">
                  Target root document or an element nested inside an iframe
                </p>
              </div>
              <div className="flex items-center gap-2">
                <select
                  value={targetScope}
                  onChange={(e) => setTargetScope(e.target.value as TargetScope)}
                  className="px-2.5 py-1 bg-background border border-border rounded-lg text-xs font-medium text-foreground focus:outline-none focus:border-primary"
                >
                  <option value="ROOT_DOCUMENT">Root Document</option>
                  <option value="EXPLICIT_FRAME_ANCESTRY">Explicit Frame Ancestry (Inside Iframe)</option>
                </select>
              </div>
            </div>

            <div className="flex items-center justify-between pt-1 border-t border-border/40">
              <label className="flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={isIframeContainer}
                  onChange={(e) => setIsIframeContainer(e.target.checked)}
                  className="rounded border-border bg-background text-primary focus:ring-0 w-3.5 h-3.5"
                />
                <span className="text-xs font-medium text-foreground">Mark as Iframe Container</span>
              </label>
              <span className="text-[10px] text-muted-foreground">
                Allows targeting this element as an iframe container in SWITCH_FRAME
              </span>
            </div>

            {targetScope === 'EXPLICIT_FRAME_ANCESTRY' && (
              <div className="pt-2 border-t border-border/40 space-y-3">
                <div className="flex items-center justify-between">
                  <div>
                    <h4 className="text-xs font-mono font-bold uppercase tracking-wider text-primary">
                      Frame Ancestry Hierarchy
                    </h4>
                    <p className="text-[11px] text-muted-foreground">
                      Ordered parent-to-child frames enclosing the target element
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={handleAddFrameLevel}
                    className="px-2 py-1 rounded text-xs bg-primary/10 text-primary border border-primary/20 hover:bg-primary/20 flex items-center gap-1"
                  >
                    <Plus className="w-3 h-3" />
                    <span>Add Frame Level</span>
                  </button>
                </div>

                {fieldErrors.frameAncestry && (
                  <p className="text-xs text-destructive">{fieldErrors.frameAncestry}</p>
                )}

                {frameAncestry.map((fa, fIdx) => (
                  <div key={fIdx} className="p-3 bg-background rounded-lg border border-border/80 space-y-2">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-bold text-foreground">Level {fa.level} Frame</span>
                      <button
                        type="button"
                        onClick={() => handleRemoveFrameLevel(fIdx)}
                        className="text-muted-foreground hover:text-destructive p-1 rounded hover:bg-destructive/10"
                        title="Remove frame level"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                      <div>
                        <label className="block text-[10px] font-semibold text-muted-foreground uppercase mb-0.5">
                          Frame Name / ID (Optional)
                        </label>
                        <input
                          type="text"
                          value={fa.frameName || ''}
                          onChange={(e) => handleUpdateFrameField(fIdx, 'frameName', e.target.value)}
                          placeholder="e.g. login-frame"
                          className="w-full px-2 py-1 bg-muted/40 border border-border rounded text-xs text-foreground placeholder-muted-foreground/60"
                        />
                      </div>
                      <div>
                        <label className="block text-[10px] font-semibold text-muted-foreground uppercase mb-0.5">
                          Expected URL Pattern (Regex, Optional)
                        </label>
                        <input
                          type="text"
                          value={fa.expectedUrlPattern || ''}
                          onChange={(e) => handleUpdateFrameField(fIdx, 'expectedUrlPattern', e.target.value)}
                          placeholder="e.g. .*auth.*"
                          className="w-full px-2 py-1 bg-muted/40 border border-border rounded text-xs text-foreground placeholder-muted-foreground/60"
                        />
                        {fieldErrors[`frame_${fIdx}_url`] && (
                          <p className="text-[10px] text-destructive mt-0.5">{fieldErrors[`frame_${fIdx}_url`]}</p>
                        )}
                      </div>
                    </div>

                    <div className="space-y-1.5 pt-1">
                      <div className="flex items-center justify-between">
                        <label className="text-[10px] font-semibold text-muted-foreground uppercase">
                          Frame Locators
                        </label>
                        <button
                          type="button"
                          onClick={() => handleAddFrameLocator(fIdx)}
                          className="text-[10px] text-primary hover:underline flex items-center gap-0.5"
                        >
                          <Plus className="w-2.5 h-2.5" /> Add Locator
                        </button>
                      </div>

                      {fa.locators.map((fl, lIdx) => (
                        <div key={lIdx} className="flex items-center gap-1.5">
                          <select
                            value={fl.strategy}
                            onChange={(e) =>
                              handleUpdateFrameLocator(fIdx, lIdx, { strategy: e.target.value as LocatorStrategy })
                            }
                            className="px-2 py-1 bg-muted/40 border border-border rounded text-xs text-foreground font-mono"
                          >
                            <option value="CSS">CSS</option>
                            <option value="XPATH">XPath</option>
                            <option value="TEST_ID">Test ID</option>
                          </select>
                          <input
                            type="text"
                            value={fl.value}
                            onChange={(e) =>
                              handleUpdateFrameLocator(fIdx, lIdx, { value: e.target.value })
                            }
                            placeholder="Selector value (e.g. iframe#main)"
                            className="flex-1 px-2 py-1 bg-muted/40 border border-border rounded text-xs text-foreground placeholder-muted-foreground/60"
                          />
                          {fa.locators.length > 1 && (
                            <button
                              type="button"
                              onClick={() => handleRemoveFrameLocator(fIdx, lIdx)}
                              className="text-muted-foreground hover:text-destructive p-1 rounded"
                            >
                              <Trash2 className="w-3 h-3" />
                            </button>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          {/* Locators Section */}
          <div className="pt-2">
            <div className="flex items-center justify-between mb-2">
              <div>
                <h3 className="text-xs font-mono font-bold uppercase tracking-wider text-foreground">
                  Prioritized Locator Strategies <span className="text-destructive">*</span>
                </h3>
                <p className="text-[11px] text-muted-foreground">
                  Evaluated in priority order (1 = highest). Lower priorities act as automated fallbacks.
                </p>
              </div>

              <button
                type="button"
                onClick={handleAddLocator}
                className={ds.button.secondary}
              >
                <Plus className="w-3.5 h-3.5 text-primary" />
                <span>Add Locator</span>
              </button>
            </div>

            {fieldErrors.locators && (
              <p className="mb-2 text-xs text-destructive">{fieldErrors.locators}</p>
            )}

            <div className="space-y-2.5">
              {locators.map((loc, idx) => {
                const currentStrategy = STRATEGIES.find((s) => s.value === loc.strategy);
                const hasValueError = !!fieldErrors[`locator_${idx}`];

                return (
                  <div
                    key={loc.id || idx}
                    className={`p-3.5 rounded-xl border transition-all ${
                      loc.enabled
                        ? 'bg-surface/80 border-border/80 shadow-sm'
                        : 'bg-surface/30 border-border/40 opacity-60'
                    }`}
                  >
                    <div className="flex items-center gap-2 mb-2">
                      <span className="w-5 h-5 rounded-full bg-surface-raised border border-border flex items-center justify-center text-[10px] font-mono font-bold text-muted-foreground">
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
                        className={ds.input.select}
                      >
                        {STRATEGIES.map((s) => (
                          <option key={s.value} value={s.value} className="bg-card text-foreground">
                            {s.label} ({s.value})
                          </option>
                        ))}
                      </select>

                      {/* Enabled Checkbox */}
                      <label className="flex items-center gap-1.5 text-xs text-muted-foreground cursor-pointer ml-auto">
                        <input
                          type="checkbox"
                          checked={loc.enabled}
                          onChange={(e) =>
                            handleUpdateLocator(idx, { enabled: e.target.checked })
                          }
                          className="w-3.5 h-3.5 accent-primary rounded bg-surface border-border"
                        />
                        <span className="text-[11px] font-medium">Enabled</span>
                      </label>

                      {/* Reorder Buttons */}
                      <div className="flex items-center gap-0.5 border-l border-border/60 pl-1.5">
                        <button
                          type="button"
                          onClick={() => handleMoveLocator(idx, 'up')}
                          disabled={idx === 0}
                          className="p-1 text-muted-foreground hover:text-foreground disabled:opacity-20 transition-colors cursor-pointer"
                          title="Move priority up"
                          aria-label={`Move locator ${idx + 1} up`}
                        >
                          <ChevronUp className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          onClick={() => handleMoveLocator(idx, 'down')}
                          disabled={idx === locators.length - 1}
                          className="p-1 text-muted-foreground hover:text-foreground disabled:opacity-20 transition-colors cursor-pointer"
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
                        className="p-1 text-muted-foreground hover:text-destructive disabled:opacity-20 transition-colors cursor-pointer"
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
                          className={`flex-1 font-mono text-xs ${ds.input.base} ${
                            hasValueError ? 'border-destructive focus:border-destructive' : ''
                          }`}
                        />
                      </div>

                      {hasValueError && (
                        <p className="text-[11px] text-destructive">
                          {fieldErrors[`locator_${idx}`]}
                        </p>
                      )}

                      {/* Strategy-specific options */}
                      {currentStrategy?.supportsExact && (
                        <div className="flex items-center gap-2 pt-1 text-[11px] text-muted-foreground">
                          <label className="flex items-center gap-1.5 cursor-pointer">
                            <input
                              type="checkbox"
                              checked={!!loc.exact}
                              onChange={(e) =>
                                handleUpdateLocator(idx, { exact: e.target.checked })
                              }
                              className="w-3 h-3 accent-primary rounded bg-surface"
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

          <div className="flex items-center justify-end gap-3 pt-4 border-t border-border/70">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className={ds.button.secondary}
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className={ds.button.primary}
            >
              {isSubmitting ? (
                <>
                  <span className="w-3.5 h-3.5 border-2 border-primary-foreground/30 border-t-primary-foreground rounded-full animate-spin" />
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

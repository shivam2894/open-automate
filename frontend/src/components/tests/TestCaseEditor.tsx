import React, { useState, useEffect, useRef } from 'react';
import {
  ArrowLeft,
  Save,
  CheckCircle2,
  AlertCircle,
  Plus,
  Trash2,
  ChevronUp,
  ChevronDown,
  Tag,
  Target,
  Globe,
  Type,
  FileCheck2,
  Play,
  Settings,
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import {
  TestCase,
  TestStep,
  ActionType,
  TestObjectSummary,
  TestCaseValidationResult,
  CreateTestCasePayload,
  UpdateTestCasePayload,
} from '../../types';
import { ValidationResultsPanel } from './ValidationResultsPanel';
import { ConfirmModal } from '../common/ConfirmModal';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { ExecutionSettingsModal } from '../execution/ExecutionSettingsModal';
import {
  ExecutionSettings,
  loadExecutionSettings,
  saveExecutionSettings,
  toExecutionRequestPayload,
} from '../../utils/executionSettings';

interface TestCaseEditorProps {
  projectId: string;
  testCaseId?: string | null;
  onBack: () => void;
  onSaved: (tc: TestCase) => void;
}

const ACTION_DEFINITIONS: {
  value: ActionType;
  label: string;
  category: 'Navigation' | 'Interaction' | 'Assertion';
  requiresObject: boolean;
  desc: string;
}[] = [
  { value: 'OPEN_URL', label: 'Open URL', category: 'Navigation', requiresObject: false, desc: 'Navigate browser to target address' },
  { value: 'CLICK', label: 'Click Element', category: 'Interaction', requiresObject: true, desc: 'Click on a target web element' },
  { value: 'SET_TEXT', label: 'Set Text', category: 'Interaction', requiresObject: true, desc: 'Input text into form field or element' },
  { value: 'CLEAR_TEXT', label: 'Clear Text', category: 'Interaction', requiresObject: true, desc: 'Clear existing text value from input' },
  { value: 'VERIFY_ELEMENT_VISIBLE', label: 'Verify Element Visible', category: 'Assertion', requiresObject: true, desc: 'Assert element is rendered and visible' },
  { value: 'VERIFY_TEXT', label: 'Verify Text (Contains)', category: 'Assertion', requiresObject: true, desc: 'Assert element text contains expected substring' },
  { value: 'VERIFY_TEXT_EQUALS', label: 'Verify Text Equals (Exact)', category: 'Assertion', requiresObject: true, desc: 'Assert element text exactly matches expected' },
];

export const TestCaseEditor: React.FC<TestCaseEditorProps> = ({
  projectId,
  testCaseId,
  onBack,
  onSaved,
}) => {
  const isEditing = !!testCaseId;

  // Form State
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [tagsInput, setTagsInput] = useState('');
  const [steps, setSteps] = useState<TestStep[]>([]);

  // Object Repository available objects
  const [availableObjects, setAvailableObjects] = useState<TestObjectSummary[]>([]);
  const [isLoadingObjects, setIsLoadingObjects] = useState(true);

  // Status State
  const [isLoading, setIsLoading] = useState(isEditing);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isValidating, setIsValidating] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [validationResult, setValidationResult] = useState<TestCaseValidationResult | null>(null);
  const [isDirty, setIsDirty] = useState(false);
  const [showDiscardModal, setShowDiscardModal] = useState(false);
  const [showDraftWarningModal, setShowDraftWarningModal] = useState(false);

  // Execution state (Stage 4 & Stage 8.1)
  const [isExecuting, setIsExecuting] = useState(false);
  const [activeExecutionId, setActiveExecutionId] = useState<string | null>(null);
  const [executionSettings, setExecutionSettings] = useState<ExecutionSettings>(() => loadExecutionSettings());
  const [isSettingsOpen, setIsSettingsOpen] = useState(false);

  const handleSettingsChange = (newSettings: ExecutionSettings) => {
    setExecutionSettings(newSettings);
    saveExecutionSettings(newSettings);
  };

  // Highlighting
  const [focusedStepIndex, setFocusedStepIndex] = useState<number | null>(null);
  const stepRefs = useRef<Record<number, HTMLDivElement | null>>({});

  // 1. Fetch available objects from Object Repository
  const fetchObjects = async () => {
    setIsLoadingObjects(true);
    try {
      const data = await api.listObjects(projectId);
      setAvailableObjects(data);
    } catch (err: unknown) {
      console.error('Failed to load project objects for step editor', err);
    } finally {
      setIsLoadingObjects(false);
    }
  };

  // 2. Fetch existing test case if editing
  const fetchTestCase = async (id: string) => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const tc = await api.getTestCase(projectId, id);
      setName(tc.name);
      setDescription(tc.description || '');
      setTagsInput(tc.tags ? tc.tags.join(', ') : '');
      setSteps(
        tc.steps && tc.steps.length > 0
          ? tc.steps.map((s, idx) => ({
              ...s,
              id: s.id || `step-${idx + 1}`,
              parameters: s.parameters || {},
            }))
          : []
      );
      setIsDirty(false);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to load test case definition');
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchObjects();
    if (testCaseId) {
      fetchTestCase(testCaseId);
    } else {
      // Default initial state for a new test case
      setName('');
      setDescription('');
      setTagsInput('');
      setSteps([
        {
          id: 'step-1',
          name: 'Open Home Page',
          action: 'OPEN_URL',
          parameters: { url: 'https://' },
        },
      ]);
      setIsDirty(false);
    }
  }, [projectId, testCaseId]);

  // Step operations
  const handleAddStep = () => {
    const nextIndex = steps.length + 1;
    const newStep: TestStep = {
      id: `step-${nextIndex}`,
      name: `Step ${nextIndex}`,
      action: 'CLICK',
      objectId: availableObjects.length > 0 ? availableObjects[0].id : '',
      parameters: {},
    };
    setSteps((prev) => [...prev, newStep]);
    setIsDirty(true);
  };

  const handleRemoveStep = (index: number) => {
    const updated = steps.filter((_, i) => i !== index).map((s, i) => ({
      ...s,
      id: `step-${i + 1}`,
    }));
    setSteps(updated);
    setIsDirty(true);
  };

  const handleMoveStep = (index: number, direction: 'up' | 'down') => {
    const targetIndex = direction === 'up' ? index - 1 : index + 1;
    if (targetIndex < 0 || targetIndex >= steps.length) return;

    const copy = [...steps];
    const [moved] = copy.splice(index, 1);
    copy.splice(targetIndex, 0, moved);

    // Re-index step IDs
    const reindexed = copy.map((s, idx) => ({
      ...s,
      id: `step-${idx + 1}`,
    }));
    setSteps(reindexed);
    setIsDirty(true);
  };

  const handleUpdateStep = (index: number, updates: Partial<TestStep>) => {
    setSteps((prev) => {
      const copy = [...prev];
      copy[index] = { ...copy[index], ...updates };
      return copy;
    });
    setIsDirty(true);
  };

  const handleActionChange = (index: number, newAction: ActionType) => {
    const def = ACTION_DEFINITIONS.find((d) => d.value === newAction);
    const existingParams = steps[index].parameters || {};
    let newParams: Record<string, any> = {};

    if (newAction === 'OPEN_URL') {
      newParams = { url: existingParams.url || 'https://' };
    } else if (newAction === 'SET_TEXT') {
      newParams = { text: existingParams.text || '' };
    } else if (newAction === 'VERIFY_TEXT' || newAction === 'VERIFY_TEXT_EQUALS') {
      newParams = { expectedText: existingParams.expectedText || '' };
    }

    handleUpdateStep(index, {
      action: newAction,
      objectId: def?.requiresObject
        ? steps[index].objectId || (availableObjects.length > 0 ? availableObjects[0].id : '')
        : undefined,
      parameters: newParams,
    });
  };

  // Validation
  const handleValidate = async () => {
    setIsValidating(true);
    setErrorMessage(null);
    try {
      const payload: UpdateTestCasePayload = {
        name: name.trim(),
        description: description.trim() || undefined,
        tags: tagsInput
          .split(',')
          .map((t) => t.trim())
          .filter(Boolean),
        steps,
      };

      const result = await api.validateDraft(projectId, payload);
      setValidationResult(result);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Validation request failed');
      }
    } finally {
      setIsValidating(false);
    }
  };

  // Save
  const handleSave = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    setErrorMessage(null);
    setSuccessMessage(null);

    const trimmedName = name.trim();
    if (!trimmedName) {
      setErrorMessage('Test case name is required');
      return;
    }

    const parsedTags = tagsInput
      .split(',')
      .map((t) => t.trim())
      .filter(Boolean);

    const payload: CreateTestCasePayload | UpdateTestCasePayload = {
      name: trimmedName,
      description: description.trim() || undefined,
      tags: parsedTags,
      steps,
    };

    setIsSubmitting(true);
    try {
      // Pre-save validation: Check if there are blocking error-level issues
      const valResult = await api.validateDraft(projectId, payload);
      setValidationResult(valResult);

      if (!valResult.valid && valResult.errorCount > 0) {
        setIsSubmitting(false);
        setShowDraftWarningModal(true);
        return;
      }
    } catch {
      // If validation endpoint itself has an error, proceed to save attempt
    }

    await executeSave(payload);
  };

  const executeSave = async (payloadOverride?: CreateTestCasePayload | UpdateTestCasePayload) => {
    setIsSubmitting(true);
    setErrorMessage(null);
    try {
      const trimmedName = name.trim();
      const parsedTags = tagsInput
        .split(',')
        .map((t) => t.trim())
        .filter(Boolean);

      const payload: CreateTestCasePayload | UpdateTestCasePayload = payloadOverride || {
        name: trimmedName,
        description: description.trim() || undefined,
        tags: parsedTags,
        steps,
      };

      let saved: TestCase;
      if (isEditing && testCaseId) {
        saved = await api.updateTestCase(projectId, testCaseId, payload);
      } else {
        saved = await api.createTestCase(projectId, payload);
      }

      setIsDirty(false);
      setSuccessMessage(`Test case "${saved.name}" saved successfully.`);
      setShowDraftWarningModal(false);
      onSaved(saved);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to save test case');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleExecuteCurrent = async (customSettings?: ExecutionSettings) => {
    if (!testCaseId) return;
    setIsExecuting(true);
    setErrorMessage(null);
    try {
      if (isDirty) {
        await executeSave();
      }
      const active = customSettings || executionSettings;
      const payload = toExecutionRequestPayload(active, { headless: true });
      const res = await api.startExecution(projectId, testCaseId, payload);
      setActiveExecutionId(res.executionId);
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to start test execution');
    } finally {
      setIsExecuting(false);
    }
  };

  // Navigate back with unsaved change check
  const handleBackClick = () => {
    if (isDirty) {
      setShowDiscardModal(true);
    } else {
      onBack();
    }
  };

  const handleJumpToStep = (stepIndex: number) => {
    setFocusedStepIndex(stepIndex);
    const element = stepRefs.current[stepIndex];
    if (element) {
      element.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
    setTimeout(() => {
      setFocusedStepIndex(null);
    }, 2500);
  };

  if (isLoading) {
    return (
      <div className="p-8 space-y-4 animate-pulse">
        <div className="h-6 bg-slate-800 rounded w-48" />
        <div className="h-28 bg-slate-800 rounded-xl" />
        <div className="h-64 bg-slate-800 rounded-xl" />
      </div>
    );
  }

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Top Header / Actions Bar */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-slate-700/80">
        <div className="flex items-center gap-3">
          <button
            onClick={handleBackClick}
            className="p-2 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
            title="Back to test cases"
          >
            <ArrowLeft className="w-5 h-5" />
          </button>
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-xl font-bold text-white tracking-tight">
                {isEditing ? 'Edit Test Case' : 'New Test Case'}
              </h2>
              {isDirty && (
                <span className="text-[10px] font-semibold uppercase px-2 py-0.5 rounded bg-amber-500/10 text-amber-300 border border-amber-500/20">
                  Unsaved Changes
                </span>
              )}
            </div>
            <p className="text-xs text-slate-400 mt-0.5">
              Sequence prioritized steps, actions, and assertions with Object Repository elements.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2.5 self-end sm:self-auto">
          <button
            type="button"
            onClick={handleValidate}
            disabled={isValidating || isSubmitting}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-semibold transition-colors border border-slate-700 disabled:opacity-50"
          >
            {isValidating ? (
              <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
            ) : (
              <FileCheck2 className="w-3.5 h-3.5 text-brand-400" />
            )}
            <span>Validate Steps</span>
          </button>

          <button
            type="button"
            onClick={handleSave}
            disabled={isSubmitting}
            className="inline-flex items-center gap-1.5 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm disabled:opacity-50"
          >
            {isSubmitting ? (
              <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
            ) : (
              <Save className="w-3.5 h-3.5" />
            )}
            <span>Save Test Case</span>
          </button>

          {isEditing && testCaseId && (
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => setIsSettingsOpen(true)}
                className="inline-flex items-center gap-1.5 px-2.5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-300 rounded-lg text-xs font-semibold transition-colors border border-slate-700 shadow-sm"
                title="Configure Execution & Evidence Settings"
                aria-label="Execution Settings"
              >
                <Settings className="w-3.5 h-3.5 text-slate-400" />
                <span className="text-[10px] font-mono px-1 py-0.2 rounded bg-indigo-950 text-indigo-300 border border-indigo-700/60">
                  {executionSettings.traceRecordingMode}
                </span>
              </button>
              <button
                type="button"
                onClick={() => handleExecuteCurrent()}
                disabled={isExecuting || isSubmitting}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm disabled:opacity-50"
              >
                <Play className="w-3.5 h-3.5" />
                <span>Execute</span>
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Error & Success Messages */}
      {errorMessage && (
        <div className="p-3.5 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-red-400 flex-shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            onClick={() => setErrorMessage(null)}
            className="text-red-400 hover:text-white"
          >
            Dismiss
          </button>
        </div>
      )}

      {successMessage && (
        <div className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-300 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 text-emerald-400 flex-shrink-0" />
            <span>{successMessage}</span>
          </div>
          <button
            onClick={() => setSuccessMessage(null)}
            className="text-emerald-400 hover:text-white"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Validation Results Panel */}
      {validationResult && (
        <ValidationResultsPanel
          result={validationResult}
          onClose={() => setValidationResult(null)}
          onSelectStep={handleJumpToStep}
        />
      )}

      {/* Test Case Metadata Section */}
      <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 shadow-sm space-y-4">
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div>
            <label
              htmlFor="testCaseName"
              className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5"
            >
              Test Case Name <span className="text-red-400">*</span>
            </label>
            <input
              id="testCaseName"
              type="text"
              value={name}
              onChange={(e) => {
                setName(e.target.value);
                setIsDirty(true);
              }}
              placeholder="e.g. Verify_Successful_Login"
              className="w-full px-3.5 py-2 bg-slate-900 border border-slate-700 rounded-lg text-sm text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
            />
          </div>

          <div>
            <label
              htmlFor="testCaseTags"
              className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5 flex items-center gap-1.5"
            >
              <Tag className="w-3.5 h-3.5 text-slate-400" />
              <span>Tags</span>
              <span className="text-slate-500 font-normal lowercase">(comma-separated)</span>
            </label>
            <input
              id="testCaseTags"
              type="text"
              value={tagsInput}
              onChange={(e) => {
                setTagsInput(e.target.value);
                setIsDirty(true);
              }}
              placeholder="e.g. smoke, auth, regression"
              className="w-full px-3.5 py-2 bg-slate-900 border border-slate-700 rounded-lg text-sm text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
            />
          </div>
        </div>

        <div>
          <label
            htmlFor="testCaseDescription"
            className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5"
          >
            Description <span className="text-slate-500 font-normal lowercase">(optional)</span>
          </label>
          <input
            id="testCaseDescription"
            type="text"
            value={description}
            onChange={(e) => {
              setDescription(e.target.value);
              setIsDirty(true);
            }}
            placeholder="e.g. Verifies valid user authentication flow and welcome redirection"
            className="w-full px-3.5 py-2 bg-slate-900 border border-slate-700 rounded-lg text-sm text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
          />
        </div>
      </div>

      {/* Ordered Steps Sequence */}
      <div className="space-y-4">
        <div className="flex items-center justify-between pb-2">
          <div>
            <h3 className="text-base font-bold text-white flex items-center gap-2">
              <span>Test Steps</span>
              <span className="px-2 py-0.5 rounded-full text-xs font-mono font-semibold bg-brand-500/10 text-brand-300 border border-brand-500/20">
                {steps.length}
              </span>
            </h3>
            <p className="text-xs text-slate-400">
              Steps execute sequentially from top to bottom.
            </p>
          </div>

          <button
            type="button"
            onClick={handleAddStep}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
          >
            <Plus className="w-3.5 h-3.5" />
            <span>Add Step</span>
          </button>
        </div>

        {steps.length === 0 ? (
          <div className="p-8 text-center rounded-2xl bg-slate-800/40 border border-slate-700/60 border-dashed">
            <Target className="w-8 h-8 text-slate-600 mx-auto mb-2" />
            <h4 className="text-sm font-semibold text-white">No Steps Added Yet</h4>
            <p className="text-xs text-slate-400 mt-1 max-w-sm mx-auto">
              Add your first test step to navigate to a page, click an element, input text, or verify expectations.
            </p>
            <button
              type="button"
              onClick={handleAddStep}
              className="mt-4 inline-flex items-center gap-1.5 px-3 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Add Step</span>
            </button>
          </div>
        ) : (
          <div className="space-y-3">
            {steps.map((step, idx) => {
              const actionDef = ACTION_DEFINITIONS.find((d) => d.value === step.action);
              const isFocused = focusedStepIndex === idx + 1;
              const selectedObject = availableObjects.find((o) => o.id === step.objectId);
              const isOrphanObject = actionDef?.requiresObject && step.objectId && !selectedObject;

              return (
                <div
                  key={step.id || idx}
                  ref={(el) => (stepRefs.current[idx + 1] = el)}
                  className={`p-4 rounded-xl border transition-all duration-300 ${
                    isFocused
                      ? 'bg-brand-950/40 border-brand-500 ring-2 ring-brand-500/30'
                      : 'bg-slate-800/80 border-slate-700/80 hover:border-slate-600'
                  }`}
                >
                  {/* Step Header */}
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-slate-700/60">
                    <div className="flex items-center gap-3">
                      <span className="w-6 h-6 rounded-full bg-slate-900 border border-slate-700 flex items-center justify-center text-xs font-bold font-mono text-brand-400">
                        {idx + 1}
                      </span>
                      <input
                        type="text"
                        value={step.name || ''}
                        onChange={(e) => handleUpdateStep(idx, { name: e.target.value })}
                        placeholder={`Step ${idx + 1} Description...`}
                        className="px-2.5 py-1 bg-slate-900/60 border border-slate-700/60 rounded-md text-xs text-white placeholder-slate-500 focus:outline-none focus:border-brand-500 font-medium sm:w-64"
                      />
                    </div>

                    <div className="flex items-center gap-1.5 self-end sm:self-auto">
                      <button
                        type="button"
                        onClick={() => handleMoveStep(idx, 'up')}
                        disabled={idx === 0}
                        className="p-1 rounded text-slate-400 hover:text-white hover:bg-slate-700/60 disabled:opacity-20 transition-colors"
                        title="Move step up"
                      >
                        <ChevronUp className="w-4 h-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => handleMoveStep(idx, 'down')}
                        disabled={idx === steps.length - 1}
                        className="p-1 rounded text-slate-400 hover:text-white hover:bg-slate-700/60 disabled:opacity-20 transition-colors"
                        title="Move step down"
                      >
                        <ChevronDown className="w-4 h-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => handleRemoveStep(idx)}
                        className="p-1 rounded text-slate-400 hover:text-red-400 hover:bg-red-500/10 transition-colors ml-1"
                        title="Delete step"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>

                  {/* Step Configuration Body */}
                  <div className="pt-3 grid grid-cols-1 md:grid-cols-12 gap-3.5 items-start">
                    {/* Action Selector */}
                    <div className="md:col-span-4 space-y-1">
                      <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                        Action
                      </label>
                      <select
                        value={step.action}
                        onChange={(e) => handleActionChange(idx, e.target.value as ActionType)}
                        className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-semibold text-white focus:outline-none focus:border-brand-500"
                      >
                        <optgroup label="Navigation">
                          <option value="OPEN_URL">Open URL</option>
                        </optgroup>
                        <optgroup label="Interaction">
                          <option value="CLICK">Click Element</option>
                          <option value="SET_TEXT">Set Text</option>
                          <option value="CLEAR_TEXT">Clear Text</option>
                        </optgroup>
                        <optgroup label="Assertion">
                          <option value="VERIFY_ELEMENT_VISIBLE">Verify Element Visible</option>
                          <option value="VERIFY_TEXT">Verify Text (Contains)</option>
                          <option value="VERIFY_TEXT_EQUALS">Verify Text Equals (Exact)</option>
                        </optgroup>
                      </select>
                      <p className="text-[10px] text-slate-500 italic line-clamp-1">
                        {actionDef?.desc}
                      </p>
                    </div>

                    {/* Object Repository Selector (when required) */}
                    {actionDef?.requiresObject && (
                      <div className="md:col-span-4 space-y-1">
                        <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider flex items-center justify-between">
                          <span>Target Web Object</span>
                          {isOrphanObject && (
                            <span className="text-[10px] font-bold text-red-400 bg-red-500/10 px-1.5 py-0.2 rounded border border-red-500/20">
                              Missing in Repo
                            </span>
                          )}
                        </label>
                        <select
                          value={step.objectId || ''}
                          onChange={(e) => handleUpdateStep(idx, { objectId: e.target.value })}
                          className={`w-full px-3 py-1.5 bg-slate-900 border rounded-lg text-xs font-medium text-white focus:outline-none ${
                            isOrphanObject
                              ? 'border-red-500 focus:border-red-500'
                              : 'border-slate-700 focus:border-brand-500'
                          }`}
                        >
                          <option value="">
                            {isLoadingObjects ? 'Loading objects...' : '-- Select an Object --'}
                          </option>
                          {availableObjects.map((obj) => (
                            <option key={obj.id} value={obj.id}>
                              {obj.name} {obj.category ? `[${obj.category}]` : ''}
                            </option>
                          ))}
                          {isOrphanObject && (
                            <option value={step.objectId} disabled>
                              ⚠️ Unresolved Object (ID: {step.objectId})
                            </option>
                          )}
                        </select>

                        {selectedObject && (
                          <div className="flex items-center gap-1.5 text-[10px] text-slate-400 font-mono line-clamp-1">
                            <span className="px-1 rounded bg-slate-900 border border-slate-700 text-brand-300">
                              {selectedObject.primaryStrategy}
                            </span>
                            <span className="truncate">{selectedObject.primaryValue}</span>
                          </div>
                        )}
                      </div>
                    )}

                    {/* Parameters Input */}
                    <div
                      className={
                        actionDef?.requiresObject ? 'md:col-span-4 space-y-1' : 'md:col-span-8 space-y-1'
                      }
                    >
                      {step.action === 'OPEN_URL' && (
                        <>
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider flex items-center gap-1">
                              <Globe className="w-3 h-3 text-slate-500" />
                              <span>Target URL</span>
                            </label>
                            <span className="text-[10px] text-purple-400 font-mono">Supports {'${var}'} or {'{var}'}</span>
                          </div>
                          <input
                            type="text"
                            value={step.parameters?.url || ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, url: e.target.value },
                              })
                            }
                            placeholder="https://example.com/login or ${url}"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </>
                      )}

                      {step.action === 'SET_TEXT' && (
                        <>
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider flex items-center gap-1">
                              <Type className="w-3 h-3 text-slate-500" />
                              <span>Input Text</span>
                            </label>
                            <span className="text-[10px] text-purple-400 font-mono">Supports {'${var}'} or {'{var}'}</span>
                          </div>
                          <input
                            type="text"
                            value={step.parameters?.text ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, text: e.target.value },
                              })
                            }
                            placeholder="e.g. test_user@example.com"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </>
                      )}

                      {(step.action === 'VERIFY_TEXT' || step.action === 'VERIFY_TEXT_EQUALS') && (
                        <>
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            {step.action === 'VERIFY_TEXT'
                              ? 'Expected Text (Substring)'
                              : 'Expected Exact Text'}
                          </label>
                          <input
                            type="text"
                            value={step.parameters?.expectedText ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, expectedText: e.target.value },
                              })
                            }
                            placeholder={
                              step.action === 'VERIFY_TEXT'
                                ? 'e.g. Welcome'
                                : 'e.g. Welcome, John Doe!'
                            }
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </>
                      )}

                      {(step.action === 'CLICK' ||
                        step.action === 'CLEAR_TEXT' ||
                        step.action === 'VERIFY_ELEMENT_VISIBLE') && (
                        <div className="pt-5 text-[11px] text-slate-500 italic">
                          No additional parameters required for this action.
                        </div>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* Discard Changes Confirmation Modal */}
      <ConfirmModal
        isOpen={showDiscardModal}
        title="Discard Unsaved Changes?"
        message="You have unsaved changes in this test case. If you leave now, these changes will be lost."
        confirmLabel="Discard Changes"
        cancelLabel="Keep Editing"
        isDanger={true}
        onConfirm={() => {
          setShowDiscardModal(false);
          onBack();
        }}
        onCancel={() => setShowDiscardModal(false)}
      />

      {/* Save Draft Warning Confirmation Modal */}
      <ConfirmModal
        isOpen={showDraftWarningModal}
        title="Save Incomplete Draft?"
        message={`This test case has ${validationResult?.errorCount || 0} validation error(s) (e.g. unresolved object references or invalid parameters). It cannot be executed until resolved.`}
        warningNote="The test case will be saved as an incomplete draft. Unresolved object references will remain linked for editing."
        confirmLabel="Save as Draft"
        cancelLabel="Keep Editing"
        isDanger={false}
        isLoading={isSubmitting}
        onConfirm={() => executeSave()}
        onCancel={() => setShowDraftWarningModal(false)}
      />

      {/* Execution Results Modal */}
      <ExecutionResultsModal
        isOpen={!!activeExecutionId}
        projectId={projectId}
        executionId={activeExecutionId}
        onClose={() => setActiveExecutionId(null)}
        onReRun={(_tcId, prevExec) => {
          let rerunSettings = executionSettings;
          if (prevExec && (prevExec.traceMode || prevExec.screenshotOnFailure !== undefined)) {
            rerunSettings = {
              captureScreenshotsOnFailure: prevExec.screenshotOnFailure !== false,
              captureScreenshotsBeforeStep: Boolean(prevExec.screenshotBeforeStep),
              captureScreenshotsAfterStep: Boolean(prevExec.screenshotAfterStep),
              captureFullPageScreenshots: Boolean(prevExec.fullPageScreenshot),
              traceRecordingMode: prevExec.traceMode || 'ON_FAILURE',
              browserEngine: prevExec.browser || executionSettings.browserEngine || 'CHROMIUM',
            };
          }
          handleExecuteCurrent(rerunSettings);
        }}
      />

      {/* Execution Settings Modal */}
      <ExecutionSettingsModal
        isOpen={isSettingsOpen}
        onClose={() => setIsSettingsOpen(false)}
        settings={executionSettings}
        onSettingsChange={handleSettingsChange}
      />
    </div>
  );
};

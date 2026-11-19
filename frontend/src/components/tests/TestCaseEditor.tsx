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
  category: 'Navigation' | 'Interaction' | 'Form Controls' | 'Browser Lifecycle' | 'Synchronization & Waits' | 'Assertion';
  requiresObject: boolean;
  desc: string;
}[] = [
  // Navigation
  { value: 'OPEN_URL', label: 'Open URL', category: 'Navigation', requiresObject: false, desc: 'Navigate browser to target address' },

  // Interaction
  { value: 'CLICK', label: 'Click Element', category: 'Interaction', requiresObject: true, desc: 'Click on a target web element' },
  { value: 'DOUBLE_CLICK', label: 'Double Click', category: 'Interaction', requiresObject: true, desc: 'Double-click on target web element' },
  { value: 'RIGHT_CLICK', label: 'Right Click (Context Menu)', category: 'Interaction', requiresObject: true, desc: 'Perform right-click on target element' },
  { value: 'HOVER', label: 'Hover', category: 'Interaction', requiresObject: true, desc: 'Hover mouse cursor over target element' },
  { value: 'DRAG_TO', label: 'Drag To', category: 'Interaction', requiresObject: true, desc: 'Drag element and drop onto destination element' },
  { value: 'SCROLL_PAGE', label: 'Scroll Page', category: 'Interaction', requiresObject: false, desc: 'Scroll viewport or target container element' },
  { value: 'SET_TEXT', label: 'Set Text', category: 'Interaction', requiresObject: true, desc: 'Input text into form field or element' },
  { value: 'CLEAR_TEXT', label: 'Clear Text', category: 'Interaction', requiresObject: true, desc: 'Clear existing text value from input' },
  { value: 'PRESS_KEY', label: 'Press Key / Shortcut', category: 'Interaction', requiresObject: false, desc: 'Send keyboard key or modifier shortcut (e.g. Enter, Tab, Control+A)' },

  // Form Controls
  { value: 'SELECT_OPTION', label: 'Select Option (Native)', category: 'Form Controls', requiresObject: true, desc: 'Select option(s) in a native <select> element' },
  { value: 'SELECT_CUSTOM_OPTION', label: 'Select Custom Option', category: 'Form Controls', requiresObject: false, desc: 'Trigger and select option in custom dropdown' },
  { value: 'CHECK', label: 'Check (Checkbox/Toggle)', category: 'Form Controls', requiresObject: true, desc: 'Ensure checkbox or toggle is checked' },
  { value: 'UNCHECK', label: 'Uncheck (Checkbox/Toggle)', category: 'Form Controls', requiresObject: true, desc: 'Ensure checkbox or toggle is unchecked' },
  { value: 'SET_CHECKED', label: 'Set Checked State', category: 'Form Controls', requiresObject: true, desc: 'Set boolean checked state idempotently' },
  { value: 'SELECT_RADIO', label: 'Select Radio Button', category: 'Form Controls', requiresObject: true, desc: 'Select radio button within a radio group' },
  { value: 'SET_RANGE_VALUE', label: 'Set Range Slider', category: 'Form Controls', requiresObject: true, desc: 'Set numeric value on <input type="range">' },
  { value: 'SET_COLOR', label: 'Set Color', category: 'Form Controls', requiresObject: true, desc: 'Set hex color on <input type="color">' },
  { value: 'SET_DATE_TIME', label: 'Set Date/Time', category: 'Form Controls', requiresObject: true, desc: 'Set ISO value on date, time, or datetime input' },
  { value: 'UPLOAD_FILE', label: 'Upload File (Direct Input)', category: 'Form Controls', requiresObject: true, desc: 'Upload file(s) or clear an <input type="file">' },

  // Browser Lifecycle
  { value: 'HANDLE_DIALOG', label: 'Handle Dialog (Alert / Confirm / Prompt)', category: 'Browser Lifecycle', requiresObject: false, desc: 'Handle browser dialog (alert, confirm, prompt, beforeunload)' },
  { value: 'SELECT_FILE_CHOOSER', label: 'Select File Chooser (Custom / Hidden UI)', category: 'Browser Lifecycle', requiresObject: true, desc: 'Intercept custom file picker button and set files' },
  { value: 'SWITCH_TAB', label: 'Switch Tab / Window', category: 'Browser Lifecycle', requiresObject: false, desc: 'Switch execution context to tab by index, title or URL regex' },
  { value: 'CLOSE_TAB', label: 'Close Tab', category: 'Browser Lifecycle', requiresObject: false, desc: 'Close tab by selector or active tab and deterministically revert' },
  { value: 'SWITCH_TO_MAIN_TAB', label: 'Switch to Main Tab', category: 'Browser Lifecycle', requiresObject: false, desc: 'Switch execution context back to primary main tab' },
  { value: 'SWITCH_FRAME', label: 'Switch Frame (Iframe / Frame)', category: 'Browser Lifecycle', requiresObject: false, desc: 'Switch active execution scope to an iframe by container object, index, name or URL' },
  { value: 'SWITCH_TO_PARENT_FRAME', label: 'Switch to Parent Frame', category: 'Browser Lifecycle', requiresObject: false, desc: 'Pop active frame scope back to parent frame or root document' },
  { value: 'DOWNLOAD_FILE', label: 'Download File', category: 'Browser Lifecycle', requiresObject: false, desc: 'Await and capture file download artifact triggered by action' },

  // Synchronization & Waits (Phase 6)
  { value: 'WAIT_FOR_ELEMENT_VISIBLE', label: 'Wait for Element Visible', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is attached and visible (Playwright native semantics)' },
  { value: 'WAIT_FOR_ELEMENT_HIDDEN', label: 'Wait for Element Hidden', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is detached from DOM or hidden' },
  { value: 'WAIT_FOR_ELEMENT_PRESENT', label: 'Wait for Element Present', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is attached in DOM (regardless of visibility)' },
  { value: 'WAIT_FOR_ELEMENT_ABSENT', label: 'Wait for Element Absent', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is completely detached from DOM' },
  { value: 'WAIT_FOR_ELEMENT_ENABLED', label: 'Wait for Element Enabled', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is visible and enabled (no disabled attribute or aria-disabled)' },
  { value: 'WAIT_FOR_ELEMENT_DISABLED', label: 'Wait for Element Disabled', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element has disabled attribute or aria-disabled="true"' },
  { value: 'WAIT_FOR_ELEMENT_STABLE', label: 'Wait for Element Stable', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element bounding box coordinates remain unchanged over stability window' },
  { value: 'WAIT_FOR_TEXT', label: 'Wait for Text', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element text contains or equals expected string' },
  { value: 'WAIT_FOR_ATTRIBUTE', label: 'Wait for Attribute', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until attribute is present, equals value, contains substring, or is absent' },
  { value: 'WAIT_FOR_URL', label: 'Wait for URL', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait until page URL matches substring, exact URL, or regex pattern (supports SPAs)' },
  { value: 'WAIT_FOR_PAGE_READINESS', label: 'Wait for Page Readiness', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait for lifecycle load state: DOMCONTENTLOADED, LOAD, or NETWORKIDLE' },
  { value: 'WAIT_FOR_FUNCTION', label: 'Wait for Function', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait until JavaScript boolean predicate expression evaluates to truthy' },
  { value: 'WAIT_FOR_NETWORK_RESPONSE', label: 'Wait for Network Response', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait for HTTP response matching URL pattern, HTTP method, and status' },

  // Assertion
  { value: 'VERIFY_ELEMENT_VISIBLE', label: 'Verify Element Visible', category: 'Assertion', requiresObject: true, desc: 'Assert element is rendered and visible' },
  { value: 'VERIFY_TEXT', label: 'Verify Text (Contains)', category: 'Assertion', requiresObject: true, desc: 'Assert element text contains expected substring' },
  { value: 'VERIFY_TEXT_EQUALS', label: 'Verify Text Equals (Exact)', category: 'Assertion', requiresObject: true, desc: 'Assert element text exactly matches expected' },
  { value: 'VERIFY_CHECKED', label: 'Verify Checked', category: 'Assertion', requiresObject: true, desc: 'Assert checkbox or toggle is checked' },
  { value: 'VERIFY_NOT_CHECKED', label: 'Verify Not Checked', category: 'Assertion', requiresObject: true, desc: 'Assert checkbox or toggle is unchecked' },
  { value: 'VERIFY_RADIO_SELECTED', label: 'Verify Radio Selected', category: 'Assertion', requiresObject: true, desc: 'Assert radio button is selected' },
  { value: 'VERIFY_RADIO_NOT_SELECTED', label: 'Verify Radio Not Selected', category: 'Assertion', requiresObject: true, desc: 'Assert radio button is not selected' },
  { value: 'VERIFY_SELECTED_OPTION', label: 'Verify Selected Option(s)', category: 'Assertion', requiresObject: true, desc: 'Assert selected option value(s) or label(s)' },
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
    } else if (newAction === 'PRESS_KEY') {
      newParams = { key: existingParams.key || 'Enter' };
    } else if (newAction === 'DRAG_TO') {
      newParams = { destinationObjectId: existingParams.destinationObjectId || '', force: false };
    } else if (newAction === 'SCROLL_PAGE') {
      newParams = { direction: existingParams.direction || 'DOWN', amount: existingParams.amount || 500 };
    }

    const retainsOptionalObject = newAction === 'PRESS_KEY' || newAction === 'SCROLL_PAGE';
    const nextObjectId = def?.requiresObject
      ? steps[index].objectId || (availableObjects.length > 0 ? availableObjects[0].id : '')
      : (retainsOptionalObject ? steps[index].objectId : undefined);

    handleUpdateStep(index, {
      action: newAction,
      objectId: nextObjectId,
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
                          <option value="DOUBLE_CLICK">Double Click</option>
                          <option value="RIGHT_CLICK">Right Click (Context Menu)</option>
                          <option value="HOVER">Hover</option>
                          <option value="DRAG_TO">Drag To</option>
                          <option value="SCROLL_PAGE">Scroll Page</option>
                          <option value="SET_TEXT">Set Text</option>
                          <option value="CLEAR_TEXT">Clear Text</option>
                          <option value="PRESS_KEY">Press Key / Shortcut</option>
                        </optgroup>
                        <optgroup label="Form Controls">
                          <option value="SELECT_OPTION">Select Option (Native)</option>
                          <option value="SELECT_CUSTOM_OPTION">Select Custom Option</option>
                          <option value="CHECK">Check (Checkbox/Toggle)</option>
                          <option value="UNCHECK">Uncheck (Checkbox/Toggle)</option>
                          <option value="SET_CHECKED">Set Checked State</option>
                          <option value="SELECT_RADIO">Select Radio Button</option>
                          <option value="SET_RANGE_VALUE">Set Range Slider</option>
                          <option value="SET_COLOR">Set Color</option>
                          <option value="SET_DATE_TIME">Set Date/Time</option>
                          <option value="UPLOAD_FILE">Upload File (Direct Input)</option>
                        </optgroup>
                        <optgroup label="Browser Lifecycle">
                          <option value="HANDLE_DIALOG">Handle Dialog (Alert / Confirm / Prompt)</option>
                          <option value="SELECT_FILE_CHOOSER">Select File Chooser (Custom / Hidden UI)</option>
                          <option value="SWITCH_TAB">Switch Tab / Window</option>
                          <option value="CLOSE_TAB">Close Tab</option>
                          <option value="SWITCH_TO_MAIN_TAB">Switch to Main Tab</option>
                          <option value="SWITCH_FRAME">Switch Frame (Iframe / Frame)</option>
                          <option value="SWITCH_TO_PARENT_FRAME">Switch to Parent Frame</option>
                          <option value="DOWNLOAD_FILE">Download File</option>
                        </optgroup>
                        <optgroup label="Assertion">
                          <option value="VERIFY_ELEMENT_VISIBLE">Verify Element Visible</option>
                          <option value="VERIFY_TEXT">Verify Text (Contains)</option>
                          <option value="VERIFY_TEXT_EQUALS">Verify Text Equals (Exact)</option>
                          <option value="VERIFY_CHECKED">Verify Checked</option>
                          <option value="VERIFY_NOT_CHECKED">Verify Not Checked</option>
                          <option value="VERIFY_RADIO_SELECTED">Verify Radio Selected</option>
                          <option value="VERIFY_RADIO_NOT_SELECTED">Verify Radio Not Selected</option>
                          <option value="VERIFY_SELECTED_OPTION">Verify Selected Option(s)</option>
                        </optgroup>
                        <optgroup label="Synchronization & Waits">
                          <option value="WAIT_FOR_ELEMENT_VISIBLE">Wait for Element Visible</option>
                          <option value="WAIT_FOR_ELEMENT_HIDDEN">Wait for Element Hidden</option>
                          <option value="WAIT_FOR_ELEMENT_PRESENT">Wait for Element Present</option>
                          <option value="WAIT_FOR_ELEMENT_ABSENT">Wait for Element Absent</option>
                          <option value="WAIT_FOR_ELEMENT_ENABLED">Wait for Element Enabled</option>
                          <option value="WAIT_FOR_ELEMENT_DISABLED">Wait for Element Disabled</option>
                          <option value="WAIT_FOR_ELEMENT_STABLE">Wait for Element Stable</option>
                          <option value="WAIT_FOR_TEXT">Wait for Text</option>
                          <option value="WAIT_FOR_ATTRIBUTE">Wait for Attribute</option>
                          <option value="WAIT_FOR_URL">Wait for URL</option>
                          <option value="WAIT_FOR_PAGE_READINESS">Wait for Page Readiness</option>
                          <option value="WAIT_FOR_FUNCTION">Wait for Function (JS Predicate)</option>
                          <option value="WAIT_FOR_NETWORK_RESPONSE">Wait for Network Response</option>
                        </optgroup>
                      </select>
                      <p className="text-[10px] text-slate-500 italic line-clamp-1">
                        {actionDef?.desc}
                      </p>
                    </div>

                    {/* Object Repository Selector (when required or optional) */}
                    {(actionDef?.requiresObject || step.action === 'PRESS_KEY' || step.action === 'SCROLL_PAGE' || step.action === 'HANDLE_DIALOG' || step.action === 'DOWNLOAD_FILE' || step.action === 'SWITCH_FRAME' || step.action === 'WAIT_FOR_NETWORK_RESPONSE') && (
                      <div className="md:col-span-4 space-y-1">
                        <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider flex items-center justify-between">
                          <span>Target Web Object {actionDef?.requiresObject ? '' : '(Optional Trigger / Container)'}</span>
                          {isOrphanObject && (
                            <span className="text-[10px] font-bold text-red-400 bg-red-500/10 px-1.5 py-0.2 rounded border border-red-500/20">
                              Missing in Repo
                            </span>
                          )}
                        </label>
                        <select
                          value={step.objectId || ''}
                          onChange={(e) => handleUpdateStep(idx, { objectId: e.target.value || undefined })}
                          className={`w-full px-3 py-1.5 bg-slate-900 border rounded-lg text-xs font-medium text-white focus:outline-none ${
                            isOrphanObject
                              ? 'border-red-500 focus:border-red-500'
                              : 'border-slate-700 focus:border-brand-500'
                          }`}
                        >
                          <option value="">
                            {isLoadingObjects
                              ? 'Loading objects...'
                              : (actionDef?.requiresObject ? '-- Select an Object --' : '-- No Target Object (Page / Viewport Level) --')}
                          </option>
                          {availableObjects.map((obj) => (
                            <option key={obj.id} value={obj.id}>
                              {obj.name} {obj.isIframeContainer ? '[Container]' : ''} {obj.category ? `[${obj.category}]` : ''}
                            </option>
                          ))}
                          {isOrphanObject && (
                            <option value={step.objectId} disabled>
                              ⚠️ Unresolved Object (ID: {step.objectId})
                            </option>
                          )}
                        </select>

                        {selectedObject && (
                          <div className="space-y-1">
                            <div className="flex items-center gap-1.5 text-[10px] text-slate-400 font-mono line-clamp-1">
                              {selectedObject.isIframeContainer && (
                                <span className="px-1 rounded bg-purple-900/60 border border-purple-600 text-purple-300 font-bold">
                                  Container
                                </span>
                              )}
                              {selectedObject.targetScope === 'EXPLICIT_FRAME_ANCESTRY' && (
                                <span className="px-1 rounded bg-blue-900/60 border border-blue-600 text-blue-300 font-bold">
                                  In-Frame
                                </span>
                              )}
                              <span className="px-1 rounded bg-slate-900 border border-slate-700 text-brand-300">
                                {selectedObject.primaryStrategy}
                              </span>
                              <span className="truncate">{selectedObject.primaryValue}</span>
                            </div>
                            {selectedObject.isIframeContainer && step.action !== 'SWITCH_FRAME' && (
                              <p className="text-[10px] text-amber-400 bg-amber-500/10 px-1.5 py-0.5 rounded border border-amber-500/20 font-semibold">
                                ⚠️ Container objects cannot be interacted with directly. Target with SWITCH_FRAME instead.
                              </p>
                            )}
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
                        <div className="space-y-2">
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
                          <div className="flex items-center gap-4 pt-0.5">
                            <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.append)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, append: e.target.checked },
                                  })
                                }
                                className="rounded border-slate-700 bg-slate-900 text-brand-500 focus:ring-0"
                              />
                              <span>Append</span>
                            </label>
                            <div className="flex items-center gap-1.5 text-xs text-slate-300">
                              <span>Delay:</span>
                              <input
                                type="number"
                                min="0"
                                step="10"
                                value={step.parameters?.typingDelayMs ?? 0}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      typingDelayMs: Math.max(0, parseInt(e.target.value, 10) || 0),
                                    },
                                  })
                                }
                                className="w-14 px-1.5 py-0.5 bg-slate-900 border border-slate-700 rounded text-xs text-white text-center focus:outline-none focus:border-brand-500"
                              />
                              <span className="text-slate-500 text-[10px]">ms</span>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_OPTION' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Selection Strategy
                          </label>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-slate-400">By Value:</span>
                              <input
                                type="text"
                                value={step.parameters?.optionValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, optionValue: e.target.value, optionValues: undefined },
                                  })
                                }
                                placeholder="e.g. US"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-slate-400">By Label:</span>
                              <input
                                type="text"
                                value={step.parameters?.optionLabel ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, optionLabel: e.target.value, optionLabels: undefined },
                                  })
                                }
                                placeholder="e.g. United States"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-slate-400">By Index (0-based):</span>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.optionIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionIndex: e.target.value === '' ? undefined : parseInt(e.target.value, 10),
                                    },
                                  })
                                }
                                placeholder="e.g. 1"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-slate-400">Multi-select Values (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.optionValues) ? step.parameters.optionValues.join(', ') : ''}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionValues: arr.length > 0 ? arr : undefined,
                                      optionValue: undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. java, python"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_CUSTOM_OPTION' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Trigger Object <span className="text-red-400">*</span>
                            </label>
                            <select
                              value={step.parameters?.triggerObjectId || ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, triggerObjectId: e.target.value },
                                })
                              }
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                            >
                              <option value="">-- Select Dropdown Trigger --</option>
                              {availableObjects.map((obj) => (
                                <option key={obj.id} value={obj.id}>
                                  {obj.name}
                                </option>
                              ))}
                            </select>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-slate-400">Option Object (Preferred):</span>
                              <select
                                value={step.parameters?.optionObjectId || ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionObjectId: e.target.value,
                                      optionText: undefined,
                                    },
                                  })
                                }
                                className="w-full px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="">-- None / Use Text --</option>
                                {availableObjects.map((obj) => (
                                  <option key={obj.id} value={obj.id}>
                                    {obj.name}
                                  </option>
                                ))}
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-slate-400">Option Text (Accessible):</span>
                              <input
                                type="text"
                                value={step.parameters?.optionText ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionText: e.target.value,
                                      optionObjectId: undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. India"
                                className="w-full px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-slate-400">Search Query (Optional):</span>
                              <input
                                type="text"
                                value={step.parameters?.searchQuery ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, searchQuery: e.target.value },
                                  })
                                }
                                placeholder="e.g. Ind"
                                className="w-full px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-slate-400">Portal Root (Optional):</span>
                              <input
                                type="text"
                                value={step.parameters?.portalRoot ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, portalRoot: e.target.value },
                                  })
                                }
                                placeholder="e.g. .MuiAutocomplete-popper"
                                className="w-full px-2 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.isMultiSelect)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, isMultiSelect: e.target.checked },
                                  })
                                }
                                className="rounded border-slate-700 bg-slate-900 text-brand-500 focus:ring-0"
                              />
                              <span>Keep Menu Open (Multi-Select)</span>
                            </label>
                            <div className="flex items-center gap-1 text-xs text-slate-300">
                              <span className="text-[10px] text-slate-400">Timeout:</span>
                              <input
                                type="number"
                                min="500"
                                step="500"
                                value={step.parameters?.timeoutMs ?? 5000}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                  })
                                }
                                className="w-16 px-1.5 py-0.5 bg-slate-900 border border-slate-700 rounded text-xs text-white text-center focus:outline-none focus:border-brand-500"
                              />
                              <span className="text-slate-500 text-[10px]">ms</span>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_CHECKED' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Desired State
                          </label>
                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer">
                              <input
                                type="radio"
                                name={`checked-${idx}`}
                                checked={step.parameters?.checked !== false}
                                onChange={() =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, checked: true },
                                  })
                                }
                                className="text-brand-500 bg-slate-900 border-slate-700"
                              />
                              <span>Checked (True)</span>
                            </label>
                            <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer">
                              <input
                                type="radio"
                                name={`checked-${idx}`}
                                checked={step.parameters?.checked === false}
                                onChange={() =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, checked: false },
                                  })
                                }
                                className="text-brand-500 bg-slate-900 border-slate-700"
                              />
                              <span>Unchecked (False)</span>
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_RANGE_VALUE' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Target Range Value
                          </label>
                          <input
                            type="number"
                            step="any"
                            value={step.parameters?.value ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, value: e.target.value },
                              })
                            }
                            placeholder="e.g. 50"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'SET_COLOR' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Hex Color (#rrggbb)
                          </label>
                          <div className="flex items-center gap-2">
                            <input
                              type="color"
                              value={step.parameters?.value?.startsWith('#') ? step.parameters.value : '#3b82f6'}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, value: e.target.value },
                                })
                              }
                              className="w-8 h-8 rounded border border-slate-700 bg-slate-900 cursor-pointer p-0.5"
                            />
                            <input
                              type="text"
                              value={step.parameters?.value ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, value: e.target.value },
                                })
                              }
                              placeholder="#3b82f6"
                              className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_DATE_TIME' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Date / Time ISO Value
                          </label>
                          <input
                            type="text"
                            value={step.parameters?.value ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, value: e.target.value },
                              })
                            }
                            placeholder="YYYY-MM-DD or HH:mm or YYYY-MM-DDTHH:mm"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'UPLOAD_FILE' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            File Upload Configuration (Project-relative inside resources/)
                          </label>

                          {(step.parameters?.recordedFileName || step.parameters?.recordedFileNames) && !step.parameters?.filePath && (!step.parameters?.filePaths || step.parameters?.filePaths.length === 0) && !step.parameters?.clear && (
                            <div className="p-2 bg-amber-500/10 border border-amber-500/30 rounded text-[11px] text-amber-300">
                              <span className="font-semibold">Recorded local file:</span> {String(step.parameters?.recordedFileName || (step.parameters?.recordedFileNames as string[] || []).join(', '))} (Unassociated).
                              <br/>
                              Please place the resource file in the project's <code className="px-1 py-0.5 bg-slate-900 rounded text-amber-200">resources/</code> folder and specify its relative path below.
                            </div>
                          )}

                          <div className="flex items-center gap-4 text-xs text-slate-300">
                            <label className="flex items-center gap-1.5 cursor-pointer">
                              <input
                                type="radio"
                                name={`upload-mode-${step.id}`}
                                checked={!step.parameters?.clear && !Array.isArray(step.parameters?.filePaths)}
                                onChange={() => {
                                  const { clear, filePaths, ...rest } = step.parameters || {};
                                  handleUpdateStep(idx, {
                                    parameters: { ...rest, filePath: step.parameters?.filePath || '' },
                                  });
                                }}
                                className="accent-brand-500"
                              />
                              Single File
                            </label>
                            <label className="flex items-center gap-1.5 cursor-pointer">
                              <input
                                type="radio"
                                name={`upload-mode-${step.id}`}
                                checked={!step.parameters?.clear && Array.isArray(step.parameters?.filePaths)}
                                onChange={() => {
                                  const { clear, filePath, ...rest } = step.parameters || {};
                                  const initialPaths = filePath ? [filePath] : [];
                                  handleUpdateStep(idx, {
                                    parameters: { ...rest, filePaths: initialPaths },
                                  });
                                }}
                                className="accent-brand-500"
                              />
                              Multiple Files
                            </label>
                            <label className="flex items-center gap-1.5 cursor-pointer">
                              <input
                                type="radio"
                                name={`upload-mode-${step.id}`}
                                checked={Boolean(step.parameters?.clear)}
                                onChange={() => {
                                  const { filePath, filePaths, ...rest } = step.parameters || {};
                                  handleUpdateStep(idx, {
                                    parameters: { ...rest, clear: true },
                                  });
                                }}
                                className="accent-brand-500"
                              />
                              Clear Selection
                            </label>
                          </div>

                          {!step.parameters?.clear && !Array.isArray(step.parameters?.filePaths) && (
                            <div>
                              <span className="text-[10px] text-slate-400">File Path (relative to resources/):</span>
                              <input
                                type="text"
                                value={step.parameters?.filePath ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, filePath: e.target.value },
                                  })
                                }
                                placeholder="documents/sample.pdf or ${filePath}"
                                className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          {!step.parameters?.clear && Array.isArray(step.parameters?.filePaths) && (
                            <div>
                              <span className="text-[10px] text-slate-400">File Paths (one per line or comma-separated):</span>
                              <textarea
                                rows={2}
                                value={(step.parameters?.filePaths || []).join('\n')}
                                onChange={(e) => {
                                  const lines = e.target.value.split(/[\n,]/).map(s => s.trim()).filter(Boolean);
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, filePaths: lines },
                                  });
                                }}
                                placeholder="documents/file1.pdf&#10;documents/file2.pdf"
                                className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          {Boolean(step.parameters?.clear) && (
                            <p className="text-xs text-amber-400 bg-amber-950/30 border border-amber-900/50 rounded p-2">
                              This step will clear any currently selected files on the target &lt;input type="file"&gt;.
                            </p>
                          )}
                        </div>
                      )}

                      {step.action === 'VERIFY_SELECTED_OPTION' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Expected Selection (Choose Single or Multi)
                          </label>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-slate-400">Single Value:</span>
                              <input
                                type="text"
                                value={step.parameters?.expectedValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedValue: e.target.value || undefined,
                                      expectedLabel: undefined,
                                      expectedValues: undefined,
                                      expectedLabels: undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. US"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-slate-400">Single Label:</span>
                              <input
                                type="text"
                                value={step.parameters?.expectedLabel ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedLabel: e.target.value || undefined,
                                      expectedValue: undefined,
                                      expectedValues: undefined,
                                      expectedLabels: undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. United States"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-slate-400">Multi Values (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.expectedValues) ? step.parameters.expectedValues.join(', ') : ''}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedValues: arr,
                                      expectedValue: undefined,
                                      expectedLabel: undefined,
                                      expectedLabels: undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. java, python"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-slate-400">Multi Labels (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.expectedLabels) ? step.parameters.expectedLabels.join(', ') : ''}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedLabels: arr,
                                      expectedValue: undefined,
                                      expectedLabel: undefined,
                                      expectedValues: undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. Java, Python"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer pt-1">
                            <input
                              type="checkbox"
                              checked={Boolean(step.parameters?.matchExactOrder)}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, matchExactOrder: e.target.checked },
                                })
                              }
                              className="rounded border-slate-700 bg-slate-900 text-brand-500 focus:ring-0"
                            />
                            <span>Match Exact Order (for multi-select)</span>
                          </label>
                        </div>
                      )}

                      {step.action === 'PRESS_KEY' && (
                        <div className="space-y-1">
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                              Key or Modifier Shortcut <span className="text-red-400">*</span>
                            </label>
                            <span className="text-[10px] text-slate-500">
                              e.g. Enter, Tab, Escape, Control+A, Shift+Tab
                            </span>
                          </div>
                          <input
                            type="text"
                            value={step.parameters?.key ?? 'Enter'}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, key: e.target.value },
                              })
                            }
                            placeholder="Enter, Tab, Control+A, Shift+Tab, ArrowDown, F1-F12"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'DRAG_TO' && (
                        <div className="space-y-3">
                          <div className="space-y-1">
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                              Destination Object (Drop Target) <span className="text-red-400">*</span>
                            </label>
                            <select
                              value={step.parameters?.destinationObjectId ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, destinationObjectId: e.target.value },
                                })
                              }
                              className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white focus:outline-none focus:border-brand-500"
                            >
                              <option value="">-- Select Destination Object --</option>
                              {availableObjects.map((obj) => (
                                <option key={obj.id} value={obj.id}>
                                  {obj.name} ({obj.id})
                                </option>
                              ))}
                            </select>
                          </div>
                          <div className="flex items-center gap-2">
                            <input
                              type="checkbox"
                              id={`force-drag-${idx}`}
                              checked={Boolean(step.parameters?.force)}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, force: e.target.checked },
                                })
                              }
                              className="rounded border-slate-700 bg-slate-900 text-brand-500 focus:ring-0"
                            />
                            <label htmlFor={`force-drag-${idx}`} className="text-xs text-slate-300">
                              Force Drag (bypass hit-testing)
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'SCROLL_PAGE' && (
                        <div className="space-y-3">
                          <div className="grid grid-cols-2 gap-2">
                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                                Direction
                              </label>
                              <select
                                value={step.parameters?.direction ?? 'DOWN'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, direction: e.target.value },
                                  })
                                }
                                className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="DOWN">Down (Default)</option>
                                <option value="UP">Up</option>
                                <option value="RIGHT">Right</option>
                                <option value="LEFT">Left</option>
                              </select>
                            </div>
                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                                Distance (Pixels)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.amount ?? 500}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      amount: parseInt(e.target.value) || 0,
                                    },
                                  })
                                }
                                className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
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

                      {step.action === 'HANDLE_DIALOG' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Operation
                              </label>
                              <select
                                value={step.parameters?.operation ?? 'ACCEPT'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, operation: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="ACCEPT">Accept (OK / Yes)</option>
                                <option value="DISMISS">Dismiss (Cancel / No)</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Dialog Type (Expected)
                              </label>
                              <select
                                value={step.parameters?.dialogType ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, dialogType: e.target.value || undefined },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="">Any Dialog Type</option>
                                <option value="ALERT">Alert</option>
                                <option value="CONFIRM">Confirm</option>
                                <option value="PROMPT">Prompt</option>
                                <option value="BEFOREUNLOAD">BeforeUnload</option>
                              </select>
                            </div>
                          </div>

                          <div className="grid grid-cols-3 gap-2">
                            <div className="col-span-2">
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Expected Message (Optional)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedMessage ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedMessage: e.target.value || undefined },
                                  })
                                }
                                placeholder="Expected message or regex..."
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Match Mode
                              </label>
                              <select
                                value={step.parameters?.messageMatchMode ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, messageMatchMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">Contains</option>
                                <option value="EQUALS">Exact (Equals)</option>
                                <option value="REGEX">Regular Expression</option>
                              </select>
                            </div>
                          </div>

                          {(!step.parameters?.dialogType || step.parameters?.dialogType === 'PROMPT') && (
                            <div className="grid grid-cols-3 gap-2 items-center">
                              <div className="col-span-2">
                                <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                  Prompt Response Text
                                </label>
                                <input
                                  type={step.parameters?.isSensitive ? 'password' : 'text'}
                                  value={step.parameters?.promptText ?? ''}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, promptText: e.target.value },
                                    })
                                  }
                                  placeholder="Text to submit into prompt..."
                                  className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                              <div className="pt-4">
                                <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer">
                                  <input
                                    type="checkbox"
                                    checked={Boolean(step.parameters?.isSensitive)}
                                    onChange={(e) =>
                                      handleUpdateStep(idx, {
                                        parameters: { ...step.parameters, isSensitive: e.target.checked },
                                      })
                                    }
                                    className="rounded border-slate-700 bg-slate-900 text-brand-500 focus:ring-0"
                                  />
                                  <span>Mask in Logs</span>
                                </label>
                              </div>
                            </div>
                          )}

                          <div className="text-[10px] text-slate-500 italic">
                            {step.objectId
                              ? 'Atomic mode: clicks trigger object and handles the triggered dialog in a single step.'
                              : 'Pre-armed mode: arms expectation for step N+1 before navigation or asynchronous triggers.'}
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_FILE_CHOOSER' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Project Resource File Path(s)
                          </label>
                          <input
                            type="text"
                            value={
                              Array.isArray(step.parameters?.filePaths)
                                ? step.parameters.filePaths.join(', ')
                                : step.parameters?.filePath ?? ''
                            }
                            onChange={(e) => {
                              const val = e.target.value;
                              if (val.includes(',')) {
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    filePaths: val.split(',').map((p) => p.trim()).filter(Boolean),
                                    filePath: undefined,
                                  },
                                });
                              } else {
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    filePath: val,
                                    filePaths: undefined,
                                  },
                                });
                              }
                            }}
                            placeholder="e.g. data/upload.csv or data/doc1.pdf, data/doc2.pdf"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                          <p className="text-[10px] text-slate-500 italic">
                            Clicks the trigger object to intercept Playwright's FileChooser event and supplies staged files.
                          </p>
                        </div>
                      )}

                      {step.action === 'SWITCH_TAB' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Tab Index (0-based)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.tabIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      tabIndex: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. 1"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div className="col-span-2">
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Window Title (Substring)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.title ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, title: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. Checkout Confirmation"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              URL Regex Pattern (Optional)
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.urlPattern ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, urlPattern: e.target.value || undefined },
                                })
                              }
                              placeholder="e.g. .*popup.*"
                              className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'CLOSE_TAB' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                            Tab ID (Optional)
                          </label>
                          <input
                            type="text"
                            value={step.parameters?.tabId ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, tabId: e.target.value || undefined },
                              })
                            }
                            placeholder="Leave blank to close active tab"
                            className="w-full px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                          <p className="text-[10px] text-slate-500 italic">
                            Closes the tab and deterministically reverts active context (to 'main' or oldest open secondary tab).
                          </p>
                        </div>
                      )}

                      {step.action === 'DOWNLOAD_FILE' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Expected Filename
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedFilename ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedFilename: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. report.pdf"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Expected Extension
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedExtension ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedExtension: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. pdf, csv"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>

                          <div className="grid grid-cols-3 gap-2 items-center">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Min Size (Bytes)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.minSizeBytes ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      minSizeBytes: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="0"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Max Size (Bytes)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.maxSizeBytes ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      maxSizeBytes: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="No limit"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div className="pt-4">
                              <label className="flex items-center gap-1.5 text-xs text-slate-300 cursor-pointer">
                                <input
                                  type="checkbox"
                                  checked={step.parameters?.verifyNotEmpty !== false}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, verifyNotEmpty: e.target.checked },
                                    })
                                  }
                                  className="rounded border-slate-700 bg-slate-900 text-brand-500 focus:ring-0"
                                />
                                <span>Verify Non-Empty</span>
                              </label>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SWITCH_FRAME' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Frame Index (0-based)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.frameIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      frameIndex: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. 0"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Frame Name / ID
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.frameName ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, frameName: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. payment-frame"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                URL Pattern (Regex)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.urlPattern ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, urlPattern: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. .*checkout.*"
                                className="w-full px-2.5 py-1 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <p className="text-[10px] text-slate-500 italic">
                            Specify either a container Target Object above OR one of Frame Index, Frame Name, or URL Pattern. Criteria are mutually exclusive.
                          </p>
                        </div>
                      )}

                      {step.action === 'SWITCH_TO_PARENT_FRAME' && (
                        <div className="py-1">
                          <p className="text-[11px] text-slate-400 italic">
                            Pops the active frame scope back to the immediate parent frame, or no-op if already at document root.
                          </p>
                        </div>
                      )}

                      {/* Phase 6: Synchronization & Waits */}
                      {(step.action === 'WAIT_FOR_ELEMENT_VISIBLE' ||
                        step.action === 'WAIT_FOR_ELEMENT_HIDDEN' ||
                        step.action === 'WAIT_FOR_ELEMENT_PRESENT' ||
                        step.action === 'WAIT_FOR_ELEMENT_ABSENT' ||
                        step.action === 'WAIT_FOR_ELEMENT_ENABLED' ||
                        step.action === 'WAIT_FOR_ELEMENT_DISABLED') && (
                        <div>
                          <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                            Timeout (ms)
                          </label>
                          <input
                            type="number"
                            min="100"
                            step="500"
                            value={step.parameters?.timeoutMs ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: {
                                  ...step.parameters,
                                  timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                },
                              })
                            }
                            placeholder="10000"
                            className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_ELEMENT_STABLE' && (
                        <div className="grid grid-cols-2 gap-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Stability Window (ms)
                            </label>
                            <input
                              type="number"
                              min="50"
                              max="1000"
                              step="50"
                              value={step.parameters?.stabilityWindowMs ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    stabilityWindowMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                  },
                                })
                              }
                              placeholder="200"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Timeout (ms)
                            </label>
                            <input
                              type="number"
                              min="100"
                              step="500"
                              value={step.parameters?.timeoutMs ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                  },
                                })
                              }
                              placeholder="10000"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_TEXT' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Expected Text
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.expectedText ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, expectedText: e.target.value },
                                })
                              }
                              placeholder="e.g. Completed or Order #1234"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Match Type
                              </label>
                              <select
                                value={step.parameters?.matchType ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, matchType: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">Contains (Substring)</option>
                                <option value="EQUALS">Equals (Exact)</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="10000"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-slate-300">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.caseSensitive)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, caseSensitive: e.target.checked },
                                  })
                                }
                                className="rounded border-slate-700 bg-slate-900 text-brand-500"
                              />
                              Case Sensitive
                            </label>
                            <label className="flex items-center gap-1.5 text-xs text-slate-300">
                              <input
                                type="checkbox"
                                checked={step.parameters?.trimWhitespace !== false}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, trimWhitespace: e.target.checked },
                                  })
                                }
                                className="rounded border-slate-700 bg-slate-900 text-brand-500"
                              />
                              Trim Whitespace
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_ATTRIBUTE' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Attribute Name
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.attributeName ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, attributeName: e.target.value },
                                  })
                                }
                                placeholder="e.g. class, data-status, aria-expanded"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Expected Value
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedValue: e.target.value },
                                  })
                                }
                                placeholder="e.g. active, true"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Match Type
                              </label>
                              <select
                                value={step.parameters?.matchType ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, matchType: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">Equals Value</option>
                                <option value="CONTAINS">Contains Substring</option>
                                <option value="ABSENT">Absent / Removed</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="10000"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_URL' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Target URL / Pattern
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.url ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, url: e.target.value },
                                })
                              }
                              placeholder="e.g. /dashboard or https://example.com/checkout"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Match Type
                              </label>
                              <select
                                value={step.parameters?.matchType ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, matchType: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">Contains Substring</option>
                                <option value="EQUALS">Exact URL</option>
                                <option value="REGEX">Regular Expression</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="15000"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_PAGE_READINESS' && (
                        <div className="grid grid-cols-2 gap-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Lifecycle Load State
                            </label>
                            <select
                              value={step.parameters?.state ?? 'DOMCONTENTLOADED'}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, state: e.target.value },
                                })
                              }
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                            >
                              <option value="DOMCONTENTLOADED">DOMContentLoaded (DOM parsed)</option>
                              <option value="LOAD">Load (All assets loaded)</option>
                              <option value="NETWORKIDLE">Network Idle (500ms inactivity)</option>
                            </select>
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              Timeout (ms)
                            </label>
                            <input
                              type="number"
                              min="100"
                              step="500"
                              value={step.parameters?.timeoutMs ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                  },
                                })
                              }
                              placeholder="30000"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_FUNCTION' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              JavaScript Boolean Predicate
                            </label>
                            <textarea
                              rows={2}
                              value={step.parameters?.predicate ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, predicate: e.target.value },
                                })
                              }
                              placeholder="() => window.__APP_READY__ === true"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Polling Interval (ms)
                              </label>
                              <input
                                type="number"
                                min="25"
                                max="2000"
                                step="25"
                                value={step.parameters?.pollingIntervalMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      pollingIntervalMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="100"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="10000"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_NETWORK_RESPONSE' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                              URL Pattern (glob or substring)
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.urlPattern ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, urlPattern: e.target.value },
                                })
                              }
                              placeholder="e.g. /api/orders* or **/graphql"
                              className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                HTTP Method
                              </label>
                              <select
                                value={step.parameters?.httpMethod ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, httpMethod: e.target.value || undefined },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white focus:outline-none focus:border-brand-500"
                              >
                                <option value="">ANY</option>
                                <option value="GET">GET</option>
                                <option value="POST">POST</option>
                                <option value="PUT">PUT</option>
                                <option value="DELETE">DELETE</option>
                                <option value="PATCH">PATCH</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Expected Status
                              </label>
                              <input
                                type="number"
                                min="100"
                                max="599"
                                value={step.parameters?.expectedStatus ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedStatus: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. 200"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="15000"
                                className="w-full px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded text-xs text-white placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <p className="text-[10px] text-slate-500 italic">
                            Optional: Set a Target Object above to trigger a click that arms the listener before dispatching.
                          </p>
                        </div>
                      )}

                      {(step.action === 'CLICK' ||
                        step.action === 'DOUBLE_CLICK' ||
                        step.action === 'RIGHT_CLICK' ||
                        step.action === 'HOVER' ||
                        step.action === 'CLEAR_TEXT' ||
                        step.action === 'SWITCH_TO_MAIN_TAB' ||
                        step.action === 'SWITCH_TO_PARENT_FRAME' ||
                        step.action === 'VERIFY_ELEMENT_VISIBLE' ||
                        step.action === 'CHECK' ||
                        step.action === 'UNCHECK' ||
                        step.action === 'SELECT_RADIO' ||
                        step.action === 'VERIFY_CHECKED' ||
                        step.action === 'VERIFY_NOT_CHECKED' ||
                        step.action === 'VERIFY_RADIO_SELECTED' ||
                        step.action === 'VERIFY_RADIO_NOT_SELECTED') && (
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

import React, { useState, useEffect, useRef } from 'react';
import {
  Radio,
  Play,
  Pause,
  Square,
  Trash2,
  Plus,
  ArrowUp,
  ArrowDown,
  Globe,
  CheckCircle2,
  AlertCircle,
  Shield,
  Layers,
  Sparkles,
  Edit2,
  Check,
  X,
  RefreshCw,
  Chrome,
  Lock,
  Eye,
  Info,
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import {
  WebRecorderSessionResponse,
  RecordedStep,
  ActionType,
  TestCase,
  ImportRecordedTestStep,
  ImportRecordedTestCaseRequest,
} from '../../types';
import { useExtensionBridge } from '../../hooks/useExtensionBridge';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { loadExecutionSettings, toExecutionRequestPayload } from '../../utils/executionSettings';

interface WebRecorderSectionProps {
  projectId: string;
  onTestCaseSaved?: (testCase: TestCase) => void;
  onExecuteTestCase?: (testCaseId: string) => void;
}

const TEST_CASE_NAME_REGEX = /^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$/;

function sanitizeDefaultTestCaseName(urlStr: string): string {
  try {
    const parsed = new URL(urlStr);
    const hostWithoutWww = parsed.hostname.replace(/^www\./i, '');
    const cleanHost = hostWithoutWww.replace(/[^a-zA-Z0-9_-]/g, ' ').replace(/\s+/g, ' ').trim();
    return cleanHost ? `Recorded - ${cleanHost}` : 'Recorded - User Journey';
  } catch {
    return 'Recorded - User Journey';
  }
}

export const WebRecorderSection: React.FC<WebRecorderSectionProps> = ({
  projectId,
  onTestCaseSaved,
  onExecuteTestCase,
}) => {
  // Session Configuration & State
  const [targetUrl, setTargetUrl] = useState('https://example.com');
  const [headless, setHeadless] = useState(false);
  const [session, setSession] = useState<WebRecorderSessionResponse | null>(null);

  // Loading States
  const [isStarting, setIsStarting] = useState(false);
  const [isPausing, setIsPausing] = useState(false);
  const [isStopping, setIsStopping] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  // Feedback Messages
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [savedTestCase, setSavedTestCase] = useState<TestCase | null>(null);

  // Step Editing State
  const [editingStepId, setEditingStepId] = useState<string | null>(null);
  const [editStepName, setEditStepName] = useState('');
  const [editStepParam, setEditStepParam] = useState('');

  // Add Assertion Modal State
  const [showAssertionModal, setShowAssertionModal] = useState(false);
  const [assertionAction, setAssertionAction] = useState<ActionType>('VERIFY_ELEMENT_VISIBLE');
  const [assertionTargetId, setAssertionTargetId] = useState('');
  const [assertionExpectedText, setAssertionExpectedText] = useState('');

  // Save Test Case Form State
  const [testCaseName, setTestCaseName] = useState('');
  const [testCaseDescription, setTestCaseDescription] = useState('');
  const [testCaseTags, setTestCaseTags] = useState('recorded, web');

  // Discard Confirmation Modal State
  const [showDiscardModal, setShowDiscardModal] = useState(false);

  // Playback Execution Modal State (Stage 8.1)
  const [activeExecutionId, setActiveExecutionId] = useState<string | null>(null);

  const handleRunSavedTestCase = async () => {
    if (!savedTestCase) return;
    if (onExecuteTestCase) {
      onExecuteTestCase(savedTestCase.id);
      return;
    }
    try {
      const settings = loadExecutionSettings();
      const payload = toExecutionRequestPayload(settings, { headless: true });
      const res = await api.startExecution(projectId, savedTestCase.id, payload);
      setActiveExecutionId(res.executionId);
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to start execution for recorded test case');
    }
  };

  // Explicit Navigation State
  const [explicitNavUrl, setExplicitNavUrl] = useState('');
  const [isNavigating, setIsNavigating] = useState(false);

  // Extension Bridge Hook (Stage E5B)
  const extensionBridge = useExtensionBridge(projectId);
  const [recorderMode, setRecorderMode] = useState<'EXTENSION' | 'SERVER'>('SERVER');
  const [isImporting, setIsImporting] = useState(false);
  const importOperationIdRef = useRef<string | null>(null);
  const [inspectingStep, setInspectingStep] = useState<any | null>(null);

  // Auto-switch to Extension mode if paired extension is detected
  useEffect(() => {
    if (extensionBridge.isExtensionDetected && extensionBridge.pairingStatus === 'PAIRED') {
      setRecorderMode('EXTENSION');
    }
  }, [extensionBridge.isExtensionDetected, extensionBridge.pairingStatus]);

  const isExtensionActive = extensionBridge.recorderStatus !== 'IDLE' || extensionBridge.recorderSteps.length > 0;

  // Polling ref to monitor active session state
  const sessionRef = useRef<WebRecorderSessionResponse | null>(session);
  const pollRequestIdRef = useRef<number>(0);
  const lastProcessedRequestIdRef = useRef<number>(0);
  const isPollingRef = useRef<boolean>(false);

  useEffect(() => {
    sessionRef.current = session;
  }, [session]);

  const startRecording = async () => {
    if (!targetUrl.trim()) {
      setErrorMessage('Please enter a target URL to start recording');
      return;
    }
    setIsStarting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    setSavedTestCase(null);
    try {
      const res = await api.startRecorderSession(projectId, {
        url: targetUrl.trim(),
        headless: headless,
      });
      sessionRef.current = res;
      setSession(res);
      suggestTestCaseName(res);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to start Web Recorder session');
      }
    } finally {
      setIsStarting(false);
    }
  };

  const pauseRecording = async () => {
    if (!session) return;
    setIsPausing(true);
    try {
      const res = await api.pauseRecorderSession(projectId, session.sessionId);
      sessionRef.current = res;
      setSession(res);
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    } finally {
      setIsPausing(false);
    }
  };

  const resumeRecording = async () => {
    if (!session) return;
    setIsPausing(true);
    try {
      const res = await api.resumeRecorderSession(projectId, session.sessionId);
      sessionRef.current = res;
      setSession(res);
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    } finally {
      setIsPausing(false);
    }
  };

  const stopRecording = async () => {
    if (!session) return;
    setIsStopping(true);
    try {
      const res = await api.stopRecorderSession(projectId, session.sessionId);
      sessionRef.current = res;
      setSession(res);
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    } finally {
      setIsStopping(false);
    }
  };

  const discardSession = async () => {
    if (!session) return;
    try {
      await api.discardRecorderSession(projectId, session.sessionId);
    } catch (err) {
      console.warn('Error discarding session:', err);
    } finally {
      setSession(null);
      setShowDiscardModal(false);
      setErrorMessage(null);
      setSuccessMessage(null);
    }
  };

  const handleStartExtensionRecording = async () => {
    const rawUrl = targetUrl.trim();
    if (!rawUrl) {
      setErrorMessage('Please enter a target URL to start recording');
      return;
    }

    let normalizedUrl = rawUrl;
    if (!normalizedUrl.startsWith('http://') && !normalizedUrl.startsWith('https://')) {
      if (/^localhost:\d+/.test(normalizedUrl) || /^127\.0\.0\.1:\d+/.test(normalizedUrl)) {
        normalizedUrl = 'http://' + normalizedUrl;
      } else if (!/^[a-zA-Z][a-zA-Z0-9+.-]*:(\/\/)?/.test(normalizedUrl)) {
        normalizedUrl = 'https://' + normalizedUrl;
      }
    }

    try {
      const parsed = new URL(normalizedUrl);
      if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
        setErrorMessage('Only http:// and https:// URLs can be recorded.');
        return;
      }
    } catch {
      setErrorMessage('Please enter a valid URL (e.g. https://www.saucedemo.com/)');
      return;
    }

    setIsStarting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    setSavedTestCase(null);
    try {
      const res = await extensionBridge.startRecording(normalizedUrl);
      if (!res.success) {
        const errorMsg = typeof res.error === 'object' ? (res.error as any)?.message : res.error;
        setErrorMessage(errorMsg || 'Failed to start browser extension recording.');
      } else {
        setTestCaseName(sanitizeDefaultTestCaseName(normalizedUrl));
      }
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to start browser extension recording.');
    } finally {
      setIsStarting(false);
    }
  };

  const handleImportExtensionRecording = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanName = testCaseName.trim();
    if (!cleanName) {
      setErrorMessage('Test case name is required to import recording');
      return;
    }

    if (!TEST_CASE_NAME_REGEX.test(cleanName)) {
      setErrorMessage(
        'Test case name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space (no dots or special characters allowed).'
      );
      return;
    }

    if (extensionBridge.recorderSteps.length === 0) {
      setErrorMessage('Cannot import empty recording. Please record at least one interaction.');
      return;
    }

    setIsImporting(true);
    setErrorMessage(null);
    setSuccessMessage(null);

    if (!importOperationIdRef.current) {
      importOperationIdRef.current = 'imp_' + Date.now() + '_' + Math.random().toString(36).slice(2, 9);
    }
    const operationId = importOperationIdRef.current;

    const tags = testCaseTags
      .split(',')
      .map((t) => t.trim())
      .filter(Boolean);

    const mappedSteps: ImportRecordedTestStep[] = extensionBridge.recorderSteps.map((s, idx) => {
      const actionType = s.action || 'CLICK';
      const params: Record<string, any> = { ...(s.parameters || {}) };
      if (s.targetUrl) params.url = s.targetUrl;
      if (s.textValue !== undefined) params.text = s.textValue;
      if (s.optionValue !== undefined) params.optionValue = s.optionValue;
      if (s.optionLabel !== undefined) params.optionLabel = s.optionLabel;
      if (s.key !== undefined) params.key = s.key;
      if (s.navigatedTo) params.navigatedTo = s.navigatedTo;

      // Phase 9 Stage B5 parameters
      if (s.command !== undefined) params.command = s.command;
      if (s.searchQuery !== undefined) params.searchQuery = s.searchQuery;
      if (s.exactMatch !== undefined) params.exactMatch = s.exactMatch;
      if (s.closeAfterSelect !== undefined) params.closeAfterSelect = s.closeAfterSelect;
      if (s.date !== undefined) params.date = s.date;
      if (s.endDate !== undefined) params.endDate = s.endDate;
      if (s.targetValue !== undefined) params.targetValue = s.targetValue;
      if (s.rowIndex !== undefined) params.rowIndex = s.rowIndex;
      if (s.columnIndex !== undefined) params.columnIndex = s.columnIndex;
      if (s.columnHeader !== undefined) params.columnHeader = s.columnHeader;
      if (s.operation !== undefined) params.operation = s.operation;
      if (s.nodePath !== undefined) params.nodePath = s.nodePath;
      if (s.desiredState !== undefined) params.desiredState = s.desiredState;
      if (s.selectionMode !== undefined) params.selectionMode = s.selectionMode;
      if (s.maxScrollIterations !== undefined) params.maxScrollIterations = s.maxScrollIterations;
      if (s.targetText !== undefined) params.targetText = s.targetText;
      if (s.itemKey !== undefined) params.itemKey = s.itemKey;
      if (s.clearFirst !== undefined) params.clearFirst = s.clearFirst;

      const locators = Array.isArray(s.locators)
        ? s.locators.map((loc: any, pIdx: number) => ({
            strategy: loc.strategy,
            value: loc.value,
            priority: loc.priority || pIdx + 1,
            uniquenessScore: loc.uniquenessScore,
            matchCount: loc.matchCount,
          }))
        : [];

      return {
        clientSequence: s.sequence || idx + 1,
        action: actionType,
        targetUrl: s.targetUrl,
        navigatedTo: s.navigatedTo,
        targetDescription: s.targetDescription,
        suggestedObjectName: s.suggestedObjectName,
        parameters: params,
        locators,
        isSensitive: !!s.isSensitive,
        submitter: s.submitter,
      };
    });

    const payload: ImportRecordedTestCaseRequest = {
      recordingSessionId: extensionBridge.activeRecorderSessionId || ('ext_' + Date.now()),
      importOperationId: operationId,
      name: cleanName,
      description: testCaseDescription.trim() || undefined,
      tags,
      steps: mappedSteps,
    };

    try {
      const res = await api.importRecordedTestCase(projectId, payload);
      setSavedTestCase(res.testCase);
      if (res.isReplay) {
        setSuccessMessage(`Idempotent replay: Test Case "${res.testCase.name}" already imported.`);
      } else {
        setSuccessMessage(
          `Test Case "${res.testCase.name}" successfully imported with ${res.importedStepCount} steps and ${res.createdObjects.length} objects created!`
        );
      }
      importOperationIdRef.current = null;
      extensionBridge.clearRecorderBuffer();
      if (onTestCaseSaved) {
        onTestCaseSaved(res.testCase);
      }
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        if (err.status === 409) {
          if (err.message && err.message.toLowerCase().includes('already exists')) {
            setErrorMessage(err.message);
          } else {
            setErrorMessage('Git repository conflict: uncommitted or staged changes exist. Please commit or reset your workspace before importing.');
          }
        } else if (err.status === 422) {
          setErrorMessage(`Import payload validation error: ${err.message}`);
        } else {
          setErrorMessage(err.message);
        }
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to import recorded test case');
      }
    } finally {
      setIsImporting(false);
    }
  };

  const suggestTestCaseName = (sess: WebRecorderSessionResponse) => {
    const title = sess.pageTitle && sess.pageTitle !== 'Live Page' ? sess.pageTitle : 'User Journey';
    const cleanTitle = title.replace(/[^a-zA-Z0-9\s-_]/g, '').trim();
    setTestCaseName(`Recorded - ${cleanTitle}`);
    setTestCaseDescription(`Recorded test sequence from ${sess.targetUrl}`);
  };

  // Step reordering
  const moveStep = async (index: number, direction: 'UP' | 'DOWN') => {
    if (!session) return;
    const steps = [...session.steps];
    const targetIdx = direction === 'UP' ? index - 1 : index + 1;
    if (targetIdx < 0 || targetIdx >= steps.length) return;

    const [moved] = steps.splice(index, 1);
    steps.splice(targetIdx, 0, moved);

    try {
      const res = await api.updateRecordedSteps(projectId, session.sessionId, { steps });
      setSession(res);
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    }
  };

  const deleteStep = async (index: number) => {
    if (!session) return;
    const steps = session.steps.filter((_, idx) => idx !== index);
    try {
      const res = await api.updateRecordedSteps(projectId, session.sessionId, { steps });
      setSession(res);
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    }
  };

  const startEditStep = (step: RecordedStep) => {
    setEditingStepId(step.id);
    setEditStepName(step.name);
    if (step.actionType === 'OPEN_URL') {
      setEditStepParam(String(step.parameters?.url || ''));
    } else if (step.actionType === 'SET_TEXT') {
      setEditStepParam(String(step.parameters?.text || ''));
    } else if (step.actionType.startsWith('VERIFY_TEXT')) {
      setEditStepParam(String(step.parameters?.expectedText || ''));
    } else {
      setEditStepParam('');
    }
  };

  const saveEditStep = async () => {
    if (!session || !editingStepId) return;
    const steps = session.steps.map((st) => {
      if (st.id !== editingStepId) return st;
      const params = { ...st.parameters };
      if (st.actionType === 'OPEN_URL') {
        params.url = editStepParam;
      } else if (st.actionType === 'SET_TEXT') {
        params.text = editStepParam;
      } else if (st.actionType.startsWith('VERIFY_TEXT')) {
        params.expectedText = editStepParam;
      }
      return {
        ...st,
        name: editStepName.trim() || st.name,
        parameters: params,
      };
    });

    try {
      const res = await api.updateRecordedSteps(projectId, session.sessionId, { steps });
      setSession(res);
      setEditingStepId(null);
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    }
  };

  const handleAddAssertion = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session) return;
    try {
      const res = await api.addRecorderAssertion(projectId, session.sessionId, {
        actionType: assertionAction,
        targetObjectId: assertionTargetId || undefined,
        expectedText: assertionExpectedText.trim() || undefined,
      });
      setSession(res);
      setShowAssertionModal(false);
      setAssertionExpectedText('');
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    }
  };

  const handleSaveTestCase = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanName = testCaseName.trim();
    if (!session || !cleanName) return;

    if (!TEST_CASE_NAME_REGEX.test(cleanName)) {
      setErrorMessage(
        'Test case name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space (no dots or special characters allowed).'
      );
      return;
    }

    setIsSaving(true);
    setErrorMessage(null);
    setSuccessMessage(null);

    const tags = testCaseTags
      .split(',')
      .map((t) => t.trim())
      .filter(Boolean);

    try {
      const created = await api.saveRecordedTestCase(projectId, session.sessionId, {
        name: cleanName,
        description: testCaseDescription.trim() || undefined,
        tags,
      });

      setSavedTestCase(created);
      setSuccessMessage(`Test Case "${created.name}" saved successfully with ${created.steps?.length || 0} steps!`);
      setSession(null);
      if (onTestCaseSaved) {
        onTestCaseSaved(created);
      }
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to save recorded test case');
      }
    } finally {
      setIsSaving(false);
    }
  };

  const handleExplicitNavigate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session || !explicitNavUrl.trim()) return;
    setIsNavigating(true);
    setErrorMessage(null);
    try {
      const res = await api.navigateRecorderSession(projectId, session.sessionId, explicitNavUrl.trim());
      setSession(res);
      setExplicitNavUrl('');
    } catch (err: unknown) {
      if (err instanceof Error) setErrorMessage(err.message);
    } finally {
      setIsNavigating(false);
    }
  };

  // Poll for live recorded events when recording is active
  useEffect(() => {
    let timerId: ReturnType<typeof setTimeout> | null = null;
    let isCancelled = false;

    const poll = async () => {
      const currentSess = sessionRef.current;
      if (!currentSess || currentSess.status !== 'RECORDING' || isCancelled) {
        return;
      }

      if (!isPollingRef.current) {
        isPollingRef.current = true;
        const currentRequestId = ++pollRequestIdRef.current;
        try {
          const fresh = await api.getRecorderSession(projectId, currentSess.sessionId);
          // Drop stale out-of-order responses (only accept strictly newer request IDs)
          if (!isCancelled && currentRequestId > lastProcessedRequestIdRef.current) {
            lastProcessedRequestIdRef.current = currentRequestId;
            if (fresh.status === 'CLOSED') {
              sessionRef.current = null;
              setSession(null);
              return;
            }
            const current = sessionRef.current;
            if (
              !current ||
              fresh.steps.length !== current.steps.length ||
              fresh.currentUrl !== current.currentUrl ||
              fresh.status !== current.status ||
              fresh.capturedObjectsCount !== current.capturedObjectsCount ||
              JSON.stringify(fresh.steps) !== JSON.stringify(current.steps)
            ) {
              sessionRef.current = fresh;
              setSession(fresh);
            }
          }
        } catch (err) {
          console.warn('[WebRecorder] Live polling error:', err);
        } finally {
          isPollingRef.current = false;
        }
      }

      if (!isCancelled && sessionRef.current?.status === 'RECORDING') {
        timerId = setTimeout(poll, 400);
      }
    };

    if (session && session.status === 'RECORDING') {
      timerId = setTimeout(poll, 400);
    }

    return () => {
      isCancelled = true;
      if (timerId) {
        clearTimeout(timerId);
      }
    };
  }, [projectId, session?.sessionId, session?.status]);

  // Clean up session on unmount
  useEffect(() => {
    return () => {
      if (session) {
        api.discardRecorderSession(projectId, session.sessionId).catch(() => {});
      }
    };
  }, []);

  const getActionBadgeColor = (action: ActionType) => {
    switch (action) {
      case 'OPEN_URL':
        return 'bg-sky-500/10 text-sky-400 border-sky-500/20';
      case 'CLICK':
        return 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20';
      case 'SET_TEXT':
      case 'CLEAR_TEXT':
        return 'bg-purple-500/10 text-purple-400 border-purple-500/20';
      case 'SELECT_OPTION':
      case 'SELECT_CUSTOM_OPTION':
        return 'bg-blue-500/10 text-blue-400 border-blue-500/20';
      case 'SELECT_COMBOBOX_OPTION':
        return 'bg-indigo-500/10 text-indigo-400 border-indigo-500/20';
      case 'SET_CONTENTEDITABLE_TEXT':
      case 'FORMAT_RICH_TEXT':
        return 'bg-violet-500/10 text-violet-400 border-violet-500/20';
      case 'SELECT_CALENDAR_DATE':
        return 'bg-orange-500/10 text-orange-400 border-orange-500/20';
      case 'SET_RANGE_VALUE':
        return 'bg-slate-500/10 text-slate-400 border-slate-500/20';
      case 'SET_SLIDER_VALUE':
        return 'bg-teal-500/10 text-teal-400 border-teal-500/20';
      case 'INTERACT_TABLE_CELL':
        return 'bg-cyan-500/10 text-cyan-400 border-cyan-500/20';
      case 'EXPAND_TREE_NODE':
      case 'SELECT_TREE_NODE':
        return 'bg-lime-500/10 text-lime-400 border-lime-500/20';
      case 'SCROLL_TO_VIRTUAL_ITEM':
        return 'bg-fuchsia-500/10 text-fuchsia-400 border-fuchsia-500/20';
      case 'PRESS_KEY':
        return 'bg-pink-500/10 text-pink-400 border-pink-500/20';
      case 'VERIFY_ELEMENT_PRESENT':
      case 'VERIFY_ELEMENT_NOT_PRESENT':
      case 'VERIFY_ELEMENT_VISIBLE':
      case 'VERIFY_ELEMENT_NOT_VISIBLE':
      case 'VERIFY_ELEMENT_ENABLED':
      case 'VERIFY_ELEMENT_DISABLED':
      case 'VERIFY_CHECKED':
      case 'VERIFY_NOT_CHECKED':
      case 'VERIFY_RADIO_SELECTED':
      case 'VERIFY_RADIO_NOT_SELECTED':
      case 'VERIFY_SELECTED_OPTION':
      case 'VERIFY_TEXT':
      case 'VERIFY_ATTRIBUTE':
      case 'VERIFY_INPUT_VALUE':
      case 'VERIFY_ELEMENT_COUNT':
      case 'VERIFY_PAGE_TITLE':
      case 'VERIFY_URL':
        return 'bg-amber-500/10 text-amber-400 border-amber-500/20';
      default:
        return 'bg-slate-700 text-slate-300 border-slate-600';
    }
  };

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-5 rounded-2xl bg-gradient-to-r from-slate-900 via-slate-800 to-slate-900 border border-slate-700/80 shadow-md">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-red-500/10 text-red-400 border border-red-500/20">
              <Radio className="w-5 h-5 animate-pulse" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-white flex items-center gap-2">
                <span>Web Recorder</span>
                <span className="text-[10px] uppercase font-bold tracking-wider px-2 py-0.5 rounded bg-red-500/10 text-red-300 border border-red-500/20">
                  Record & Playback
                </span>
              </h2>
              <p className="text-xs text-slate-400 mt-0.5">
                Interact with your website in Chromium to automatically generate ordered test steps, semantic locators, and reusable test objects.
              </p>
            </div>
          </div>
        </div>

        {session && (
          <div className="flex items-center gap-2">
            {session.status === 'RECORDING' && (
              <button
                onClick={pauseRecording}
                disabled={isPausing}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-amber-500/10 hover:bg-amber-500/20 text-amber-300 border border-amber-500/30 transition-colors"
              >
                <Pause className="w-3.5 h-3.5" />
                <span>Pause</span>
              </button>
            )}

            {session.status === 'PAUSED' && (
              <button
                onClick={resumeRecording}
                disabled={isPausing}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-300 border border-emerald-500/30 transition-colors"
              >
                <Play className="w-3.5 h-3.5" />
                <span>Resume</span>
              </button>
            )}

            {session.status !== 'STOPPED' && (
              <button
                onClick={stopRecording}
                disabled={isStopping}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-slate-700 hover:bg-slate-600 text-slate-200 border border-slate-600 transition-colors"
              >
                <Square className="w-3.5 h-3.5 fill-current" />
                <span>Stop</span>
              </button>
            )}

            <button
              onClick={() => setShowDiscardModal(true)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 transition-colors"
            >
              <Trash2 className="w-3.5 h-3.5" />
              <span>Discard</span>
            </button>
          </div>
        )}

        {!session && isExtensionActive && (
          <div className="flex items-center gap-2">
            {extensionBridge.recorderStatus === 'RECORDING' && (
              <button
                onClick={() => extensionBridge.pauseRecording()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-amber-500/10 hover:bg-amber-500/20 text-amber-300 border border-amber-500/30 transition-colors"
              >
                <Pause className="w-3.5 h-3.5" />
                <span>Pause</span>
              </button>
            )}

            {extensionBridge.recorderStatus === 'PAUSED' && (
              <button
                onClick={() => extensionBridge.resumeRecording()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-300 border border-emerald-500/30 transition-colors"
              >
                <Play className="w-3.5 h-3.5" />
                <span>Resume</span>
              </button>
            )}

            {extensionBridge.recorderStatus !== 'STOPPED' && (
              <button
                onClick={() => extensionBridge.stopRecording()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-slate-700 hover:bg-slate-600 text-slate-200 border border-slate-600 transition-colors"
              >
                <Square className="w-3.5 h-3.5 fill-current" />
                <span>Stop</span>
              </button>
            )}

            <button
              onClick={() => {
                extensionBridge.discardRecording();
                importOperationIdRef.current = null;
                setErrorMessage(null);
                setSuccessMessage(null);
              }}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 transition-colors"
            >
              <Trash2 className="w-3.5 h-3.5" />
              <span>Discard</span>
            </button>
          </div>
        )}
      </div>

      {/* Error & Success Feedback Banners */}
      {errorMessage && (
        <div className="flex items-center gap-3 p-4 rounded-xl bg-red-500/10 border border-red-500/20 text-red-400 text-sm">
          <AlertCircle className="w-5 h-5 flex-shrink-0" />
          <p className="flex-1">{errorMessage}</p>
          <button onClick={() => setErrorMessage(null)} className="text-red-400 hover:text-red-300">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {successMessage && (
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-300 text-sm">
          <div className="flex items-center gap-3">
            <CheckCircle2 className="w-5 h-5 flex-shrink-0 text-emerald-400" />
            <p>{successMessage}</p>
          </div>
          {savedTestCase && (
            <button
              onClick={handleRunSavedTestCase}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-emerald-500 text-slate-950 font-bold text-xs hover:bg-emerald-400 transition-colors self-start sm:self-auto"
            >
              <Play className="w-3.5 h-3.5 fill-current" />
              <span>Run Test Case</span>
            </button>
          )}
        </div>
      )}

      {/* Mode Switcher Tabs (When neither session is active) */}
      {!session && !isExtensionActive && (
        <div className="flex items-center justify-between border-b border-slate-800 pb-2">
          <div className="flex items-center gap-2">
            <button
              onClick={() => setRecorderMode('EXTENSION')}
              className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${
                recorderMode === 'EXTENSION'
                  ? 'bg-red-600 text-white shadow-sm'
                  : 'bg-slate-800 text-slate-400 hover:text-slate-200'
              }`}
            >
              <Chrome className="w-3.5 h-3.5" />
              <span>Browser Extension</span>
              {extensionBridge.pairingStatus === 'PAIRED' && (
                <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse" />
              )}
            </button>

            <button
              onClick={() => setRecorderMode('SERVER')}
              className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${
                recorderMode === 'SERVER'
                  ? 'bg-red-600 text-white shadow-sm'
                  : 'bg-slate-800 text-slate-400 hover:text-slate-200'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Playwright Engine</span>
            </button>
          </div>
        </div>
      )}

      {/* Extension Launcher View */}
      {!session && !isExtensionActive && recorderMode === 'EXTENSION' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          <div className="lg:col-span-7 p-6 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-5 shadow-sm">
            <div>
              <h3 className="text-sm font-bold text-white flex items-center gap-2">
                <Chrome className="w-4 h-4 text-red-400" />
                <span>Start Extension Recording Session</span>
              </h3>
              <p className="text-xs text-slate-400 mt-1">
                Record real user interactions inside your active browser with the OpenAutomate Extension.
              </p>
            </div>

            {/* Extension Pairing Status Banner */}
            {!extensionBridge.isExtensionDetected ? (
              <div className="p-4 rounded-xl bg-amber-500/10 border border-amber-500/20 text-xs text-amber-300 flex items-start gap-3">
                <AlertCircle className="w-4 h-4 mt-0.5 flex-shrink-0" />
                <div>
                  <p className="font-semibold">Extension Not Detected</p>
                  <p className="text-amber-400/80 mt-0.5">
                    Please install the OpenAutomate Browser Extension and ensure it is enabled in your browser extensions tab.
                  </p>
                </div>
              </div>
            ) : extensionBridge.pairingStatus !== 'PAIRED' ? (
              <div className="p-4 rounded-xl bg-sky-500/10 border border-sky-500/20 text-xs text-sky-300 flex items-center justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <Shield className="w-4 h-4 flex-shrink-0" />
                  <span>Extension detected ({extensionBridge.extensionVersion || '1.0.0'}). Pairing required to record.</span>
                </div>
                <button
                  onClick={() => extensionBridge.requestPairing(projectId)}
                  disabled={extensionBridge.isPairingLoading}
                  className="px-3 py-1.5 rounded-lg bg-sky-600 hover:bg-sky-500 text-white font-semibold text-xs transition-colors"
                >
                  {extensionBridge.isPairingLoading ? 'Pairing...' : 'Pair Extension'}
                </button>
              </div>
            ) : (
              <div className="p-3 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-xs text-emerald-300 flex items-center gap-2">
                <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                <span>Paired with OpenAutomate Extension (v{extensionBridge.extensionVersion || '1.0.0'})</span>
              </div>
            )}

            <div className="space-y-4">
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1.5">
                  Target Website URL
                </label>
                <div className="relative">
                  <Globe className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                  <input
                    type="url"
                    value={targetUrl}
                    onChange={(e) => setTargetUrl(e.target.value)}
                    placeholder="https://example.com"
                    className="w-full pl-10 pr-4 py-2.5 bg-slate-900/90 border border-slate-700 rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:border-red-500 transition-all font-mono"
                  />
                </div>
              </div>

              <div className="pt-2">
                <button
                  onClick={handleStartExtensionRecording}
                  disabled={isStarting || !extensionBridge.isExtensionDetected || extensionBridge.pairingStatus !== 'PAIRED'}
                  className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-6 py-2.5 rounded-xl font-bold text-sm bg-gradient-to-r from-red-600 to-rose-600 hover:from-red-500 hover:to-rose-500 text-white shadow-md transition-all disabled:opacity-50"
                >
                  {isStarting ? (
                    <>
                      <RefreshCw className="w-4 h-4 animate-spin" />
                      <span>Opening Browser Tab...</span>
                    </>
                  ) : (
                    <>
                      <Radio className="w-4 h-4 animate-pulse" />
                      <span>Launch & Record with Extension</span>
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>

          <div className="lg:col-span-5 p-6 rounded-2xl bg-slate-800/40 border border-slate-700/60 space-y-4 text-xs text-slate-400">
            <h4 className="font-bold text-slate-200 flex items-center gap-2 text-sm">
              <Sparkles className="w-4 h-4 text-amber-400" />
              <span>Manifest V3 In-Browser Recorder</span>
            </h4>
            <div className="space-y-3">
              <div className="flex items-start gap-2.5">
                <Layers className="w-4 h-4 text-slate-300 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-slate-200">Native Dropdown & Form Capture:</strong> Captures native &lt;select&gt; options, submit buttons, and targeted Enter keypresses cleanly.
                </p>
              </div>
              <div className="flex items-start gap-2.5">
                <Shield className="w-4 h-4 text-emerald-400 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-slate-200">Strict Secret Masking:</strong> Sensitive password fields are automatically sanitized to empty strings before persistence.
                </p>
              </div>
              <div className="flex items-start gap-2.5">
                <Globe className="w-4 h-4 text-sky-400 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-slate-200">Atomic Git Import:</strong> Generates reusable test objects and version-controlled YAML test cases atomically under project lock.
                </p>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Server Playwright Launcher View */}
      {!session && !isExtensionActive && recorderMode === 'SERVER' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          <div className="lg:col-span-7 p-6 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-5 shadow-sm">
            <div>
              <h3 className="text-sm font-bold text-white flex items-center gap-2">
                <Globe className="w-4 h-4 text-red-400" />
                <span>Start New Recording Session</span>
              </h3>
              <p className="text-xs text-slate-400 mt-1">
                Enter the starting web address. OpenAutomate will launch an isolated browser session with the recorder agent active.
              </p>
            </div>

            <div className="space-y-4">
              <div>
                <label className="block text-xs font-medium text-slate-300 mb-1.5">
                  Target Website URL
                </label>
                <div className="relative">
                  <Globe className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                  <input
                    type="url"
                    value={targetUrl}
                    onChange={(e) => setTargetUrl(e.target.value)}
                    placeholder="https://example.com"
                    className="w-full pl-10 pr-4 py-2.5 bg-slate-900/90 border border-slate-700 rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:border-red-500 transition-all font-mono"
                  />
                </div>
              </div>

              <div className="flex items-center gap-2">
                <input
                  type="checkbox"
                  id="headless-rec-toggle"
                  checked={headless}
                  onChange={(e) => setHeadless(e.target.checked)}
                  className="rounded border-slate-700 bg-slate-900 text-red-500 focus:ring-red-500"
                />
                <label htmlFor="headless-rec-toggle" className="text-xs text-slate-300 cursor-pointer">
                  Run in Headless mode (Recommended: leave unchecked for interactive recording)
                </label>
              </div>

              <div className="pt-2">
                <button
                  onClick={startRecording}
                  disabled={isStarting}
                  className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-6 py-2.5 rounded-xl font-bold text-sm bg-gradient-to-r from-red-600 to-rose-600 hover:from-red-500 hover:to-rose-500 text-white shadow-md transition-all disabled:opacity-50"
                >
                  {isStarting ? (
                    <>
                      <RefreshCw className="w-4 h-4 animate-spin" />
                      <span>Launching Chromium...</span>
                    </>
                  ) : (
                    <>
                      <Radio className="w-4 h-4 animate-pulse" />
                      <span>Start Recording</span>
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>

          <div className="lg:col-span-5 p-6 rounded-2xl bg-slate-800/40 border border-slate-700/60 space-y-4 text-xs text-slate-400">
            <h4 className="font-bold text-slate-200 flex items-center gap-2 text-sm">
              <Sparkles className="w-4 h-4 text-amber-400" />
              <span>Smart Recording Capabilities</span>
            </h4>
            <div className="space-y-3">
              <div className="flex items-start gap-2.5">
                <Layers className="w-4 h-4 text-slate-300 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-slate-200">Live Element Capture:</strong> Clicks, navigation, and text typing are automatically mapped to test steps.
                </p>
              </div>
              <div className="flex items-start gap-2.5">
                <Shield className="w-4 h-4 text-emerald-400 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-slate-200">Strict Privacy Guarantee:</strong> Password inputs and sensitive fields are never recorded or logged.
                </p>
              </div>
              <div className="flex items-start gap-2.5">
                <Globe className="w-4 h-4 text-sky-400 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-slate-200">Object Repository Reuse:</strong> Interacting with the same button or input multiple times reuses the same test object.
                </p>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Extension Active Recording Workspace */}
      {!session && isExtensionActive && (
        <div className="space-y-6">
          {/* Status Bar */}
          <div className="p-4 rounded-xl bg-slate-800/90 border border-slate-700 flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-3">
              <span className="relative flex h-3 w-3">
                {extensionBridge.recorderStatus === 'RECORDING' ? (
                  <>
                    <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-red-400 opacity-75"></span>
                    <span className="relative inline-flex rounded-full h-3 w-3 bg-red-500"></span>
                  </>
                ) : extensionBridge.recorderStatus === 'PAUSED' ? (
                  <span className="relative inline-flex rounded-full h-3 w-3 bg-amber-500"></span>
                ) : (
                  <span className="relative inline-flex rounded-full h-3 w-3 bg-slate-500"></span>
                )}
              </span>
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-bold text-white uppercase tracking-wider text-[11px]">
                    {extensionBridge.recorderStatus}
                  </span>
                  <span className="text-slate-400">•</span>
                  <span className="font-semibold text-slate-200">Browser Extension Session</span>
                </div>
                {extensionBridge.activeRecorderUrl && (
                  <span className="text-slate-400 font-mono text-[11px] truncate max-w-md inline-block">
                    {extensionBridge.activeRecorderUrl}
                  </span>
                )}
              </div>
            </div>
          </div>

          {/* Timeline & Import Form Grid */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Left 8 cols: Step Timeline */}
            <div className="lg:col-span-8 space-y-4">
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-white flex items-center gap-2">
                    <Layers className="w-4 h-4 text-red-400" />
                    <span>Recorded Steps ({extensionBridge.recorderSteps.length})</span>
                  </h3>
                </div>

                {extensionBridge.recorderSteps.length === 0 ? (
                  <div className="text-center py-12 px-4 rounded-xl border border-dashed border-slate-700 bg-slate-900/50">
                    <Radio className="w-8 h-8 text-red-400/50 mx-auto mb-2 animate-pulse" />
                    <p className="text-xs text-slate-400 font-medium">
                      Waiting for interactions in the browser tab...
                    </p>
                    <p className="text-[11px] text-slate-500 mt-1">
                      Navigate, click buttons, select options, or fill inputs in the opened tab.
                    </p>
                  </div>
                ) : (
                  <div className="space-y-2.5">
                    {extensionBridge.recorderSteps.map((step: any, index: number) => {
                      const isNeedsReview =
                        (step.action === 'SELECT_OPTION' && !step.optionValue) ||
                        (step.action === 'SUBMIT');

                      return (
                        <div
                          key={step.sequence || index}
                          className="flex items-center justify-between gap-3 p-3 rounded-xl bg-slate-900/90 border border-slate-700/80 hover:border-slate-600 transition-colors text-xs"
                        >
                          <div className="flex items-center gap-3 min-w-0">
                            <span className="font-mono text-slate-500 font-bold w-5 text-right flex-shrink-0">
                              {step.sequence || index + 1}.
                            </span>

                            <span
                              className={`px-2 py-0.5 rounded text-[10px] font-bold tracking-wider uppercase border flex-shrink-0 ${getActionBadgeColor(
                                step.action
                              )}`}
                            >
                              {step.action}
                            </span>

                            <div className="min-w-0">
                              <p className="text-slate-200 font-medium truncate">
                                {step.targetDescription || (step.targetUrl ? `Navigate to ${step.targetUrl}` : step.suggestedObjectName || 'Element Interaction')}
                              </p>

                              <div className="flex items-center gap-2 text-[11px] text-slate-400 mt-0.5">
                                {step.targetUrl && (
                                  <span className="font-mono truncate max-w-xs">{step.targetUrl}</span>
                                )}
                                {step.isSensitive && (
                                  <span className="inline-flex items-center gap-1 text-amber-400 bg-amber-500/10 px-1.5 py-0.2 rounded border border-amber-500/20 text-[10px]">
                                    <Lock className="w-2.5 h-2.5" />
                                    <span>Masked</span>
                                  </span>
                                )}
                                {step.textValue && !step.isSensitive && (
                                  <span className="font-mono text-slate-300 truncate">
                                    "{step.textValue}"
                                  </span>
                                )}
                                {step.optionValue && (
                                  <span className="font-mono text-indigo-300">
                                    value: "{step.optionValue}"
                                  </span>
                                )}
                                {step.command && (
                                  <span className="font-mono text-violet-300">
                                    cmd: {step.command}
                                  </span>
                                )}
                                {step.searchQuery && (
                                  <span className="font-mono text-blue-300">
                                    query: "{step.searchQuery}"
                                  </span>
                                )}
                                {step.date && (
                                  <span className="font-mono text-orange-300">
                                    date: {step.date}
                                  </span>
                                )}
                                {step.targetValue !== undefined && (
                                  <span className="font-mono text-teal-300">
                                    value: {step.targetValue}
                                  </span>
                                )}
                                {step.rowIndex !== undefined && step.columnIndex !== undefined && (
                                  <span className="font-mono text-cyan-300">
                                    [{step.rowIndex}, {step.columnIndex}]
                                  </span>
                                )}
                                {step.nodePath && (
                                  <span className="font-mono text-lime-300">
                                    path: {Array.isArray(step.nodePath) ? step.nodePath.join(' > ') : step.nodePath}
                                  </span>
                                )}
                                {step.key && (
                                  <span className="font-mono text-pink-300">
                                    key: {step.key}
                                  </span>
                                )}
                                {step.submitter && (
                                  <span className="text-[10px] text-slate-500">
                                    via &lt;{step.submitter.tagName || 'button'}&gt;
                                  </span>
                                )}
                              </div>
                            </div>
                          </div>

                          <div className="flex items-center gap-2 flex-shrink-0">
                            {isNeedsReview ? (
                              <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-amber-500/10 text-amber-400 border border-amber-500/20">
                                Review Needed
                              </span>
                            ) : (
                              <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                                Valid
                              </span>
                            )}

                            <button
                              onClick={() => setInspectingStep(step)}
                              className="p-1 text-slate-400 hover:text-sky-400 rounded hover:bg-slate-800 transition-colors"
                              title="Inspect Locators"
                            >
                              <Eye className="w-3.5 h-3.5" />
                            </button>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>

            {/* Right 4 cols: Import as Test Case Form */}
            <div className="lg:col-span-4 space-y-4">
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                <h3 className="text-sm font-bold text-white flex items-center gap-2">
                  <Sparkles className="w-4 h-4 text-red-400" />
                  <span>Import as Test Case</span>
                </h3>

                <div className="p-2.5 rounded-lg bg-sky-950/40 border border-sky-800/50 text-[11px] text-sky-200 leading-relaxed flex items-start gap-2">
                  <Info className="w-4 h-4 text-sky-400 shrink-0 mt-0.5" />
                  <span>
                    Importing your recorded steps creates the test case and object repository items, and automatically clears the extension recording buffer and browser HUD.
                  </span>
                </div>

                <form onSubmit={handleImportExtensionRecording} className="space-y-4">
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 mb-1">
                      Test Case Name *
                    </label>
                    <input
                      type="text"
                      value={testCaseName}
                      onChange={(e) => setTestCaseName(e.target.value)}
                      placeholder="e.g. Recorded Checkout Flow"
                      required
                      className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-red-500"
                    />
                    <p className="text-[10px] text-slate-500 mt-1">
                      Letters, numbers, spaces, hyphens, and underscores only (no dots).
                    </p>
                  </div>

                  <div>
                    <label className="block text-xs font-semibold text-slate-300 mb-1">
                      Description
                    </label>
                    <textarea
                      value={testCaseDescription}
                      onChange={(e) => setTestCaseDescription(e.target.value)}
                      rows={2}
                      placeholder="Brief summary of the recorded test..."
                      className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-red-500 resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-semibold text-slate-300 mb-1">
                      Tags (comma-separated)
                    </label>
                    <input
                      type="text"
                      value={testCaseTags}
                      onChange={(e) => setTestCaseTags(e.target.value)}
                      placeholder="smoke, recorded, extension"
                      className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-red-500 font-mono"
                    />
                  </div>

                  <div className="pt-2">
                    <button
                      type="submit"
                      disabled={isImporting || extensionBridge.recorderSteps.length === 0 || !testCaseName.trim()}
                      className="w-full py-2.5 px-4 rounded-xl font-bold text-xs bg-gradient-to-r from-red-600 to-rose-600 hover:from-red-500 hover:to-rose-500 text-white shadow-md transition-all disabled:opacity-50 flex items-center justify-center gap-2"
                    >
                      {isImporting ? (
                        <>
                          <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                          <span>Importing Recording...</span>
                        </>
                      ) : (
                        <>
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Import Test Case ({extensionBridge.recorderSteps.length} Steps)</span>
                        </>
                      )}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Active Recording Workspace */}
      {session && (
        <div className="space-y-6">
          {/* Status & Navigation Bar */}
          <div className="p-4 rounded-xl bg-slate-800/90 border border-slate-700 flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-3">
              <span className="relative flex h-3 w-3">
                {session.status === 'RECORDING' ? (
                  <>
                    <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-red-400 opacity-75"></span>
                    <span className="relative inline-flex rounded-full h-3 w-3 bg-red-500"></span>
                  </>
                ) : session.status === 'PAUSED' ? (
                  <span className="relative inline-flex rounded-full h-3 w-3 bg-amber-500"></span>
                ) : (
                  <span className="relative inline-flex rounded-full h-3 w-3 bg-slate-500"></span>
                )}
              </span>
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-bold text-white uppercase tracking-wider text-[11px]">
                    {session.status}
                  </span>
                  <span className="text-slate-400">•</span>
                  <span className="font-semibold text-slate-200">{session.pageTitle || 'Live Page'}</span>
                </div>
                <span className="text-slate-400 font-mono text-[11px] truncate max-w-md inline-block">
                  {session.currentUrl}
                </span>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {session.status === 'RECORDING' && (
                <form onSubmit={handleExplicitNavigate} className="flex items-center gap-1.5">
                  <input
                    type="url"
                    value={explicitNavUrl}
                    onChange={(e) => setExplicitNavUrl(e.target.value)}
                    placeholder="Explicit Navigate URL..."
                    className="w-48 sm:w-64 px-2.5 py-1 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 text-[11px] font-mono focus:outline-none focus:border-red-500"
                  />
                  <button
                    type="submit"
                    disabled={isNavigating || !explicitNavUrl.trim()}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-semibold bg-sky-500/10 hover:bg-sky-500/20 text-sky-300 border border-sky-500/30 transition-colors disabled:opacity-50"
                  >
                    <Globe className="w-3 h-3" />
                    <span>Navigate</span>
                  </button>
                </form>
              )}

              <button
                onClick={() => setShowAssertionModal(true)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-amber-500/10 hover:bg-amber-500/20 text-amber-300 border border-amber-500/30 transition-colors"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Add Assertion</span>
              </button>
            </div>
          </div>

          {/* Timeline and Save Grid */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Left 8 cols: Live Event Timeline */}
            <div className="lg:col-span-8 space-y-4">
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-white flex items-center gap-2">
                    <Radio className="w-4 h-4 text-red-400" />
                    <span>Captured Action Timeline ({session.steps.length})</span>
                  </h3>
                  <span className="text-xs text-slate-400">
                    Interact with elements in the browser to add steps
                  </span>
                </div>

                {session.steps.length === 0 ? (
                  <div className="p-8 text-center border border-dashed border-slate-700 rounded-xl text-slate-400 space-y-2">
                    <p className="font-medium text-slate-300">No actions recorded yet</p>
                    <p className="text-xs text-slate-500">
                      Navigate, click buttons, or enter text in the Chromium browser window.
                    </p>
                  </div>
                ) : (
                  <div className="space-y-2.5">
                    {session.steps.map((step, idx) => {
                      const isEditing = editingStepId === step.id;

                      return (
                        <div
                          key={step.id || idx}
                          className="p-3.5 rounded-xl bg-slate-900/80 border border-slate-700/80 flex items-center justify-between gap-3 text-xs transition-all hover:border-slate-600"
                        >
                          <div className="flex items-center gap-3 min-w-0 flex-1">
                            <span className="w-6 h-6 rounded-full bg-slate-800 text-slate-400 flex items-center justify-center font-bold text-[11px] flex-shrink-0">
                              {step.sequence || idx + 1}
                            </span>

                            <span className={`px-2 py-0.5 rounded text-[10px] font-bold border flex-shrink-0 ${getActionBadgeColor(step.actionType)}`}>
                              {step.actionType}
                            </span>

                            {isEditing ? (
                              <div className="flex items-center gap-2 flex-1">
                                <input
                                  type="text"
                                  value={editStepName}
                                  onChange={(e) => setEditStepName(e.target.value)}
                                  placeholder="Step description"
                                  className="px-2 py-1 bg-slate-800 border border-slate-700 rounded text-xs text-white flex-1"
                                />
                                <input
                                  type="text"
                                  value={editStepParam}
                                  onChange={(e) => setEditStepParam(e.target.value)}
                                  placeholder="Parameter value"
                                  className="px-2 py-1 bg-slate-800 border border-slate-700 rounded text-xs text-teal-300 font-mono w-48"
                                />
                                <button
                                  onClick={saveEditStep}
                                  className="p-1 rounded hover:bg-emerald-500/20 text-emerald-400"
                                >
                                  <Check className="w-3.5 h-3.5" />
                                </button>
                                <button
                                  onClick={() => setEditingStepId(null)}
                                  className="p-1 rounded hover:bg-red-500/20 text-red-400"
                                >
                                  <X className="w-3.5 h-3.5" />
                                </button>
                              </div>
                            ) : (
                              <div className="min-w-0 flex-1">
                                <div className="flex items-center gap-2">
                                  <span className="font-semibold text-slate-100 truncate">{step.name}</span>
                                  {step.targetObjectName && (
                                    <span className="px-1.5 py-0.2 rounded text-[10px] bg-slate-800 text-teal-300 font-mono truncate max-w-[140px]">
                                      {step.targetObjectName}
                                    </span>
                                  )}
                                </div>
                                <div className="text-[11px] text-slate-400 font-mono mt-0.5 truncate">
                                  {step.actionType === 'OPEN_URL' && Boolean(step.parameters?.url) && (
                                    <span>url: {String(step.parameters.url)}</span>
                                  )}
                                  {step.actionType === 'SET_TEXT' && (
                                    <span>
                                      text: {String(step.parameters?.text ? `"${step.parameters.text}"` : '•••••••• (Protected)')}
                                    </span>
                                  )}
                                  {Boolean(step.parameters?.expectedText) && (
                                    <span>expected: "{String(step.parameters.expectedText)}"</span>
                                  )}
                                </div>
                              </div>
                            )}
                          </div>

                          {!isEditing && (
                            <div className="flex items-center gap-1 flex-shrink-0">
                              <button
                                onClick={() => startEditStep(step)}
                                title="Edit step parameters"
                                className="p-1.5 rounded hover:bg-slate-800 text-slate-400 hover:text-slate-200 transition-colors"
                              >
                                <Edit2 className="w-3.5 h-3.5" />
                              </button>
                              <button
                                onClick={() => moveStep(idx, 'UP')}
                                disabled={idx === 0}
                                title="Move step up"
                                className="p-1.5 rounded hover:bg-slate-800 text-slate-400 hover:text-slate-200 transition-colors disabled:opacity-30"
                              >
                                <ArrowUp className="w-3.5 h-3.5" />
                              </button>
                              <button
                                onClick={() => moveStep(idx, 'DOWN')}
                                disabled={idx === session.steps.length - 1}
                                title="Move step down"
                                className="p-1.5 rounded hover:bg-slate-800 text-slate-400 hover:text-slate-200 transition-colors disabled:opacity-30"
                              >
                                <ArrowDown className="w-3.5 h-3.5" />
                              </button>
                              <button
                                onClick={() => deleteStep(idx)}
                                title="Delete step"
                                className="p-1.5 rounded hover:bg-red-500/10 text-slate-400 hover:text-red-400 transition-colors"
                              >
                                <Trash2 className="w-3.5 h-3.5" />
                              </button>
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>

            {/* Right 4 cols: Save as Test Case Form */}
            <div className="lg:col-span-4 space-y-4">
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                <h3 className="text-sm font-bold text-white flex items-center gap-2">
                  <Sparkles className="w-4 h-4 text-teal-400" />
                  <span>Save as Test Case</span>
                </h3>

                <form onSubmit={handleSaveTestCase} className="space-y-4">
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 mb-1">
                      Test Case Name *
                    </label>
                    <input
                      type="text"
                      value={testCaseName}
                      onChange={(e) => setTestCaseName(e.target.value)}
                      placeholder="e.g. Recorded Checkout Flow"
                      required
                      className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-teal-500"
                    />
                    <p className="text-[10px] text-slate-500 mt-1">
                      Letters, numbers, spaces, hyphens, and underscores only (no dots).
                    </p>
                  </div>

                  <div>
                    <label className="block text-xs font-semibold text-slate-300 mb-1">
                      Description
                    </label>
                    <textarea
                      value={testCaseDescription}
                      onChange={(e) => setTestCaseDescription(e.target.value)}
                      rows={2}
                      placeholder="Brief summary of the recorded test..."
                      className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-teal-500 resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-semibold text-slate-300 mb-1">
                      Tags (comma-separated)
                    </label>
                    <input
                      type="text"
                      value={testCaseTags}
                      onChange={(e) => setTestCaseTags(e.target.value)}
                      placeholder="smoke, auth, regression"
                      className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-teal-500 font-mono"
                    />
                  </div>

                  <div className="pt-2">
                    <button
                      type="submit"
                      disabled={isSaving || session.steps.length === 0 || !testCaseName.trim()}
                      className="w-full py-2.5 px-4 rounded-xl font-bold text-xs bg-gradient-to-r from-teal-500 to-emerald-500 hover:from-teal-400 hover:to-emerald-400 text-slate-950 shadow-md transition-all disabled:opacity-50 flex items-center justify-center gap-2"
                    >
                      {isSaving ? (
                        <>
                          <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                          <span>Saving Test Case...</span>
                        </>
                      ) : (
                        <>
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Save as Test Case ({session.steps.length} Steps)</span>
                        </>
                      )}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Add Assertion Modal */}
      {showAssertionModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4">
          <div className="w-full max-w-md p-6 rounded-2xl bg-slate-800 border border-slate-700 shadow-xl space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-white flex items-center gap-2">
                <Plus className="w-4 h-4 text-amber-400" />
                <span>Add Recorded Assertion</span>
              </h3>
              <button
                onClick={() => setShowAssertionModal(false)}
                className="text-slate-400 hover:text-slate-200"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleAddAssertion} className="space-y-4 text-xs">
              <div>
                <label className="block text-slate-300 font-semibold mb-1">Assertion Type</label>
                <select
                  value={assertionAction}
                  onChange={(e) => setAssertionAction(e.target.value as ActionType)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-200 focus:outline-none focus:border-amber-500"
                >
                  <option value="VERIFY_ELEMENT_VISIBLE">Verify Element Visible</option>
                  <option value="VERIFY_TEXT">Verify Text</option>
                </select>
              </div>

              <div>
                <label htmlFor="assertion-target" className="block text-slate-300 font-semibold mb-1">
                  Target Element
                </label>
                <select
                  id="assertion-target"
                  value={assertionTargetId}
                  onChange={(e) => setAssertionTargetId(e.target.value)}
                  className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-200 focus:outline-none focus:border-amber-500"
                >
                  <option value="">-- Select Target Element --</option>
                  {session?.capturedObjects?.map((obj) => (
                    <option key={obj.id} value={obj.id}>
                      {obj.name}
                    </option>
                  ))}
                </select>
              </div>

              {assertionAction === 'VERIFY_TEXT' && (
                <div>
                  <label className="block text-slate-300 font-semibold mb-1">Expected Text</label>
                  <input
                    type="text"
                    value={assertionExpectedText}
                    onChange={(e) => setAssertionExpectedText(e.target.value)}
                    placeholder="Enter expected text..."
                    required
                    className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-200 focus:outline-none focus:border-amber-500"
                  />
                </div>
              )}

              <div className="flex items-center justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowAssertionModal(false)}
                  className="px-3 py-1.5 rounded-lg bg-slate-700 text-slate-300 hover:bg-slate-600 transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-1.5 rounded-lg bg-amber-500 hover:bg-amber-400 text-slate-950 font-bold transition-colors"
                >
                  Confirm Assertion
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Discard Confirmation Modal */}
      {showDiscardModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4">
          <div className="w-full max-w-sm p-6 rounded-2xl bg-slate-800 border border-slate-700 shadow-xl space-y-4">
            <div className="flex items-center gap-3 text-red-400">
              <AlertCircle className="w-6 h-6 flex-shrink-0" />
              <h3 className="font-bold text-white text-sm">Discard Recording?</h3>
            </div>
            <p className="text-xs text-slate-300">
              Are you sure you want to discard this recording? All {session?.steps.length || 0} recorded steps will be lost.
            </p>
            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                onClick={() => setShowDiscardModal(false)}
                className="px-3 py-1.5 rounded-lg text-xs bg-slate-700 text-slate-300 hover:bg-slate-600 transition-colors"
              >
                Keep Recording
              </button>
              <button
                onClick={discardSession}
                className="px-4 py-1.5 rounded-lg text-xs bg-red-600 hover:bg-red-500 text-white font-bold transition-colors"
              >
                Discard Recording
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Review Drawer / Modal for Extension Recorded Step */}
      {inspectingStep && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-in fade-in duration-150">
          <div className="w-full max-w-2xl bg-slate-900 border border-slate-700 rounded-2xl shadow-2xl flex flex-col max-h-[85vh] overflow-hidden">
            <div className="flex items-center justify-between p-4 border-b border-slate-800 bg-slate-800/50">
              <div className="flex items-center gap-2">
                <Info className="w-4 h-4 text-sky-400" />
                <h3 className="text-sm font-bold text-white">
                  Step #{inspectingStep.sequence || 1} Details: {inspectingStep.action}
                </h3>
              </div>
              <button
                onClick={() => setInspectingStep(null)}
                className="p-1 text-slate-400 hover:text-white rounded-lg hover:bg-slate-700/50"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-5 overflow-y-auto space-y-4 text-xs">
              {inspectingStep.action === 'SUBMIT' && (
                <div className="p-3 rounded-xl bg-sky-500/10 border border-sky-500/20 text-xs text-sky-300 flex items-start gap-2.5">
                  <Info className="w-4 h-4 flex-shrink-0 mt-0.5 text-sky-400" />
                  <div className="leading-relaxed">
                    <span className="font-semibold text-sky-200">Informational Note:</span> This modal allows reviewing the form submit event. When imported into OpenAutomate, the backend automatically converts this into an atomic click on the submit button. You do not need to make any edits here.
                  </div>
                </div>
              )}

              <div>
                <span className="text-slate-400 font-medium">Target Description:</span>
                <p className="text-slate-200 mt-0.5 font-mono">{inspectingStep.targetDescription || 'N/A'}</p>
              </div>

              {inspectingStep.targetUrl && (
                <div>
                  <span className="text-slate-400 font-medium">Target URL:</span>
                  <p className="text-slate-200 mt-0.5 font-mono break-all">{inspectingStep.targetUrl}</p>
                </div>
              )}

              {inspectingStep.textValue && !inspectingStep.isSensitive && (
                <div>
                  <span className="text-slate-400 font-medium">Input Text:</span>
                  <p className="text-slate-200 mt-0.5 font-mono">"{inspectingStep.textValue}"</p>
                </div>
              )}

              {inspectingStep.optionValue && (
                <div>
                  <span className="text-slate-400 font-medium">Option Value:</span>
                  <p className="text-indigo-300 mt-0.5 font-mono">"{inspectingStep.optionValue}"</p>
                </div>
              )}

              {inspectingStep.optionLabel && (
                <div>
                  <span className="text-slate-400 font-medium">Option Label:</span>
                  <p className="text-slate-200 mt-0.5 font-mono">"{inspectingStep.optionLabel}"</p>
                </div>
              )}

              {inspectingStep.key && (
                <div>
                  <span className="text-slate-400 font-medium">Pressed Key:</span>
                  <p className="text-pink-300 mt-0.5 font-mono">{inspectingStep.key}</p>
                </div>
              )}

              {inspectingStep.submitter && (
                <div>
                  <span className="text-slate-400 font-medium">Form Submitter Metadata:</span>
                  <div className="mt-1 bg-slate-950 p-2.5 rounded-lg border border-slate-800 font-mono text-slate-300">
                    <p>Tag: &lt;{inspectingStep.submitter.tagName || 'button'}&gt;</p>
                    {inspectingStep.submitter.text && <p>Text: "{inspectingStep.submitter.text}"</p>}
                    {inspectingStep.submitter.id && <p>ID: {inspectingStep.submitter.id}</p>}
                    {inspectingStep.submitter.name && <p>Name: {inspectingStep.submitter.name}</p>}
                  </div>
                </div>
              )}

              <div>
                <span className="text-slate-400 font-medium">Captured Locator Candidates:</span>
                {Array.isArray(inspectingStep.locators) && inspectingStep.locators.length > 0 ? (
                  <div className="mt-2 divide-y divide-slate-800 rounded-lg border border-slate-800 bg-slate-950/60 overflow-hidden">
                    {inspectingStep.locators.map((loc: any, idx: number) => (
                      <div key={idx} className="p-2.5 flex items-center justify-between gap-3 text-xs">
                        <div className="flex items-center gap-2 min-w-0">
                          <span className="px-1.5 py-0.5 rounded bg-slate-800 text-[10px] font-mono text-sky-400">
                            {loc.strategy}
                          </span>
                          <span className="font-mono text-slate-300 truncate">{loc.value}</span>
                        </div>
                        <div className="flex items-center gap-2 flex-shrink-0 text-[11px] text-slate-400">
                          <span>Priority {loc.priority || idx + 1}</span>
                          {loc.matchCount !== undefined && (
                            <span className={loc.matchCount === 1 ? 'text-emerald-400' : 'text-amber-400'}>
                              matches: {loc.matchCount}
                            </span>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <p className="text-slate-500 mt-1 italic">No locators required for this step.</p>
                )}
              </div>
            </div>

            <div className="p-3 border-t border-slate-800 bg-slate-800/30 flex justify-end">
              <button
                onClick={() => setInspectingStep(null)}
                className="px-4 py-1.5 rounded-lg text-xs font-semibold bg-slate-700 hover:bg-slate-600 text-white"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Execution Results Modal for Recorded Test Case */}
      <ExecutionResultsModal
        isOpen={!!activeExecutionId}
        projectId={projectId}
        executionId={activeExecutionId}
        onClose={() => setActiveExecutionId(null)}
        onReRun={() => handleRunSavedTestCase()}
      />
    </div>
  );
};

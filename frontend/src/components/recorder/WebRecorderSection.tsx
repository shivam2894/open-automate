import React, { useState, useRef } from 'react';
import {
  Radio,
  Play,
  Pause,
  Square,
  Trash2,
  Globe,
  CheckCircle2,
  AlertCircle,
  Shield,
  Layers,
  Sparkles,
  X,
  RefreshCw,
  Chrome,
  Lock,
  Eye,
  Info,
  Puzzle,
  ArrowRight,
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  ActionType,
  TestCase,
  ImportRecordedTestStep,
  ImportRecordedTestCaseRequest,
} from '../../types';
import { useExtensionBridge } from '../../hooks/useExtensionBridge';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { loadExecutionSettings, toExecutionRequestPayload } from '../../utils/executionSettings';
import { ConfirmModal } from '../common/ConfirmModal';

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

  // Loading States
  const [isStarting, setIsStarting] = useState(false);

  // Feedback Messages
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [savedTestCase, setSavedTestCase] = useState<TestCase | null>(null);

  // Save Test Case Form State
  const [testCaseName, setTestCaseName] = useState('');
  const [testCaseDescription, setTestCaseDescription] = useState('');
  const [testCaseTags, setTestCaseTags] = useState('recorded, web');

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
      const payload = toExecutionRequestPayload(settings);
      const res = await api.startExecution(projectId, savedTestCase.id, payload);
      setActiveExecutionId(res.executionId);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to start execution for the recorded test case. Please try again.', 'WebRecorderSection.runRecordedTest'),
      );
    }
  };

  // Extension Bridge Hook (Stage E5B)
  const extensionBridge = useExtensionBridge(projectId);
  const [isImporting, setIsImporting] = useState(false);
  const [showFileUploadWarningModal, setShowFileUploadWarningModal] = useState(false);
  const importOperationIdRef = useRef<string | null>(null);
  const [inspectingStep, setInspectingStep] = useState<any | null>(null);

  const isExtensionActive = extensionBridge.recorderStatus !== 'IDLE' || extensionBridge.recorderSteps.length > 0;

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
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to start browser extension recording. Please verify the extension is paired.', 'WebRecorderSection.startRecording'),
      );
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

    // Check if any recorded step is an unassociated file upload
    const hasUnassociatedFileUpload = extensionBridge.recorderSteps.some((s: any) => {
      const act = s.action || 'CLICK';
      if (act !== 'UPLOAD_FILE') return false;
      const p = s.parameters || {};
      const fp = s.filePath || p.filePath;
      const fps = s.filePaths || p.filePaths;
      const clr = s.clear || p.clear;
      const hasFp = fp && String(fp).trim().length > 0;
      const hasFps = Array.isArray(fps) && fps.length > 0;
      const isClear = clr === true || clr === 'true';
      return !hasFp && !hasFps && !isClear;
    });

    if (hasUnassociatedFileUpload) {
      setShowFileUploadWarningModal(true);
      return;
    }

    await executeImportRecording();
  };

  const executeImportRecording = async () => {
    const cleanName = testCaseName.trim();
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

      // File upload parameters
      if (s.filePath !== undefined) params.filePath = s.filePath;
      if (s.filePaths !== undefined) params.filePaths = s.filePaths;
      if (s.recordedFileName !== undefined) params.recordedFileName = s.recordedFileName;
      if (s.recordedFileNames !== undefined) params.recordedFileNames = s.recordedFileNames;
      if (s.unassociated !== undefined) params.unassociated = s.unassociated;
      if (s.clear !== undefined) params.clear = s.clear;

      if (actionType === 'UPLOAD_FILE') {
        const hasFp = params.filePath && String(params.filePath).trim().length > 0;
        const hasFps = Array.isArray(params.filePaths) && params.filePaths.length > 0;
        const isClear = params.clear === true || params.clear === 'true';
        if (!hasFp && !hasFps && !isClear) {
          params.unassociated = true;
          if (params.filePath === undefined) params.filePath = '';
        }
      }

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
        const hasUploadStep = mappedSteps.some((st) => st.action === 'UPLOAD_FILE');
        if (hasUploadStep) {
          setSuccessMessage(
            `Test Case "${res.testCase.name}" saved as Draft / Incomplete. Please configure test resources before running.`
          );
        } else {
          setSuccessMessage(
            `Test Case "${res.testCase.name}" successfully imported with ${res.importedStepCount} steps and ${res.createdObjects.length} objects created!`
          );
        }
      }
      importOperationIdRef.current = null;
      extensionBridge.clearRecorderBuffer();
      if (onTestCaseSaved) {
        onTestCaseSaved(res.testCase);
      }
    } catch (err: unknown) {
      if (err instanceof ApiClientError && err.status === 409) {
        const msg = err.message?.toLowerCase().includes('already exists')
          ? getUserFriendlyError(err, 'A test case with this name already exists.', 'WebRecorderSection.importRecording')
          : getUserFriendlyError(
              err,
              'Git repository conflict: uncommitted or staged changes exist. Please commit or reset your workspace before importing.',
              'WebRecorderSection.importRecording',
            );
        setErrorMessage(
          err.message?.toLowerCase().includes('already exists')
            ? msg
            : 'Git repository conflict: uncommitted or staged changes exist. Please commit or reset your workspace before importing.',
        );
      } else {
        setErrorMessage(
          getUserFriendlyError(err, 'Unable to import the recorded test case. Please check the test name and steps.', 'WebRecorderSection.importRecording'),
        );
      }
    } finally {
      setIsImporting(false);
    }
  };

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
        return 'bg-slate-500/10 text-muted-foreground border-slate-500/20';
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
        return 'bg-surface-raised text-foreground border-border';
    }
  };

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-5 rounded-2xl bg-gradient-to-r from-slate-900 via-slate-800 to-slate-900 border border-border shadow-md">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-red-500/10 text-red-400 border border-red-500/20">
              <Radio className="w-5 h-5 animate-pulse" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-foreground flex items-center gap-2">
                <span>Web Recorder</span>
                <span className="text-[10px] uppercase font-bold tracking-wider px-2 py-0.5 rounded bg-red-500/10 text-red-700 dark:text-red-300 border border-red-500/20">
                  Record & Playback
                </span>
              </h2>
              <p className="text-xs text-muted-foreground mt-0.5">
                Interact with your website in Chromium to automatically generate ordered test steps, semantic locators, and reusable test objects.
              </p>
            </div>
          </div>
        </div>

        {isExtensionActive && (
          <div className="flex items-center gap-2">
            {extensionBridge.recorderStatus === 'RECORDING' && (
              <button
                onClick={() => extensionBridge.pauseRecording()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-amber-500/10 hover:bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/30 transition-colors"
              >
                <Pause className="w-3.5 h-3.5" />
                <span>Pause</span>
              </button>
            )}

            {extensionBridge.recorderStatus === 'PAUSED' && (
              <button
                onClick={() => extensionBridge.resumeRecording()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30 transition-colors"
              >
                <Play className="w-3.5 h-3.5" />
                <span>Resume</span>
              </button>
            )}

            {extensionBridge.recorderStatus !== 'STOPPED' && (
              <button
                onClick={() => extensionBridge.stopRecording()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-surface-raised hover:bg-surface-raised/80 text-foreground border border-border transition-colors"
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
          <button onClick={() => setErrorMessage(null)} className="text-red-400 hover:text-red-700 dark:text-red-300">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {successMessage && (
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-700 dark:text-emerald-300 text-sm">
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

      {/* Extension Required State (When extension is not paired or not detected) */}
      {!isExtensionActive && (!extensionBridge.isExtensionDetected || extensionBridge.pairingStatus !== 'PAIRED') && (
        <div className="p-8 rounded-2xl bg-[var(--surface-card)] border border-border space-y-6 shadow-sm relative overflow-hidden">
          <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <div className="p-3 rounded-2xl bg-amber-500/10 text-amber-400 border border-amber-500/20">
                <Puzzle className="w-6 h-6" />
              </div>
              <div>
                <h3 className="text-base font-bold text-foreground flex items-center gap-2">
                  <span>OpenAutomate Browser Extension Required</span>
                  <span className={`text-[10px] uppercase font-mono font-bold tracking-wider px-2 py-0.5 rounded ${
                    extensionBridge.isExtensionDetected
                      ? 'bg-sky-500/10 text-sky-700 dark:text-sky-300 border border-sky-500/20'
                      : 'bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20'
                  }`}>
                    {extensionBridge.isExtensionDetected ? `Detected (v${extensionBridge.extensionVersion || '1.0.0'}) • Pairing Required` : 'Not Detected'}
                  </span>
                </h3>
                <p className="text-xs text-muted-foreground mt-0.5">
                  To record interactions and generate test cases with Web Recorder, you must install and pair the OpenAutomate Browser Extension.
                </p>
              </div>
            </div>

            {extensionBridge.isExtensionDetected && (
              <button
                type="button"
                onClick={() => extensionBridge.requestPairing(projectId)}
                disabled={extensionBridge.isPairingLoading}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-red-600 hover:bg-red-500 text-white font-semibold text-xs transition-all shadow-md shrink-0"
              >
                {extensionBridge.isPairingLoading ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Pairing...</span>
                  </>
                ) : (
                  <>
                    <Shield className="w-3.5 h-3.5" />
                    <span>Pair Extension Now</span>
                  </>
                )}
              </button>
            )}
          </div>

          <div className="p-4 rounded-xl bg-[var(--surface-card-muted)] border border-border space-y-3">
            <h4 className="text-xs font-bold text-foreground flex items-center gap-2">
              <Chrome className="w-4 h-4 text-red-400" />
              <span>How to setup and pair the extension:</span>
            </h4>
            <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs text-muted-foreground">
              <div className="p-3 rounded-lg bg-[var(--surface-card)] border border-border">
                <span className="font-bold text-foreground block mb-1">1. Click Extension Button</span>
                Click the <strong className="text-red-400 font-mono font-semibold">Extension</strong> button located in the top-right header of your screen to open the setup guide.
              </div>
              <div className="p-3 rounded-lg bg-[var(--surface-card)] border border-border">
                <span className="font-bold text-foreground block mb-1">2. Download & Install</span>
                Download the extension ZIP package from the modal, unzip it, and load it unpacked in <code className="text-xs font-mono text-cyan-700 dark:text-cyan-300">chrome://extensions</code> (or Edge extensions).
              </div>
              <div className="p-3 rounded-lg bg-[var(--surface-card)] border border-border">
                <span className="font-bold text-foreground block mb-1">3. Pair Workspace</span>
                Click <strong className="text-red-400 font-semibold">Request Pairing</strong> to link this workspace with the extension for instant in-browser recording.
              </div>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row items-center justify-between gap-3 pt-2">
            <p className="text-xs text-muted-foreground flex items-center gap-1.5">
              <span>Need help? Click the</span>
              <button
                type="button"
                onClick={() => window.dispatchEvent(new CustomEvent('open-extension-modal'))}
                className="text-red-400 underline hover:text-red-700 dark:text-red-300 font-medium inline-flex items-center gap-0.5"
              >
                Extension button in the top-right header
              </button>
              <span>to open the setup guide anytime.</span>
            </p>

            <button
              type="button"
              onClick={() => window.dispatchEvent(new CustomEvent('open-extension-modal'))}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg bg-surface-raised border border-border hover:bg-surface-raised text-xs text-foreground font-medium transition-colors"
            >
              <Puzzle className="w-3.5 h-3.5 text-red-400" />
              <span>Open Extension Setup Guide</span>
              <ArrowRight className="w-3 h-3 ml-0.5" />
            </button>
          </div>
        </div>
      )}

      {/* Extension Launcher View (Default & Only View when Paired) */}
      {!isExtensionActive && extensionBridge.isExtensionDetected && extensionBridge.pairingStatus === 'PAIRED' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          <div className="lg:col-span-7 p-6 rounded-2xl bg-[var(--surface-card)] border border-border space-y-5 shadow-sm">
            <div>
              <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                <Chrome className="w-4 h-4 text-red-400" />
                <span>Start Extension Recording Session</span>
              </h3>
              <p className="text-xs text-muted-foreground mt-1">
                Record real user interactions inside your active browser with the OpenAutomate Extension.
              </p>
            </div>

            <div className="p-3 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-xs text-emerald-700 dark:text-emerald-300 flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-emerald-400" />
              <span>Paired with OpenAutomate Extension (v{extensionBridge.extensionVersion || '1.0.0'})</span>
            </div>

            <div className="space-y-4">
              <div>
                <label className="block text-xs font-medium text-foreground mb-1.5">
                  Target Website URL
                </label>
                <div className="relative">
                  <Globe className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-muted-foreground" />
                  <input
                    type="url"
                    value={targetUrl}
                    onChange={(e) => setTargetUrl(e.target.value)}
                    placeholder="https://example.com"
                    className="w-full pl-10 pr-4 py-2.5 bg-[var(--surface-card)] border border-border rounded-xl text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-red-500 transition-all font-mono"
                  />
                </div>
              </div>

              <div className="pt-2">
                <button
                  onClick={handleStartExtensionRecording}
                  disabled={isStarting}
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

          <div className="lg:col-span-5 p-6 rounded-2xl bg-surface-raised/70 border border-border space-y-4 text-xs text-muted-foreground">
            <h4 className="font-bold text-foreground flex items-center gap-2 text-sm">
              <Sparkles className="w-4 h-4 text-amber-400" />
              <span>Manifest V3 In-Browser Recorder</span>
            </h4>
            <div className="space-y-3">
              <div className="flex items-start gap-2.5">
                <Layers className="w-4 h-4 text-foreground mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-foreground">Native Dropdown & Form Capture:</strong> Captures native &lt;select&gt; options, submit buttons, and targeted Enter keypresses cleanly.
                </p>
              </div>
              <div className="flex items-start gap-2.5">
                <Shield className="w-4 h-4 text-emerald-400 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-foreground">Strict Secret Masking:</strong> Sensitive password fields are automatically sanitized to empty strings before persistence.
                </p>
              </div>
              <div className="flex items-start gap-2.5">
                <Globe className="w-4 h-4 text-sky-400 mt-0.5 flex-shrink-0" />
                <p>
                  <strong className="text-foreground">Atomic Git Import:</strong> Generates reusable test objects and version-controlled YAML test cases atomically under project lock.
                </p>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Extension Active Recording Workspace */}
      {isExtensionActive && (
        <div className="space-y-6">
          {/* Status Bar */}
          <div className="p-4 rounded-xl bg-[var(--surface-card)] border border-border flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs">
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
                  <span className="font-bold text-foreground uppercase tracking-wider text-[11px]">
                    {extensionBridge.recorderStatus}
                  </span>
                  <span className="text-muted-foreground">•</span>
                  <span className="font-semibold text-foreground">Browser Extension Session</span>
                </div>
                {extensionBridge.activeRecorderUrl && (
                  <span className="text-muted-foreground font-mono text-[11px] truncate max-w-md inline-block">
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
              <div className="p-5 rounded-2xl bg-[var(--surface-card)] border border-border space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                    <Layers className="w-4 h-4 text-red-400" />
                    <span>Recorded Steps ({extensionBridge.recorderSteps.length})</span>
                  </h3>
                </div>

                {extensionBridge.recorderSteps.length === 0 ? (
                  <div className="text-center py-12 px-4 rounded-xl border border-dashed border-border bg-[var(--surface-card-muted)]">
                    <Radio className="w-8 h-8 text-red-400/50 mx-auto mb-2 animate-pulse" />
                    <p className="text-xs text-muted-foreground font-medium">
                      Waiting for interactions in the browser tab...
                    </p>
                    <p className="text-[11px] text-muted-foreground mt-1">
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
                          className="flex items-center justify-between gap-3 p-3 rounded-xl bg-[var(--surface-card)] border border-border hover:border-border transition-colors text-xs"
                        >
                          <div className="flex items-center gap-3 min-w-0">
                            <span className="font-mono text-muted-foreground font-bold w-5 text-right flex-shrink-0">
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
                              <p className="text-foreground font-medium truncate">
                                {step.targetDescription || (step.targetUrl ? `Navigate to ${step.targetUrl}` : step.suggestedObjectName || 'Element Interaction')}
                              </p>

                              <div className="flex items-center gap-2 text-[11px] text-muted-foreground mt-0.5">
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
                                  <span className="font-mono text-foreground truncate">
                                    "{step.textValue}"
                                  </span>
                                )}
                                {step.optionValue && (
                                  <span className="font-mono text-indigo-700 dark:text-indigo-300">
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
                                  <span className="font-mono text-cyan-700 dark:text-cyan-300">
                                    [{step.rowIndex}, {step.columnIndex}]
                                  </span>
                                )}
                                {step.nodePath && (
                                  <span className="font-mono text-lime-700 dark:text-lime-300">
                                    path: {Array.isArray(step.nodePath) ? step.nodePath.join(' > ') : step.nodePath}
                                  </span>
                                )}
                                {step.key && (
                                  <span className="font-mono text-pink-300">
                                    key: {step.key}
                                  </span>
                                )}
                                {step.submitter && (
                                  <span className="text-[10px] text-muted-foreground">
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
                              className="p-1 text-muted-foreground hover:text-sky-400 rounded hover:bg-surface-raised transition-colors"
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
              <div className="p-5 rounded-2xl bg-[var(--surface-card)] border border-border space-y-4 shadow-sm">
                <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                  <Sparkles className="w-4 h-4 text-red-400" />
                  <span>Import as Test Case</span>
                </h3>

                <div className="p-2.5 rounded-lg bg-sky-500/10 dark:bg-sky-950/40 border border-sky-800/50 text-[11px] text-sky-800 dark:text-sky-200 leading-relaxed flex items-start gap-2">
                  <Info className="w-4 h-4 text-sky-400 shrink-0 mt-0.5" />
                  <span>
                    Importing your recorded steps creates the test case and object repository items, and automatically clears the extension recording buffer and browser HUD.
                  </span>
                </div>

                <form onSubmit={handleImportExtensionRecording} className="space-y-4">
                  <div>
                    <label className="block text-xs font-semibold text-foreground mb-1">
                      Test Case Name *
                    </label>
                    <input
                      type="text"
                      value={testCaseName}
                      onChange={(e) => setTestCaseName(e.target.value)}
                      placeholder="e.g. Recorded Checkout Flow"
                      required
                      className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-red-500"
                    />
                    <p className="text-[10px] text-muted-foreground mt-1">
                      Letters, numbers, spaces, hyphens, and underscores only (no dots).
                    </p>
                  </div>

                  <div>
                    <label className="block text-xs font-semibold text-foreground mb-1">
                      Description
                    </label>
                    <textarea
                      value={testCaseDescription}
                      onChange={(e) => setTestCaseDescription(e.target.value)}
                      rows={2}
                      placeholder="Brief summary of the recorded test..."
                      className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-red-500 resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-semibold text-foreground mb-1">
                      Tags (comma-separated)
                    </label>
                    <input
                      type="text"
                      value={testCaseTags}
                      onChange={(e) => setTestCaseTags(e.target.value)}
                      placeholder="smoke, recorded, extension"
                      className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-red-500 font-mono"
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

      {/* Review Drawer / Modal for Extension Recorded Step */}
      {inspectingStep && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-in fade-in duration-150">
          <div className="w-full max-w-2xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl flex flex-col max-h-[85vh] overflow-hidden">
            <div className="flex items-center justify-between p-4 border-b border-border bg-surface-raised/70">
              <div className="flex items-center gap-2">
                <Info className="w-4 h-4 text-sky-400" />
                <h3 className="text-sm font-bold text-foreground">
                  Step #{inspectingStep.sequence || 1} Details: {inspectingStep.action}
                </h3>
              </div>
              <button
                onClick={() => setInspectingStep(null)}
                className="p-1 text-muted-foreground hover:text-foreground rounded-lg hover:bg-surface-raised/50"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-5 overflow-y-auto space-y-4 text-xs">
              {inspectingStep.action === 'SUBMIT' && (
                <div className="p-3 rounded-xl bg-sky-500/10 border border-sky-500/20 text-xs text-sky-700 dark:text-sky-300 flex items-start gap-2.5">
                  <Info className="w-4 h-4 flex-shrink-0 mt-0.5 text-sky-400" />
                  <div className="leading-relaxed">
                    <span className="font-semibold text-sky-800 dark:text-sky-200">Informational Note:</span> This modal allows reviewing the form submit event. When imported into OpenAutomate, the backend automatically converts this into an atomic click on the submit button. You do not need to make any edits here.
                  </div>
                </div>
              )}

              <div>
                <span className="text-muted-foreground font-medium">Target Description:</span>
                <p className="text-foreground mt-0.5 font-mono">{inspectingStep.targetDescription || 'N/A'}</p>
              </div>

              {inspectingStep.targetUrl && (
                <div>
                  <span className="text-muted-foreground font-medium">Target URL:</span>
                  <p className="text-foreground mt-0.5 font-mono break-all">{inspectingStep.targetUrl}</p>
                </div>
              )}

              {inspectingStep.textValue && !inspectingStep.isSensitive && (
                <div>
                  <span className="text-muted-foreground font-medium">Input Text:</span>
                  <p className="text-foreground mt-0.5 font-mono">"{inspectingStep.textValue}"</p>
                </div>
              )}

              {inspectingStep.optionValue && (
                <div>
                  <span className="text-muted-foreground font-medium">Option Value:</span>
                  <p className="text-indigo-700 dark:text-indigo-300 mt-0.5 font-mono">"{inspectingStep.optionValue}"</p>
                </div>
              )}

              {inspectingStep.optionLabel && (
                <div>
                  <span className="text-muted-foreground font-medium">Option Label:</span>
                  <p className="text-foreground mt-0.5 font-mono">"{inspectingStep.optionLabel}"</p>
                </div>
              )}

              {inspectingStep.key && (
                <div>
                  <span className="text-muted-foreground font-medium">Pressed Key:</span>
                  <p className="text-pink-300 mt-0.5 font-mono">{inspectingStep.key}</p>
                </div>
              )}

              {inspectingStep.submitter && (
                <div>
                  <span className="text-muted-foreground font-medium">Form Submitter Metadata:</span>
                  <div className="mt-1 bg-surface p-2.5 rounded-lg border border-border font-mono text-foreground">
                    <p>Tag: &lt;{inspectingStep.submitter.tagName || 'button'}&gt;</p>
                    {inspectingStep.submitter.text && <p>Text: "{inspectingStep.submitter.text}"</p>}
                    {inspectingStep.submitter.id && <p>ID: {inspectingStep.submitter.id}</p>}
                    {inspectingStep.submitter.name && <p>Name: {inspectingStep.submitter.name}</p>}
                  </div>
                </div>
              )}

              <div>
                <span className="text-muted-foreground font-medium">Captured Locator Candidates:</span>
                {Array.isArray(inspectingStep.locators) && inspectingStep.locators.length > 0 ? (
                  <div className="mt-2 divide-y divide-border rounded-lg border border-border bg-[var(--surface-card-muted)] overflow-hidden">
                    {inspectingStep.locators.map((loc: any, idx: number) => (
                      <div key={idx} className="p-2.5 flex items-center justify-between gap-3 text-xs">
                        <div className="flex items-center gap-2 min-w-0">
                          <span className="px-1.5 py-0.5 rounded bg-surface-raised text-[10px] font-mono text-sky-400">
                            {loc.strategy}
                          </span>
                          <span className="font-mono text-foreground truncate">{loc.value}</span>
                        </div>
                        <div className="flex items-center gap-2 flex-shrink-0 text-[11px] text-muted-foreground">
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
                  <p className="text-muted-foreground mt-1 italic">No locators required for this step.</p>
                )}
              </div>
            </div>

            <div className="p-3 border-t border-border bg-surface-raised/70 flex justify-end">
              <button
                onClick={() => setInspectingStep(null)}
                className="px-4 py-1.5 rounded-lg text-xs font-semibold bg-surface-raised hover:bg-surface-raised/80 text-foreground"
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

      {/* File Upload Warning Modal */}
      <ConfirmModal
        isOpen={showFileUploadWarningModal}
        title="File Upload Configuration Required"
        message="Your recorded session contains one or more file upload steps ('UPLOAD_FILE'). For browser security reasons, web recorders cannot automatically capture or read local files directly from your computer during recording."
        warningNote="Before running this test, you will need to upload your test file in Test Resources and configure its path in the Test Case Editor. This test case will be saved as 'Draft / Incomplete' (Not Validated) until the file is associated."
        confirmLabel="Save as Incomplete Draft"
        cancelLabel="Back to Recording"
        isDanger={false}
        isLoading={isImporting}
        onConfirm={() => {
          setShowFileUploadWarningModal(false);
          executeImportRecording();
        }}
        onCancel={() => setShowFileUploadWarningModal(false)}
      />
    </div>
  );
};

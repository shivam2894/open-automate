import React, { useState, useEffect, useMemo } from 'react';
import {
  X,
  Play,
  CheckCircle2,
  AlertCircle,
  AlertTriangle,
  Clock,
  Layers,
  RefreshCw,
  Target,
  ChevronDown,
  ChevronUp,
  Copy,
  Check,
  Terminal,
  Download,
  FileText,
  FileCode,
  Camera,
  Film,
  Eye,
  Sliders,
  BarChart3,
  Database,
  Search,
  Trash2,
  HardDrive,
  Sparkles,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  ExecutionResult,
  LocatorAttempt,
  ScreenshotArtifact,
  StepExecutionResult,
  TestCase,
  TestCaseGroupSummary,
  ExecutionArtifactResponse,
  ConsoleMessageDto,
} from '../../types';
import { ExecutionTreeViewer } from './ExecutionTreeViewer';
import { TraceViewerModal } from './TraceViewerModal';
import { TestCaseIterationsModal } from '../suites/TestCaseIterationsModal';
import { SegmentedProgressBar } from '../analytics/SegmentedProgressBar';
import { DatasetViewerModal } from '../common/DatasetViewerModal';
import { ExpandableErrorMessage } from '../common/ExpandableErrorMessage';
import { copyToClipboard } from '../../utils/clipboard';
import { useExecutionStream } from '../../hooks/useExecutionStream';

interface ExecutionResultsModalProps {
  isOpen: boolean;
  projectId: string;
  executionId: string | null;
  onClose: () => void;
  onReRun?: (testCaseId: string, execution?: ExecutionResult) => void;
}

/**
 * Masks sensitive values like passwords or authorization tokens from error text.
 */
function maskSensitive(text: string): string {
  if (!text) return '';
  return text
    .replace(/(password['"]?\s*[:=]\s*['"])([^'"]+)(['"])/gi, '$1[PROTECTED]$3')
    .replace(/(token['"]?\s*[:=]\s*['"])([^'"]+)(['"])/gi, '$1[PROTECTED]$3');
}

/**
 * Deduplicates repeated error text blocks (e.g. when identical paragraphs appear back-to-back).
 */
function deduplicateErrorText(text: string): string {
  if (!text) return '';
  const trimmed = text.trim();
  const len = trimmed.length;
  if (len > 40 && len % 2 === 0) {
    const half = len / 2;
    const firstHalf = trimmed.substring(0, half).trim();
    const secondHalf = trimmed.substring(half).trim();
    if (firstHalf === secondHalf) {
      return firstHalf;
    }
  }
  const paragraphs = trimmed.split(/\n\s*\n/).map((p) => p.trim());
  if (paragraphs.length === 2 && paragraphs[0] === paragraphs[1]) {
    return paragraphs[0];
  }
  return trimmed;
}

/**
 * Safely formats browser engine identifiers (case-insensitive) for display.
 */
function formatBrowserEngineName(browser?: string): string {
  if (!browser) return 'Chromium';
  const normalized = browser.toUpperCase();
  if (normalized === 'CHROMIUM') return 'Chromium';
  if (normalized === 'FIREFOX') return 'Firefox';
  if (normalized === 'WEBKIT') return 'WebKit';
  return browser;
}

/**
 * Parses structured locator attempt entries from raw diagnostic strings if structured
 * objects were not populated directly by the backend.
 */
function parseLocatorAttempts(raw: string): LocatorAttempt[] {
  if (!raw) return [];
  const attempts: LocatorAttempt[] = [];
  const regex = /\[Priority\s+(\d+)\]\s+([A-Z_]+):\s+"([^"]+)"\s+->\s+([^;]+)/g;
  let match: RegExpExecArray | null;
  while ((match = regex.exec(raw)) !== null) {
    const priority = parseInt(match[1], 10);
    const strategy = match[2];
    const locatorValue = match[3];
    const message = match[4].trim();
    let status = 'ERROR';
    if (message.includes('Timed out')) status = 'TIMEOUT';
    else if (message.includes('0 elements')) status = 'NOT_FOUND';
    else if (message.includes('Ambiguous')) status = 'AMBIGUOUS';

    attempts.push({
      priority,
      strategy,
      locatorValue,
      status,
      message,
    });
  }
  return attempts;
}

/**
 * Produces a concise, human-readable summary message for enterprise error banners.
 */
function cleanErrorMessage(raw?: string, targetName?: string): string {
  if (!raw) return 'An error occurred during step execution.';
  let clean = raw.replace(/^Step\s+\d+\s+\('[^']*'\)\s+(?:failed|encountered error):\s*/i, '');

  if (clean.includes('Failed to resolve object') || clean.includes('locator(s)')) {
    const obj = targetName || clean.match(/Failed to resolve object\s+['"]([^'"]+)['"]/i)?.[1] || 'target element';
    return `The target element '${obj}' could not be located on the page using any configured locator.`;
  }

  if (clean.toLowerCase().includes('expected text')) {
    return clean.split(';')[0].trim();
  }

  if (clean.includes(';') && clean.length > 80) {
    return clean.split(';')[0].trim();
  }

  return clean;
}

export const ExecutionResultsModal: React.FC<ExecutionResultsModalProps> = ({
  isOpen,
  projectId,
  executionId,
  onClose,
  onReRun,
}) => {
  const [overrideExecutionId, setOverrideExecutionId] = useState<string | null>(null);
  const currentExecutionId = overrideExecutionId || executionId;

  const {
    execution,
    setExecution,
    isLoading,
    error: fetchError,
    isReconnecting,
    bufferOverflow,
  } = useExecutionStream({
    projectId,
    executionId: currentExecutionId,
    isOpen,
  });

  const [expandedDiagnostics, setExpandedDiagnostics] = useState<Record<number, boolean>>({});
  const [showTopTechnicalDetails, setShowTopTechnicalDetails] = useState(false);
  const [applyingHealedKey, setApplyingHealedKey] = useState<string | null>(null);
  const [appliedHealedKeys, setAppliedHealedKeys] = useState<Record<string, boolean>>({});
  const [copiedTop, setCopiedTop] = useState(false);
  const [copiedStepIdx, setCopiedStepIdx] = useState<number | null>(null);
  const [previewScreenshotUrl, setPreviewScreenshotUrl] = useState<string | null>(null);
  const [previewScreenshotTitle, setPreviewScreenshotTitle] = useState<string | null>(null);
  const [showTraceViewer, setShowTraceViewer] = useState(false);
  const [failedImages, setFailedImages] = useState<Record<string, boolean>>({});
  const [isViewingDataset, setIsViewingDataset] = useState(false);
  const [iterationsGroup, setIterationsGroup] = useState<TestCaseGroupSummary | null>(null);
  const [isLoadingIterations, setIsLoadingIterations] = useState(false);
  const [traceViewingTc, setTraceViewingTc] = useState<{
    executionId: string;
    testCaseName: string;
    traceArtifact?: any;
  } | null>(null);

  useEffect(() => {
    setOverrideExecutionId(null);
    setIterationsGroup(null);
  }, [executionId, isOpen]);

  // Live elapsed timer when execution is actively running
  const [liveElapsedSec, setLiveElapsedSec] = useState<number | null>(null);
  const [resumeFile, setResumeFile] = useState<File | null>(null);
  const [isResuming, setIsResuming] = useState(false);
  const [resumeError, setResumeError] = useState<string | null>(null);

  const handleResumeExecution = async () => {
    if (!execution) return;
    const targetExecId = execution.executionId || (execution as any).id || activeExecutionId;
    if (!targetExecId || !api.resumeExecution) return;
    setIsResuming(true);
    setResumeError(null);
    try {
      const updated = await api.resumeExecution(projectId, targetExecId, resumeFile || undefined);
      setExecution(updated);
      setResumeFile(null);
    } catch (err: unknown) {
      setResumeError(err instanceof Error ? err.message : 'Unable to resume execution. Please try again.');
    } finally {
      setIsResuming(false);
    }
  };

  const handleViewIterations = async () => {
    if (!execution) return;
    setIsLoadingIterations(true);
    try {
      const parentId = execution.parentExecutionId || activeExecutionId;
      const iters = await api.getExecutionIterations(projectId, parentId);
      const mapped = iters.map((it, idx) => ({
        order: it.dataIterationIndex || idx + 1,
        testCaseId: it.testCaseId,
        testCaseName: it.testCaseName || execution.testCaseName || 'Test Case',
        executionId: it.executionId,
        status: it.status as any,
        durationMs: it.durationMs,
        errorMessage: it.errorMessage,
        traceArtifact: it.traceArtifact,
        iterationIndex: it.dataIterationIndex,
        totalIterations: it.totalIterations,
        iterationDataSummary: it.iterationDataSummary,
        datasetPath: it.datasetPath,
        datasetSha256: it.datasetSha256,
      }));
      const passedCount = mapped.filter((m) => m.status === 'PASSED').length;
      const failedCount = mapped.filter((m) => m.status === 'FAILED' || m.status === 'ERROR').length;
      const runningCount = mapped.filter((m) => m.status === 'RUNNING').length;
      const cancelledCount = mapped.filter((m) => m.status === 'CANCELLED').length;
      const pendingCount = mapped.filter((m) => m.status === 'QUEUED' || m.status === 'SKIPPED').length;

      const groupSummary: TestCaseGroupSummary = {
        testCaseId: execution.testCaseId,
        testCaseName: execution.testCaseName || 'Test Case',
        dataDriven: true,
        datasetPath: execution.datasetPath,
        totalIterations: execution.totalIterations || mapped.length,
        completedIterations: passedCount + failedCount + cancelledCount,
        passedCount,
        failedCount,
        runningCount,
        pendingCount,
        cancelledCount,
        errorCount: 0,
        status: execution.status as any,
        durationMs: execution.durationMs,
        errorMessage: execution.errorMessage,
        executionId: parentId,
        traceMode: execution.traceMode,
        iterations: mapped,
      };
      setIterationsGroup(groupSummary);
    } catch (err) {
      console.error('Failed to load iterations', err);
    } finally {
      setIsLoadingIterations(false);
    }
  };

  useEffect(() => {
    const status = execution?.status?.toUpperCase();
    const isActivelyExecuting = status === 'RUNNING' || status === 'DISPATCHED' || status === 'WAITING_FOR_USER' || status === 'CANCEL_PENDING';
    if (!execution || !isActivelyExecuting) {
      setLiveElapsedSec(null);
      return;
    }

    const startTimeMs = execution.startTime ? new Date(execution.startTime).getTime() : Date.now();
    const updateTimer = () => {
      const elapsed = Math.max(0, Math.floor((Date.now() - startTimeMs) / 1000));
      setLiveElapsedSec(elapsed);
    };

    updateTimer();
    const timer = setInterval(updateTimer, 1000);
    return () => clearInterval(timer);
  }, [execution?.status, execution?.startTime]);

  const activeExecutionId = execution?.executionId || (execution as any)?.id || executionId || '';
  const [authoredTestCase, setAuthoredTestCase] = useState<TestCase | null>(null);

  useEffect(() => {
    if (!isOpen || !projectId || !execution?.testCaseId || !api.getTestCase) {
      setAuthoredTestCase(null);
      return;
    }
    let mounted = true;
    Promise.resolve(api.getTestCase(projectId, execution.testCaseId))
      .then((tc) => {
        if (mounted && tc) setAuthoredTestCase(tc);
      })
      .catch(() => {
        if (mounted) setAuthoredTestCase(null);
      });
    return () => {
      mounted = false;
    };
  }, [isOpen, projectId, execution?.testCaseId]);

  // Phase 10: Video Recording & Console Telemetry State
  const [artifacts, setArtifacts] = useState<ExecutionArtifactResponse[]>([]);
  const [selectedVideoFilename, setSelectedVideoFilename] = useState<string>('video.webm');
  const [videoError, setVideoError] = useState<string | null>(null);
  const [localRefInput, setLocalRefInput] = useState<string>('');
  const [savingLocalRef, setSavingLocalRef] = useState(false);
  const [localRefSavedMsg, setLocalRefSavedMsg] = useState<string | null>(null);
  const [deletingVideo, setDeletingVideo] = useState(false);
  const [confirmDeleteVideo, setConfirmDeleteVideo] = useState(false);
  const [videoActionError, setVideoActionError] = useState<string | null>(null);
  const [consoleLogs, setConsoleLogs] = useState<ConsoleMessageDto[]>([]);
  const [isLoadingLogs, setIsLoadingLogs] = useState(false);
  const [showConsoleDrawer, setShowConsoleDrawer] = useState(false);
  const [consoleLogLevel, setConsoleLogLevel] = useState<'ALL' | 'ERROR' | 'WARN' | 'INFO' | 'DEBUG'>('ALL');
  const [consoleSearch, setConsoleSearch] = useState('');
  const [consoleStepFilter, setConsoleStepFilter] = useState<string>('ALL');
  const [hideBranchNotTaken, setHideBranchNotTaken] = useState(false);
  const [showFailurePathOnly, setShowFailurePathOnly] = useState(false);

  useEffect(() => {
    if (!isOpen || !activeExecutionId) {
      setArtifacts([]);
      setConsoleLogs([]);
      setSelectedVideoFilename('video.webm');
      setVideoError(null);
      setShowConsoleDrawer(false);
      return;
    }

    let isMounted = true;

    // Load registered execution artifacts (videos, screenshots, traces, logs)
    if (api.listExecutionArtifacts) {
      api.listExecutionArtifacts(projectId, activeExecutionId)
        .then((res) => {
          if (isMounted && Array.isArray(res)) {
            setArtifacts(res);
            const videos = res.filter((a) => a.artifactType === 'VIDEO' || a.filename?.endsWith('.webm'));
            if (videos.length > 0) {
              setSelectedVideoFilename((curr) => {
                if (videos.some((v) => v.filename === curr)) return curr;
                return videos[0].filename;
              });
            }
          }
        })
        .catch(() => {
          // Non-blocking fallback
        });
    }

    // Load console telemetry logs once execution reaches a terminal state
    const isTerminalForLogs = Boolean(
      execution?.status &&
      ['PASSED', 'FAILED', 'CANCELLED', 'ERROR', 'COMPLETED'].includes(execution.status)
    );
    if (api.getExecutionConsoleLogs && isTerminalForLogs) {
      setIsLoadingLogs(true);
      api.getExecutionConsoleLogs(projectId, activeExecutionId)
        .then((logs) => {
          if (isMounted && Array.isArray(logs)) {
            setConsoleLogs(logs);
          }
        })
        .catch(() => {
          if (isMounted) setConsoleLogs([]);
        })
        .finally(() => {
          if (isMounted) setIsLoadingLogs(false);
        });
    }

    return () => {
      isMounted = false;
    };
  }, [isOpen, activeExecutionId, projectId, execution?.status]);

  // Merged Video Artifacts (from execution result and artifact registry)
  const allVideoArtifacts = useMemo(() => {
    const artifactByName = new Map<string, ExecutionArtifactResponse>();
    for (const a of artifacts) {
      if (a.filename) {
        artifactByName.set(a.filename, a);
      }
    }

    const list: {
      filename: string;
      label: string;
      fileSizeBytes?: number;
      sha256Hash?: string;
      isPopup?: boolean;
      localReferencePath?: string;
      deletedAt?: string;
      deletionReason?: string;
      retentionExpiresAt?: string;
    }[] = [];
    const seen = new Set<string>();

    if (execution?.videoArtifacts && Array.isArray(execution.videoArtifacts)) {
      for (const v of execution.videoArtifacts) {
        if (!seen.has(v.filename)) {
          seen.add(v.filename);
          const isPopup = Boolean(v.popupIndex) || v.filename.includes('popup');
          const reg = artifactByName.get(v.filename);
          list.push({
            filename: v.filename,
            label: isPopup ? (v.popupIndex ? `Popup #${v.popupIndex}` : v.filename) : 'Primary Video',
            fileSizeBytes: reg?.fileSizeBytes ?? v.fileSizeBytes,
            sha256Hash: reg?.sha256Hash ?? v.sha256Hash,
            isPopup,
            localReferencePath: reg?.localReferencePath,
            deletedAt: reg?.deletedAt,
            deletionReason: reg?.deletionReason,
            retentionExpiresAt: reg?.retentionExpiresAt,
          });
        }
      }
    }

    for (const a of artifacts) {
      if ((a.artifactType === 'VIDEO' || a.filename?.endsWith('.webm')) && !seen.has(a.filename)) {
        seen.add(a.filename);
        const isPopup = a.filename.includes('popup');
        list.push({
          filename: a.filename,
          label: isPopup ? a.filename.replace('.webm', '').replace('video-', '').replace('-', ' ') : 'Primary Video',
          fileSizeBytes: a.fileSizeBytes,
          sha256Hash: a.sha256Hash,
          isPopup,
          localReferencePath: a.localReferencePath,
          deletedAt: a.deletedAt,
          deletionReason: a.deletionReason,
          retentionExpiresAt: a.retentionExpiresAt,
        });
      }
    }

    return list;
  }, [execution?.videoArtifacts, artifacts]);

  const allScreenshotArtifacts = useMemo<ScreenshotArtifact[]>(() => {
    const list: ScreenshotArtifact[] = [];
    const seen = new Set<string>();
    const rawScreenshots = execution?.screenshotArtifacts || execution?.screenshots || [];
    for (const s of rawScreenshots) {
      const key = s.filename || s.id;
      if (key && !seen.has(key)) {
        seen.add(key);
        list.push(s);
      }
    }

    const screenshotTypes = new Set([
      'SCREENSHOT',
      'STEP_BEFORE',
      'STEP_AFTER',
      'STEP_FAILURE',
      'STEP_SCREENSHOT',
      'FULL_PAGE',
    ]);
    for (const a of artifacts) {
      if (!screenshotTypes.has((a.artifactType || '').toUpperCase())) continue;
      const key = a.filename || a.id;
      if (!key || seen.has(key)) continue;
      seen.add(key);

      let phase = a.screenshotPhase;
      if (!phase) {
        if (a.artifactType === 'STEP_FAILURE') phase = 'FAILURE';
        else if (a.artifactType === 'STEP_BEFORE') phase = 'BEFORE';
        else if (a.artifactType === 'STEP_AFTER') phase = 'AFTER';
        else phase = 'STEP';
      }

      list.push({
        id: a.id,
        invocationId: a.invocationId,
        executionSeq: a.stepIndex,
        stepIndex: a.stepIndex ?? 0,
        phase,
        filename: a.filename,
        storageKey: a.storageKey,
        capturedAt: a.capturedAt,
        fileSizeBytes: a.fileSizeBytes,
      });
    }

    return list.sort((a, b) => {
      const seqA = a.executionSeq || a.stepIndex || 0;
      const seqB = b.executionSeq || b.stepIndex || 0;
      if (seqA !== seqB) return seqA - seqB;
      const order = (p?: string) => (p === 'BEFORE' || p === 'BEFORE_STEP' ? 0 : p === 'AFTER' || p === 'AFTER_STEP' ? 1 : p === 'FAILURE' ? 2 : 3);
      return order(a.phase) - order(b.phase);
    });
  }, [execution?.screenshotArtifacts, execution?.screenshots, artifacts]);

  const selectedVideoObj = useMemo(() => {
    return allVideoArtifacts.find((v) => v.filename === selectedVideoFilename) || allVideoArtifacts[0];
  }, [allVideoArtifacts, selectedVideoFilename]);

  useEffect(() => {
    setLocalRefInput(selectedVideoObj?.localReferencePath || '');
    setLocalRefSavedMsg(null);
    setConfirmDeleteVideo(false);
    setVideoActionError(null);
  }, [selectedVideoObj?.filename, selectedVideoObj?.localReferencePath]);

  const upsertArtifactRecord = (updated: ExecutionArtifactResponse) => {
    setArtifacts((prev) => {
      const idx = prev.findIndex((item) => item.filename === updated.filename);
      if (idx >= 0) {
        const next = [...prev];
        next[idx] = updated;
        return next;
      }
      return [...prev, updated];
    });
  };

  const handleDeleteVideo = async () => {
    if (!projectId || !activeExecutionId || !selectedVideoObj) return;
    setDeletingVideo(true);
    setVideoActionError(null);
    try {
      const updated = await api.deleteExecutionVideo(projectId, activeExecutionId, selectedVideoObj.filename);
      upsertArtifactRecord(updated);
      setConfirmDeleteVideo(false);
      setVideoError(null);
    } catch (err: unknown) {
      setVideoActionError(
        getUserFriendlyError(err, 'Unable to delete video from server. Please try again.', 'ExecutionResultsModal.deleteVideo'),
      );
    } finally {
      setDeletingVideo(false);
    }
  };

  const handleSaveLocalReference = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!projectId || !activeExecutionId || !selectedVideoObj) return;
    setSavingLocalRef(true);
    setVideoActionError(null);
    setLocalRefSavedMsg(null);
    try {
      const updated = await api.saveExecutionVideoLocalReference(
        projectId,
        activeExecutionId,
        selectedVideoObj.filename,
        localRefInput.trim()
      );
      upsertArtifactRecord(updated);
      setLocalRefSavedMsg(localRefInput.trim() ? 'Local storage path saved' : 'Local storage path cleared');
    } catch (err: unknown) {
      setVideoActionError(
        getUserFriendlyError(err, 'Unable to save local storage reference. Please try again.', 'ExecutionResultsModal.saveLocalRef'),
      );
    } finally {
      setSavingLocalRef(false);
    }
  };

  // Filtered Console Logs
  const filteredLogs = useMemo(() => {
    return consoleLogs.filter((log) => {
      if (consoleLogLevel !== 'ALL' && log.level !== consoleLogLevel) {
        return false;
      }
      if (consoleStepFilter !== 'ALL') {
        if (consoleStepFilter.startsWith('inv:')) {
          if (log.invocationId !== consoleStepFilter.slice(4)) return false;
        } else {
          const st = parseInt(consoleStepFilter, 10);
          if (log.stepIndex !== st) return false;
        }
      }
      if (consoleSearch.trim()) {
        const query = consoleSearch.toLowerCase();
        const textMatch = log.text?.toLowerCase().includes(query);
        const locMatch = log.location?.toLowerCase().includes(query);
        if (!textMatch && !locMatch) return false;
      }
      return true;
    });
  }, [consoleLogs, consoleLogLevel, consoleStepFilter, consoleSearch]);

  useEffect(() => {
    if (!isOpen || !executionId) {
      setExpandedDiagnostics({});
      setShowTopTechnicalDetails(false);
      setShowTraceViewer(false);
      setFailedImages({});
    }
  }, [isOpen, executionId]);

  const [isCancelling, setIsCancelling] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  const handleCancel = async () => {
    if (!executionId || isCancelling) return;
    setIsCancelling(true);
    setCancelError(null);
    try {
      const updated = await api.cancelExecution(projectId, executionId, 'Cancelled by user');
      setExecution(updated);
    } catch (err: unknown) {
      setCancelError(
        getUserFriendlyError(err, 'Unable to cancel execution. Please try again.', 'ExecutionResultsModal.cancelExecution'),
      );
    } finally {
      setIsCancelling(false);
    }
  };

  const toggleDiagnostic = (index: number) => {
    setExpandedDiagnostics((prev) => ({
      ...prev,
      [index]: !prev[index],
    }));
  };

  const handleCopy = async (text: string, isTop: boolean, stepIdx?: number) => {
    const res = await copyToClipboard(text);
    if (res.success) {
      if (isTop) {
        setCopiedTop(true);
        setTimeout(() => setCopiedTop(false), 2000);
      } else if (typeof stepIdx === 'number') {
        setCopiedStepIdx(stepIdx);
        setTimeout(() => setCopiedStepIdx(null), 2000);
      }
    }
  };

  const isQueued = execution?.status === 'QUEUED';
  const isRunning = execution?.status === 'RUNNING';
  const isWaitingForUser = execution?.status === 'WAITING_FOR_USER';
  const isCancelPending = execution?.status === 'CANCEL_PENDING';
  const isCancelled = execution?.status === 'CANCELLED';
  const isPassed = execution?.status === 'PASSED';
  const isFailed = execution?.status === 'FAILED';
  const isError = execution?.status === 'ERROR';
  const isTerminal = isPassed || isFailed || isError || isCancelled;
  const isDataDrivenParent = Boolean(
    execution &&
    execution.totalIterations &&
    execution.totalIterations > 0 &&
    (execution.dataIterationIndex === undefined || execution.dataIterationIndex === null)
  );

  useEffect(() => {
    if (!iterationsGroup || !isRunning) return;
    const interval = setInterval(() => {
      handleViewIterations();
    }, 2000);
    return () => clearInterval(interval);
  }, [Boolean(iterationsGroup), isRunning]);

  // Authoritative total step count: preserves original plan count even while running or when failed
  const totalSteps = execution?.totalSteps ?? execution?.stepResults?.length ?? 0;
  const passedSteps = execution?.stepResults?.filter((s) => s.status === 'PASSED').length || 0;
  const failedSteps = execution?.stepResults?.filter((s) => s.status === 'FAILED' || s.status === 'ERROR').length || 0;
  const skippedSteps = execution?.stepResults?.filter((s) => s.status === 'SKIPPED' || s.status === 'CANCELLED').length || 0;
  const notRunSteps = Math.max(0, totalSteps - (passedSteps + failedSteps + skippedSteps));

  const slowestSteps = useMemo(() => {
    if (!execution?.stepResults) return [];
    return execution.stepResults
      .filter((s) => s.durationMs !== undefined && s.durationMs > 0)
      .slice()
      .sort((a, b) => (b.durationMs || 0) - (a.durationMs || 0))
      .slice(0, 5);
  }, [execution?.stepResults]);

  // Resolved failed step & failure details
  const errorInfo = useMemo(() => {
    if (!execution || (!isFailed && !isError && !execution.errorMessage)) return null;

    const failedStep =
      execution.stepResults?.find(
        (s) =>
          (execution.failedInvocationId && s.invocationId === execution.failedInvocationId) ||
          s.stepIndex === execution.failedStepIndex ||
          s.executionSeq === execution.failedStepIndex ||
          s.status === 'FAILED' ||
          s.status === 'ERROR'
      ) || null;

    const failure = execution.failureDetails || failedStep?.failureDetails;
    const failedStepIndex = execution.failedStepIndex || failedStep?.executionSeq || failedStep?.stepIndex || (failedStep ? execution.stepResults.indexOf(failedStep) + 1 : 1);

    const targetObjectName =
      failure?.targetObjectName ||
      failedStep?.resolvedObjectName ||
      execution.errorMessage?.match(/object\s+['"]([^'"]+)['"]/)?.[1];

    const actionName = failedStep?.action || failedStep?.nodeType || 'Action';
    const stepName = failedStep?.stepName;

    const humanMessage = failure?.message
      ? failure.message
      : cleanErrorMessage(execution.errorMessage || failedStep?.errorMessage, targetObjectName);

    let locatorAttempts: LocatorAttempt[] = failure?.locatorAttempts && failure.locatorAttempts.length > 0
      ? failure.locatorAttempts
      : [];

    if (locatorAttempts.length === 0) {
      locatorAttempts = parseLocatorAttempts(
        failure?.technicalDetails ||
        failedStep?.diagnostic ||
        execution.errorMessage ||
        failedStep?.errorMessage ||
        ''
      );
    }

    let technicalDetails = maskSensitive(
      deduplicateErrorText(
        failure?.technicalDetails ||
        failedStep?.diagnostic ||
        execution.errorMessage ||
        failedStep?.errorMessage ||
        ''
      )
    );

    const failedStepConsoleErrors = consoleLogs.filter(
      (l) =>
        l.level === 'ERROR' &&
        (failedStep?.invocationId && l.invocationId
          ? l.invocationId === failedStep.invocationId
          : l.stepIndex === failedStepIndex)
    );

    return {
      failedStep,
      failedStepIndex,
      actionName,
      stepName,
      targetObjectName,
      humanMessage,
      locatorAttempts,
      technicalDetails,
      expectedValue: failure?.expectedValue,
      actualValue: failure?.actualValue,
      failedStepConsoleErrors,
    };
  }, [execution, isFailed, isError, consoleLogs]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 !mt-0 z-[70] overflow-y-auto bg-black/70 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="bg-card border border-border rounded-2xl w-full max-w-4xl shadow-2xl flex flex-col max-h-[90vh] overflow-hidden animate-fadeIn">
        {/* Header */}
        <div className="p-5 border-b border-border flex items-center justify-between gap-4 bg-card/85 shrink-0">
          <div className="flex items-center gap-3">
            <div
              className={`p-2 rounded-xl border ${isRunning
                ? 'bg-brand-500/10 border-brand-500/30 text-brand-400'
                : isQueued
                  ? 'bg-amber-500/10 border-amber-500/30 text-amber-400'
                  : isPassed
                    ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-400'
                    : isFailed
                      ? 'bg-rose-500/10 border-rose-500/30 text-rose-400'
                      : 'bg-amber-500/10 border-amber-500/30 text-amber-400'
                }`}
            >
              {isRunning && <RefreshCw className="w-5 h-5 animate-spin" />}
              {isQueued && <Clock className="w-5 h-5 animate-pulse" />}
              {isPassed && <CheckCircle2 className="w-5 h-5" />}
              {isFailed && <AlertCircle className="w-5 h-5" />}
              {isError && <AlertTriangle className="w-5 h-5" />}
            </div>
            <div>
              <div className="flex items-center gap-2.5">
                <h3 className="text-base font-bold text-foreground tracking-tight">
                  {execution ? execution.testCaseName : 'Executing Test Case...'}
                </h3>
                {execution && (
                  <span
                    className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold ${isRunning
                      ? 'bg-blue-500/20 text-blue-300 border border-blue-500/30 animate-pulse'
                      : isQueued
                        ? 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/30'
                        : isCancelPending
                          ? 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/30 animate-pulse'
                          : isCancelled
                            ? 'bg-slate-500/20 text-foreground/85 border border-slate-500/30'
                            : isPassed
                              ? 'bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                              : isFailed
                                ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30'
                                : 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/30'
                      }`}
                  >
                    {isRunning && `Running in ${formatBrowserEngineName(execution?.browser)}`}
                    {isQueued && 'QUEUED'}
                    {isCancelPending && 'Cancelling...'}
                    {isCancelled && 'CANCELLED'}
                    {isPassed && 'PASSED'}
                    {isFailed && 'FAILED'}
                    {isError && 'ERROR'}
                  </span>
                )}
                {execution && execution.dataIterationIndex !== undefined && execution.dataIterationIndex !== null && (
                  <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-purple-500/10 dark:bg-purple-950/60 text-purple-700 dark:text-purple-300 border border-purple-800">
                    Iteration {execution.dataIterationIndex}{execution.totalIterations ? ` of ${execution.totalIterations}` : ''}
                  </span>
                )}
              </div>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-muted-foreground mt-0.5">
                <span>
                  Execution ID: <span className="font-mono text-foreground/85">{execution?.executionId || currentExecutionId || executionId}</span>
                </span>
                {execution?.claimGeneration && (
                  <span className="text-muted-foreground">
                    Gen: <span className="font-mono text-foreground/85">{execution.claimGeneration}</span>
                  </span>
                )}
                {execution?.claimedByWorker && (
                  <span className="text-muted-foreground">
                    Worker: <span className="font-mono text-foreground/85">{execution.claimedByWorker}</span>
                  </span>
                )}
                {execution?.cleanupStatus && execution.cleanupStatus !== 'NOT_APPLICABLE' && (
                  <span className={`text-[10px] px-1.5 py-0.5 rounded font-mono ${execution.cleanupStatus === 'CLEAN_EXIT' ? 'bg-emerald-500/10 dark:bg-emerald-950/60 text-emerald-400 border border-emerald-800/40' :
                    execution.cleanupStatus === 'UNCONFIRMED_TIMEOUT' ? 'bg-rose-500/10 dark:bg-rose-950/60 text-rose-400 border border-rose-800/40' :
                      'bg-surface-raised text-muted-foreground border border-border'
                    }`}>
                    {execution.cleanupStatus}
                  </span>
                )}
              </div>
            </div>
          </div>

          <button
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            title="Close modal"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Content Body */}
        <div className="p-5 overflow-y-auto space-y-4 flex-1">
          {/* Loading Indicator */}
          {isLoading && !execution && (
            <div className="py-16 text-center space-y-3">
              <RefreshCw className="w-8 h-8 text-brand-400 animate-spin mx-auto" />
              <p className="text-sm font-medium text-foreground/85">Launching isolated browser session...</p>
            </div>
          )}

          {/* Reconnecting / Degraded Transport Notice */}
          {isReconnecting && (
            <div className="p-3 rounded-xl bg-amber-500/10 dark:bg-amber-950/60 border border-amber-800/50 text-amber-800 dark:text-amber-200 text-xs flex items-center gap-2">
              <RefreshCw className="w-4 h-4 text-amber-400 animate-spin shrink-0" />
              <span>Live stream degraded or reconnecting. Operating under adaptive PostgreSQL polling...</span>
            </div>
          )}

          {/* Buffer Overflow Revalidation Notice */}
          {bufferOverflow && (
            <div className="p-3 rounded-xl bg-blue-950/40 border border-blue-800/50 text-blue-200 text-xs flex items-center gap-2">
              <Layers className="w-4 h-4 text-blue-400 shrink-0" />
              <span>Arrival buffer overflow detected (&gt;= 500 events). Steps authoritatively resynchronized from PostgreSQL.</span>
            </div>
          )}

          {/* Fetch Error */}
          {fetchError && (
            <div className="p-4 rounded-xl bg-red-500/10 dark:bg-red-950/60 border border-red-800/50 text-red-800 dark:text-red-200 text-xs">
              <div className="flex items-center gap-2 font-semibold mb-1">
                <AlertCircle className="w-4 h-4 text-red-400" />
                <span>Error Loading Execution</span>
              </div>
              <p>{fetchError}</p>
            </div>
          )}

          {/* Cancel Error */}
          {cancelError && (
            <div className="p-3 rounded-xl bg-red-500/10 dark:bg-red-950/60 border border-red-800/50 text-red-800 dark:text-red-200 text-xs flex items-center gap-2">
              <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
              <span>{cancelError}</span>
            </div>
          )}

          {/* Cancellation Notice */}
          {isCancelled && execution?.cancellationReason && (
            <div className="p-3 rounded-xl bg-surface-raised/80 border border-border text-foreground/85 text-xs flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
              <span>Cancellation Reason: {execution.cancellationReason}</span>
            </div>
          )}

          {/* Unconfirmed Cleanup Warning */}
          {execution?.cleanupStatus === 'UNCONFIRMED_TIMEOUT' && (
            <div className="p-3 rounded-xl bg-rose-500/10 dark:bg-rose-950/60 border border-rose-800/50 text-rose-800 dark:text-rose-200 text-xs flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />
              <span>Browser cleanup unconfirmed: worker thread timed out or became unresponsive. Concurrency capacity quarantined.</span>
            </div>
          )}

          {/* Data-Driven Iteration Context */}
          {execution && (Boolean(execution.dataIterationIndex != null) || execution.iterationDataSummary || execution.datasetPath || (execution.totalIterations && execution.totalIterations > 1)) && (
            <div className="p-3.5 rounded-xl bg-purple-500/10 dark:bg-purple-950/60 border border-purple-800/60 text-purple-800 dark:text-purple-200 text-xs flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2 flex-wrap">
                <span className="px-2 py-0.5 rounded bg-purple-500/15 dark:bg-purple-900/60 border border-purple-700 font-bold text-[11px] text-purple-800 dark:text-purple-200">
                  {execution.dataIterationIndex != null
                    ? `Iteration ${execution.dataIterationIndex}${execution.totalIterations ? ` / ${execution.totalIterations}` : ''}`
                    : `Data-Driven Execution (${execution.totalIterations || 1} Iterations)`}
                </span>
                {execution.iterationDataSummary && (
                  <button
                    type="button"
                    onClick={() => setIsViewingDataset(true)}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-semibold text-purple-700 dark:text-purple-300 bg-purple-500/15 dark:bg-purple-900/60 hover:bg-purple-900 border border-purple-700 hover:border-purple-500 transition-colors shadow-sm"
                    title="View iteration dataset variables"
                  >
                    <Database className="w-3.5 h-3.5 text-purple-400" />
                    <span>View Dataset</span>
                  </button>
                )}
                {execution.totalIterations && execution.totalIterations > 1 && (
                  <button
                    type="button"
                    onClick={handleViewIterations}
                    disabled={isLoadingIterations}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-semibold text-purple-700 dark:text-purple-300 bg-purple-500/15 dark:bg-purple-900/60 hover:bg-purple-900 border border-purple-700 hover:border-purple-500 transition-colors shadow-sm disabled:opacity-50"
                    title="View all iterations of this execution"
                  >
                    <Layers className={`w-3.5 h-3.5 text-purple-400 ${isLoadingIterations ? 'animate-spin' : ''}`} />
                    <span>{isLoadingIterations ? 'Loading...' : 'View All Iterations'}</span>
                  </button>
                )}
                {execution.parentExecutionId && (
                  <button
                    type="button"
                    onClick={() => setOverrideExecutionId(execution.parentExecutionId!)}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-semibold text-foreground/85 bg-surface-raised hover:bg-surface-raised border border-border hover:border-slate-500 transition-colors shadow-sm"
                    title="Return to parent execution overview"
                  >
                    <span>&larr; Back to Parent</span>
                  </button>
                )}
              </div>
              {execution.datasetPath && (
                <div className="flex items-center gap-2 text-muted-foreground font-mono text-[11px]">
                  <span>Source: {execution.datasetPath}</span>
                  {execution.datasetSha256 && (
                    <span className="text-[10px] text-muted-foreground" title={`SHA-256: ${execution.datasetSha256}`}>
                      ({execution.datasetSha256.substring(0, 8)}...)
                    </span>
                  )}
                </div>
              )}
            </div>
          )}

          {/* Human-in-the-Loop Pause & Resume Checkpoint */}
          {execution && isWaitingForUser && (
            <div className="p-4 rounded-xl bg-amber-500/10 border border-amber-500/30 space-y-3">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 text-amber-400 shrink-0" />
                  <span className="text-xs font-bold text-amber-700 dark:text-amber-300 uppercase tracking-wider">
                    Paused — Action Required (WAITING_FOR_USER)
                  </span>
                </div>
                {execution.pauseVariableName && (
                  <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-card/85 text-amber-800 dark:text-amber-200 border border-amber-500/20">
                    Binds to ${'{' + execution.pauseVariableName + '}'}
                  </span>
                )}
              </div>

              <p className="text-xs text-foreground leading-relaxed">
                {execution.pauseInstruction ||
                  'Download any captured file below, edit it locally, and upload the modified file to resume execution.'}
              </p>

              {resumeError && (
                <div className="p-2.5 rounded-lg bg-rose-500/10 border border-rose-500/30 text-xs text-rose-700 dark:text-rose-300">
                  {resumeError}
                </div>
              )}

              <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2.5">
                <input
                  type="file"
                  onChange={(e) => setResumeFile(e.target.files?.[0] || null)}
                  disabled={isResuming}
                  className="flex-1 text-xs text-foreground/85 file:mr-3 file:py-1.5 file:px-3 file:rounded-lg file:border-0 file:text-xs file:font-semibold file:bg-surface-raised file:text-foreground hover:file:bg-surface-raised bg-card/85 border border-border rounded-lg p-1"
                />
                <button
                  type="button"
                  onClick={handleResumeExecution}
                  disabled={isResuming}
                  className="inline-flex items-center justify-center gap-1.5 px-4 py-2 rounded-lg bg-amber-500 hover:bg-amber-400 text-slate-950 text-xs font-bold transition-colors disabled:opacity-50 shrink-0"
                >
                  <Play className="w-3.5 h-3.5" />
                  <span>{isResuming ? 'Resuming...' : resumeFile ? 'Upload & Resume' : 'Resume Execution'}</span>
                </button>
              </div>
            </div>
          )}

          {/* Execution Overview Stats */}
          {execution && (
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
              <div className="p-3 rounded-xl bg-surface-raised/80 border border-border flex items-center gap-3 overflow-hidden">
                <div className="p-2 rounded-lg bg-surface-raised text-foreground/85 shrink-0">
                  <Clock className="w-4 h-4" />
                </div>
                <div className="min-w-0">
                  <span className="text-[10px] font-medium text-muted-foreground uppercase tracking-wider block truncate">Duration</span>
                  <span className="text-sm font-bold text-foreground truncate block">
                    {execution.durationMs > 0
                      ? `${(execution.durationMs / 1000).toFixed(2)}s`
                      : liveElapsedSec !== null
                        ? `${liveElapsedSec}s`
                        : isRunning
                          ? 'In progress...'
                          : isQueued
                            ? 'Queued...'
                            : '0.00s'}
                  </span>
                </div>
              </div>

              <div className="p-3 rounded-xl bg-surface-raised/80 border border-border flex items-center gap-3">
                <div className="p-2 rounded-lg bg-surface-raised text-foreground/85">
                  <Layers className="w-4 h-4" />
                </div>
                <div>
                  <span className="text-[10px] font-medium text-muted-foreground uppercase tracking-wider block">Steps</span>
                  <span className="text-sm font-bold text-foreground">
                    {passedSteps} / {totalSteps} Passed
                  </span>
                </div>
              </div>

              <div className="p-3 rounded-xl bg-surface-raised/80 border border-border flex items-center gap-3 col-span-2">
                <div className="p-2 rounded-lg bg-surface-raised text-foreground/85">
                  <Target className="w-4 h-4" />
                </div>
                <div className="truncate">
                  <span className="text-[10px] font-medium text-muted-foreground uppercase tracking-wider block">Engine</span>
                  <span className="text-xs font-semibold text-foreground truncate block">
                    Playwright {formatBrowserEngineName(execution?.browser)} ({execution?.headless === false ? 'Headed' : 'Headless'})
                  </span>
                </div>
              </div>
            </div>
          )}

          {/* Step Outcome Summary & Duration Analysis */}
          {execution && totalSteps > 0 && (
            <div className="p-3.5 rounded-xl bg-surface-raised/80 border border-border space-y-3">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs">
                <div className="flex items-center gap-2 font-semibold text-foreground">
                  <BarChart3 className="w-4 h-4 text-indigo-400" />
                  <span>Step Execution Breakdown</span>
                </div>
                <div className="flex items-center gap-3 text-foreground/85 font-mono text-[11px]">
                  <span>Total: <strong className="text-foreground">{totalSteps}</strong></span>
                  <span className="text-emerald-400">Passed: <strong>{passedSteps}</strong></span>
                  {failedSteps > 0 && <span className="text-rose-400">Failed: <strong>{failedSteps}</strong></span>}
                  {(skippedSteps > 0 || notRunSteps > 0) && (
                    <span className="text-muted-foreground">Skipped/Not run: <strong>{skippedSteps + notRunSteps}</strong></span>
                  )}
                </div>
              </div>

              {/* Segmented Progress Bar for Steps */}
              <SegmentedProgressBar
                total={totalSteps}
                height="h-2"
                segments={[
                  { label: 'Passed', count: passedSteps, color: '#10b981' },
                  { label: 'Failed', count: failedSteps, color: '#ef4444' },
                  { label: 'Skipped', count: skippedSteps + notRunSteps, color: '#64748b' },
                ]}
              />

              {/* Slowest Steps Ranking */}
              {slowestSteps.length > 0 && (
                <div className="mt-3 pt-3 border-t border-border space-y-1.5">
                  <div className="flex items-center justify-between text-[11px] text-muted-foreground font-medium">
                    <span>Slowest Steps Performance Ranking</span>
                    <span>Duration</span>
                  </div>
                  <div className="space-y-1.5">
                    {slowestSteps.map((step, idx) => {
                      const maxDuration = slowestSteps[0].durationMs || 1;
                      const pct = Math.max(5, Math.min(100, ((step.durationMs || 0) / maxDuration) * 100));
                      const isStepFail = step.status === 'FAILED' || step.status === 'ERROR';
                      return (
                        <div key={idx} className="flex items-center justify-between gap-3 text-xs bg-card/85 p-1.5 rounded-lg border border-border">
                          <div className="flex items-center gap-2 min-w-0 flex-1">
                            <span className="font-mono text-[10px] text-muted-foreground w-5 shrink-0">#{step.stepIndex}</span>
                            <span className="truncate text-foreground/85 font-medium">{step.stepName}</span>
                            {isStepFail && (
                              <span className="rounded bg-rose-500/10 dark:bg-rose-950/60 text-rose-400 border border-rose-800/40 px-1 py-0.2 text-[9px] font-semibold shrink-0">
                                Failed
                              </span>
                            )}
                          </div>
                          <div className="flex items-center gap-2 shrink-0">
                            <div className="w-20 h-1.5 bg-surface-raised rounded-full overflow-hidden hidden sm:block">
                              <div
                                className={`h-full rounded-full ${isStepFail ? 'bg-rose-500' : 'bg-indigo-500'}`}
                                style={{ width: `${pct}%` }}
                              />
                            </div>
                            <span className="font-mono text-xs font-semibold text-foreground w-14 text-right">
                              {((step.durationMs || 0) / 1000).toFixed(2)}s
                            </span>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          )}

          {/* Effective Execution Settings Bar */}
          {execution && (() => {
            const isVideoEffective = Boolean(
              execution.recordVideo ||
              (execution.videoArtifacts && execution.videoArtifacts.length > 0) ||
              allVideoArtifacts.length > 0
            );
            const isConsoleEffective = Boolean(
              execution.captureConsoleLogs ||
              consoleLogs.length > 0
            );

            return (
              <div className="p-3 rounded-xl bg-surface-raised/80 border border-border flex flex-wrap items-center justify-between gap-2 text-xs">
                <div className="flex items-center gap-2 text-foreground/85 flex-wrap">
                  <Sliders className="w-3.5 h-3.5 text-brand-400 shrink-0" />
                  <span className="font-semibold text-foreground">Execution Settings:</span>
                  <span className="px-2 py-0.5 rounded bg-sky-500/10 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border border-sky-700/50 font-mono text-[11px]">
                    Engine: {execution.browser || 'CHROMIUM'}
                  </span>
                  <span className="px-2 py-0.5 rounded bg-blue-950/70 text-blue-300 border border-blue-700/50 font-mono text-[11px]">
                    Target: {execution.executionTarget === 'PERSONAL_AGENT'
                      ? (execution.targetAgentName ? `My Local PC — ${execution.targetAgentName}` : 'My Local PC')
                      : execution.executionTarget === 'DISTRIBUTED_GRID' || (!execution.executionTarget && execution.distributed)
                        ? 'Distributed Grid'
                        : 'Local Engine'}
                  </span>
                  <span className="px-2 py-0.5 rounded bg-indigo-500/10 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 border border-indigo-700/50 font-mono text-[11px]">
                    Tracing: {execution.traceMode || 'ON_FAILURE'}
                  </span>
                  <span className="px-2 py-0.5 rounded bg-rose-500/10 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-800/50 font-mono text-[11px]">
                    Fail Shot: {execution.screenshotOnFailure !== false ? 'ON' : 'OFF'}
                  </span>
                  <span className="px-2 py-0.5 rounded bg-emerald-500/10 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-800/50 font-mono text-[11px]">
                    Step Shots: {execution.screenshotBeforeStep && execution.screenshotAfterStep ? 'Before & After' : execution.screenshotBeforeStep ? 'Before' : execution.screenshotAfterStep ? 'After' : 'NONE'}
                  </span>
                  {execution.fullPageScreenshot && (
                    <span className="px-2 py-0.5 rounded bg-amber-500/10 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border border-amber-800/50 font-mono text-[11px]">
                      Full Page
                    </span>
                  )}
                  <span className={`px-2 py-0.5 rounded border font-mono text-[11px] ${isVideoEffective ? 'bg-purple-500/10 dark:bg-purple-950/60 text-purple-700 dark:text-purple-300 border-purple-800/50' : 'bg-surface-raised text-muted-foreground border-border'}`}>
                    Video: {isVideoEffective ? 'ON' : 'OFF'}
                  </span>
                  <span className={`px-2 py-0.5 rounded border font-mono text-[11px] ${isConsoleEffective ? 'bg-cyan-500/10 dark:bg-cyan-950/60 text-cyan-700 dark:text-cyan-300 border-cyan-800/50' : 'bg-surface-raised text-muted-foreground border-border'}`}>
                    Console: {isConsoleEffective ? 'ON' : 'OFF'}
                  </span>
                  {execution.gitCommitSha && (
                    <span className="px-2 py-0.5 rounded bg-brand-500/10 dark:bg-brand-950/60 text-brand-700 dark:text-brand-300 border border-brand-700/50 font-mono text-[11px]" title={`Git revision: ${execution.gitCommitSha}`}>
                      Git: {execution.gitCommitSha.substring(0, 7)}
                    </span>
                  )}
                </div>
              </div>
            );
          })()}

          {/* Stage 8 Evidence Artifacts & Downloads Bar */}
          {execution && isTerminal && (() => {
            const currentExecId = execution.executionId || (execution as any).id || executionId || '';
            const screenshotList = allScreenshotArtifacts;
            const downloadedFiles = artifacts.filter(
              (a) => (a.artifactType || '').toUpperCase() === 'DOWNLOAD'
            );

            return (
              <>
                <div className="p-3.5 rounded-xl bg-surface-raised/80 border border-border space-y-3">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div className="flex items-center gap-2 text-xs font-semibold text-foreground/85">
                      <FileText className="w-4 h-4 text-brand-400" />
                      <span>Execution Evidence & Reports</span>
                    </div>

                    <div className="flex items-center gap-2 flex-wrap">
                      <a
                        href={api.getExecutionHtmlReportUrl ? api.getExecutionHtmlReportUrl(projectId, currentExecId) : '#'}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium border border-border transition-colors"
                        title="Download standalone HTML execution report"
                      >
                        <Download className="w-3 h-3 text-brand-400" />
                        <span>HTML Report</span>
                      </a>

                      <a
                        href={api.getExecutionJsonReportUrl ? api.getExecutionJsonReportUrl(projectId, currentExecId) : '#'}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium border border-border transition-colors"
                        title="Download structured JSON execution report"
                      >
                        <FileCode className="w-3 h-3 text-emerald-400" />
                        <span>JSON Report</span>
                      </a>

                      {isDataDrivenParent && (execution.traceMode === 'ALL' || ((execution.traceMode === 'ON_FAILURE' || !execution.traceMode) && (failedSteps > 0 || execution.status === 'FAILED' || execution.status === 'ERROR'))) && (
                        <button
                          type="button"
                          onClick={handleViewIterations}
                          disabled={isLoadingIterations}
                          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold shadow-md shadow-indigo-500/20 transition-colors cursor-pointer disabled:opacity-50"
                          title="View all data-driven iterations and inspect their Playwright traces"
                        >
                          <Database className="w-3.5 h-3.5" />
                          <span>{isLoadingIterations ? 'Loading...' : 'Iteration Traces'}</span>
                        </button>
                      )}

                      {execution.traceArtifact?.status === 'RECORDED' && (
                        <>
                          <button
                            type="button"
                            onClick={() => setShowTraceViewer(true)}
                            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold shadow-md shadow-indigo-500/20 transition-colors"
                            title="Open official Playwright Trace Viewer directly inside OpenAutomate"
                          >
                            <Eye className="w-3.5 h-3.5" />
                            <span>View Trace</span>
                          </button>

                          <a
                            href={api.getExecutionTraceUrl ? api.getExecutionTraceUrl(projectId, currentExecId, execution.traceArtifact.filename || 'trace.zip') : '#'}
                            download={execution.traceArtifact.filename || 'trace.zip'}
                            className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-indigo-500/10 dark:bg-indigo-950/60 hover:bg-indigo-500/15 dark:bg-indigo-900/60 text-indigo-700 dark:text-indigo-300 text-xs font-medium border border-indigo-700/60 transition-colors"
                            title="Download Playwright trace archive (.zip)"
                          >
                            <Film className="w-3 h-3 text-indigo-400" />
                            <span>Trace (.zip)</span>
                          </a>
                        </>
                      )}

                      <button
                        type="button"
                        onClick={() => setShowConsoleDrawer(!showConsoleDrawer)}
                        className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-xs font-medium border transition-colors ${showConsoleDrawer
                          ? 'bg-cyan-500/15 dark:bg-cyan-900/60 text-cyan-800 dark:text-cyan-200 border-cyan-500 shadow-sm'
                          : 'bg-surface-raised hover:bg-surface-raised text-foreground border-border'
                          }`}
                        title="Toggle Browser Console Telemetry Logs"
                      >
                        <Terminal className="w-3 h-3 text-cyan-400" />
                        <span>Console Logs ({consoleLogs.length})</span>
                      </button>
                    </div>
                  </div>

                  {/* Playwright Tracing Status Card */}
                  {isDataDrivenParent ? (
                    <div className="p-3 rounded-xl bg-card/85 border border-border">
                      <div className="flex items-center justify-between gap-2 flex-wrap text-xs">
                        <div className="flex items-center gap-2">
                          <Film className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
                          <span className="text-muted-foreground font-medium">Playwright Tracing:</span>
                          {execution.traceMode === 'OFF' ? (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-surface-raised text-muted-foreground border border-border">
                              DISABLED (Tracing switched off)
                            </span>
                          ) : execution.traceMode === 'ALL' ? (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-indigo-500/20 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30">
                              <Check className="w-2.5 h-2.5" /> CAPTURED PER ITERATION ({execution.totalIterations} Iterations)
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/30">
                              RETAINED ON FAILURE ({execution.totalIterations} Iterations)
                            </span>
                          )}
                        </div>
                        <button
                          type="button"
                          onClick={handleViewIterations}
                          disabled={isLoadingIterations}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-indigo-600/30 hover:bg-indigo-600/50 text-indigo-800 dark:text-indigo-200 border border-indigo-500/40 text-xs font-medium transition-colors cursor-pointer disabled:opacity-50"
                        >
                          <Database className="w-3 h-3 text-indigo-400" />
                          <span>{isLoadingIterations ? 'Loading...' : 'View Iterations'}</span>
                        </button>
                      </div>
                    </div>
                  ) : execution.traceArtifact ? (
                    <div className="p-3 rounded-xl bg-card/85 border border-border">
                      <div className="flex items-center gap-2 flex-wrap text-xs">
                        <Film className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
                        <span className="text-muted-foreground font-medium">Playwright Tracing:</span>
                        {execution.traceArtifact.status === 'RECORDED' && (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30">
                            <Check className="w-2.5 h-2.5" /> RECORDED ({Math.max(1, Math.round((execution.traceArtifact.fileSizeBytes || 0) / 1024))} KB)
                          </span>
                        )}
                        {execution.traceArtifact.status === 'DISCARDED' && (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-surface-raised text-muted-foreground border border-border">
                            DISCARDED (Passed in ON_FAILURE mode)
                          </span>
                        )}
                        {execution.traceArtifact.status === 'DISABLED' && (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-surface-raised text-muted-foreground border border-border">
                            DISABLED (Tracing switched off)
                          </span>
                        )}
                        {execution.traceArtifact.status === 'FAILED' && (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30">
                            FAILED ({execution.traceArtifact.errorMessage || 'Capture failed'})
                          </span>
                        )}
                      </div>
                    </div>
                  ) : execution.traceMode && execution.traceMode !== 'OFF' ? (
                    <div className="p-3 rounded-xl bg-card/85 border border-border">
                      <div className="flex items-center gap-2 flex-wrap text-xs">
                        <Film className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
                        <span className="text-muted-foreground font-medium">Playwright Tracing:</span>
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold bg-indigo-500/20 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30">
                          CAPTURING ({execution.traceMode})
                        </span>
                      </div>
                    </div>
                  ) : null}
                </div>

                {/* Phase 10: Execution Video Player */}
                {allVideoArtifacts.length > 0 && (
                  <div className="p-3.5 rounded-xl bg-surface-raised/80 border border-border space-y-3">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <Film className="w-4 h-4 text-purple-400" />
                        <span className="text-xs font-semibold text-foreground">Execution Video Recording</span>
                        <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-purple-500/10 dark:bg-purple-950/60 text-purple-700 dark:text-purple-300 border border-purple-700/50">
                          1280×720 HD
                        </span>
                      </div>

                      <div className="flex items-center gap-2 flex-wrap">
                        {allVideoArtifacts.length > 1 && (
                          <div className="flex items-center rounded-lg bg-card border border-border p-0.5">
                            {allVideoArtifacts.map((vid) => (
                              <button
                                key={vid.filename}
                                type="button"
                                onClick={() => {
                                  setSelectedVideoFilename(vid.filename);
                                  setVideoError(null);
                                }}
                                className={`px-2 py-1 rounded text-[11px] font-semibold transition-colors ${selectedVideoFilename === vid.filename
                                  ? 'bg-purple-600 text-white shadow-sm'
                                  : 'text-muted-foreground hover:text-foreground'
                                  }`}
                              >
                                {vid.label}
                              </button>
                            ))}
                          </div>
                        )}

                        {selectedVideoObj && !selectedVideoObj.deletedAt && (
                          <div className="flex items-center gap-2">
                            <a
                              href={api.getExecutionVideoUrl ? api.getExecutionVideoUrl(projectId, currentExecId, selectedVideoObj.filename) : '#'}
                              download={selectedVideoObj.filename}
                              className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-purple-500/10 dark:bg-purple-950/60 hover:bg-purple-500/15 dark:bg-purple-900/60 text-purple-700 dark:text-purple-300 text-xs font-medium border border-purple-700/60 transition-colors"
                              title="Download WebM video file"
                            >
                              <Download className="w-3 h-3 text-purple-400" />
                              <span>Download Video</span>
                            </a>
                            {!confirmDeleteVideo ? (
                              <button
                                type="button"
                                onClick={() => setConfirmDeleteVideo(true)}
                                className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-rose-500/10 dark:bg-rose-950/60 hover:bg-rose-500/15 dark:bg-rose-900/60 text-rose-700 dark:text-rose-300 text-xs font-medium border border-rose-800/60 transition-colors"
                                title="Delete video from server to save disk space"
                              >
                                <Trash2 className="w-3 h-3 text-rose-400" />
                                <span>Delete Server Video</span>
                              </button>
                            ) : (
                              <div className="inline-flex items-center gap-1.5 bg-rose-500/10 dark:bg-rose-950/60 border border-rose-700/70 rounded-lg px-2 py-1">
                                <span className="text-[11px] text-rose-800 dark:text-rose-200">Delete from server?</span>
                                <button
                                  type="button"
                                  onClick={handleDeleteVideo}
                                  disabled={deletingVideo}
                                  className="px-2 py-0.5 rounded bg-rose-600 hover:bg-rose-500 text-white text-[11px] font-semibold disabled:opacity-50"
                                >
                                  {deletingVideo ? 'Deleting...' : 'Confirm'}
                                </button>
                                <button
                                  type="button"
                                  onClick={() => setConfirmDeleteVideo(false)}
                                  disabled={deletingVideo}
                                  className="px-2 py-0.5 rounded bg-surface-raised hover:bg-surface-raised text-foreground/85 text-[11px]"
                                >
                                  Cancel
                                </button>
                              </div>
                            )}
                          </div>
                        )}
                      </div>
                    </div>

                    {/* 15-day video retention notice */}
                    <div className="flex items-start gap-2.5 px-3 py-2 rounded-lg bg-amber-500/10 dark:bg-amber-950/60 border border-amber-700/40 text-amber-800 dark:text-amber-200/90 text-[11px]">
                      <Clock className="w-3.5 h-3.5 text-amber-400 mt-0.5 shrink-0" />
                      <div className="space-y-0.5">
                        <p>
                          <span className="font-semibold text-amber-700 dark:text-amber-300">15-Day Retention Policy:</span>{' '}
                          Recorded video evidence is automatically deleted from the server after <span className="font-semibold">15 days</span> to conserve disk space.
                          Download it to preserve a copy on your local storage, and optionally record your local file path below.
                        </p>
                        {selectedVideoObj?.retentionExpiresAt && !selectedVideoObj.deletedAt && (
                          <p className="text-[10px] text-amber-700 dark:text-amber-300/80 font-mono">
                            Scheduled server deletion: {new Date(selectedVideoObj.retentionExpiresAt).toLocaleString()}
                          </p>
                        )}
                      </div>
                    </div>

                    {videoActionError && (
                      <div className="px-3 py-2 rounded-lg bg-rose-500/10 dark:bg-rose-950/60 border border-rose-700/60 text-rose-800 dark:text-rose-200 text-xs">
                        {videoActionError}
                      </div>
                    )}

                    <div className="relative rounded-xl overflow-hidden bg-surface border border-border flex flex-col items-center justify-center min-h-[220px]">
                      {selectedVideoObj?.deletedAt ? (
                        <div className="p-6 text-center space-y-3 max-w-lg">
                          <HardDrive className="w-9 h-9 text-purple-400 mx-auto" />
                          <div className="space-y-1">
                            <p className="text-xs font-semibold text-foreground">
                              {selectedVideoObj.deletionReason === 'RETENTION_EXPIRED_15D'
                                ? 'Video evidence expired and was removed after 15 days'
                                : 'Video evidence deleted from server to conserve disk space'}
                            </p>
                            <p className="text-[11px] text-muted-foreground">
                              Removed on {new Date(selectedVideoObj.deletedAt).toLocaleString()}
                            </p>
                          </div>
                          {selectedVideoObj.localReferencePath ? (
                            <div className="mt-2 p-3 rounded-lg bg-card/85 border border-purple-700/50 text-left space-y-1">
                              <div className="text-[10px] uppercase tracking-wider text-purple-700 dark:text-purple-300 font-semibold">
                                Saved Local Storage Reference
                              </div>
                              <p className="text-xs text-foreground font-mono break-all">
                                You stored this video at: {selectedVideoObj.localReferencePath}
                              </p>
                            </div>
                          ) : (
                            <p className="text-[11px] text-muted-foreground">
                              No local storage reference path was saved for this recording. You can still add one below if you downloaded it earlier.
                            </p>
                          )}
                        </div>
                      ) : videoError ? (
                        <div className="p-6 text-center space-y-2">
                          <AlertTriangle className="w-8 h-8 text-amber-400 mx-auto" />
                          <p className="text-xs font-semibold text-foreground">Unable to stream video in browser</p>
                          <p className="text-[11px] text-muted-foreground max-w-sm">
                            {videoError}. You can download the recorded video file directly to view locally.
                          </p>
                          {selectedVideoObj && (
                            <a
                              href={api.getExecutionVideoUrl ? api.getExecutionVideoUrl(projectId, currentExecId, selectedVideoObj.filename) : '#'}
                              download={selectedVideoObj.filename}
                              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium border border-border mt-2"
                            >
                              <Download className="w-3.5 h-3.5 text-purple-400" />
                              <span>Download {selectedVideoObj.filename}</span>
                            </a>
                          )}
                        </div>
                      ) : (
                        <video
                          key={selectedVideoFilename}
                          controls
                          playsInline
                          className="w-full max-h-[440px] rounded-lg bg-black"
                          src={api.getExecutionVideoUrl ? api.getExecutionVideoUrl(projectId, currentExecId, selectedVideoFilename) : ''}
                          onError={() => setVideoError('Video playback format not supported or video file failed to load')}
                        >
                          Your browser does not support HTML5 video playback.
                        </video>
                      )}
                    </div>

                    {selectedVideoObj && (
                      <form
                        onSubmit={handleSaveLocalReference}
                        className="flex flex-col sm:flex-row sm:items-center gap-2 p-2.5 rounded-lg bg-card/85 border border-border"
                      >
                        <div className="flex items-center gap-1.5 text-[11px] text-foreground/85 shrink-0">
                          <HardDrive className="w-3.5 h-3.5 text-purple-400" />
                          <span className="font-medium">Local Storage Path:</span>
                        </div>
                        <input
                          type="text"
                          value={localRefInput}
                          onChange={(e) => setLocalRefInput(e.target.value)}
                          maxLength={1024}
                          placeholder="e.g. ~/Videos/OpenAutomate/exec-123/video.webm or D:\QA\videos\run.webm"
                          className="flex-1 px-2.5 py-1.5 rounded-md bg-surface border border-border text-xs text-foreground placeholder:text-muted-foreground font-mono focus:outline-none focus:border-purple-500"
                        />
                        <button
                          type="submit"
                          disabled={savingLocalRef}
                          className="inline-flex items-center justify-center gap-1.5 px-3 py-1.5 rounded-md bg-purple-600 hover:bg-purple-500 text-white text-xs font-medium disabled:opacity-50 transition-colors shrink-0"
                        >
                          {savingLocalRef ? 'Saving...' : 'Save Reference'}
                        </button>
                        {localRefSavedMsg && (
                          <span className="text-[11px] text-emerald-400 inline-flex items-center gap-1 shrink-0">
                            <Check className="w-3 h-3" />
                            {localRefSavedMsg}
                          </span>
                        )}
                      </form>
                    )}

                    {selectedVideoObj && (
                      <div className="flex items-center justify-between text-[10px] text-muted-foreground px-1 font-mono">
                        <span>File: {selectedVideoObj.filename}</span>
                        <div className="flex items-center gap-3">
                          {selectedVideoObj.fileSizeBytes !== undefined && (
                            <span>Size: {Math.max(1, Math.round(selectedVideoObj.fileSizeBytes / 1024))} KB</span>
                          )}
                          {selectedVideoObj.sha256Hash && (
                            <span title={selectedVideoObj.sha256Hash}>
                              SHA-256: {selectedVideoObj.sha256Hash.substring(0, 12)}...
                            </span>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                )}

                {/* Phase 10: Browser Console Telemetry Viewer Drawer */}
                {showConsoleDrawer && (
                  <div className="p-3.5 rounded-xl bg-card/85 border border-border space-y-3">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-border pb-2.5">
                      <div className="flex items-center gap-2">
                        <Terminal className="w-4 h-4 text-cyan-400" />
                        <span className="text-xs font-bold text-foreground">Browser Console &amp; Error Telemetry</span>
                        <span className="text-[10px] text-muted-foreground font-mono">
                          {filteredLogs.length} of {consoleLogs.length} messages
                        </span>
                      </div>

                      {/* Log Level Filters */}
                      <div className="flex items-center gap-1 flex-wrap">
                        {(['ALL', 'ERROR', 'WARN', 'INFO', 'DEBUG'] as const).map((lvl) => {
                          const count = lvl === 'ALL'
                            ? consoleLogs.length
                            : consoleLogs.filter((l) => l.level === lvl).length;
                          return (
                            <button
                              key={lvl}
                              type="button"
                              onClick={() => setConsoleLogLevel(lvl)}
                              className={`px-2 py-0.5 rounded text-[10px] font-semibold border transition-colors ${consoleLogLevel === lvl
                                ? lvl === 'ERROR'
                                  ? 'bg-rose-500/10 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border-rose-500 ring-1 ring-rose-500'
                                  : lvl === 'WARN'
                                    ? 'bg-amber-500/10 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border-amber-500 ring-1 ring-amber-500'
                                    : 'bg-cyan-500/10 dark:bg-cyan-950/60 text-cyan-700 dark:text-cyan-300 border-cyan-500 ring-1 ring-cyan-500'
                                : 'bg-surface-raised text-muted-foreground border-border hover:text-foreground'
                                }`}
                            >
                              {lvl} ({count})
                            </button>
                          );
                        })}
                      </div>
                    </div>

                    {/* Filter Inputs: Search & Step Filter */}
                    <div className="flex flex-col sm:flex-row items-center gap-2">
                      <div className="relative flex-1 w-full">
                        <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-1/2 -translate-y-1/2" />
                        <input
                          type="text"
                          value={consoleSearch}
                          onChange={(e) => setConsoleSearch(e.target.value)}
                          placeholder="Search console message text or location..."
                          className="w-full pl-8 pr-3 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-cyan-500"
                        />
                      </div>

                      <select
                        aria-label="Filter console logs by invocation or step"
                        value={consoleStepFilter}
                        onChange={(e) => setConsoleStepFilter(e.target.value)}
                        className="px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-cyan-500"
                      >
                        <option value="ALL">All Invocations / Steps</option>
                        {(() => {
                          const invIds = Array.from(
                            new Set(consoleLogs.map((l) => l.invocationId).filter((id): id is string => Boolean(id)))
                          );
                          if (invIds.length > 0) {
                            return invIds.map((invId) => {
                              const matchedStep = execution?.stepResults?.find((s) => s.invocationId === invId);
                              const label = matchedStep
                                ? `#${matchedStep.executionSeq ?? matchedStep.stepIndex} ${matchedStep.stepName || matchedStep.action || invId}`
                                : `Invocation ${invId.slice(0, 8)}`;
                              return (
                                <option key={`inv:${invId}`} value={`inv:${invId}`}>
                                  {label}
                                </option>
                              );
                            });
                          }
                          return Array.from(
                            new Set(consoleLogs.map((l) => l.stepIndex).filter((s): s is number => s !== undefined))
                          )
                            .sort((a, b) => a - b)
                            .map((st) => (
                              <option key={st} value={String(st)}>
                                Step #{st}
                              </option>
                            ));
                        })()}
                      </select>
                    </div>

                    {/* Console Log Items List */}
                    <div className="max-h-72 overflow-y-auto space-y-1 p-2 rounded-lg bg-surface border border-border font-mono text-[11px]">
                      {isLoadingLogs ? (
                        <div className="py-6 text-center text-muted-foreground">Loading console telemetry...</div>
                      ) : filteredLogs.length === 0 ? (
                        <div className="py-6 text-center text-muted-foreground italic">
                          No console telemetry logs match the current filters.
                        </div>
                      ) : (
                        filteredLogs.map((log, lIdx) => (
                          <div
                            key={lIdx}
                            className={`p-1.5 rounded flex items-start gap-2 border leading-relaxed ${log.level === 'ERROR'
                              ? 'bg-rose-500/10 dark:bg-rose-950/60 border-rose-900/50 text-rose-800 dark:text-rose-200'
                              : log.level === 'WARN'
                                ? 'bg-amber-500/10 dark:bg-amber-950/60 border-amber-900/40 text-amber-800 dark:text-amber-200'
                                : log.level === 'DEBUG'
                                  ? 'bg-card/85 border-border text-muted-foreground'
                                  : 'bg-card/85 border-border text-foreground/85'
                              }`}
                          >
                            <span
                              className={`px-1 rounded text-[9px] font-bold uppercase shrink-0 ${log.level === 'ERROR'
                                ? 'bg-rose-500/15 dark:bg-rose-900/60 text-rose-800 dark:text-rose-200 border border-rose-700'
                                : log.level === 'WARN'
                                  ? 'bg-amber-500/15 dark:bg-amber-900/60 text-amber-800 dark:text-amber-200 border border-amber-700'
                                  : log.level === 'DEBUG'
                                    ? 'bg-surface-raised text-muted-foreground border border-border'
                                    : 'bg-sky-500/15 dark:bg-sky-900/60 text-sky-800 dark:text-sky-200 border border-sky-700'
                                }`}
                            >
                              {log.level}
                            </span>
                            {log.timestamp && (
                              <span className="text-[10px] text-muted-foreground shrink-0">
                                {log.timestamp.includes('T') ? log.timestamp.split('T')[1].replace('Z', '') : log.timestamp}
                              </span>
                            )}
                            {log.stepIndex !== undefined && (
                              <span className="px-1 rounded text-[9px] font-bold bg-surface-raised text-purple-700 dark:text-purple-300 border border-border shrink-0">
                                Step #{log.stepIndex}
                              </span>
                            )}
                            <span className="flex-1 break-all select-text">{maskSensitive(log.text)}</span>
                            {log.location && (
                              <span className="text-[10px] text-muted-foreground shrink-0 max-w-[140px] truncate" title={log.location}>
                                {log.location}
                              </span>
                            )}
                          </div>
                        ))
                      )}
                    </div>
                  </div>
                )}

                {/* Captured Downloads (Worker -> Control Plane -> User PC) */}
                {downloadedFiles.length > 0 && (
                  <div className="p-3.5 rounded-xl bg-surface-raised/80 border border-border space-y-2.5">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-2 text-xs font-semibold text-foreground/85">
                        <Download className="w-4 h-4 text-emerald-400" />
                        <span>Captured Downloads ({downloadedFiles.length})</span>
                      </div>
                      <span className="text-[11px] text-muted-foreground">
                        Files captured during DOWNLOAD_FILE steps
                      </span>
                    </div>
                    <div className="space-y-2">
                      {downloadedFiles.map((file) => {
                        const sizeBytes = file.fileSizeBytes ?? 0;
                        const sizeLabel =
                          sizeBytes >= 1024 * 1024
                            ? `${(sizeBytes / (1024 * 1024)).toFixed(2)} MB`
                            : sizeBytes >= 1024
                            ? `${(sizeBytes / 1024).toFixed(1)} KB`
                            : `${sizeBytes} B`;
                        const downloadUrl = api.getExecutionArtifactDownloadUrl
                          ? api.getExecutionArtifactDownloadUrl(currentExecId, file.id)
                          : '#';

                        return (
                          <div
                            key={file.id}
                            className="flex items-center justify-between gap-3 px-3 py-2 rounded-lg bg-card/85 border border-border"
                          >
                            <div className="min-w-0 flex items-center gap-2.5">
                              <FileText className="w-4 h-4 text-emerald-400 shrink-0" />
                              <div className="min-w-0">
                                <div className="text-xs font-medium text-foreground truncate">
                                  {file.filename}
                                </div>
                                <div className="text-[11px] text-muted-foreground flex items-center gap-2">
                                  {file.stepIndex != null && <span>Step #{file.stepIndex}</span>}
                                  <span>{sizeLabel}</span>
                                  {file.contentType && (
                                    <span className="font-mono text-[10px] text-muted-foreground">
                                      {file.contentType}
                                    </span>
                                  )}
                                </div>
                              </div>
                            </div>
                            <a
                              href={downloadUrl}
                              download={file.filename}
                              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold transition-colors shrink-0"
                              title={`Download ${file.filename}`}
                            >
                              <Download className="w-3.5 h-3.5" />
                              <span>Download</span>
                            </a>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                )}

                {/* Evidence Screenshots Gallery */}
                {screenshotList.length > 0 && (
                  <div className="p-3.5 rounded-xl bg-surface-raised/80 border border-border space-y-3">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-2 text-xs font-semibold text-foreground/85">
                        <Camera className="w-4 h-4 text-rose-400" />
                        <span>Execution Screenshots ({screenshotList.length})</span>
                      </div>
                      <span className="text-[11px] text-muted-foreground">Click thumbnail to expand</span>
                    </div>

                    <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
                      {screenshotList.map((shot: ScreenshotArtifact, sIdx: number) => {
                        const shotUrl = api.getExecutionScreenshotUrl ? api.getExecutionScreenshotUrl(projectId, currentExecId, shot.filename) : '#';
                        const isFailPhase = shot.phase === 'FAILURE';
                        const isImageFailed = Boolean(failedImages[shotUrl]);

                        return (
                          <div
                            key={sIdx}
                            onClick={() => {
                              setPreviewScreenshotUrl(shotUrl);
                              setPreviewScreenshotTitle(`Step ${shot.stepIndex} (${shot.phase}) - ${shot.filename}`);
                            }}
                            className="group cursor-pointer rounded-lg overflow-hidden border border-border bg-card hover:border-brand-500 transition-all flex flex-col"
                          >
                            <div className="h-24 bg-surface overflow-hidden relative flex items-center justify-center">
                              {isImageFailed ? (
                                <div className="flex flex-col items-center justify-center p-2 text-center text-muted-foreground">
                                  <AlertTriangle className="w-5 h-5 text-amber-500/70 mb-1" />
                                  <span className="text-[10px] text-muted-foreground">Image unavailable</span>
                                </div>
                              ) : (
                                <>
                                  <img
                                    src={shotUrl}
                                    alt={`Step ${shot.stepIndex} screenshot`}
                                    className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-200"
                                    loading="lazy"
                                    onError={() => setFailedImages((prev) => ({ ...prev, [shotUrl]: true }))}
                                  />
                                  <div className="absolute inset-0 bg-surface/60 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center">
                                    <Eye className="w-5 h-5 text-foreground" />
                                  </div>
                                </>
                              )}
                            </div>
                            <div className="p-2 text-[10px] flex items-center justify-between border-t border-border bg-card/85">
                              <span className="font-semibold text-foreground/85 truncate">
                                {shot.executionSeq ? `Seq #${shot.executionSeq}` : `Step #${shot.stepIndex}`}
                              </span>
                              <span
                                className={`px-1.5 py-0.2 rounded font-semibold text-[9px] uppercase ${isFailPhase
                                  ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30'
                                  : 'bg-blue-500/20 text-blue-300 border border-blue-500/30'
                                  }`}
                              >
                                {shot.phase}
                              </span>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                )}
              </>
            );
          })()}

          {/* Enterprise Failure Summary & Diagnostics Banner */}
          {errorInfo && (
            <div
              className={`rounded-xl border text-xs p-4 space-y-3 ${isFailed
                ? 'bg-rose-500/10 dark:bg-rose-950/60 border-rose-800/60 text-rose-800 dark:text-rose-200'
                : 'bg-amber-500/10 dark:bg-amber-950/60 border-amber-800/60 text-amber-800 dark:text-amber-200'
                }`}
            >
              {/* Top Failure Header */}
              <div className="flex items-start justify-between gap-3">
                <div className="flex items-start gap-2.5">
                  <div className="p-1.5 rounded-lg bg-rose-500/10 border border-rose-500/30 text-rose-400 shrink-0 mt-0.5">
                    {isFailed ? <AlertCircle className="w-4 h-4" /> : <AlertTriangle className="w-4 h-4" />}
                  </div>
                  <div>
                    <span className="text-xs font-bold uppercase tracking-wider text-rose-400 block mb-0.5">
                      {isDataDrivenParent
                        ? 'Data-Driven Test Execution Failed'
                        : isFailed
                          ? 'Test Execution Failed'
                          : 'Infrastructure / Browser Error'}
                    </span>
                    <h4 className="text-sm font-bold text-foreground tracking-tight">
                      {isDataDrivenParent ? (
                        <span>One or more data iterations failed</span>
                      ) : (
                        <span>Step {errorInfo.failedStepIndex} of {totalSteps} failed</span>
                      )}
                    </h4>
                    <p className="text-xs text-rose-700 dark:text-rose-300/90 font-medium mt-0.5">
                      {isDataDrivenParent ? (
                        <span>
                          Dataset: {execution?.datasetPath || 'data source'} &bull; Detailed step progression and failures are recorded per iteration.
                        </span>
                      ) : (
                        <>
                          {errorInfo.stepName ? `Step ${errorInfo.failedStepIndex} ('${errorInfo.stepName}') failed: ` : ''}
                          {errorInfo.actionName} {errorInfo.targetObjectName ? `— ${errorInfo.targetObjectName}` : ''}
                        </>
                      )}
                    </p>
                  </div>
                </div>

                <span className="px-2 py-0.5 rounded text-[10px] font-semibold uppercase tracking-wider bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30 shrink-0">
                  {isFailed ? 'Execution Failure' : 'System Error'}
                </span>
              </div>

              {/* Human-Readable Message */}
              <div className="p-3 rounded-lg bg-card/85 border border-rose-900/40 text-foreground text-xs leading-relaxed">
                {isDataDrivenParent && (!errorInfo.humanMessage || errorInfo.humanMessage === 'An error occurred during step execution.')
                  ? 'One or more iterations in this dataset failed. Click "Inspect All Iterations" or "View Iteration Traces" below to review each iteration’s steps, diagnostics, and Playwright traces.'
                  : errorInfo.humanMessage}
              </div>

              {/* Assertion Mismatch Comparison */}
              {(errorInfo.expectedValue || errorInfo.actualValue) && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-[11px] font-mono">
                  <div className="p-2.5 rounded-lg bg-surface/80 border border-border">
                    <span className="text-muted-foreground block text-[10px] uppercase font-sans font-semibold mb-0.5">Expected Value</span>
                    <span className="text-emerald-400 break-all">{errorInfo.expectedValue || '<none>'}</span>
                  </div>
                  <div className="p-2.5 rounded-lg bg-surface/80 border border-border">
                    <span className="text-muted-foreground block text-[10px] uppercase font-sans font-semibold mb-0.5">Actual Value</span>
                    <span className="text-rose-400 break-all">{errorInfo.actualValue || '<none>'}</span>
                  </div>
                </div>
              )}

              {/* Structured Locator Attempts Table */}
              {errorInfo.locatorAttempts.length > 0 && (
                <div className="rounded-lg border border-border bg-surface/60 overflow-hidden">
                  <div className="px-3 py-2 bg-card/85 border-b border-border flex items-center justify-between text-[11px] font-semibold text-foreground/85">
                    <span>Evaluated Locator Candidates ({errorInfo.locatorAttempts.length})</span>
                    <span className="text-[10px] text-muted-foreground font-normal">Cascaded in priority order</span>
                  </div>
                  <div className="overflow-x-auto">
                    <table className="w-full text-left text-[11px] font-mono">
                      <thead className="bg-card/85 text-muted-foreground border-b border-border text-[10px] uppercase tracking-wider">
                        <tr>
                          <th className="px-3 py-1.5 w-16">Priority</th>
                          <th className="px-3 py-1.5 w-28">Strategy</th>
                          <th className="px-3 py-1.5">Locator Value</th>
                          <th className="px-3 py-1.5 w-60">Result</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-850">
                        {errorInfo.locatorAttempts.map((att) => (
                          <tr key={att.priority} className="hover:bg-card/85 transition-colors">
                            <td className="px-3 py-2 text-muted-foreground font-bold">#{att.priority}</td>
                            <td className="px-3 py-2">
                              <span className="px-1.5 py-0.5 rounded bg-surface-raised text-foreground/85 border border-border text-[10px] font-semibold">
                                {att.strategy}
                              </span>
                            </td>
                            <td className="px-3 py-2 text-foreground break-all select-all">
                              <code className="text-brand-700 dark:text-brand-300 bg-card px-1.5 py-0.5 rounded border border-border text-[10.5px]">
                                {att.locatorValue}
                              </code>
                            </td>
                            <td className="px-3 py-2 text-rose-700 dark:text-rose-300 text-[10.5px] leading-snug">
                              {att.message || att.status}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}

              {/* Collapsible Technical Details */}
              {errorInfo.technicalDetails && (
                <div className="rounded-lg border border-border bg-surface/60 overflow-hidden">
                  <div className="w-full px-3 py-2 flex items-center justify-between text-xs text-foreground/85 bg-card/85">
                    <button
                      type="button"
                      onClick={() => setShowTopTechnicalDetails(!showTopTechnicalDetails)}
                      className="flex items-center gap-1.5 font-semibold text-foreground/85 hover:text-foreground transition-colors"
                    >
                      <Terminal className="w-3.5 h-3.5 text-muted-foreground" />
                      <span>Technical details</span>
                      {showTopTechnicalDetails ? (
                        <ChevronUp className="w-3.5 h-3.5 text-muted-foreground ml-1" />
                      ) : (
                        <ChevronDown className="w-3.5 h-3.5 text-muted-foreground ml-1" />
                      )}
                    </button>

                    <button
                      type="button"
                      onClick={() => handleCopy(errorInfo.technicalDetails, true)}
                      className="inline-flex items-center gap-1 px-2 py-1 rounded bg-surface-raised hover:bg-surface-raised text-foreground/85 hover:text-foreground text-[11px] font-medium border border-border transition-colors"
                      title="Copy raw diagnostics to clipboard"
                    >
                      {copiedTop ? (
                        <>
                          <Check className="w-3 h-3 text-emerald-400" />
                          <span className="text-emerald-400">Copied</span>
                        </>
                      ) : (
                        <>
                          <Copy className="w-3 h-3 text-muted-foreground" />
                          <span>Copy Diagnostics</span>
                        </>
                      )}
                    </button>
                  </div>

                  {showTopTechnicalDetails && (
                    <div className="p-3 border-t border-border max-h-52 overflow-y-auto font-mono text-[11px] text-foreground/85 whitespace-pre-wrap break-all bg-surface/60 leading-relaxed">
                      {errorInfo.technicalDetails}
                    </div>
                  )}
                </div>
              )}

              {/* Uncaught Browser Console Errors Detected at Failure */}
              {errorInfo.failedStepConsoleErrors && errorInfo.failedStepConsoleErrors.length > 0 && (
                <div className="p-3 rounded-xl bg-rose-500/10 dark:bg-rose-950/60 border border-rose-800/80 space-y-2 text-xs">
                  <div className="flex items-center gap-1.5 font-semibold text-rose-800 dark:text-rose-200">
                    <Terminal className="w-4 h-4 text-rose-400" />
                    <span>Uncaught Console Errors at Failed Step #{errorInfo.failedStepIndex} ({errorInfo.failedStepConsoleErrors.length})</span>
                  </div>
                  <div className="space-y-1 font-mono text-[11px] text-rose-700 dark:text-rose-300 max-h-36 overflow-y-auto bg-surface/60 p-2 rounded-lg border border-rose-900/40">
                    {errorInfo.failedStepConsoleErrors.map((err, errIdx) => (
                      <div key={errIdx} className="break-all flex items-start gap-1.5 leading-relaxed">
                        <span className="text-rose-400 font-bold shrink-0">[{err.level}]</span>
                        <span className="flex-1">{maskSensitive(err.text)}</span>
                        {err.location && <span className="text-rose-500 text-[10px] shrink-0">({err.location})</span>}
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}

          {/* Pending / Active Execution Placeholder */}
          {execution && (!execution.stepResults || execution.stepResults.length === 0) && isQueued && (
            <div className="p-8 text-center border border-dashed border-amber-800/40 rounded-xl bg-amber-500/10 dark:bg-amber-950/60 space-y-2">
              <RefreshCw className="w-6 h-6 animate-spin text-amber-400 mx-auto" />
              <div className="text-sm font-semibold text-amber-800 dark:text-amber-200">Execution Queued in Worker Fleet</div>
              <p className="text-xs text-muted-foreground max-w-md mx-auto">
                Waiting for an available browser worker to claim and dispatch the test. Steps will appear live as each action executes.
              </p>
            </div>
          )}

          {execution && (!execution.stepResults || execution.stepResults.length === 0) && isRunning && (
            <div className={`p-8 text-center border border-dashed rounded-xl space-y-3 ${execution.totalIterations && execution.totalIterations > 1
              ? 'border-purple-800/40 bg-purple-500/10 dark:bg-purple-950/60'
              : 'border-brand-800/40 bg-brand-500/10 dark:bg-brand-950/60'
              }`}>
              <RefreshCw className={`w-6 h-6 animate-spin mx-auto ${execution.totalIterations && execution.totalIterations > 1 ? 'text-purple-400' : 'text-brand-400'
                }`} />
              <div className={`text-sm font-semibold ${execution.totalIterations && execution.totalIterations > 1 ? 'text-purple-800 dark:text-purple-200' : 'text-brand-800 dark:text-brand-200'
                }`}>
                {execution.totalIterations && execution.totalIterations > 1
                  ? `Executing Data-Driven Iterations (${execution.totalIterations} Total)...`
                  : `Executing Steps in ${formatBrowserEngineName(execution?.browser)}...`}
              </div>
              <p className="text-xs text-muted-foreground max-w-md mx-auto">
                {execution.totalIterations && execution.totalIterations > 1
                  ? 'Browser workers are executing iterations across dataset rows in sequence. You can inspect individual iterations and their live progression.'
                  : 'Browser worker has launched the Playwright engine. Step progression will update automatically.'}
              </p>
              {execution.totalIterations && execution.totalIterations > 1 && (
                <div className="pt-1">
                  <button
                    type="button"
                    onClick={handleViewIterations}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold text-purple-800 dark:text-purple-200 bg-purple-500/15 dark:bg-purple-900/60 hover:bg-purple-800 border border-purple-600 transition-colors shadow-sm"
                  >
                    <Layers className="w-4 h-4 text-purple-400" />
                    <span>View All Iterations</span>
                  </button>
                </div>
              )}
            </div>
          )}

          {execution && (!execution.stepResults || execution.stepResults.length === 0) && !isRunning && !isQueued && execution.totalIterations && execution.totalIterations > 1 && execution.dataIterationIndex == null && (
            <div className="p-8 text-center border border-border rounded-xl bg-card/85 space-y-3">
              <div className="p-3 bg-purple-500/10 text-purple-400 rounded-full w-12 h-12 flex items-center justify-center mx-auto border border-purple-500/20">
                <Layers className="w-6 h-6" />
              </div>
              <div className="text-sm font-semibold text-foreground">
                Data-Driven Execution ({execution.totalIterations} Iterations)
              </div>
              <p className="text-xs text-muted-foreground max-w-md mx-auto">
                Detailed step executions, logs, and screenshots are organized per data iteration. Click below to inspect each iteration.
              </p>
              <div className="pt-1">
                <button
                  type="button"
                  onClick={handleViewIterations}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold text-purple-800 dark:text-purple-200 bg-purple-500/15 dark:bg-purple-900/60 hover:bg-purple-800 border border-purple-600 transition-colors shadow-sm"
                >
                  <Layers className="w-4 h-4 text-purple-400" />
                  <span>Inspect All Iterations</span>
                </button>
              </div>
            </div>
          )}

          {/* Ordered Steps Execution List */}
          {execution && execution.stepResults && execution.stepResults.length > 0 && (() => {
            const renderStepInvocationRow = (
              step: StepExecutionResult,
              idx: number,
              depthOverride?: number
            ) => {
                  const isStepPassed = step.status === 'PASSED';
                  const isStepFailed = step.status === 'FAILED';
                  const isStepSkipped = step.status === 'SKIPPED';
                  const isStepError = step.status === 'ERROR';
                  const isStepRunning = step.status === 'RUNNING' || step.status === 'STARTED';
                  const isStepQueued = step.status === 'QUEUED' || step.status === 'PENDING';
                  const stepSeq = step.executionSeq ?? step.stepIndex;
                  const stepActionLabel = step.action || step.nodeType || 'NODE';
                  const hasDiagnostic = Boolean(step.errorMessage || step.diagnostic || step.failureDetails);

                  const stepFailure = step.failureDetails;
                  let stepAttempts = stepFailure?.locatorAttempts && stepFailure.locatorAttempts.length > 0
                    ? stepFailure.locatorAttempts
                    : parseLocatorAttempts(stepFailure?.technicalDetails || step.diagnostic || step.errorMessage || '');

                  const stepCleanMsg = cleanErrorMessage(stepFailure?.message || step.errorMessage, step.resolvedObjectName);
                  const stepTechnical = deduplicateErrorText(
                    maskSensitive(stepFailure?.technicalDetails || step.diagnostic || step.errorMessage || '')
                  );

                  const stepDepth = depthOverride ?? step.depth ?? 0;
                  const isConditionalNode = step.nodeType === 'CONDITIONAL';
                  const isConditionEvalError = isConditionalNode && isStepError;
                  const isBranchNotTaken = step.skipReason === 'BRANCH_NOT_TAKEN';

                  return (
                    <div
                      key={step.invocationId || step.stepId || idx}
                      style={stepDepth > 0 ? { paddingLeft: `${12 + Math.min(stepDepth, 5) * 20}px` } : undefined}
                      className={`p-3 transition-colors ${isStepFailed
                        ? 'bg-rose-500/10 dark:bg-rose-950/60 border-l-4 border-rose-500'
                        : isStepError
                          ? 'bg-amber-500/10 dark:bg-amber-950/60 border-l-4 border-amber-500'
                          : isStepSkipped
                            ? 'opacity-60 hover:opacity-85'
                            : 'hover:bg-slate-850'
                        }`}
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="flex items-start gap-2.5 min-w-0">
                          {/* Step Index & Status Icon */}
                          <div className="flex items-center gap-1.5 shrink-0 pt-0.5">
                            <span className="text-[11px] font-mono font-bold text-muted-foreground">#{stepSeq}</span>
                            {isStepPassed && <CheckCircle2 className="w-4 h-4 text-emerald-400" />}
                            {isStepFailed && <AlertCircle className="w-4 h-4 text-rose-400" />}
                            {isStepError && <AlertTriangle className="w-4 h-4 text-amber-400" />}
                            {isStepRunning && <RefreshCw className="w-3.5 h-3.5 text-sky-400 animate-spin" />}
                            {(isStepSkipped || isStepQueued) && (
                              <div className="w-3.5 h-3.5 rounded-full border border-border/70 bg-surface-raised/80 flex items-center justify-center">
                                <div className="w-1.5 h-1.5 rounded-full bg-slate-500/50" />
                              </div>
                            )}
                          </div>

                          {/* Action Badge & Name */}
                          <div className="min-w-0">
                            <div className="flex items-center gap-2 flex-wrap">
                              <span
                                className={`px-2 py-0.5 rounded text-[10px] font-mono font-semibold border ${isStepFailed
                                  ? 'bg-rose-500/10 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border-rose-800/60'
                                  : isStepError
                                    ? 'bg-amber-500/10 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border-amber-800/60'
                                    : isStepSkipped
                                      ? 'bg-surface-raised/80 text-muted-foreground border-border'
                                      : 'bg-surface-raised text-foreground border-border'
                                  }`}
                              >
                                {stepActionLabel}
                              </span>
                              <span
                                className={`text-xs truncate ${isStepSkipped ? 'text-muted-foreground font-normal' : 'text-foreground font-semibold'
                                  }`}
                              >
                                {step.stepName || `Step ${stepSeq}`}
                              </span>
                              {step.skipReason && (
                                <span
                                  className={`px-1.5 py-0.5 rounded text-[9px] font-mono border ${
                                    isBranchNotTaken
                                      ? 'bg-surface-raised/80 text-foreground/85 border-border/70'
                                      : 'bg-surface-raised/80 text-muted-foreground border-border'
                                  }`}
                                >
                                  {step.skipReason}
                                </span>
                              )}
                              {isConditionEvalError && (
                                <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-rose-500/10 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-700/60">
                                  Condition Evaluation Error
                                </span>
                              )}
                              {isConditionalNode && !isStepError && !isBranchNotTaken && step.conditionOutcome === true && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-emerald-500/10 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-700/60">
                                  TRUE
                                </span>
                              )}
                              {isConditionalNode && !isStepError && !isBranchNotTaken && step.conditionOutcome === false && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-surface-raised text-foreground/85 border border-border">
                                  FALSE
                                </span>
                              )}
                              {step.branchKey && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-indigo-500/10 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 border border-indigo-700/50">
                                  Branch: {step.branchKey}
                                </span>
                              )}
                            </div>

                            {isConditionalNode && (step.conditionSummary || isConditionEvalError) && (
                              <div
                                className={`mt-1 text-[11px] font-mono ${
                                  isConditionEvalError ? 'text-amber-700 dark:text-amber-300' : 'text-muted-foreground'
                                }`}
                              >
                                {isConditionEvalError
                                  ? `Evaluation error (ELSE not entered): ${step.errorMessage || step.conditionSummary}`
                                  : step.conditionSummary}
                              </div>
                            )}

                            {/* Object & Locator details */}
                            {(step.resolvedObjectName || step.matchedLocatorStrategy) && (
                              <div className="flex items-center gap-2 mt-1 flex-wrap text-[11px] text-muted-foreground">
                                {step.resolvedObjectName && (
                                  <span>
                                    Target:{' '}
                                    <strong className="text-foreground/85 font-mono">{step.resolvedObjectName}</strong>
                                  </span>
                                )}
                                {step.matchedLocatorStrategy && (
                                  <span className="inline-flex items-center gap-1 px-1.5 py-0.2 rounded bg-brand-500/10 text-brand-700 dark:text-brand-300 border border-brand-500/20 font-mono text-[10px]">
                                    {step.matchedLocatorStrategy}: {step.matchedLocatorValue}
                                  </span>
                                )}
                                {step.healed && (
                                  <>
                                    <span
                                      className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-300 border border-amber-500/30 font-semibold text-[10px]"
                                      title={step.healingReason || 'Locator self-healed at runtime'}
                                    >
                                      <Sparkles className="w-3 h-3" />
                                      Self-Healed
                                      {typeof step.healingConfidence === 'number'
                                        ? ` (${Math.round(step.healingConfidence * 100)}%)`
                                        : ''}
                                    </span>
                                    {step.healedFromLocator && (
                                      <span className="text-[10px] text-slate-500 font-mono truncate max-w-xs" title={step.healedFromLocator}>
                                        from: {step.healedFromLocator}
                                      </span>
                                    )}
                                    {step.resolvedObjectId && step.matchedLocatorValue && (
                                      (() => {
                                        const healKey = `${step.resolvedObjectId}:${step.stepIndex}`;
                                        const isApplied = appliedHealedKeys[healKey];
                                        const isApplying = applyingHealedKey === healKey;
                                        return (
                                          <button
                                            type="button"
                                            disabled={isApplied || isApplying}
                                            onClick={async (e) => {
                                              e.stopPropagation();
                                              setApplyingHealedKey(healKey);
                                              try {
                                                await api.applyHealedLocator(projectId, step.resolvedObjectId!, {
                                                  strategy: step.matchedLocatorStrategy || 'XPATH',
                                                  value: step.matchedLocatorValue!,
                                                });
                                                setAppliedHealedKeys((prev) => ({ ...prev, [healKey]: true }));
                                              } catch (err) {
                                                console.error('Failed to apply healed locator', err);
                                              } finally {
                                                setApplyingHealedKey(null);
                                              }
                                            }}
                                            className={`inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold border transition-colors ${
                                              isApplied
                                                ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30'
                                                : 'bg-sky-500/15 text-sky-300 border-sky-500/30 hover:bg-sky-500/25 cursor-pointer'
                                            }`}
                                          >
                                            {isApplied ? (
                                              <>
                                                <Check className="w-3 h-3" />
                                                Saved to Object Repo
                                              </>
                                            ) : isApplying ? (
                                              'Saving...'
                                            ) : (
                                              'Apply Healed XPath'
                                            )}
                                          </button>
                                        );
                                      })()
                                    )}
                                  </>
                                )}
                              </div>
                            )}
                          </div>
                        </div>

                        {/* Timing, Status & Diagnostic Toggle */}
                        <div className="flex items-center gap-2 shrink-0">
                          {isStepSkipped ? (
                            <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-surface-raised text-muted-foreground border border-border">
                              Skipped
                            </span>
                          ) : (
                            <span className="text-[11px] font-mono text-muted-foreground">
                              {step.durationMs}ms
                            </span>
                          )}

                          {(() => {
                            if (!execution) return null;
                            const stepSeq = step.executionSeq && step.executionSeq > 0 ? step.executionSeq : step.stepIndex;
                            const matchedShots = allScreenshotArtifacts.filter((shot) => {
                              if (shot.invocationId && step.invocationId) {
                                return shot.invocationId === step.invocationId;
                              }
                              const shotSeq = shot.executionSeq && shot.executionSeq > 0 ? shot.executionSeq : shot.stepIndex;
                              return shotSeq > 0 && shotSeq === stepSeq;
                            });
                            if (step.screenshotFilename && !matchedShots.some((s) => s.filename === step.screenshotFilename)) {
                              matchedShots.push({
                                stepIndex: step.stepIndex,
                                executionSeq: step.executionSeq,
                                phase: 'FAILURE',
                                filename: step.screenshotFilename,
                                storageKey: step.screenshotFilename,
                              });
                            }
                            if (matchedShots.length === 0) return null;
                            const currentExecId = execution.executionId || (execution as any).id || executionId || '';
                            return matchedShots.map((shot, sIdx) => {
                              const rawPhase = (shot.phase || '').toUpperCase();
                              const label = rawPhase === 'BEFORE' || rawPhase === 'BEFORE_STEP'
                                ? 'Before'
                                : rawPhase === 'AFTER' || rawPhase === 'AFTER_STEP'
                                  ? 'After'
                                  : rawPhase === 'FAILURE'
                                    ? 'Failure'
                                    : 'Screenshot';
                              const isFail = rawPhase === 'FAILURE';
                              return (
                                <button
                                  key={`${shot.filename}-${sIdx}`}
                                  type="button"
                                  aria-label={`View step screenshot (${label})`}
                                  onClick={() => {
                                    const shotUrl = api.getExecutionScreenshotUrl ? api.getExecutionScreenshotUrl(projectId, currentExecId, shot.filename) : '#';
                                    setPreviewScreenshotUrl(shotUrl);
                                    setPreviewScreenshotTitle(`Step ${step.stepIndex} (${label}): ${step.action} - ${step.resolvedObjectName || step.stepName || shot.filename}`);
                                  }}
                                  className={`inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-semibold border transition-colors ${
                                    isFail
                                      ? 'bg-rose-500/10 text-rose-700 dark:text-rose-300 hover:bg-rose-500/20 border-rose-500/30'
                                      : 'bg-sky-500/10 text-sky-700 dark:text-sky-300 hover:bg-sky-500/20 border-sky-500/30'
                                  }`}
                                  title={`View ${label.toLowerCase()} screenshot`}
                                >
                                  <Camera className="w-3 h-3" />
                                  <span>{label}</span>
                                </button>
                              );
                            });
                          })()}

                          {hasDiagnostic && (
                            <button
                              type="button"
                              onClick={() => toggleDiagnostic(idx)}
                              className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                              title="Toggle step diagnostic"
                            >
                              {expandedDiagnostics[idx] ? (
                                <ChevronUp className="w-3.5 h-3.5" />
                              ) : (
                                <ChevronDown className="w-3.5 h-3.5" />
                              )}
                            </button>
                          )}
                        </div>
                      </div>

                      {/* Expandable Step Failure Details */}
                      {hasDiagnostic && expandedDiagnostics[idx] && (
                        <div className="mt-2.5 p-3 rounded-lg bg-surface/80 border border-border text-xs space-y-2.5">
                          {/* Concise Summary */}
                          <div className="font-medium">
                            <ExpandableErrorMessage
                              message={stepCleanMsg}
                              contextTitle={`Step ${step.stepIndex} (${step.action}) Failure`}
                            />
                          </div>

                          {/* Assertion expected vs actual */}
                          {(stepFailure?.expectedValue || stepFailure?.actualValue) && (
                            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-[11px] font-mono">
                              <div className="p-2 rounded bg-card border border-border">
                                <span className="text-muted-foreground text-[10px] uppercase font-sans font-semibold block">Expected</span>
                                <span className="text-emerald-400 break-all">{stepFailure.expectedValue}</span>
                              </div>
                              <div className="p-2 rounded bg-card border border-border">
                                <span className="text-muted-foreground text-[10px] uppercase font-sans font-semibold block">Actual</span>
                                <span className="text-rose-400 break-all">{stepFailure.actualValue}</span>
                              </div>
                            </div>
                          )}

                          {/* Locator attempts table */}
                          {stepAttempts.length > 0 && (
                            <div className="rounded border border-border overflow-hidden">
                              <table className="w-full text-left text-[10.5px] font-mono">
                                <thead className="bg-card text-muted-foreground border-b border-border text-[10px] uppercase">
                                  <tr>
                                    <th className="px-2.5 py-1 w-14">Priority</th>
                                    <th className="px-2.5 py-1 w-24">Strategy</th>
                                    <th className="px-2.5 py-1">Locator</th>
                                    <th className="px-2.5 py-1 w-48">Result</th>
                                  </tr>
                                </thead>
                                <tbody className="divide-y divide-slate-850">
                                  {stepAttempts.map((att) => (
                                    <tr key={att.priority}>
                                      <td className="px-2.5 py-1 text-muted-foreground font-bold">#{att.priority}</td>
                                      <td className="px-2.5 py-1 text-foreground/85 font-semibold">{att.strategy}</td>
                                      <td className="px-2.5 py-1 text-brand-700 dark:text-brand-300 break-all font-sans">
                                        <code className="text-brand-700 dark:text-brand-300 font-mono text-[10px] bg-card px-1 py-0.5 rounded">
                                          {att.locatorValue}
                                        </code>
                                      </td>
                                      <td className="px-2.5 py-1 text-rose-700 dark:text-rose-300 text-[10px]">
                                        {att.message || att.status}
                                      </td>
                                    </tr>
                                  ))}
                                </tbody>
                              </table>
                            </div>
                          )}

                          {/* Technical details with copy action */}
                          {stepTechnical && (
                            <div className="pt-1">
                              <div className="flex items-center justify-between mb-1">
                                <span className="text-[10px] uppercase font-semibold text-muted-foreground flex items-center gap-1">
                                  <Terminal className="w-3 h-3" /> Technical details
                                </span>
                                <button
                                  type="button"
                                  onClick={() => handleCopy(stepTechnical, false, idx)}
                                  className="text-[10px] text-muted-foreground hover:text-foreground inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-card hover:bg-surface-raised border border-border"
                                >
                                  {copiedStepIdx === idx ? (
                                    <>
                                      <Check className="w-2.5 h-2.5 text-emerald-400" />
                                      <span className="text-emerald-400">Copied</span>
                                    </>
                                  ) : (
                                    <>
                                      <Copy className="w-2.5 h-2.5" />
                                      <span>Copy</span>
                                    </>
                                  )}
                                </button>
                              </div>
                              <pre className="p-2.5 rounded bg-surface border border-border font-mono text-[10.5px] text-muted-foreground max-h-36 overflow-y-auto whitespace-pre-wrap break-all leading-snug">
                                {stepTechnical}
                              </pre>
                            </div>
                          )}

                          {/* Correlated Browser Console Errors (invocationId first, fallback stepIndex) */}
                          {(() => {
                            const matchedErrors = consoleLogs.filter(
                              (l) =>
                                l.level === 'ERROR' &&
                                (step.invocationId && l.invocationId
                                  ? l.invocationId === step.invocationId
                                  : l.stepIndex === step.stepIndex)
                            );
                            if (matchedErrors.length === 0) return null;
                            return (
                              <div className="p-2.5 rounded-lg bg-rose-500/10 dark:bg-rose-950/60 border border-rose-900/60 space-y-1">
                                <div className="flex items-center gap-1.5 text-xs font-semibold text-rose-700 dark:text-rose-300">
                                  <Terminal className="w-3.5 h-3.5 text-rose-400" />
                                  <span>Correlated Browser Console Errors ({matchedErrors.length})</span>
                                </div>
                                <div className="space-y-1 font-mono text-[10px]">
                                  {matchedErrors.map((err, eIdx) => (
                                    <div key={eIdx} className="text-rose-800 dark:text-rose-200 break-all">
                                      • {maskSensitive(err.text)}
                                      {err.location && <span className="text-rose-400 ml-1">({err.location})</span>}
                                    </div>
                                  ))}
                                </div>
                              </div>
                            );
                          })()}
                        </div>
                      )}
                    </div>
                  );
            };

            return (
              <div className="space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h4 className="text-xs font-bold uppercase tracking-wider text-muted-foreground">Step Results</h4>
                  <div className="flex items-center gap-3">
                    <label className="inline-flex items-center gap-1.5 text-[11px] text-foreground/85 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={hideBranchNotTaken}
                        onChange={(e) => setHideBranchNotTaken(e.target.checked)}
                        className="rounded border-border bg-card text-brand-500"
                      />
                      <span>Hide Branch-Not-Taken</span>
                    </label>
                    <label className="inline-flex items-center gap-1.5 text-[11px] text-foreground/85 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={showFailurePathOnly}
                        onChange={(e) => setShowFailurePathOnly(e.target.checked)}
                        className="rounded border-border bg-card text-rose-500"
                      />
                      <span>Show Failure Path</span>
                    </label>
                    <span className="text-xs text-muted-foreground font-mono">
                      {execution.stepResults.length} / {totalSteps} steps recorded
                    </span>
                  </div>
                </div>

                {authoredTestCase?.nodes && authoredTestCase.nodes.length > 0 ? (
                  <ExecutionTreeViewer
                    nodes={authoredTestCase.nodes}
                    stepResults={execution.stepResults}
                    hideBranchNotTaken={hideBranchNotTaken}
                    showFailurePathOnly={showFailurePathOnly}
                    renderInvocationRow={renderStepInvocationRow}
                  />
                ) : (
                  <div className="border border-border rounded-xl overflow-hidden divide-y divide-border/60 bg-card/85">
                    {execution.stepResults
                      .filter((step) => !hideBranchNotTaken || step.skipReason !== 'BRANCH_NOT_TAKEN')
                      .filter((step) => !showFailurePathOnly || step.status === 'FAILED' || step.status === 'ERROR')
                      .map((step, idx) => renderStepInvocationRow(step, idx))}
                  </div>
                )}
              </div>
            );
          })()}
        </div>

        {/* Footer Actions */}
        <div className="p-4 border-t border-border bg-card/85 flex items-center justify-between gap-3 shrink-0">
          <div className="text-xs text-muted-foreground">
            {isQueued ? (
              <span className="flex items-center gap-1.5 text-amber-400">
                <RefreshCw className="w-3 h-3 animate-spin" /> Queued • Waiting for worker...
              </span>
            ) : isRunning ? (
              <span className="flex items-center gap-1.5 text-brand-400">
                <RefreshCw className="w-3 h-3 animate-spin" /> Executing steps live...
              </span>
            ) : isPassed ? (
              <span className="flex items-center gap-1.5 text-emerald-400 font-medium">
                <CheckCircle2 className="w-3.5 h-3.5" /> Execution passed ({passedSteps}/{totalSteps} steps)
              </span>
            ) : isFailed || isError ? (
              <span className="flex items-center gap-1.5 text-rose-400 font-medium">
                <AlertCircle className="w-3.5 h-3.5" /> Execution failed
              </span>
            ) : isCancelled ? (
              <span className="flex items-center gap-1.5 text-muted-foreground font-medium">
                <X className="w-3.5 h-3.5" /> Execution cancelled
              </span>
            ) : (
              <span>Execution finished</span>
            )}
          </div>

          <div className="flex items-center gap-2">
            {!isTerminal && (
              <button
                type="button"
                onClick={handleCancel}
                disabled={isCancelPending || isCancelling}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-rose-500/10 dark:bg-rose-950/60 hover:bg-rose-500/15 dark:bg-rose-900/60 text-rose-700 dark:text-rose-300 border border-rose-800/60 rounded-lg text-xs font-semibold transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
              >
                {isCancelPending || isCancelling ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Cancelling...</span>
                  </>
                ) : (
                  <>
                    <X className="w-3.5 h-3.5 text-rose-400" />
                    <span>Cancel Execution</span>
                  </>
                )}
              </button>
            )}
            {isTerminal && onReRun && execution && (
              <button
                type="button"
                onClick={() => onReRun(execution.testCaseId, execution)}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg text-xs font-semibold transition-colors border border-border"
              >
                <Play className="w-3.5 h-3.5 text-brand-400" />
                <span>Re-run</span>
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              Close
            </button>
          </div>
        </div>
      </div>

      {/* Screenshot Lightbox Modal */}
      {previewScreenshotUrl && (
        <div
          className="fixed inset-0 !mt-0 z-[60] bg-surface/60 backdrop-blur-md flex items-center justify-center p-4 animate-fadeIn"
          onClick={() => setPreviewScreenshotUrl(null)}
        >
          <div
            className="relative max-w-5xl w-full bg-card border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[90vh]"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-5 py-3 border-b border-border flex items-center justify-between bg-card/85">
              <div className="flex items-center gap-2 text-xs font-semibold text-foreground truncate">
                <Camera className="w-4 h-4 text-rose-400 shrink-0" />
                <span className="truncate">{previewScreenshotTitle || 'Execution Screenshot'}</span>
              </div>
              <div className="flex items-center gap-2">
                <a
                  href={previewScreenshotUrl}
                  download
                  target="_blank"
                  rel="noopener noreferrer"
                  className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                  title="Download image"
                >
                  <Download className="w-4 h-4" />
                </a>
                <button
                  type="button"
                  onClick={() => setPreviewScreenshotUrl(null)}
                  className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
            </div>

            <div className="p-4 overflow-auto flex items-center justify-center bg-surface/60 max-h-[calc(90vh-60px)]">
              {failedImages[previewScreenshotUrl] ? (
                <div className="py-16 text-center space-y-2 text-muted-foreground">
                  <AlertTriangle className="w-8 h-8 text-amber-400 mx-auto" />
                  <p className="text-sm font-medium text-foreground">Unable to load screenshot</p>
                  <p className="text-xs text-muted-foreground">The screenshot file could not be retrieved from the server.</p>
                </div>
              ) : (
                <img
                  src={previewScreenshotUrl}
                  alt="Execution Screenshot"
                  className="max-h-[75vh] max-w-full rounded-lg shadow-xl object-contain border border-border"
                  onError={() => setFailedImages((prev) => ({ ...prev, [previewScreenshotUrl]: true }))}
                />
              )}
            </div>
          </div>
        </div>
      )}

      {/* Official Embedded Playwright Trace Viewer Modal */}
      {showTraceViewer && execution && (
        <TraceViewerModal
          isOpen={showTraceViewer}
          projectId={projectId}
          executionId={activeExecutionId}
          testCaseName={execution.testCaseId}
          traceArtifact={execution.traceArtifact}
          onClose={() => setShowTraceViewer(false)}
        />
      )}

      {/* Dataset Variables Viewer Modal */}
      {isViewingDataset && execution && (
        <DatasetViewerModal
          isOpen={isViewingDataset}
          iterationIndex={execution.dataIterationIndex}
          totalIterations={execution.totalIterations}
          testCaseName={execution.testCaseName}
          datasetSummary={execution.iterationDataSummary}
          onClose={() => setIsViewingDataset(false)}
        />
      )}

      {/* Dedicated TestCaseIterationsModal for Standalone Multi-Iteration Inspection */}
      {iterationsGroup && (
        <TestCaseIterationsModal
          isOpen={Boolean(iterationsGroup)}
          group={iterationsGroup}
          onClose={() => setIterationsGroup(null)}
          onInspectResult={(id) => {
            setIterationsGroup(null);
            setOverrideExecutionId(id);
          }}
          onViewTrace={(tc) => {
            setIterationsGroup(null);
            setTraceViewingTc(tc);
          }}
        />
      )}

      {/* Embedded Trace Viewer Modal for Child Iterations */}
      {traceViewingTc && (
        <TraceViewerModal
          isOpen={Boolean(traceViewingTc)}
          projectId={projectId}
          executionId={traceViewingTc.executionId}
          testCaseName={traceViewingTc.testCaseName}
          traceArtifact={traceViewingTc.traceArtifact}
          onClose={() => setTraceViewingTc(null)}
        />
      )}
    </div>
  );
};

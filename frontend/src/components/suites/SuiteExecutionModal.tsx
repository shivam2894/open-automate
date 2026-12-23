import React, { useState, useEffect } from 'react';
import {
  X,
  Play,
  CheckCircle2,
  AlertCircle,
  Clock,
  RefreshCw,
  MinusCircle,
  ExternalLink,
  ShieldAlert,
  ShieldCheck,
  Layers,
  StopCircle,
  Globe,
  Download,
  FileCode,
  Eye,
  Users,
  Database,
  ListTree,
  PieChart,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { SuiteExecutionResult, TestCaseExecutionSummary, TraceArtifact, TestCaseGroupSummary } from '../../types';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { TraceViewerModal } from '../execution/TraceViewerModal';
import { TestCaseIterationsModal } from './TestCaseIterationsModal';
import { DonutChart, DonutSegment } from '../analytics/DonutChart';
import { SegmentedProgressBar } from '../analytics/SegmentedProgressBar';
import {
  isDataDrivenSuite,
  getTestCaseGroups,
  calculateSuiteExecutionMetrics,
} from '../../utils/suiteExecutionGrouping';
import { DatasetViewerModal } from '../common/DatasetViewerModal';
import { ExpandableErrorMessage } from '../common/ExpandableErrorMessage';

interface SuiteExecutionModalProps {
  isOpen: boolean;
  projectId: string;
  suiteId: string;
  executionId: string | null;
  onClose: () => void;
  onReRun?: (execution?: SuiteExecutionResult) => void;
}

export const SuiteExecutionModal: React.FC<SuiteExecutionModalProps> = ({
  isOpen,
  projectId,
  suiteId,
  executionId,
  onClose,
  onReRun,
}) => {
  const [execution, setExecution] = useState<SuiteExecutionResult | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Inspector for individual test case results
  const [inspectedTcExecutionId, setInspectedTcExecutionId] = useState<string | null>(null);
  const [viewingTraceTc, setViewingTraceTc] = useState<{
    executionId: string;
    testCaseName: string;
    traceArtifact?: TraceArtifact | null;
  } | null>(null);

  // Hierarchical view: Selected data-driven test case group for iteration inspection
  const [selectedGroup, setSelectedGroup] = useState<TestCaseGroupSummary | null>(null);

  // Dataset viewer modal state
  const [viewingDataset, setViewingDataset] = useState<{
    iterationIndex?: number | null;
    totalIterations?: number | null;
    testCaseName?: string | null;
    datasetSummary?: string | null;
  } | null>(null);

  useEffect(() => {
    if (!isOpen || !executionId) {
      setExecution(null);
      return;
    }

    let isMounted = true;
    let pollTimeout: any = null;

    const pollExecution = async () => {
      try {
        const res = await api.getSuiteExecution(projectId, suiteId, executionId);
        if (!isMounted) return;
        setExecution(res);
        setIsLoading(false);

        // Keep polling if not in terminal state
        if (res.status === 'RUNNING' || res.status === 'QUEUED' || res.status === 'CANCEL_PENDING') {
          pollTimeout = setTimeout(pollExecution, 600);
        }
      } catch (err: unknown) {
        if (!isMounted) return;
        setErrorMessage(
          getUserFriendlyError(err, 'Unable to refresh suite execution status.', 'SuiteExecutionModal.pollStatus'),
        );
        setIsLoading(false);
      }
    };

    setIsLoading(true);
    setErrorMessage(null);
    pollExecution();

    return () => {
      isMounted = false;
      if (pollTimeout) clearTimeout(pollTimeout);
    };
  }, [isOpen, projectId, suiteId, executionId]);

  const [isCancelling, setIsCancelling] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  const handleCancelSuite = async () => {
    if (!executionId || isCancelling) return;
    setIsCancelling(true);
    setCancelError(null);
    try {
      const updated = await api.cancelSuiteExecution(projectId, suiteId, executionId, 'Suite cancelled by user');
      setExecution(updated);
    } catch (err: unknown) {
      setCancelError(
        getUserFriendlyError(err, 'Unable to cancel suite execution. Please try again.', 'SuiteExecutionModal.cancelExecution'),
      );
    } finally {
      setIsCancelling(false);
    }
  };

  if (!isOpen) return null;

  const total = execution?.totalTestCases || 0;
  const passed = execution?.passedCount || 0;
  const failed = execution?.failedCount || 0;
  const notRun = execution?.notRunCount || 0;
  const completed = passed + failed;
  const isRunning = execution?.status === 'RUNNING' || execution?.status === 'QUEUED';
  const isCancelPending = execution?.status === 'CANCEL_PENDING';
  const isCancelled = execution?.status === 'CANCELLED';

  const isDataDriven = isDataDrivenSuite(execution);
  const testCaseGroups = isDataDriven ? getTestCaseGroups(execution) : [];
  const metrics = isDataDriven ? calculateSuiteExecutionMetrics(testCaseGroups) : null;

  // Live elapsed timer when suite execution is actively running
  const [liveElapsedSec, setLiveElapsedSec] = useState<number | null>(null);

  useEffect(() => {
    if (!isRunning || !execution?.startTime) {
      setLiveElapsedSec(null);
      return;
    }

    const startTimeMs = new Date(execution.startTime).getTime();
    const updateTimer = () => {
      const elapsed = Math.max(0, Math.floor((Date.now() - startTimeMs) / 1000));
      setLiveElapsedSec(elapsed);
    };

    updateTimer();
    const timer = setInterval(updateTimer, 1000);
    return () => clearInterval(timer);
  }, [isRunning, execution?.startTime]);

  // Keep selectedGroup in sync with live polled execution
  useEffect(() => {
    if (selectedGroup && testCaseGroups.length > 0) {
      const updated = testCaseGroups.find((g) => g.testCaseId === selectedGroup.testCaseId);
      if (updated) {
        setSelectedGroup(updated);
      }
    }
  }, [execution]);

  const renderStatusBadge = (status?: string) => {
    switch (status) {
      case 'PASSED':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-emerald-500/10 dark:bg-emerald-950/80 text-emerald-700 dark:text-emerald-300 border border-emerald-800">
            <CheckCircle2 className="w-3.5 h-3.5" />
            PASSED
          </span>
        );
      case 'FAILED':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-rose-500/10 dark:bg-rose-950/80 text-rose-700 dark:text-rose-300 border border-rose-800">
            <AlertCircle className="w-3.5 h-3.5" />
            FAILED
          </span>
        );
      case 'ERROR':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-rose-500/10 dark:bg-rose-950/80 text-rose-700 dark:text-rose-300 border border-rose-800">
            <AlertCircle className="w-3.5 h-3.5" />
            ERROR
          </span>
        );
      case 'CANCEL_PENDING':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-amber-500/10 dark:bg-amber-950/80 text-amber-700 dark:text-amber-300 border border-amber-800 animate-pulse">
            <RefreshCw className="w-3.5 h-3.5 animate-spin" />
            CANCELLING...
          </span>
        );
      case 'CANCELLED':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-surface-raised text-foreground border border-border">
            <StopCircle className="w-3.5 h-3.5 text-muted-foreground" />
            CANCELLED
          </span>
        );
      case 'RUNNING':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-brand-950/80 text-brand-700 dark:text-brand-300 border border-brand-800 animate-pulse">
            <RefreshCw className="w-3.5 h-3.5 animate-spin" />
            RUNNING
          </span>
        );
      case 'NOT_RUN':
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-surface-raised text-muted-foreground border border-border">
            <MinusCircle className="w-3.5 h-3.5" />
            NOT RUN
          </span>
        );
      default:
        return (
          <span className="flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-surface-raised text-muted-foreground border border-border">
            <Clock className="w-3.5 h-3.5" />
            QUEUED
          </span>
        );
    }
  };

  return (
    <>
      <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm overflow-y-auto">
        <div className="relative w-full max-w-5xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[92vh]">
          {/* Enterprise Header */}
          <div className="px-6 py-4 border-b border-border bg-[var(--surface-card)] shrink-0">
            {/* Top Row: Suite Identity & Status & Actions */}
            <div className="flex items-center justify-between gap-4">
              <div className="flex items-center gap-3.5 min-w-0">
                <div className="w-10 h-10 rounded-xl bg-gradient-to-br from-brand-500/20 to-indigo-500/10 border border-brand-500/30 flex items-center justify-center text-brand-400 shadow-sm shrink-0">
                  <Layers className="w-5 h-5" />
                </div>
                <div className="min-w-0">
                  <div className="flex items-center gap-3 flex-wrap">
                    <h2 className="text-xl font-bold text-foreground tracking-tight truncate">
                      {execution ? execution.suiteName : 'Suite Execution'}
                    </h2>
                    {renderStatusBadge(execution?.status)}
                  </div>
                </div>
              </div>

              <button
                type="button"
                onClick={onClose}
                className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg transition-colors shrink-0"
                aria-label="Close suite execution view"
                title="Close"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Metadata Ribbon: Harmonious, Uniform Enterprise Chips */}
            <div className="flex items-center gap-2 flex-wrap mt-3 pt-3 border-t border-border text-xs">
              {/* Execution ID */}
              <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-[var(--surface-card-muted)] border border-border text-foreground font-mono text-[11px] shadow-sm">
                <span className="text-foreground select-all">ID: {executionId}</span>
              </div>

              {/* Failure Policy */}
              {execution?.failurePolicy && (
                <div className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md border text-xs font-medium shadow-sm ${
                  execution.failurePolicy === 'STOP_ON_FAILURE'
                    ? 'bg-rose-500/10 dark:bg-rose-950/40 border-rose-800/60 text-rose-700 dark:text-rose-300'
                    : 'bg-emerald-500/10 dark:bg-emerald-950/40 border-emerald-800/60 text-emerald-700 dark:text-emerald-300'
                }`}>
                  {execution.failurePolicy === 'STOP_ON_FAILURE' ? (
                    <>
                      <ShieldAlert className="w-3.5 h-3.5 text-rose-400 shrink-0" />
                      <span>Stop on Failure</span>
                    </>
                  ) : (
                    <>
                      <ShieldCheck className="w-3.5 h-3.5 text-emerald-400 shrink-0" />
                      <span>Continue on Failure</span>
                    </>
                  )}
                </div>
              )}

              {/* Browser Mode / Session Isolation */}
              {execution?.browserMode && (
                <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-[var(--surface-card-muted)] border border-border text-foreground text-xs font-medium shadow-sm">
                  {execution.browserMode === 'SHARED_SESSION' ? (
                    <>
                      <Globe className="w-3.5 h-3.5 text-cyan-400 shrink-0" />
                      <span className="text-cyan-700 dark:text-cyan-300">Shared Session</span>
                    </>
                  ) : (
                    <>
                      <Layers className="w-3.5 h-3.5 text-muted-foreground shrink-0" />
                      <span className="text-foreground">Isolated</span>
                    </>
                  )}
                </div>
              )}

              {/* Concurrency / Parallel Workers */}
              <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-[var(--surface-card-muted)] border border-border text-foreground text-xs font-medium shadow-sm">
                <Users className="w-3.5 h-3.5 text-purple-400 shrink-0" />
                <span>
                  {execution?.parallelWorkers && execution.parallelWorkers > 1
                    ? `Parallel (${execution.parallelWorkers} workers)`
                    : 'Sequential (1 worker)'}
                </span>
              </div>

              {/* Browser Engine */}
              {execution?.browser && (
                <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-sky-500/10 dark:bg-sky-950/50 border border-sky-800/60 text-sky-700 dark:text-sky-300 text-xs font-medium font-mono shadow-sm">
                  <Globe className="w-3.5 h-3.5 text-sky-400 shrink-0" />
                  <span>{execution.browser.toLowerCase()}</span>
                </div>
              )}

              {/* Data-Driven Execution Summary */}
              {isDataDriven && metrics && (
                <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-purple-500/10 dark:bg-purple-950/50 border border-purple-800/60 text-purple-700 dark:text-purple-300 text-xs font-medium shadow-sm">
                  <Database className="w-3.5 h-3.5 text-purple-400 shrink-0" />
                  <span>Data-Driven ({metrics.totalConfiguredTestCases} cases · {metrics.totalPlannedUnits} iterations)</span>
                </div>
              )}
            </div>
          </div>

          {/* Modal Content */}
          <div className="flex-1 overflow-y-auto p-6 space-y-6">
            {isLoading && !execution && (
              <div className="flex items-center justify-center p-12 text-muted-foreground">
                <RefreshCw className="w-6 h-6 animate-spin mr-2 text-brand-400" />
                <span className="text-sm">Initializing suite execution...</span>
              </div>
            )}

            {errorMessage && (
              <div className="flex items-start gap-3 p-3.5 bg-red-500/10 dark:bg-red-950/40 border border-red-800/60 rounded-xl text-red-800 dark:text-red-200 text-sm">
                <AlertCircle className="w-5 h-5 text-red-400 shrink-0 mt-0.5" />
                <div>{errorMessage}</div>
              </div>
            )}

            {/* Stop Reason Alert */}
            {execution?.stopReason && (
              <div className="flex items-start gap-3 p-4 bg-rose-500/10 dark:bg-rose-950/40 border border-rose-800/80 rounded-xl text-rose-800 dark:text-rose-200 text-sm">
                <StopCircle className="w-5 h-5 text-rose-400 shrink-0 mt-0.5" />
                <div>
                  <div className="font-semibold text-rose-100">Execution Aborted Early</div>
                  <div className="text-xs text-rose-700 dark:text-rose-300 mt-0.5">{execution.stopReason}</div>
                </div>
              </div>
            )}

            {/* Cancellation Notice Banner */}
            {(isCancelPending || isCancelled) && execution?.cancellationReason && (
              <div className="flex items-start gap-3 p-4 bg-amber-500/10 dark:bg-amber-950/40 border border-amber-800/80 rounded-xl text-amber-800 dark:text-amber-200 text-sm">
                <StopCircle className="w-5 h-5 text-amber-400 shrink-0 mt-0.5" />
                <div>
                  <div className="font-semibold text-amber-100">
                    {isCancelPending ? 'Suite Cancellation Pending' : 'Suite Cancelled'}
                  </div>
                  <div className="text-xs text-amber-700 dark:text-amber-300 mt-0.5">{execution.cancellationReason}</div>
                </div>
              </div>
            )}

            {cancelError && (
              <div className="flex items-start gap-3 p-3.5 bg-rose-500/10 dark:bg-rose-950/40 border border-rose-800/60 rounded-xl text-rose-800 dark:text-rose-200 text-sm">
                <AlertCircle className="w-5 h-5 text-rose-400 shrink-0 mt-0.5" />
                <div>{cancelError}</div>
              </div>
            )}

            {/* Suite Metrics KPI Cards */}
            {(() => {
              const plannedUnitsCount = isDataDriven && metrics ? metrics.totalPlannedUnits : total;
              const completedUnitsCount = isDataDriven && metrics ? metrics.completedUnits : completed;
              const passedUnitsCount = isDataDriven && metrics ? metrics.passedUnits : passed;
              const failedUnitsCount = isDataDriven && metrics ? metrics.failedUnits : failed;
              const runningUnitsCount = isDataDriven && metrics ? metrics.runningUnits : (isRunning ? 1 : 0);
              const pendingUnitsCount = isDataDriven && metrics ? metrics.pendingUnits : notRun;
              const cancelledUnitsCount = isDataDriven && metrics ? metrics.cancelledUnits : (isCancelled ? Math.max(0, total - completed) : 0);
              const nonDataDrivenTerminal = completed + cancelledUnitsCount;
              const passRatePercent = isDataDriven && metrics
                ? metrics.passRate
                : (nonDataDrivenTerminal > 0 ? Math.round((passed / nonDataDrivenTerminal) * 100) : null);
              const durationLabel = execution?.durationMs
                ? `${(execution.durationMs / 1000).toFixed(1)}s`
                : (isDataDriven && metrics && metrics.totalDurationMs > 0
                    ? `${(metrics.totalDurationMs / 1000).toFixed(1)}s`
                    : isRunning
                    ? (liveElapsedSec !== null ? `${liveElapsedSec}s` : 'Running...')
                    : '—');
              const overallPercent = plannedUnitsCount > 0 ? Math.min(100, Math.round((completedUnitsCount / plannedUnitsCount) * 100)) : 0;

              const donutSegments: DonutSegment[] = [
                { label: 'Passed', value: passedUnitsCount, color: '#10b981' },
                { label: 'Failed', value: failedUnitsCount, color: '#f43f5e' },
                ...(cancelledUnitsCount > 0 ? [{ label: 'Cancelled', value: cancelledUnitsCount, color: '#64748b' }] : []),
                ...(isRunning && runningUnitsCount > 0 ? [{ label: 'Running', value: runningUnitsCount, color: '#3b82f6' }] : []),
                ...(isRunning && pendingUnitsCount > 0 ? [{ label: 'Pending', value: pendingUnitsCount, color: '#475569' }] : []),
              ];

              return (
                <div className="space-y-4">
                  {/* KPI Summary Grid */}
                  <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-2.5">
                    <div className="p-3 bg-surface/70 border border-border rounded-xl text-center overflow-hidden">
                      <span className="text-[11px] font-semibold text-muted-foreground uppercase tracking-wider block truncate">
                        {isDataDriven ? 'Total Units' : 'Total'}
                      </span>
                      <div className="text-xl font-bold text-foreground mt-0.5">{plannedUnitsCount}</div>
                      <span className="text-[10px] text-muted-foreground block truncate">{isDataDriven ? 'Iterations' : 'Test Cases'}</span>
                    </div>

                    <div className="p-3 bg-surface/70 border border-border rounded-xl text-center overflow-hidden">
                      <span className="text-[11px] font-semibold text-muted-foreground uppercase tracking-wider block truncate">Completed</span>
                      <div className="text-xl font-bold text-foreground mt-0.5">{completedUnitsCount}</div>
                      <span className="text-[10px] text-muted-foreground block truncate">{overallPercent}% of planned</span>
                    </div>

                    <div className="p-3 bg-emerald-500/10 dark:bg-emerald-950/20 border border-emerald-900/40 rounded-xl text-center overflow-hidden">
                      <span className="text-[11px] font-semibold text-emerald-400 uppercase tracking-wider block truncate">Passed</span>
                      <div className="text-xl font-bold text-emerald-700 dark:text-emerald-300 mt-0.5">{passedUnitsCount}</div>
                      <span className="text-[10px] text-emerald-500/80 block truncate">Success</span>
                    </div>

                    <div className="p-3 bg-rose-500/10 dark:bg-rose-950/20 border border-rose-900/40 rounded-xl text-center overflow-hidden">
                      <span className="text-[11px] font-semibold text-rose-400 uppercase tracking-wider block truncate">Failed</span>
                      <div className="text-xl font-bold text-rose-700 dark:text-rose-300 mt-0.5">{failedUnitsCount}</div>
                      <span className="text-[10px] text-rose-500/80 block truncate">{failedUnitsCount > 0 ? 'Action required' : 'None'}</span>
                    </div>

                    <div className="p-3 bg-brand-950/20 border border-brand-900/40 rounded-xl text-center overflow-hidden">
                      <span className="text-[11px] font-semibold text-brand-400 uppercase tracking-wider block truncate">Running / Pending</span>
                      <div className="text-xl font-bold text-brand-700 dark:text-brand-300 mt-0.5">
                        {runningUnitsCount} <span className="text-xs text-muted-foreground font-normal">/ {pendingUnitsCount}</span>
                      </div>
                      <span className="text-[10px] text-brand-500/80 block truncate">{isRunning ? 'Active run' : 'Completed'}</span>
                    </div>

                    <div className="p-3 bg-surface/70 border border-border rounded-xl text-center overflow-hidden">
                      <span className="text-[11px] font-semibold text-muted-foreground uppercase tracking-wider block truncate">Pass Rate</span>
                      <div className={`text-xl font-bold mt-0.5 ${passRatePercent !== null ? (passRatePercent >= 90 ? 'text-emerald-400' : passRatePercent >= 70 ? 'text-amber-400' : 'text-rose-400') : 'text-muted-foreground'}`}>
                        {passRatePercent !== null ? `${passRatePercent}%` : '—'}
                      </div>
                      <span className="text-[10px] text-muted-foreground block truncate">{completedUnitsCount > 0 ? `${passedUnitsCount} of ${completedUnitsCount}` : 'No terminal units'}</span>
                    </div>

                    <div className="p-3 bg-surface/70 border border-border rounded-xl text-center col-span-2 sm:col-span-1 overflow-hidden">
                      <span className="text-[11px] font-semibold text-muted-foreground uppercase tracking-wider block truncate">Duration</span>
                      <div className="text-xl font-bold text-foreground mt-0.5 font-mono truncate">
                        {isRunning && liveElapsedSec === null ? (
                          <span className="text-xs text-brand-400 font-sans font-medium animate-pulse">Running...</span>
                        ) : (
                          durationLabel
                        )}
                      </div>
                      <span className="text-[10px] text-muted-foreground block truncate">Total elapsed</span>
                    </div>
                  </div>

                  {/* Outcome Visualization & Progress Panel */}
                  <div className="p-4 bg-[var(--surface-card-muted)] border border-border rounded-2xl flex flex-col md:flex-row items-center justify-between gap-6">
                    <div className="flex-1 w-full space-y-3">
                      <div className="flex items-center justify-between text-xs font-semibold text-foreground">
                        <span className="flex items-center gap-2">
                          <PieChart className="w-4 h-4 text-brand-400" />
                          <span>
                            {isDataDriven && metrics
                              ? (isRunning
                                  ? (execution?.parallelWorkers && execution.parallelWorkers > 1
                                      ? `Executing in parallel (${execution.parallelWorkers} workers) — ${metrics.completedUnits} of ${metrics.totalPlannedUnits} complete`
                                      : `Executing suite iterations — ${metrics.completedUnits} of ${metrics.totalPlannedUnits} complete (${metrics.runningUnits} running)`)
                                  : `Completed ${metrics.completedUnits} of ${metrics.totalPlannedUnits} iterations across ${metrics.totalConfiguredTestCases} test cases (${execution?.durationMs ? `${(execution.durationMs / 1000).toFixed(1)}s` : ''})`)
                              : (isRunning
                                  ? (execution?.parallelWorkers && execution.parallelWorkers > 1
                                      ? `Executing in parallel (${execution.parallelWorkers} workers) — ${completed} of ${total} finished`
                                      : `Running Test Case ${execution?.currentTestCaseIndex || completed + 1} of ${total}: ${execution?.currentTestCaseName || 'Initializing...'}`)
                                  : `Completed ${completed} of ${total} test cases (${execution?.durationMs ? `${(execution.durationMs / 1000).toFixed(1)}s` : ''})`)}
                          </span>
                        </span>
                        <span className="font-mono text-muted-foreground">
                          {overallPercent}%
                        </span>
                      </div>

                      <SegmentedProgressBar
                        total={plannedUnitsCount}
                        height="h-3"
                        segments={[
                          { label: 'Passed', count: passedUnitsCount, color: '#10b981' },
                          { label: 'Failed', count: failedUnitsCount, color: '#f43f5e' },
                          { label: 'Cancelled', count: cancelledUnitsCount, color: '#64748b' },
                          { label: 'Running', count: runningUnitsCount, color: '#3b82f6', pulse: isRunning },
                          { label: 'Pending', count: pendingUnitsCount, color: '#334155' },
                        ]}
                      />

                      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
                        <span className="flex items-center gap-1.5">
                          <span className="w-2.5 h-2.5 rounded-full bg-emerald-500 shrink-0" />
                          <span className="text-foreground font-semibold">{passedUnitsCount}</span> Passed
                        </span>
                        <span className="flex items-center gap-1.5">
                          <span className="w-2.5 h-2.5 rounded-full bg-rose-500 shrink-0" />
                          <span className="text-foreground font-semibold">{failedUnitsCount}</span> Failed
                        </span>
                        {cancelledUnitsCount > 0 && (
                          <span className="flex items-center gap-1.5">
                            <span className="w-2.5 h-2.5 rounded-full bg-slate-500 shrink-0" />
                            <span className="text-foreground font-semibold">{cancelledUnitsCount}</span> Cancelled
                          </span>
                        )}
                        {runningUnitsCount > 0 && (
                          <span className="flex items-center gap-1.5">
                            <span className="w-2.5 h-2.5 rounded-full bg-blue-500 animate-pulse shrink-0" />
                            <span className="text-foreground font-semibold">{runningUnitsCount}</span> Running
                          </span>
                        )}
                        {pendingUnitsCount > 0 && (
                          <span className="flex items-center gap-1.5">
                            <span className="w-2.5 h-2.5 rounded-full bg-surface-raised shrink-0" />
                            <span className="text-muted-foreground">{pendingUnitsCount}</span> Pending
                          </span>
                        )}
                      </div>
                    </div>

                    {/* Donut Chart with Outcomes */}
                    <div className="shrink-0 pt-2 md:pt-0 border-t md:border-t-0 md:border-l border-border md:pl-6">
                      <DonutChart
                        size={120}
                        thickness={16}
                        segments={donutSegments}
                        centerValue={passRatePercent !== null ? `${passRatePercent}%` : `${overallPercent}%`}
                        centerLabel={passRatePercent !== null ? 'Pass Rate' : 'Progress'}
                        showLegend={false}
                      />
                    </div>
                  </div>
                </div>
              );
            })()}

            {/* Effective Execution Settings */}
            {execution && (() => {
              const isVideoEffective = Boolean(
                execution.recordVideo ||
                (execution.testCaseResults && execution.testCaseResults.some((tc: any) => tc.recordVideo || (tc.videoArtifacts && tc.videoArtifacts.length > 0)))
              );
              const isConsoleEffective = Boolean(
                execution.captureConsoleLogs ||
                (execution.testCaseResults && execution.testCaseResults.some((tc: any) => tc.captureConsoleLogs))
              );

              return (
                <div className="p-3 bg-surface/70 border border-border rounded-xl flex flex-wrap items-center justify-between gap-2 text-xs">
                  <div className="flex items-center gap-2 text-foreground flex-wrap">
                    <span className="font-semibold text-foreground">Execution Settings:</span>
                    {execution.traceMode || execution.screenshotOnFailure !== undefined || execution.recordVideo !== undefined ? (
                      <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                        <span className="px-2 py-0.5 rounded bg-sky-500/10 dark:bg-sky-950/70 text-sky-700 dark:text-sky-300 border border-sky-700/50 font-mono">
                          Engine: {execution.browser || 'CHROMIUM'}
                        </span>
                        <span className="px-2 py-0.5 rounded bg-blue-500/10 dark:bg-blue-950/70 text-blue-700 dark:text-blue-300 border border-blue-700/50 font-mono">
                          Target:{' '}
                          {execution.executionTarget === 'PERSONAL_AGENT'
                            ? 'My Local PC (Pinned · Sequential)'
                            : execution.executionTarget === 'LOCAL_ENGINE'
                              ? 'Local Engine'
                              : execution.parallelWorkers && execution.parallelWorkers > 1
                                ? `Distributed Grid (${execution.parallelWorkers})`
                                : 'Distributed Grid'}
                        </span>
                        <span className="px-2 py-0.5 rounded bg-indigo-500/10 dark:bg-indigo-950/70 text-indigo-700 dark:text-indigo-300 border border-indigo-700/50 font-mono">
                          Tracing: {execution.traceMode || 'ON_FAILURE'}
                        </span>
                        <span className="px-2 py-0.5 rounded bg-rose-500/10 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-800/50 font-mono">
                          Fail Shot: {execution.screenshotOnFailure !== false ? 'ON' : 'OFF'}
                        </span>
                        <span className="px-2 py-0.5 rounded bg-emerald-500/10 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-800/50 font-mono">
                          Step Shots: {execution.screenshotBeforeStep && execution.screenshotAfterStep ? 'Before & After' : execution.screenshotBeforeStep ? 'Before' : execution.screenshotAfterStep ? 'After' : 'NONE'}
                        </span>
                        {execution.fullPageScreenshot && (
                          <span className="px-2 py-0.5 rounded bg-amber-500/10 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border border-amber-800/50 font-mono">
                            Full Page
                          </span>
                        )}
                        <span className={`px-2 py-0.5 rounded border font-mono ${isVideoEffective ? 'bg-purple-500/10 dark:bg-purple-950/60 text-purple-700 dark:text-purple-300 border-purple-800/50' : 'bg-surface-raised text-muted-foreground border-border'}`}>
                          Video: {isVideoEffective ? 'ON' : 'OFF'}
                        </span>
                        <span className={`px-2 py-0.5 rounded border font-mono ${isConsoleEffective ? 'bg-cyan-500/10 dark:bg-cyan-950/60 text-cyan-700 dark:text-cyan-300 border-cyan-800/50' : 'bg-surface-raised text-muted-foreground border-border'}`}>
                          Console: {isConsoleEffective ? 'ON' : 'OFF'}
                        </span>
                        {execution.gitCommitSha && (
                          <span className="px-2 py-0.5 rounded bg-brand-950/70 text-brand-700 dark:text-brand-300 border border-brand-700/50 font-mono" title={`Git revision: ${execution.gitCommitSha}`}>
                            Git: {execution.gitCommitSha.substring(0, 7)}
                          </span>
                        )}
                      </div>
                    ) : (
                      <span className="text-muted-foreground italic text-[11px]">
                        Historical suite execution (settings not recorded)
                      </span>
                    )}
                  </div>
                </div>
              );
            })()}

            {/* Test Cases List */}
            {isDataDriven && metrics ? (
              <div className="space-y-3">
                <div className="flex items-center justify-between">
                  <div>
                    <h3 className="text-sm font-bold text-foreground">
                      Configured Test Cases ({testCaseGroups.length})
                    </h3>
                    <p className="text-xs text-muted-foreground mt-0.5">
                      Click a data-driven test case to inspect its individual dataset iterations.
                    </p>
                  </div>
                  {execution?.parallelWorkers && execution.parallelWorkers > 1 && (
                    <span className="text-xs text-purple-700 dark:text-purple-300 bg-purple-500/10 dark:bg-purple-950/60 border border-purple-800/60 px-2.5 py-1 rounded-lg">
                      Parallel Workers: {execution.parallelWorkers}
                    </span>
                  )}
                </div>

                <div className="space-y-2.5">
                  {testCaseGroups.map((group: TestCaseGroupSummary, index: number) => {
                    const groupPercent =
                      group.totalIterations > 0
                        ? Math.min(100, Math.round((group.completedIterations / group.totalIterations) * 100))
                        : 0;

                    return (
                      <div
                        key={group.testCaseId + '-' + index}
                        className={`flex flex-col sm:flex-row sm:items-center justify-between p-4 rounded-xl border gap-3 transition-all ${
                          group.status === 'RUNNING'
                            ? 'bg-brand-950/20 border-brand-500/40 shadow-sm'
                            : group.status === 'FAILED' || group.status === 'ERROR'
                            ? 'bg-rose-500/10 dark:bg-rose-950/10 border-rose-900/30'
                            : 'bg-[var(--surface-card-muted)] border-border hover:border-border'
                        }`}
                      >
                        <div className="flex items-start sm:items-center gap-3 min-w-0 flex-1">
                          <div className="w-7 h-7 rounded-lg bg-surface-raised text-foreground text-xs font-bold flex items-center justify-center shrink-0 mt-0.5 sm:mt-0">
                            {index + 1}
                          </div>

                          <div className="min-w-0 flex-1 space-y-1.5">
                            <div className="flex items-center gap-2 flex-wrap min-w-0">
                              <span className="text-sm font-semibold text-foreground truncate">
                                {group.testCaseName}
                              </span>
                              {renderStatusBadge(group.status)}
                              {group.dataDriven ? (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[11px] font-mono font-medium bg-purple-500/10 dark:bg-purple-950/80 text-purple-700 dark:text-purple-300 border border-purple-800 shrink-0">
                                  <Database className="w-3 h-3 text-purple-400" />
                                  <span>{group.datasetPath || 'Dataset Attached'}</span>
                                </span>
                              ) : (
                                <span className="px-2 py-0.5 rounded text-[11px] font-medium bg-surface-raised text-foreground border border-border shrink-0">
                                  Single Execution
                                </span>
                              )}
                              <span className="text-xs text-muted-foreground font-mono shrink-0">
                                {group.testCaseId}
                              </span>
                            </div>

                            {group.dataDriven ? (
                              <div className="space-y-1">
                                <div className="flex items-center gap-3 text-xs text-foreground flex-wrap">
                                  <span className="font-semibold text-foreground">
                                    {group.completedIterations} / {group.totalIterations} iterations completed ({groupPercent}%)
                                  </span>
                                  <span className="text-muted-foreground">•</span>
                                  <span className="text-muted-foreground flex items-center gap-1.5 flex-wrap">
                                    <span className="text-emerald-700 dark:text-emerald-300 font-medium">{group.passedCount} Passed</span>
                                    <span>·</span>
                                    <span className="text-rose-700 dark:text-rose-300 font-medium">{group.failedCount} Failed</span>
                                    {group.runningCount > 0 && (
                                      <>
                                        <span>·</span>
                                        <span className="text-brand-700 dark:text-brand-300 font-medium">{group.runningCount} Running</span>
                                      </>
                                    )}
                                    <span>·</span>
                                    <span className="text-muted-foreground font-medium">{group.pendingCount} Pending</span>
                                    {group.cancelledCount > 0 && (
                                      <>
                                        <span>·</span>
                                        <span className="text-amber-400 font-medium">{group.cancelledCount} Cancelled</span>
                                      </>
                                    )}
                                  </span>
                                </div>

                                <div className="w-full max-w-md h-1.5 bg-surface-raised rounded-full overflow-hidden flex">
                                  <div
                                    className="bg-emerald-500 transition-all duration-300"
                                    style={{ width: `${group.totalIterations > 0 ? (group.passedCount / group.totalIterations) * 100 : 0}%` }}
                                  />
                                  <div
                                    className="bg-rose-500 transition-all duration-300"
                                    style={{ width: `${group.totalIterations > 0 ? (group.failedCount / group.totalIterations) * 100 : 0}%` }}
                                  />
                                  <div
                                    className="bg-brand-500 transition-all duration-300 animate-pulse"
                                    style={{ width: `${group.totalIterations > 0 ? (group.runningCount / group.totalIterations) * 100 : 0}%` }}
                                  />
                                </div>
                              </div>
                            ) : (
                              group.errorMessage && (
                                <ExpandableErrorMessage
                                  message={group.errorMessage}
                                  contextTitle={`${group.testCaseName} Failure`}
                                  className="mt-1"
                                />
                              )
                            )}
                          </div>
                        </div>

                        <div className="flex items-center justify-end gap-2.5 shrink-0 self-end sm:self-center">
                          {group.durationMs > 0 && (
                            <span className="text-xs text-muted-foreground font-mono whitespace-nowrap mr-1">
                              {(group.durationMs / 1000).toFixed(2)}s
                            </span>
                          )}

                          {group.dataDriven ? (
                            <button
                              type="button"
                              onClick={() => setSelectedGroup(group)}
                              className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold text-purple-700 dark:text-purple-300 bg-purple-500/10 dark:bg-purple-950/60 hover:bg-purple-500/10 dark:bg-purple-900/80 hover:text-foreground rounded-lg border border-purple-800/80 transition-colors shrink-0 shadow-sm"
                            >
                              <ListTree className="w-3.5 h-3.5 text-purple-400" />
                              <span>View Iterations ({group.totalIterations})</span>
                            </button>
                          ) : (
                            group.executionId && (
                              <>
                                {(group.traceArtifact?.status === 'RECORDED' || group.status === 'FAILED' || group.status === 'ERROR') && (
                                  <button
                                    type="button"
                                    onClick={() =>
                                      setViewingTraceTc({
                                        executionId: group.executionId!,
                                        testCaseName: group.testCaseName,
                                        traceArtifact: group.traceArtifact,
                                      })
                                    }
                                    className="flex items-center gap-1.5 px-3 py-1 text-xs font-semibold text-indigo-700 dark:text-indigo-300 bg-indigo-500/10 dark:bg-indigo-950/60 hover:bg-indigo-500/10 dark:bg-indigo-900/70 hover:text-foreground rounded-lg border border-indigo-700/60 transition-colors shrink-0 whitespace-nowrap"
                                    title="View official Playwright trace for this test case"
                                  >
                                    <Eye className="w-3.5 h-3.5 text-indigo-400" />
                                    <span>View Trace</span>
                                  </button>
                                )}
                                <button
                                  type="button"
                                  onClick={() => setInspectedTcExecutionId(group.executionId!)}
                                  className="flex items-center gap-1.5 px-3 py-1 text-xs font-medium text-foreground bg-surface-raised hover:bg-surface-raised hover:text-foreground rounded-lg border border-border transition-colors shrink-0 whitespace-nowrap"
                                  title="View step execution breakdown & structured diagnostics"
                                >
                                  <ExternalLink className="w-3.5 h-3.5" />
                                  <span>Inspect Result</span>
                                </button>
                              </>
                            )
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            ) : (
              <div className="space-y-3">
                <h3 className="text-sm font-bold text-foreground">
                  {execution?.parallelWorkers && execution.parallelWorkers > 1
                    ? `Parallel Test Cases Execution Breakdown (${execution.parallelWorkers} workers)`
                    : 'Sequential Test Cases Run Breakdown'}
                </h3>

                <div className="space-y-2">
                  {execution?.testCaseResults?.map((tcSummary: TestCaseExecutionSummary) => (
                    <div
                      key={tcSummary.order}
                      className={`flex flex-col sm:flex-row sm:items-center justify-between p-3.5 rounded-xl border gap-3 transition-all ${
                        tcSummary.status === 'RUNNING'
                          ? 'bg-brand-950/20 border-brand-500/40 shadow-sm'
                          : tcSummary.status === 'FAILED' || tcSummary.status === 'ERROR'
                          ? 'bg-rose-500/10 dark:bg-rose-950/10 border-rose-900/30'
                          : 'bg-[var(--surface-card-muted)] border-border'
                      }`}
                    >
                      <div className="flex items-start sm:items-center gap-3 min-w-0 flex-1">
                        <div className="w-6 h-6 rounded-md bg-surface-raised text-foreground text-xs font-bold flex items-center justify-center shrink-0 mt-0.5 sm:mt-0">
                          {tcSummary.order}
                        </div>

                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-2 flex-wrap min-w-0">
                            <span className="text-sm font-semibold text-foreground truncate">
                              {tcSummary.testCaseName}
                            </span>
                            {tcSummary.iterationIndex && (
                              <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-purple-500/10 dark:bg-purple-950/80 text-purple-700 dark:text-purple-300 border border-purple-800 shrink-0">
                                Iteration {tcSummary.iterationIndex}{tcSummary.totalIterations ? `/${tcSummary.totalIterations}` : ''}
                              </span>
                            )}
                            <span className="text-xs text-muted-foreground font-mono shrink-0">
                              {tcSummary.testCaseId}
                            </span>
                          </div>

                          {tcSummary.iterationDataSummary && (
                            <div className="mt-1">
                              <button
                                type="button"
                                onClick={() =>
                                  setViewingDataset({
                                    iterationIndex: tcSummary.iterationIndex,
                                    totalIterations: tcSummary.totalIterations,
                                    testCaseName: tcSummary.testCaseName,
                                    datasetSummary: tcSummary.iterationDataSummary,
                                  })
                                }
                                className="inline-flex items-center gap-1.5 px-2 py-0.5 text-[11px] font-semibold text-purple-700 dark:text-purple-300 bg-purple-500/10 dark:bg-purple-950/50 hover:bg-purple-500/10 dark:bg-purple-950/80 rounded border border-purple-800/60 hover:border-purple-600 transition-colors"
                                title="View iteration dataset variables"
                              >
                                <Database className="w-3 h-3 text-purple-400" />
                                <span>View Dataset</span>
                              </button>
                            </div>
                          )}

                          {tcSummary.errorMessage && (
                            <ExpandableErrorMessage
                              message={tcSummary.errorMessage}
                              contextTitle={`${tcSummary.testCaseName} Failure`}
                              className="mt-1"
                            />
                          )}
                        </div>
                      </div>

                      <div className="flex items-center gap-2.5 flex-wrap sm:flex-nowrap shrink-0 self-end sm:self-center">
                        {tcSummary.durationMs > 0 && (
                          <span className="text-xs text-muted-foreground font-mono whitespace-nowrap">
                            {(tcSummary.durationMs / 1000).toFixed(2)}s
                          </span>
                        )}

                        <div className="shrink-0">
                          {renderStatusBadge(tcSummary.status)}
                        </div>

                        {tcSummary.executionId && (
                          <>
                            {(tcSummary.traceArtifact?.status === 'RECORDED' || tcSummary.status === 'FAILED' || tcSummary.status === 'ERROR') && (
                              <button
                                type="button"
                                onClick={() =>
                                  setViewingTraceTc({
                                    executionId: tcSummary.executionId!,
                                    testCaseName: tcSummary.testCaseName,
                                    traceArtifact: tcSummary.traceArtifact,
                                  })
                                }
                                className="flex items-center gap-1.5 px-3 py-1 text-xs font-semibold text-indigo-700 dark:text-indigo-300 bg-indigo-500/10 dark:bg-indigo-950/60 hover:bg-indigo-500/10 dark:bg-indigo-900/70 hover:text-foreground rounded-lg border border-indigo-700/60 transition-colors shrink-0 whitespace-nowrap"
                                title="View official Playwright trace for this test case"
                              >
                                <Eye className="w-3.5 h-3.5 text-indigo-400" />
                                <span>View Trace</span>
                              </button>
                            )}

                            <button
                              type="button"
                              onClick={() => setInspectedTcExecutionId(tcSummary.executionId!)}
                              className="flex items-center gap-1.5 px-3 py-1 text-xs font-medium text-foreground bg-surface-raised hover:bg-surface-raised hover:text-foreground rounded-lg border border-border transition-colors shrink-0 whitespace-nowrap"
                              title="View step execution breakdown & structured diagnostics"
                            >
                              <ExternalLink className="w-3.5 h-3.5" />
                              <span>Inspect Result</span>
                            </button>
                          </>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>

          {/* Modal Footer */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 px-6 py-4 border-t border-border bg-[var(--surface-card-muted)]">
            <div className="flex items-center gap-3 flex-wrap">
              <span className="text-xs text-muted-foreground">
                {isRunning ? 'Execution in progress...' : 'Sequential execution finished'}
              </span>

              {!isRunning && executionId && (
                <div className="flex items-center gap-2">
                  <a
                    href={api.getSuiteHtmlReportUrl(projectId, suiteId, executionId)}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium border border-border transition-colors"
                    title="Download standalone HTML suite execution report"
                  >
                    <Download className="w-3 h-3 text-brand-400" />
                    <span>HTML Report</span>
                  </a>

                  <a
                    href={api.getSuiteJsonReportUrl(projectId, suiteId, executionId)}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium border border-border transition-colors"
                    title="Download structured JSON suite execution report"
                  >
                    <FileCode className="w-3 h-3 text-emerald-400" />
                    <span>JSON Report</span>
                  </a>
                </div>
              )}
            </div>

            <div className="flex items-center gap-2">
              {(isRunning || isCancelPending) && (
                <button
                  type="button"
                  onClick={handleCancelSuite}
                  disabled={isCancelling || isCancelPending}
                  className="flex items-center gap-1.5 px-3 py-2 bg-rose-500/10 dark:bg-rose-950/60 hover:bg-rose-500/10 dark:bg-rose-900/80 text-rose-700 dark:text-rose-300 hover:text-rose-100 border border-rose-800/60 text-sm font-semibold rounded-xl transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                  title="Cancel active suite execution"
                >
                  <StopCircle className="w-4 h-4" />
                  <span>{isCancelPending ? 'Cancelling...' : isCancelling ? 'Cancelling...' : 'Cancel Suite'}</span>
                </button>
              )}
              {onReRun && !isRunning && !isCancelPending && (
                <button
                  type="button"
                  onClick={() => onReRun(execution || undefined)}
                  className="flex items-center gap-1.5 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white text-sm font-semibold rounded-xl transition-colors shadow-lg shadow-brand-500/20"
                >
                  <Play className="w-4 h-4 fill-white" />
                  <span>Re-run Suite</span>
                </button>
              )}
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 text-sm font-medium text-foreground hover:text-foreground hover:bg-surface-raised rounded-xl transition-colors"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      </div>

      {/* Embedded ExecutionResultsModal for inspecting individual test case results */}
      {inspectedTcExecutionId && (
        <ExecutionResultsModal
          isOpen={true}
          projectId={projectId}
          executionId={inspectedTcExecutionId}
          onClose={() => setInspectedTcExecutionId(null)}
        />
      )}

      {/* Embedded Official Playwright Trace Viewer Modal */}
      {viewingTraceTc && (
        <TraceViewerModal
          isOpen={true}
          projectId={projectId}
          executionId={viewingTraceTc.executionId}
          testCaseName={viewingTraceTc.testCaseName}
          traceArtifact={viewingTraceTc.traceArtifact}
          onClose={() => setViewingTraceTc(null)}
        />
      )}

      {/* Embedded Dedicated TestCaseIterationsModal */}
      {selectedGroup && (
        <TestCaseIterationsModal
          isOpen={Boolean(selectedGroup)}
          group={selectedGroup}
          onClose={() => setSelectedGroup(null)}
          onInspectResult={(id) => setInspectedTcExecutionId(id)}
          onViewTrace={(tc) => setViewingTraceTc(tc)}
        />
      )}

      {/* Dataset Variables Viewer Modal */}
      {viewingDataset && (
        <DatasetViewerModal
          isOpen={Boolean(viewingDataset)}
          iterationIndex={viewingDataset.iterationIndex}
          totalIterations={viewingDataset.totalIterations}
          testCaseName={viewingDataset.testCaseName}
          datasetSummary={viewingDataset.datasetSummary}
          onClose={() => setViewingDataset(null)}
        />
      )}
    </>
  );
};

import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  CheckCircle2,
  AlertCircle,
  AlertTriangle,
  Clock,
  RefreshCw,
  Eye,
  History,
  Cpu,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { ExecutionSummary } from '../../types';
import { ExecutionResultsModal } from './ExecutionResultsModal';
import { ExpandableErrorMessage } from '../common/ExpandableErrorMessage';
import { ds, TopCardHighlight } from '../../styles/design-system';
import { formatExecutionTargetLabel } from '../../utils/executionSettings';

interface ExecutionHistorySectionProps {
  projectId: string;
}

export const ExecutionHistorySection: React.FC<ExecutionHistorySectionProps> = ({ projectId }) => {
  const [executions, setExecutions] = useState<ExecutionSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const [selectedExecutionId, setSelectedExecutionId] = useState<string | null>(null);

  const isMountedRef = useRef(true);
  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  const fetchHistory = useCallback(async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const list = await api.listExecutions(projectId);
      if (isMountedRef.current) {
        setExecutions(list);
      }
    } catch (err: unknown) {
      if (isMountedRef.current) {
        setErrorMessage(
          getUserFriendlyError(err, 'Unable to load execution history. Please try again.', 'ExecutionHistorySection.loadHistory'),
        );
      }
    } finally {
      if (isMountedRef.current) {
        setIsLoading(false);
      }
    }
  }, [projectId]);

  useEffect(() => {
    void fetchHistory();
  }, [fetchHistory]);

  const hasActiveExecution = executions.some(
    (e) => e.status === 'RUNNING' || e.status === 'QUEUED' || e.status === 'CANCEL_PENDING'
  );

  // Auto-refresh execution list in background when any execution is RUNNING, QUEUED, or CANCEL_PENDING
  useEffect(() => {
    if (!hasActiveExecution) return;
    let cancelled = false;

    const interval = setInterval(async () => {
      try {
        const list = await api.listExecutions(projectId);
        if (!cancelled) {
          setExecutions(list);
        }
      } catch {
        // Silent catch during background poll
      }
    }, 2000);

    return () => {
      cancelled = true;
      clearInterval(interval);
    };
  }, [hasActiveExecution, projectId]);

  const formatTimestamp = (iso?: string) => {
    if (!iso) return '-';
    try {
      const d = new Date(iso);
      return d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' }) + ' ' + d.toLocaleDateString();
    } catch {
      return iso;
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border/70">
        <div>
          <p className={ds.typography.categoryPreHeader}>Audit & Test Runs</p>
          <div className="flex items-center gap-2 mt-0.5">
            <h2 className="text-xl md:text-2xl font-bold text-foreground tracking-tight">Execution History</h2>
            <span className={ds.badge.tech}>
              {executions.length} runs
            </span>
          </div>
          <p className="text-xs text-muted-foreground mt-0.5">
            Audit logs and per-step verification results for browser runs in this project.
          </p>
        </div>

        <button
          onClick={fetchHistory}
          disabled={isLoading}
          className={ds.button.secondary}
        >
          <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin text-primary' : ''}`} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Error state */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive text-xs flex items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-destructive shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            onClick={fetchHistory}
            className="px-2.5 py-1 bg-destructive/20 hover:bg-destructive/30 text-destructive rounded text-xs font-semibold transition-colors"
          >
            Retry
          </button>
        </div>
      )}

      {/* Loading */}
      {isLoading && executions.length === 0 && (
        <div className="p-12 text-center space-y-3">
          <RefreshCw className="w-7 h-7 text-primary animate-spin mx-auto" />
          <p className="text-xs text-muted-foreground font-mono">Loading execution records...</p>
        </div>
      )}

      {/* Empty State */}
      {!isLoading && executions.length === 0 && !errorMessage && (
        <div className="p-12 text-center rounded-2xl border border-border/80 bg-card/50 backdrop-blur-md shadow-sm relative overflow-hidden">
          <TopCardHighlight />
          <div className="w-12 h-12 rounded-2xl bg-surface border border-border text-muted-foreground flex items-center justify-center mx-auto mb-3">
            <History className="w-6 h-6 text-primary" />
          </div>
          <h3 className="font-semibold text-foreground text-sm">No Executions Recorded Yet</h3>
          <p className="mt-1 text-xs text-muted-foreground max-w-sm mx-auto">
            Run a test case from the Test Cases tab to trigger real-browser Playwright execution and view results here.
          </p>
        </div>
      )}

      {/* Execution Cards List */}
      {!isLoading && executions.length > 0 && (
        <div className="border border-border/80 rounded-2xl overflow-hidden divide-y divide-border/60 bg-card/60 backdrop-blur-md shadow-[0_24px_60px_-30px_var(--shadow-ink)] relative">
          <TopCardHighlight />
          {executions.map((item) => {
            const isPassed = item.status === 'PASSED';
            const isFailed = item.status === 'FAILED';
            const isError = item.status === 'ERROR';
            const isRunning = item.status === 'RUNNING';

            return (
              <div
                key={item.executionId}
                className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4 hover:bg-surface-raised/40 transition-colors"
              >
                <div className="flex items-start sm:items-center gap-3">
                  <div
                    className={`p-2 rounded-xl border shrink-0 ${
                      isPassed
                        ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-400'
                        : isFailed
                        ? 'bg-rose-500/10 border-rose-500/30 text-rose-400'
                        : isError
                        ? 'bg-amber-500/10 border-amber-500/30 text-amber-400'
                        : 'bg-primary/10 border-primary/30 text-primary'
                    }`}
                  >
                    {isPassed && <CheckCircle2 className="w-4 h-4" />}
                    {isFailed && <AlertCircle className="w-4 h-4" />}
                    {isError && <AlertTriangle className="w-4 h-4" />}
                    {isRunning && <RefreshCw className="w-4 h-4 animate-spin" />}
                  </div>

                  <div>
                    <div className="flex items-center gap-2.5 flex-wrap">
                      <h4 className="font-semibold text-foreground text-sm">{item.testCaseName}</h4>
                      <span
                        className={`text-[10px] font-mono font-bold px-2 py-0.5 rounded-full uppercase tracking-wider ${
                          isPassed
                            ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                            : isFailed
                            ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border border-rose-500/30'
                            : isError
                            ? 'bg-amber-500/15 text-amber-800 dark:text-amber-300 border border-amber-500/30'
                            : 'bg-primary/15 text-primary border border-primary/30 animate-pulse'
                        }`}
                      >
                        {item.status}
                      </span>
                      {item.browser && (
                        <span className="text-[10px] font-mono px-2 py-0.5 rounded-full bg-surface-raised text-muted-foreground border border-border/70 capitalize">
                          {item.browser.toLowerCase()}
                        </span>
                      )}
                      {item.claimedByWorker && (
                        <span
                          className="text-[10px] font-mono px-2 py-0.5 rounded-full bg-purple-500/10 text-purple-700 dark:text-purple-300 border border-purple-500/25 flex items-center gap-1"
                          title={`Worker: ${item.claimedByWorker}`}
                        >
                          <Cpu className="w-2.5 h-2.5" />
                          <span>{item.claimedByWorker.split(':')[0]}</span>
                        </span>
                      )}
                    </div>

                    <div className="flex items-center gap-3 text-[11px] text-muted-foreground mt-1 flex-wrap font-mono">
                      <span className="flex items-center gap-1">
                        <Clock className="w-3 h-3 text-muted-foreground/60" />
                        {item.durationMs > 0
                          ? `${(item.durationMs / 1000).toFixed(2)}s`
                          : (item.status === 'RUNNING' || item.status === 'QUEUED' || item.status === 'CANCEL_PENDING')
                            ? 'Running...'
                            : '0.00s'}
                      </span>
                      <span>•</span>
                      <span>
                        {item.totalIterations && item.totalIterations > 1 && (item.dataIterationIndex === undefined || item.dataIterationIndex === null) ? (
                          <>
                            Iterations: <strong className="text-foreground">{item.passedSteps > 0 ? item.passedSteps : (item.status === 'PASSED' ? item.totalIterations : 0)}</strong>/{item.totalIterations} passed
                          </>
                        ) : (
                          <>
                            Steps: <strong className="text-foreground">{item.passedSteps}</strong>/{item.totalSteps} passed
                          </>
                        )}
                      </span>
                      <span>•</span>
                      <span>{formatTimestamp(item.startTime)}</span>
                      <span>•</span>
                      <span className="font-mono text-[10px] px-1.5 py-0.5 rounded bg-surface-raised border border-border text-muted-foreground">
                        {formatExecutionTargetLabel(item)}
                      </span>
                      {item.gitCommitSha && (
                        <>
                          <span>•</span>
                          <span className="font-mono text-[10px] text-cyan bg-cyan/10 px-1.5 py-0.5 rounded border border-cyan/20" title={`Git commit: ${item.gitCommitSha}`}>
                            rev: {item.gitCommitSha.substring(0, 7)}
                          </span>
                        </>
                      )}
                    </div>

                    {item.errorMessage && (
                      <div className="mt-1">
                        <ExpandableErrorMessage
                          message={item.errorMessage}
                          contextTitle={`${item.testCaseName || item.testCaseId} Execution Failure`}
                        />
                      </div>
                    )}
                  </div>
                </div>

                <div className="flex items-center gap-2 self-end sm:self-auto shrink-0">
                  <button
                    onClick={() => setSelectedExecutionId(item.executionId)}
                    className={ds.button.secondary}
                  >
                    <Eye className="w-3.5 h-3.5" />
                    <span>View Report</span>
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Execution Details Modal */}
      <ExecutionResultsModal
        isOpen={!!selectedExecutionId}
        projectId={projectId}
        executionId={selectedExecutionId}
        onClose={() => {
          setSelectedExecutionId(null);
          fetchHistory();
        }}
        onReRun={fetchHistory}
      />
    </div>
  );
};

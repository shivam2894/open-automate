import React, { useState, useEffect } from 'react';
import {
  CheckCircle2,
  AlertCircle,
  AlertTriangle,
  Clock,
  RefreshCw,
  Eye,
  History,
} from 'lucide-react';
import { api } from '../../api/client';
import { ExecutionSummary } from '../../types';
import { ExecutionResultsModal } from './ExecutionResultsModal';
import { ExpandableErrorMessage } from '../common/ExpandableErrorMessage';

interface ExecutionHistorySectionProps {
  projectId: string;
}

export const ExecutionHistorySection: React.FC<ExecutionHistorySectionProps> = ({ projectId }) => {
  const [executions, setExecutions] = useState<ExecutionSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const [selectedExecutionId, setSelectedExecutionId] = useState<string | null>(null);

  const fetchHistory = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const list = await api.listExecutions(projectId);
      setExecutions(list);
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to load execution history');
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchHistory();
  }, [projectId]);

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
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-slate-700/80">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-xl font-bold text-white tracking-tight">Execution History</h2>
            <span className="text-xs font-semibold px-2 py-0.5 rounded-full bg-slate-800 text-slate-300 border border-slate-700">
              {executions.length} runs
            </span>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">
            Audit logs and per-step verification results for browser runs in this project.
          </p>
        </div>

        <button
          onClick={fetchHistory}
          disabled={isLoading}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-semibold transition-colors border border-slate-700 disabled:opacity-50"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin text-brand-400' : ''}`} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Error state */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-red-950/40 border border-red-800/50 text-red-200 text-xs flex items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            onClick={fetchHistory}
            className="px-2.5 py-1 bg-red-900/60 hover:bg-red-800/80 text-white rounded text-xs font-semibold transition-colors"
          >
            Retry
          </button>
        </div>
      )}

      {/* Loading */}
      {isLoading && executions.length === 0 && (
        <div className="p-12 text-center space-y-3">
          <RefreshCw className="w-7 h-7 text-brand-400 animate-spin mx-auto" />
          <p className="text-xs text-slate-400">Loading execution records...</p>
        </div>
      )}

      {/* Empty State */}
      {!isLoading && executions.length === 0 && !errorMessage && (
        <div className="p-12 text-center rounded-2xl border border-dashed border-slate-700/80 bg-slate-800/30">
          <div className="w-12 h-12 rounded-2xl bg-slate-800 text-slate-400 flex items-center justify-center mx-auto mb-3">
            <History className="w-6 h-6" />
          </div>
          <h3 className="font-semibold text-white text-sm">No Executions Recorded Yet</h3>
          <p className="mt-1 text-xs text-slate-400 max-w-sm mx-auto">
            Run a test case from the Test Cases tab to trigger real-browser Playwright execution and view results here.
          </p>
        </div>
      )}

      {/* Execution Cards List */}
      {!isLoading && executions.length > 0 && (
        <div className="border border-slate-800 rounded-2xl overflow-hidden divide-y divide-slate-800 bg-slate-900/60 shadow-sm">
          {executions.map((item) => {
            const isPassed = item.status === 'PASSED';
            const isFailed = item.status === 'FAILED';
            const isError = item.status === 'ERROR';
            const isRunning = item.status === 'RUNNING';

            return (
              <div
                key={item.executionId}
                className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4 hover:bg-slate-850/60 transition-colors"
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
                        : 'bg-blue-500/10 border-blue-500/30 text-blue-400'
                    }`}
                  >
                    {isPassed && <CheckCircle2 className="w-4 h-4" />}
                    {isFailed && <AlertCircle className="w-4 h-4" />}
                    {isError && <AlertTriangle className="w-4 h-4" />}
                    {isRunning && <RefreshCw className="w-4 h-4 animate-spin" />}
                  </div>

                  <div>
                    <div className="flex items-center gap-2.5 flex-wrap">
                      <h4 className="font-semibold text-white text-sm">{item.testCaseName}</h4>
                      <span
                        className={`text-[10px] font-bold px-2 py-0.5 rounded-full uppercase tracking-wider ${
                          isPassed
                            ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
                            : isFailed
                            ? 'bg-rose-500/20 text-rose-300 border border-rose-500/30'
                            : isError
                            ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30'
                            : 'bg-blue-500/20 text-blue-300 border border-blue-500/30 animate-pulse'
                        }`}
                      >
                        {item.status}
                      </span>
                    </div>

                    <div className="flex items-center gap-3 text-[11px] text-slate-400 mt-1 flex-wrap">
                      <span className="flex items-center gap-1 font-mono">
                        <Clock className="w-3 h-3 text-slate-500" />
                        {item.durationMs > 0 ? `${(item.durationMs / 1000).toFixed(2)}s` : 'Running...'}
                      </span>
                      <span>•</span>
                      <span>
                        Steps: <strong className="text-slate-300">{item.passedSteps}</strong>/{item.totalSteps} passed
                      </span>
                      <span>•</span>
                      <span>{formatTimestamp(item.startTime)}</span>
                      {item.gitCommitSha && (
                        <>
                          <span>•</span>
                          <span className="font-mono text-[10px] text-brand-300 bg-brand-950/60 px-1.5 py-0.5 rounded border border-brand-800/50" title={`Git commit: ${item.gitCommitSha}`}>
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
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 text-xs font-semibold transition-colors border border-slate-700"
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
        onClose={() => setSelectedExecutionId(null)}
      />
    </div>
  );
};

import React, { useState, useMemo } from 'react';
import {
  X,
  CheckCircle2,
  AlertCircle,
  Clock,
  RefreshCw,
  MinusCircle,
  ExternalLink,
  StopCircle,
  Database,
  Search,
  Eye,
  ChevronLeft,
  ChevronRight,
  Filter,
  Code2,
} from 'lucide-react';
import { TestCaseGroupSummary, TestCaseExecutionSummary, TraceArtifact } from '../../types';

interface TestCaseIterationsModalProps {
  isOpen: boolean;
  group: TestCaseGroupSummary | null;
  onClose: () => void;
  onInspectResult: (executionId: string) => void;
  onViewTrace: (tc: { executionId: string; testCaseName: string; traceArtifact?: TraceArtifact | null }) => void;
}

type StatusFilter = 'ALL' | 'PASSED' | 'FAILED' | 'RUNNING' | 'PENDING' | 'CANCELLED';

export const TestCaseIterationsModal: React.FC<TestCaseIterationsModalProps> = ({
  isOpen,
  group,
  onClose,
  onInspectResult,
  onViewTrace,
}) => {
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ALL');
  const [searchTerm, setSearchTerm] = useState('');
  const [currentPage, setCurrentPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [viewingDataSummary, setViewingDataSummary] = useState<{
    iterNum: number;
    summary: string;
  } | null>(null);

  if (!isOpen || !group) return null;

  const total = group.totalIterations || 0;
  const completed = group.completedIterations || 0;
  const passed = group.passedCount || 0;
  const failed = group.failedCount || 0;
  const running = group.runningCount || 0;
  const pending = group.pendingCount || 0;
  const percentComplete = total > 0 ? Math.min(100, Math.round((completed / total) * 100)) : 0;

  const renderStatusBadge = (status?: string) => {
    switch (status) {
      case 'PASSED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-950/80 text-emerald-300 border border-emerald-800">
            <CheckCircle2 className="w-3.5 h-3.5" />
            PASSED
          </span>
        );
      case 'FAILED':
      case 'ERROR':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-rose-950/80 text-rose-300 border border-rose-800">
            <AlertCircle className="w-3.5 h-3.5" />
            FAILED
          </span>
        );
      case 'RUNNING':
      case 'CANCEL_PENDING':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-brand-950/80 text-brand-300 border border-brand-800 animate-pulse">
            <RefreshCw className="w-3.5 h-3.5 animate-spin" />
            RUNNING
          </span>
        );
      case 'CANCELLED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-slate-800 text-slate-300 border border-slate-700">
            <StopCircle className="w-3.5 h-3.5 text-slate-400" />
            CANCELLED
          </span>
        );
      case 'NOT_RUN':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-slate-800 text-slate-400 border border-slate-700">
            <MinusCircle className="w-3.5 h-3.5" />
            NOT RUN
          </span>
        );
      case 'QUEUED':
      default:
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-slate-800 text-slate-400 border border-slate-700">
            <Clock className="w-3.5 h-3.5" />
            QUEUED
          </span>
        );
    }
  };

  // Filter iterations
  const filteredIterations = useMemo(() => {
    return group.iterations.filter((iter) => {
      // Status filter
      if (statusFilter !== 'ALL') {
        const s = iter.status || 'QUEUED';
        if (statusFilter === 'PASSED' && s !== 'PASSED') return false;
        if (statusFilter === 'FAILED' && s !== 'FAILED' && s !== 'ERROR') return false;
        if (statusFilter === 'RUNNING' && s !== 'RUNNING' && s !== 'CANCEL_PENDING') return false;
        if (statusFilter === 'PENDING' && s !== 'QUEUED' && s !== 'NOT_RUN') return false;
        if (statusFilter === 'CANCELLED' && s !== 'CANCELLED') return false;
      }

      // Search term
      if (searchTerm.trim()) {
        const query = searchTerm.trim().toLowerCase();
        const iterIdxStr = String(iter.iterationIndex || iter.order || '');
        const dataSummary = (iter.iterationDataSummary || '').toLowerCase();
        const errorMsg = (iter.errorMessage || '').toLowerCase();

        return iterIdxStr.includes(query) || dataSummary.includes(query) || errorMsg.includes(query);
      }

      return true;
    });
  }, [group.iterations, statusFilter, searchTerm]);

  // Pagination
  const totalFiltered = filteredIterations.length;
  const totalPages = Math.max(1, Math.ceil(totalFiltered / pageSize));
  const effectivePage = Math.min(currentPage, totalPages);
  const startIndex = (effectivePage - 1) * pageSize;
  const paginatedIterations = filteredIterations.slice(startIndex, startIndex + pageSize);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Dataset Iterations for ${group.testCaseName}`}
      className="fixed inset-0 z-[60] flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-md overflow-y-auto"
    >
      <div className="relative w-full max-w-5xl bg-slate-900 border border-slate-800 rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[90vh]">
        {/* Modal Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800 bg-slate-900/80">
          <div className="flex items-center gap-3 min-w-0">
            <div className="p-2.5 bg-purple-500/10 text-purple-400 rounded-xl border border-purple-500/20 shrink-0">
              <Database className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2.5 flex-wrap">
                <h2 className="text-lg font-bold text-white truncate">{group.testCaseName}</h2>
                {renderStatusBadge(group.status)}
                {group.datasetPath && (
                  <span className="px-2 py-0.5 rounded text-[11px] font-mono bg-purple-950/80 text-purple-300 border border-purple-800/80 truncate">
                    Dataset: {group.datasetPath}
                  </span>
                )}
              </div>
              <div className="text-xs text-slate-400 mt-0.5 flex items-center gap-2">
                <span>Test Case ID: <span className="font-mono text-slate-300">{group.testCaseId}</span></span>
                <span>•</span>
                <span>{completed} of {total} iterations completed ({percentComplete}%)</span>
              </div>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            className="p-1.5 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-lg transition-colors shrink-0"
            title="Close iteration view"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Modal Subheader Metrics & Progress Bar */}
        <div className="px-6 py-3.5 bg-slate-950/60 border-b border-slate-800 space-y-3">
          <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5">
            <div className="p-2.5 bg-slate-900/80 border border-slate-800 rounded-lg text-center">
              <span className="text-[10px] font-semibold text-slate-400 uppercase tracking-wider">Total</span>
              <div className="text-base font-bold text-white mt-0.5">{total}</div>
            </div>
            <div className="p-2.5 bg-emerald-950/30 border border-emerald-900/50 rounded-lg text-center">
              <span className="text-[10px] font-semibold text-emerald-400 uppercase tracking-wider">Passed</span>
              <div className="text-base font-bold text-emerald-300 mt-0.5">{passed}</div>
            </div>
            <div className="p-2.5 bg-rose-950/30 border border-rose-900/50 rounded-lg text-center">
              <span className="text-[10px] font-semibold text-rose-400 uppercase tracking-wider">Failed</span>
              <div className="text-base font-bold text-rose-300 mt-0.5">{failed}</div>
            </div>
            <div className="p-2.5 bg-indigo-950/30 border border-indigo-900/50 rounded-lg text-center">
              <span className="text-[10px] font-semibold text-indigo-400 uppercase tracking-wider">Running</span>
              <div className="text-base font-bold text-indigo-300 mt-0.5">{running}</div>
            </div>
            <div className="p-2.5 bg-slate-900/80 border border-slate-800 rounded-lg text-center">
              <span className="text-[10px] font-semibold text-slate-400 uppercase tracking-wider">Pending</span>
              <div className="text-base font-bold text-slate-400 mt-0.5">{pending}</div>
            </div>
          </div>

          <div className="space-y-1">
            <div className="flex items-center justify-between text-xs text-slate-400">
              <span>{completed} / {total} iterations completed</span>
              <span className="font-semibold text-slate-200">{percentComplete}%</span>
            </div>
            <div className="w-full h-2 bg-slate-800 rounded-full overflow-hidden flex">
              <div
                className="bg-emerald-500 transition-all duration-300"
                style={{ width: `${total > 0 ? (passed / total) * 100 : 0}%` }}
              />
              <div
                className="bg-rose-500 transition-all duration-300"
                style={{ width: `${total > 0 ? (failed / total) * 100 : 0}%` }}
              />
              <div
                className="bg-indigo-500 transition-all duration-300 animate-pulse"
                style={{ width: `${total > 0 ? (running / total) * 100 : 0}%` }}
              />
            </div>
          </div>
        </div>

        {/* Toolbar: Search, Filters, Page Size */}
        <div className="px-6 py-3 border-b border-slate-800 bg-slate-900/40 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 flex-wrap">
            <div className="flex items-center gap-1 bg-slate-950/80 border border-slate-800 rounded-lg p-0.5">
              <button
                type="button"
                onClick={() => { setStatusFilter('ALL'); setCurrentPage(1); }}
                className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                  statusFilter === 'ALL'
                    ? 'bg-slate-800 text-white shadow-sm'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                All ({total})
              </button>
              <button
                type="button"
                onClick={() => { setStatusFilter('PASSED'); setCurrentPage(1); }}
                className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                  statusFilter === 'PASSED'
                    ? 'bg-emerald-950 text-emerald-300 border border-emerald-800/80 shadow-sm'
                    : 'text-slate-400 hover:text-emerald-300'
                }`}
              >
                Passed ({passed})
              </button>
              <button
                type="button"
                onClick={() => { setStatusFilter('FAILED'); setCurrentPage(1); }}
                className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                  statusFilter === 'FAILED'
                    ? 'bg-rose-950 text-rose-300 border border-rose-800/80 shadow-sm'
                    : 'text-slate-400 hover:text-rose-300'
                }`}
              >
                Failed ({failed})
              </button>
              <button
                type="button"
                onClick={() => { setStatusFilter('RUNNING'); setCurrentPage(1); }}
                className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                  statusFilter === 'RUNNING'
                    ? 'bg-brand-950 text-brand-300 border border-brand-800/80 shadow-sm'
                    : 'text-slate-400 hover:text-brand-300'
                }`}
              >
                Running ({running})
              </button>
              <button
                type="button"
                onClick={() => { setStatusFilter('PENDING'); setCurrentPage(1); }}
                className={`px-2.5 py-1 text-xs font-semibold rounded-md transition-colors ${
                  statusFilter === 'PENDING'
                    ? 'bg-slate-800 text-slate-200 border border-slate-700 shadow-sm'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                Pending ({pending})
              </button>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-slate-500 absolute left-2.5 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={searchTerm}
                onChange={(e) => { setSearchTerm(e.target.value); setCurrentPage(1); }}
                placeholder="Search iterations..."
                className="pl-8 pr-3 py-1 bg-slate-950/80 border border-slate-800 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-brand-500 w-44 sm:w-56"
              />
            </div>

            <select
              value={pageSize}
              onChange={(e) => { setPageSize(Number(e.target.value)); setCurrentPage(1); }}
              className="px-2 py-1 bg-slate-950/80 border border-slate-800 rounded-lg text-xs text-slate-300 focus:outline-none focus:border-brand-500"
              title="Rows per page"
            >
              <option value={10}>10 / page</option>
              <option value={20}>20 / page</option>
              <option value={50}>50 / page</option>
              <option value={100}>100 / page</option>
            </select>
          </div>
        </div>

        {/* Iterations Table Content */}
        <div className="flex-1 overflow-y-auto p-6">
          {totalFiltered === 0 ? (
            <div className="flex flex-col items-center justify-center p-12 text-slate-400">
              <Filter className="w-8 h-8 text-slate-600 mb-2" />
              <span className="text-sm font-medium">No iterations match the selected filter.</span>
              <span className="text-xs text-slate-500 mt-1">Try resetting the status filter or search query.</span>
            </div>
          ) : (
            <div className="border border-slate-800 rounded-xl overflow-hidden shadow-sm">
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs min-w-[640px]">
                  <thead className="bg-slate-950/90 text-slate-400 border-b border-slate-800">
                    <tr>
                      <th className="py-2.5 px-3.5 font-semibold w-24">Iteration</th>
                      <th className="py-2.5 px-3.5 font-semibold w-28">Status</th>
                      <th className="py-2.5 px-3.5 font-semibold">Input Data (Masked)</th>
                      <th className="py-2.5 px-3.5 font-semibold w-24 text-right">Duration</th>
                      <th className="py-2.5 px-3.5 font-semibold w-52 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60 bg-slate-900/60">
                    {paginatedIterations.map((iter: TestCaseExecutionSummary) => {
                      const iterNum = iter.iterationIndex || iter.order;
                      const hasData = Boolean(iter.iterationDataSummary && iter.iterationDataSummary.trim().length > 0);
                      const isDataLong = Boolean(hasData && iter.iterationDataSummary!.length > 36);

                      return (
                        <tr
                          key={iter.order}
                          className={`hover:bg-slate-850/50 transition-colors ${
                            iter.status === 'RUNNING'
                              ? 'bg-brand-950/15'
                              : iter.status === 'FAILED' || iter.status === 'ERROR'
                              ? 'bg-rose-950/10'
                              : ''
                          }`}
                        >
                          <td className="py-2.5 px-3.5 font-mono font-semibold text-slate-200">
                            #{iterNum}
                          </td>
                          <td className="py-2.5 px-3.5">
                            {renderStatusBadge(iter.status)}
                          </td>
                          <td className="py-2.5 px-3.5">
                            {hasData ? (
                              <div className="flex items-center gap-2 max-w-md">
                                <span
                                  className="font-mono text-[11px] text-purple-300 bg-purple-950/40 px-2 py-0.5 rounded border border-purple-800/40 truncate max-w-[280px]"
                                  title={iter.iterationDataSummary || undefined}
                                >
                                  {iter.iterationDataSummary}
                                </span>
                                {isDataLong && (
                                  <button
                                    type="button"
                                    onClick={() =>
                                      setViewingDataSummary({
                                        iterNum,
                                        summary: iter.iterationDataSummary!,
                                      })
                                    }
                                    className="text-[11px] font-medium text-purple-400 hover:text-purple-200 underline underline-offset-2 shrink-0"
                                    title="View complete input variables in dialog"
                                  >
                                    View Data
                                  </button>
                                )}
                              </div>
                            ) : (
                              <span className="text-slate-500 italic">No variables</span>
                            )}
                          </td>
                          <td className="py-2.5 px-3.5 font-mono text-slate-400 text-right whitespace-nowrap">
                            {iter.durationMs > 0 ? `${(iter.durationMs / 1000).toFixed(2)}s` : '—'}
                          </td>
                          <td className="py-2.5 px-3.5 text-right whitespace-nowrap">
                            <div className="flex items-center justify-end gap-1.5">
                              {iter.executionId ? (
                                <>
                                  {(iter.traceArtifact?.status === 'RECORDED' ||
                                    iter.status === 'FAILED' ||
                                    iter.status === 'ERROR') && (
                                    <button
                                      type="button"
                                      onClick={() =>
                                        onViewTrace({
                                          executionId: iter.executionId!,
                                          testCaseName: iter.testCaseName || `Iteration #${iterNum}`,
                                          traceArtifact: iter.traceArtifact,
                                        })
                                      }
                                      className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-semibold text-indigo-300 bg-indigo-950/60 hover:bg-indigo-900/80 rounded border border-indigo-700/60 transition-colors shrink-0"
                                      title="View Playwright trace"
                                    >
                                      <Eye className="w-3.5 h-3.5 text-indigo-400" />
                                      <span>Trace</span>
                                    </button>
                                  )}

                                  <button
                                    type="button"
                                    onClick={() => onInspectResult(iter.executionId!)}
                                    className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-medium text-slate-200 bg-slate-800 hover:bg-slate-700 rounded border border-slate-700 transition-colors shrink-0"
                                    title="Inspect step results"
                                  >
                                    <ExternalLink className="w-3.5 h-3.5 text-slate-400" />
                                    <span>Inspect</span>
                                  </button>
                                </>
                              ) : (
                                <span className="text-[11px] text-slate-500 italic">
                                  {iter.status === 'RUNNING' ? 'Executing...' : 'Queued'}
                                </span>
                              )}
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </div>

        {/* Modal Footer with Pagination */}
        <div className="px-6 py-3.5 border-t border-slate-800 bg-slate-900/80 flex items-center justify-between gap-3 flex-wrap">
          <div className="text-xs text-slate-400">
            Showing <span className="font-semibold text-slate-200">{totalFiltered > 0 ? startIndex + 1 : 0}</span> to{' '}
            <span className="font-semibold text-slate-200">
              {Math.min(startIndex + pageSize, totalFiltered)}
            </span>{' '}
            of <span className="font-semibold text-slate-200">{totalFiltered}</span> iterations
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setCurrentPage((p) => Math.max(1, p - 1))}
              disabled={effectivePage <= 1}
              className="flex items-center gap-1 px-2.5 py-1.5 text-xs text-slate-300 hover:text-white bg-slate-800 hover:bg-slate-700 rounded-lg border border-slate-700 transition-colors disabled:opacity-40 disabled:cursor-not-allowed"
            >
              <ChevronLeft className="w-3.5 h-3.5" />
              <span>Previous</span>
            </button>

            <span className="text-xs text-slate-400 px-1">
              Page {effectivePage} of {totalPages}
            </span>

            <button
              type="button"
              onClick={() => setCurrentPage((p) => Math.min(totalPages, p + 1))}
              disabled={effectivePage >= totalPages}
              className="flex items-center gap-1 px-2.5 py-1.5 text-xs text-slate-300 hover:text-white bg-slate-800 hover:bg-slate-700 rounded-lg border border-slate-700 transition-colors disabled:opacity-40 disabled:cursor-not-allowed"
            >
              <span>Next</span>
              <ChevronRight className="w-3.5 h-3.5" />
            </button>

            <button
              type="button"
              onClick={onClose}
              className="ml-3 px-4 py-1.5 text-xs font-semibold text-slate-300 hover:text-white hover:bg-slate-800 rounded-lg transition-colors border border-slate-700"
            >
              Done
            </button>
          </div>
        </div>
      </div>

      {/* Raw Input Data Inspection Modal */}
      {viewingDataSummary && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={`Input Data for Iteration #${viewingDataSummary.iterNum}`}
          className="fixed inset-0 z-[80] flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-in fade-in duration-150"
        >
          <div className="relative w-full max-w-lg bg-slate-900 border border-slate-700 rounded-2xl shadow-2xl overflow-hidden flex flex-col">
            <div className="flex items-center justify-between px-5 py-3.5 border-b border-slate-800 bg-slate-950/80">
              <div className="flex items-center gap-2.5">
                <div className="p-1.5 bg-purple-500/10 text-purple-400 rounded-lg border border-purple-500/20">
                  <Code2 className="w-4 h-4" />
                </div>
                <div>
                  <h3 className="text-sm font-bold text-white">
                    Iteration #{viewingDataSummary.iterNum} — Input Data
                  </h3>
                  <span className="text-[11px] text-slate-400">
                    Masked dataset variables applied to this execution
                  </span>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setViewingDataSummary(null)}
                className="p-1.5 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-lg transition-colors"
                title="Close dialog"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-5 max-h-[60vh] overflow-y-auto">
              <pre className="font-mono text-xs text-purple-300 bg-slate-950 p-4 rounded-xl border border-slate-800/80 whitespace-pre-wrap break-words leading-relaxed select-text">
                {viewingDataSummary.summary}
              </pre>
            </div>

            <div className="flex justify-end px-5 py-3 border-t border-slate-800 bg-slate-950/50">
              <button
                type="button"
                onClick={() => setViewingDataSummary(null)}
                className="px-4 py-1.5 text-xs font-semibold text-slate-200 bg-slate-800 hover:bg-slate-700 rounded-lg border border-slate-700 transition-colors"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

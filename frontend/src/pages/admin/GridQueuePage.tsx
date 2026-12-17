import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { isAbortError, withAbortSignal } from '../../utils/abort';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  Layers,
  RefreshCw,
  AlertCircle,
  CheckCircle2,
  AlertTriangle,
  Clock,
  Globe,
  Search,
  X,
  RotateCcw,
  Server,
  Info,
} from 'lucide-react';
import { fetchGridQueue, cancelQueuedExecution } from '../../api/gridAdmin';
import { GridQueueItem } from '../../types/grid';

interface InfoTooltipProps {
  title?: string;
  description: string;
  align?: 'left' | 'right' | 'center';
  position?: 'top' | 'bottom';
}

export const InfoTooltip: React.FC<InfoTooltipProps> = ({
  title,
  description,
  align = 'center',
  position = 'top',
}) => {
  const alignClasses = {
    left: 'left-0',
    right: 'right-0',
    center: 'left-1/2 -translate-x-1/2',
  }[align];

  const posClasses =
    position === 'bottom'
      ? 'top-full mt-2'
      : 'bottom-full mb-2';

  return (
    <div className="relative group inline-flex items-center select-none ml-1.5">
      <span
        tabIndex={0}
        role="button"
        aria-label={title || 'Information'}
        className="cursor-help text-muted-foreground group-hover:text-purple-700 dark:text-purple-300 transition-colors p-0.5 rounded hover:bg-surface-raised/80 focus:outline-none focus:ring-1 focus:ring-purple-500/40 inline-flex items-center"
      >
        <Info className="w-3.5 h-3.5" />
      </span>

      <div
        role="tooltip"
        className={`absolute ${posClasses} hidden group-hover:block group-focus-within:block z-50 w-72 p-3 rounded-xl bg-surface/60 border border-border text-xs text-foreground/85 shadow-2xl backdrop-blur-md pointer-events-none transition-all duration-150 ${alignClasses}`}
      >
        {title && (
          <div className="font-semibold text-foreground mb-1.5 flex items-center gap-1.5 text-xs border-b border-border/70 pb-1">
            <span className="w-1.5 h-1.5 rounded-full bg-purple-400" />
            <span>{title}</span>
          </div>
        )}
        <p className="leading-relaxed text-[11px] text-foreground/85 font-normal">{description}</p>
      </div>
    </div>
  );
};

export const GridQueuePage: React.FC = () => {
  const [queueItems, setQueueItems] = useState<GridQueueItem[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  const [autoRefresh, setAutoRefresh] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | string>('ALL');

  const [itemToCancel, setItemToCancel] = useState<GridQueueItem | null>(null);
  const [cancellingId, setCancellingId] = useState<string | null>(null);

  const queueAbortRef = useRef<AbortController | null>(null);

  const loadQueue = useCallback(
    async (isBackground = false) => {
      queueAbortRef.current?.abort();
      const controller = new AbortController();
      queueAbortRef.current = controller;
      if (!isBackground) setIsLoading(true);
      else setIsRefreshing(true);
      setErrorMessage(null);
      try {
        const data = await withAbortSignal(controller.signal, () => fetchGridQueue());
        if (controller.signal.aborted) return;
        setQueueItems(data);
      } catch (err: unknown) {
        if (controller.signal.aborted || isAbortError(err)) return;
        setErrorMessage(getUserFriendlyError(err, 'Unable to load dispatch queue. Please try again.', 'GridQueuePage.fetchQueue'));
      } finally {
        if (!controller.signal.aborted) {
          setIsLoading(false);
          setIsRefreshing(false);
        }
      }
    },
    []
  );

  useEffect(() => {
    loadQueue(false);
    return () => {
      queueAbortRef.current?.abort();
    };
  }, [loadQueue]);

  useEffect(() => {
    if (!autoRefresh) return;
    const interval = setInterval(() => {
      loadQueue(true);
    }, 5000);
    return () => clearInterval(interval);
  }, [autoRefresh, loadQueue]);

  // Derived metrics
  const queuedCount = useMemo(
    () => queueItems.filter((q) => q.status === 'QUEUED').length,
    [queueItems]
  );

  const inFlightCount = useMemo(
    () => queueItems.filter((q) => q.status === 'CLAIMED' || q.status === 'ASSIGNED').length,
    [queueItems]
  );

  const retryPendingCount = useMemo(
    () => queueItems.filter((q) => q.status === 'RETRY_PENDING').length,
    [queueItems]
  );

  const filteredItems = useMemo(() => {
    return queueItems.filter((item) => {
      if (statusFilter !== 'ALL' && item.status !== statusFilter) return false;
      if (!searchQuery.trim()) return true;
      const q = searchQuery.toLowerCase();
      return (
        item.queueId.toLowerCase().includes(q) ||
        item.executionId.toLowerCase().includes(q) ||
        item.projectId.toLowerCase().includes(q) ||
        item.requiredBrowserEngine.toLowerCase().includes(q) ||
        (item.assignedWorkerId && item.assignedWorkerId.toLowerCase().includes(q))
      );
    });
  }, [queueItems, statusFilter, searchQuery]);

  const handleCancelConfirm = async () => {
    if (!itemToCancel) return;
    const execId = itemToCancel.executionId;
    setCancellingId(execId);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await cancelQueuedExecution(execId);
      setSuccessMessage(`Execution ${execId} was cancelled and dequeued.`);
      setQueueItems((prev) => prev.filter((q) => q.executionId !== execId));
      setItemToCancel(null);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to cancel queued execution. Please try again.', 'GridQueuePage.cancelQueued'));
    } finally {
      setCancellingId(null);
    }
  };

  const formatDuration = (durationMs?: number) => {
    if (!durationMs || durationMs <= 0) return '0s';
    const seconds = Math.floor(durationMs / 1000);
    if (seconds < 60) return `${seconds}s`;
    const minutes = Math.floor(seconds / 60);
    const remSec = seconds % 60;
    return `${minutes}m ${remSec}s`;
  };

  const renderStatusBadge = (status: string) => {
    switch (status) {
      case 'QUEUED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-sky-500/10 text-sky-400 border border-sky-500/30">
            <span className="w-1.5 h-1.5 rounded-full bg-sky-400 animate-pulse" />
            QUEUED
          </span>
        );
      case 'CLAIMED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-500/10 text-amber-400 border border-amber-500/30">
            <span className="w-1.5 h-1.5 rounded-full bg-amber-400 animate-pulse" />
            CLAIMED
          </span>
        );
      case 'ASSIGNED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-purple-500/10 text-purple-400 border border-purple-500/30">
            ASSIGNED
          </span>
        );
      case 'RETRY_PENDING':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-orange-500/10 text-orange-400 border border-orange-500/30">
            <RotateCcw className="w-3 h-3 text-orange-400" />
            RETRY_PENDING
          </span>
        );
      case 'CANCELLED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-surface-raised text-muted-foreground border border-border">
            CANCELLED
          </span>
        );
      default:
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-surface-raised text-muted-foreground border border-border">
            {status}
          </span>
        );
    }
  };

  const renderEngineBadge = (engine?: string) => {
    if (!engine) return null;
    const norm = engine.toUpperCase();
    let colorClass = 'bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/30';
    if (norm === 'FIREFOX') colorClass = 'bg-orange-500/15 text-orange-700 dark:text-orange-300 border-orange-500/30';
    if (norm === 'WEBKIT') colorClass = 'bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border-indigo-500/30';

    return (
      <span
        className={`inline-flex items-center gap-1 px-2 py-0.5 rounded text-[11px] font-mono font-medium border ${colorClass}`}
      >
        <Globe className="w-3 h-3" />
        {norm}
      </span>
    );
  };

  return (
    <div className="space-y-6 animate-fadeIn pb-12">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-border">
        <div>
          <h1 className="text-2xl font-bold text-foreground tracking-tight flex items-center gap-2.5">
            <Layers className="w-7 h-7 text-purple-400" />
            <span>Distributed Execution Dispatch Queue</span>
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Decentralized task distribution backed by PostgreSQL SELECT FOR UPDATE SKIP LOCKED.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <label className="flex items-center gap-2 text-xs text-foreground/85 cursor-pointer select-none">
            <input
              type="checkbox"
              checked={autoRefresh}
              onChange={(e) => setAutoRefresh(e.target.checked)}
              className="rounded bg-surface-raised border-border text-purple-500 focus:ring-purple-500/20"
            />
            <span className="flex items-center gap-1">
              Auto-refresh (5s)
              {autoRefresh && <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />}
            </span>
          </label>

          <button
            type="button"
            onClick={() => loadQueue(false)}
            disabled={isLoading || isRefreshing}
            className="flex items-center gap-2 px-3 py-1.5 rounded-lg text-xs font-semibold bg-surface-raised hover:bg-surface-raised text-foreground border border-border transition-colors disabled:opacity-50"
            title="Refresh queue"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isRefreshing ? 'animate-spin text-purple-400' : ''}`} />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {/* Notifications */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-700 dark:text-rose-300 text-sm flex items-start gap-3">
          <AlertCircle className="w-5 h-5 shrink-0 mt-0.5" />
          <div className="flex-1">
            <span className="font-semibold">Error:</span> {errorMessage}
          </div>
          <button onClick={() => setErrorMessage(null)} className="text-rose-400 hover:text-foreground">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-emerald-700 dark:text-emerald-300 text-sm flex items-start gap-3">
          <CheckCircle2 className="w-5 h-5 shrink-0 mt-0.5" />
          <div className="flex-1">{successMessage}</div>
          <button onClick={() => setSuccessMessage(null)} className="text-emerald-400 hover:text-foreground">
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Metrics Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Card 1: Total Queue Items */}
        <div className="p-4 rounded-xl bg-card/85 border border-border flex items-center justify-between">
          <div>
            <div className="flex items-center">
              <p className="text-xs font-medium text-muted-foreground uppercase tracking-wider">Queue Total</p>
              <InfoTooltip
                title="Persistent Queue Ledger Total"
                description="The total number of execution tasks ever enqueued in the persistent dispatch queue ledger across all test projects. Represents the authoritative lifetime volume processed by the cluster."
                align="left"
              />
            </div>
            <p className="mt-1 text-2xl font-bold text-foreground">{queueItems.length}</p>
          </div>
          <div className="p-3 rounded-lg bg-purple-500/10 border border-purple-500/20 text-purple-400">
            <Layers className="w-5 h-5" />
          </div>
        </div>

        {/* Card 2: In-Flight */}
        <div className="p-4 rounded-xl bg-card/85 border border-border flex items-center justify-between">
          <div>
            <div className="flex items-center">
              <p className="text-xs font-medium text-muted-foreground uppercase tracking-wider">In-Flight / Executing</p>
              <InfoTooltip
                title="Active Distributed Concurrency"
                description="Tasks actively executing across browser worker nodes (worker-node-01, worker-node-02, worker-node-03) in isolated Playwright browser contexts at this exact second."
                align="center"
              />
            </div>
            <p className="mt-1 text-2xl font-bold text-amber-400">{inFlightCount}</p>
          </div>
          <div className="p-3 rounded-lg bg-amber-500/10 border border-amber-500/20 text-amber-400">
            <Server className="w-5 h-5" />
          </div>
        </div>

        {/* Card 3: Queued (Waiting) */}
        <div className="p-4 rounded-xl bg-card/85 border border-border flex items-center justify-between">
          <div>
            <div className="flex items-center">
              <p className="text-xs font-medium text-muted-foreground uppercase tracking-wider">Waiting in Queue</p>
              <InfoTooltip
                title="Pending Dispatch Backlog"
                description="Tasks queued by users waiting for an available worker thread under PostgreSQL atomic 'SELECT FOR UPDATE SKIP LOCKED' distributed locking."
                align="center"
              />
            </div>
            <p className="mt-1 text-2xl font-bold text-sky-400">{queuedCount}</p>
          </div>
          <div className="p-3 rounded-lg bg-sky-500/10 border border-sky-500/20 text-sky-400">
            <Clock className="w-5 h-5" />
          </div>
        </div>

        {/* Card 4: Retry Pending */}
        <div className="p-4 rounded-xl bg-card/85 border border-border flex items-center justify-between">
          <div>
            <div className="flex items-center">
              <p className="text-xs font-medium text-muted-foreground uppercase tracking-wider">Backoff / Retrying</p>
              <InfoTooltip
                title="Fault-Tolerant Exponential Backoff"
                description="Tasks waiting under exponential backoff delay following a worker node failure or lease expiry before re-attempting automated grid execution."
                align="right"
              />
            </div>
            <p className="mt-1 text-2xl font-bold text-orange-400">{retryPendingCount}</p>
          </div>
          <div className="p-3 rounded-lg bg-orange-500/10 border border-orange-500/20 text-orange-400">
            <RotateCcw className="w-5 h-5" />
          </div>
        </div>
      </div>

      {/* Filter and Search Bar */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 p-3 rounded-xl bg-card/85 border border-border/70">
        <div className="relative flex-1 max-w-md">
          <Search className="w-4 h-4 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            placeholder="Search by queue ID, execution ID, project ID, worker..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-9 pr-3 py-1.5 rounded-lg text-xs bg-surface-raised border border-border text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-1 focus:ring-purple-500"
          />
        </div>

        <div className="flex items-center gap-3">
          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="px-3 py-1.5 rounded-lg text-xs bg-surface-raised border border-border text-foreground focus:outline-none focus:ring-1 focus:ring-purple-500"
          >
            <option value="ALL">All Statuses</option>
            <option value="QUEUED">Queued</option>
            <option value="CLAIMED">Claimed</option>
            <option value="ASSIGNED">Assigned</option>
            <option value="RETRY_PENDING">Retry Pending</option>
            <option value="CANCELLED">Cancelled</option>
          </select>
        </div>
      </div>

      {/* Execution Dispatches Ledger Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 px-1">
        <div className="flex items-center gap-1.5">
          <h2 className="text-sm font-semibold text-foreground tracking-wider uppercase flex items-center gap-1">
            <span>Execution Dispatches Ledger</span>
          </h2>
          <InfoTooltip
            title="Distributed Execution Ledger"
            description="Each row represents an execution dispatched to the grid, displaying its UUID, browser engine (Chromium, Firefox, WebKit), cluster priority, lifecycle status (COMPLETED, CANCELLED, DEAD_LETTER, QUEUED, CLAIMED), attempt count (e.g. 1 / 3), queued dwell time, and which worker node ran it."
            align="left"
            position="bottom"
          />
        </div>
        <span className="text-xs text-muted-foreground font-mono">
          Showing {filteredItems.length} of {queueItems.length} records
        </span>
      </div>

      {/* Queue Table */}
      <div className="overflow-hidden rounded-xl border border-border/80 bg-[var(--surface-card)] shadow-sm">
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-border/70 bg-surface/90 text-muted-foreground font-mono text-[11px] font-semibold uppercase tracking-wider">
                <th className="py-3 px-4">Queue &amp; Execution ID</th>
                <th className="py-3 px-4">Engine</th>
                <th className="py-3 px-4">Priority</th>
                <th className="py-3 px-4">Status</th>
                <th className="py-3 px-4">Attempts</th>
                <th className="py-3 px-4">Queued Time</th>
                <th className="py-3 px-4">Assigned Worker</th>
                <th className="py-3 px-4 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60 text-foreground/85">
              {isLoading ? (
                <tr>
                  <td colSpan={8} className="py-12 text-center text-muted-foreground">
                    <RefreshCw className="w-6 h-6 animate-spin text-primary mx-auto mb-2" />
                    <span>Loading execution dispatch queue...</span>
                  </td>
                </tr>
              ) : filteredItems.length === 0 ? (
                <tr>
                  <td colSpan={8} className="py-12 text-center text-muted-foreground">
                    <Layers className="w-8 h-8 text-slate-600 mx-auto mb-2" />
                    <p className="text-sm font-medium text-muted-foreground">Dispatch queue is empty</p>
                    <p className="text-xs text-muted-foreground mt-1">
                      No test executions are currently pending or in-flight in the distributed grid.
                    </p>
                  </td>
                </tr>
              ) : (
                filteredItems.map((item) => {
                  const isFinished = item.status === 'CANCELLED' || item.status === 'COMPLETED' || item.status === 'DEAD_LETTER';
                  const isCancelling = cancellingId === item.executionId;

                  return (
                    <tr key={item.queueId} className="hover:bg-surface-raised/80 transition-colors">
                      {/* Identity */}
                      <td className="py-3 px-4">
                        <div className="flex flex-col">
                          <span className="font-mono text-foreground text-xs font-bold">{item.executionId}</span>
                          <span className="text-[11px] font-mono text-muted-foreground">
                            queue: {item.queueId.substring(0, 18)}... • proj: {item.projectId}
                          </span>
                        </div>
                      </td>

                      {/* Browser Engine */}
                      <td className="py-3 px-4">{renderEngineBadge(item.requiredBrowserEngine)}</td>

                      {/* Priority */}
                      <td className="py-3 px-4">
                        <span className="px-2 py-0.5 rounded text-[11px] font-mono bg-surface-raised text-foreground/85 border border-border">
                          {item.priority}
                        </span>
                      </td>

                      {/* Status */}
                      <td className="py-3 px-4">{renderStatusBadge(item.status)}</td>

                      {/* Attempts */}
                      <td className="py-3 px-4 font-mono text-[11px]">
                        <span className={item.attempts > 1 ? 'text-orange-400 font-bold' : 'text-foreground/85'}>
                          {item.attempts}
                        </span>
                        <span className="text-muted-foreground"> / {item.maxAttempts}</span>
                      </td>

                      {/* Queued Duration */}
                      <td className="py-3 px-4 font-mono text-[11px] text-muted-foreground">
                        {formatDuration(item.queuedDurationMs)}
                      </td>

                      {/* Assigned Worker */}
                      <td className="py-3 px-4 font-mono text-[11px]">
                        {item.assignedWorkerId ? (
                          <div className="flex items-center gap-1.5 text-sky-700 dark:text-sky-300">
                            <Server className="w-3.5 h-3.5 shrink-0 text-sky-400" />
                            <span>{item.assignedWorkerId}</span>
                          </div>
                        ) : (
                          <span className="text-muted-foreground italic">Unassigned</span>
                        )}
                      </td>

                      {/* Actions */}
                      <td className="py-3 px-4 text-right">
                        {!isFinished && (
                          <button
                            type="button"
                            onClick={() => setItemToCancel(item)}
                            disabled={isCancelling}
                            className="px-2.5 py-1 rounded bg-rose-500/10 hover:bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30 text-xs font-medium transition-colors disabled:opacity-50"
                            title="Cancel and dequeue task"
                          >
                            Cancel
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Cancel Confirmation Modal */}
      {itemToCancel && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn"
          role="dialog"
          aria-modal="true"
        >
          <div className="w-full max-w-md bg-card border border-border rounded-2xl p-6 space-y-4 shadow-2xl text-foreground">
            <div className="flex items-center gap-3 text-rose-400">
              <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/20">
                <AlertTriangle className="w-6 h-6" />
              </div>
              <div>
                <h3 className="font-bold text-foreground text-base">Cancel Queued Task</h3>
                <p className="text-xs text-muted-foreground">Dequeue execution task</p>
              </div>
            </div>

            <p className="text-xs text-foreground/85 leading-relaxed">
              Are you sure you want to dequeue and cancel execution <strong className="font-mono text-foreground">{itemToCancel.executionId}</strong>?
            </p>

            <div className="flex items-center justify-end gap-3 pt-2">
              <button
                type="button"
                onClick={() => setItemToCancel(null)}
                className="px-4 py-2 rounded-xl bg-surface-raised hover:bg-surface-raised text-foreground/85 text-xs font-semibold transition-colors"
              >
                Keep Queued
              </button>
              <button
                type="button"
                onClick={handleCancelConfirm}
                disabled={cancellingId === itemToCancel.executionId}
                className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-500 text-white text-xs font-semibold transition-colors disabled:opacity-50"
              >
                {cancellingId === itemToCancel.executionId ? 'Cancelling...' : 'Yes, Dequeue'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

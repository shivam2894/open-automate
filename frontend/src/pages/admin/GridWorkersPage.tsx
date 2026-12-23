import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { isAbortError, withAbortSignal } from '../../utils/abort';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  Cpu,
  Server,
  RefreshCw,
  AlertCircle,
  CheckCircle2,
  AlertTriangle,
  Clock,
  Globe,
  X,
  Pause,
  Trash2,
  Activity,
  Search,
} from 'lucide-react';
import {
  fetchGridWorkers,
  drainGridWorker,
  resumeGridWorker,
  terminateGridWorker,
} from '../../api/gridAdmin';
import { GridWorkerSummary, GridWorkerStatus } from '../../types/grid';
import { ds, TopCardHighlight } from '../../styles/design-system';
import { CountUp, SpotlightCard } from '../../components/reactbits';
import { AnimatedCircularProgressBar } from '../../components/magicui';

export const GridWorkersPage: React.FC = () => {
  const [workers, setWorkers] = useState<GridWorkerSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Filters & controls
  const [includeTerminated, setIncludeTerminated] = useState(false);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | GridWorkerStatus>('ALL');

  // Drawer / modal states
  const [selectedWorker, setSelectedWorker] = useState<GridWorkerSummary | null>(null);
  const [workerToTerminate, setWorkerToTerminate] = useState<GridWorkerSummary | null>(null);
  const [actionInProgress, setActionInProgress] = useState<string | null>(null);

  const workersAbortRef = useRef<AbortController | null>(null);

  const loadWorkers = useCallback(
    async (isBackground = false) => {
      workersAbortRef.current?.abort();
      const controller = new AbortController();
      workersAbortRef.current = controller;
      if (!isBackground) setIsLoading(true);
      else setIsRefreshing(true);
      setErrorMessage(null);
      try {
        const data = await withAbortSignal(controller.signal, () =>
          fetchGridWorkers(includeTerminated)
        );
        if (controller.signal.aborted) return;
        setWorkers(data);
        if (selectedWorker) {
          const updated = data.find((w) => w.workerId === selectedWorker.workerId);
          if (updated) setSelectedWorker(updated);
        }
      } catch (err: unknown) {
        if (controller.signal.aborted || isAbortError(err)) return;
        setErrorMessage(getUserFriendlyError(err, 'Unable to load grid workers. Please try again.', 'GridWorkersPage.fetchWorkers'));
      } finally {
        if (!controller.signal.aborted) {
          setIsLoading(false);
          setIsRefreshing(false);
        }
      }
    },
    [includeTerminated, selectedWorker]
  );

  useEffect(() => {
    loadWorkers(false);
    return () => {
      workersAbortRef.current?.abort();
    };
  }, [includeTerminated]);

  // Periodic auto-refresh every 5 seconds
  useEffect(() => {
    if (!autoRefresh) return;
    const interval = setInterval(() => {
      loadWorkers(true);
    }, 5000);
    return () => clearInterval(interval);
  }, [autoRefresh, loadWorkers]);

  // Derived metrics
  const activeWorkers = useMemo(
    () => workers.filter((w) => w.status !== 'TERMINATED'),
    [workers]
  );

  const totalCapacity = useMemo(
    () => activeWorkers.reduce((acc, w) => acc + w.maxConcurrency, 0),
    [activeWorkers]
  );

  const totalActiveSlots = useMemo(
    () => activeWorkers.reduce((acc, w) => acc + w.activeConcurrency, 0),
    [activeWorkers]
  );

  const utilizationPercent = totalCapacity > 0 ? Math.round((totalActiveSlots / totalCapacity) * 100) : 0;

  const enginesOnline = useMemo(() => {
    const engines = new Set<string>();
    activeWorkers.forEach((w) => {
      w.capabilities?.forEach((c) => {
        if (c.browserEngine) engines.add(c.browserEngine.toUpperCase());
      });
    });
    return Array.from(engines);
  }, [activeWorkers]);

  // Filtered workers list
  const filteredWorkers = useMemo(() => {
    return workers.filter((w) => {
      if (statusFilter !== 'ALL' && w.status !== statusFilter) return false;
      if (!searchQuery.trim()) return true;
      const q = searchQuery.toLowerCase();
      return (
        w.workerId.toLowerCase().includes(q) ||
        w.hostname.toLowerCase().includes(q) ||
        (w.ipAddress && w.ipAddress.toLowerCase().includes(q)) ||
        w.capabilities?.some((c) => c.browserEngine.toLowerCase().includes(q))
      );
    });
  }, [workers, statusFilter, searchQuery]);

  // Handlers
  const handleDrain = async (workerId: string) => {
    setActionInProgress(workerId);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      const updated = await drainGridWorker(workerId);
      setSuccessMessage(`Worker ${workerId} is now DRAINING.`);
      setWorkers((prev) => prev.map((w) => (w.workerId === workerId ? updated : w)));
      if (selectedWorker?.workerId === workerId) setSelectedWorker(updated);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to drain worker. Please try again.', 'GridWorkersPage.drainWorker'));
    } finally {
      setActionInProgress(null);
    }
  };

  const handleResume = async (workerId: string) => {
    setActionInProgress(workerId);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      const updated = await resumeGridWorker(workerId);
      setSuccessMessage(`Worker ${workerId} has RESUMED active duty.`);
      setWorkers((prev) => prev.map((w) => (w.workerId === workerId ? updated : w)));
      if (selectedWorker?.workerId === workerId) setSelectedWorker(updated);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to resume worker. Please try again.', 'GridWorkersPage.resumeWorker'));
    } finally {
      setActionInProgress(null);
    }
  };

  const handleTerminateConfirm = async () => {
    if (!workerToTerminate) return;
    const workerId = workerToTerminate.workerId;
    setActionInProgress(workerId);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      const updated = await terminateGridWorker(workerId);
      setSuccessMessage(`Worker ${workerId} was administratively TERMINATED.`);
      if (includeTerminated) {
        setWorkers((prev) => prev.map((w) => (w.workerId === workerId ? updated : w)));
      } else {
        setWorkers((prev) => prev.filter((w) => w.workerId !== workerId));
      }
      if (selectedWorker?.workerId === workerId) {
        setSelectedWorker(includeTerminated ? updated : null);
      }
      setWorkerToTerminate(null);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to terminate worker. Please try again.', 'GridWorkersPage.terminateWorker'));
    } finally {
      setActionInProgress(null);
    }
  };

  const formatRelativeTime = (isoString?: string) => {
    if (!isoString) return 'Never';
    const seconds = Math.floor((Date.now() - new Date(isoString).getTime()) / 1000);
    if (seconds < 5) return 'Just now';
    if (seconds < 60) return `${seconds}s ago`;
    if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
    return `${Math.floor(seconds / 3600)}h ago`;
  };

  const renderStatusBadge = (status: GridWorkerStatus) => {
    switch (status) {
      case 'ONLINE':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-500/10 text-emerald-400 border border-emerald-500/30">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
            ONLINE
          </span>
        );
      case 'BUSY':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-500/10 text-amber-400 border border-amber-500/30">
            <span className="w-1.5 h-1.5 rounded-full bg-amber-400 animate-pulse" />
            BUSY
          </span>
        );
      case 'DRAINING':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-orange-500/10 text-orange-400 border border-orange-500/30">
            <Pause className="w-3 h-3 text-orange-400" />
            DRAINING
          </span>
        );
      case 'OFFLINE':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-surface-raised text-muted-foreground border border-border">
            <AlertTriangle className="w-3 h-3 text-muted-foreground" />
            OFFLINE
          </span>
        );
      case 'TERMINATED':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-rose-500/10 text-rose-400 border border-rose-500/30">
            <X className="w-3 h-3 text-rose-400" />
            TERMINATED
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
        key={engine}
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
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-border/70">
        <div>
          <p className={ds.typography.categoryPreHeader}>Execution Grid</p>
          <h1 className="text-2xl font-bold text-foreground tracking-tight flex items-center gap-2.5 mt-1">
            <Cpu className="w-7 h-7 text-cyan" />
            <span>Distributed Execution Grid — Workers</span>
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Live worker daemon topology, browser capability matrix, slot capacity, and administrative lifecycle control.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <label className="flex items-center gap-2 text-xs text-muted-foreground cursor-pointer select-none">
            <input
              type="checkbox"
              checked={autoRefresh}
              onChange={(e) => setAutoRefresh(e.target.checked)}
              className="rounded bg-surface border-border text-primary focus:ring-primary/20"
            />
            <span className="flex items-center gap-1">
              Auto-refresh (5s)
              {autoRefresh && <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />}
            </span>
          </label>

          <button
            type="button"
            onClick={() => loadWorkers(false)}
            disabled={isLoading || isRefreshing}
            className={ds.button.secondary}
            title="Refresh workers"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isRefreshing ? 'animate-spin text-primary' : ''}`} />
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
        {/* Card 1: Active Workers */}
        <SpotlightCard className={`p-4 ${ds.card.base} flex items-center justify-between`}>
          <TopCardHighlight />
          <div>
            <p className="font-mono text-[11px] font-medium text-muted-foreground uppercase tracking-wider">Active Workers</p>
            <div className="mt-1 flex items-baseline gap-2">
              <span className="text-2xl font-bold font-mono text-foreground">
                <CountUp to={activeWorkers.length} />
              </span>
              <span className="text-xs text-muted-foreground">
                ({workers.filter((w) => w.status === 'ONLINE').length} online)
              </span>
            </div>
          </div>
          <div className="p-3 rounded-lg bg-cyan/10 border border-cyan/20 text-cyan">
            <Server className="w-5 h-5" />
          </div>
        </SpotlightCard>

        {/* Card 2: Concurrency Slots */}
        <SpotlightCard className={`p-4 ${ds.card.base} flex items-center justify-between gap-3`}>
          <TopCardHighlight />
          <div className="min-w-0 flex-1">
            <p className="font-mono text-[11px] font-medium text-muted-foreground uppercase tracking-wider">Slot Utilization</p>
            <p className="mt-1 text-sm font-mono font-semibold text-foreground">
              {totalActiveSlots} / {totalCapacity} slots
            </p>
          </div>
          <AnimatedCircularProgressBar
            value={utilizationPercent}
            max={100}
            min={0}
            gaugePrimaryColor={utilizationPercent > 85 ? 'var(--chart-3)' : 'var(--primary)'}
            gaugeSecondaryColor="var(--border)"
            className="size-12 text-[11px] text-foreground shrink-0"
          />
        </SpotlightCard>

        {/* Card 3: Browser Engines */}
        <div className="p-4 rounded-xl bg-card/85 border border-border flex items-center justify-between">
          <div>
            <p className="text-xs font-medium text-muted-foreground uppercase tracking-wider">Engines Online</p>
            <div className="mt-1.5 flex items-center gap-1.5 flex-wrap">
              {enginesOnline.length > 0 ? (
                enginesOnline.map((engine) => renderEngineBadge(engine))
              ) : (
                <span className="text-xs text-muted-foreground">None detected</span>
              )}
            </div>
          </div>
          <div className="p-3 rounded-lg bg-indigo-500/10 border border-indigo-500/20 text-indigo-400">
            <Globe className="w-5 h-5" />
          </div>
        </div>

        {/* Card 4: Draining / Offline */}
        <div className="p-4 rounded-xl bg-card/85 border border-border flex items-center justify-between">
          <div>
            <p className="text-xs font-medium text-muted-foreground uppercase tracking-wider">Draining / Inactive</p>
            <div className="mt-1 flex items-baseline gap-2">
              <span className="text-2xl font-bold text-foreground">
                {workers.filter((w) => w.status === 'DRAINING' || w.status === 'OFFLINE').length}
              </span>
              <span className="text-xs text-muted-foreground">
                ({workers.filter((w) => w.status === 'DRAINING').length} draining)
              </span>
            </div>
          </div>
          <div className="p-3 rounded-lg bg-orange-500/10 border border-orange-500/20 text-orange-400">
            <Activity className="w-5 h-5" />
          </div>
        </div>
      </div>

      {/* Filter and Search Bar */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 p-3 rounded-xl bg-card/85 border border-border/70">
        <div className="relative flex-1 max-w-md">
          <Search className="w-4 h-4 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            placeholder="Search by worker ID, hostname, IP, engine..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-9 pr-3 py-1.5 rounded-lg text-xs bg-surface-raised border border-border text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-1 focus:ring-sky-500"
          />
        </div>

        <div className="flex items-center gap-3">
          <label htmlFor="grid-workers-status-filter" className="text-xs text-foreground/85 font-medium whitespace-nowrap">
            Status
          </label>
          <select
            id="grid-workers-status-filter"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as any)}
            className="px-3 py-1.5 rounded-lg text-xs bg-surface-raised border border-border text-foreground focus:outline-none focus:ring-1 focus:ring-sky-500"
          >
            <option value="ALL">All Statuses</option>
            <option value="ONLINE">Online</option>
            <option value="BUSY">Busy</option>
            <option value="DRAINING">Draining</option>
            <option value="OFFLINE">Offline</option>
            <option value="TERMINATED">Terminated</option>
          </select>

          <label className="flex items-center gap-2 text-xs text-foreground/85 cursor-pointer select-none">
            <input
              type="checkbox"
              checked={includeTerminated}
              onChange={(e) => setIncludeTerminated(e.target.checked)}
              className="rounded bg-surface-raised border-border text-sky-500 focus:ring-sky-500/20"
            />
            <span>Include Terminated</span>
          </label>
        </div>
      </div>

      {/* Workers Table */}
      <div className={ds.table.wrapper}>
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className={ds.table.header}>
                <th className="py-3 px-4">Worker Identity</th>
                <th className="py-3 px-4">Status</th>
                <th className="py-3 px-4">Concurrency Slots</th>
                <th className="py-3 px-4">Browser Engines</th>
                <th className="py-3 px-4">Host Specs</th>
                <th className="py-3 px-4">Heartbeat</th>
                <th className="py-3 px-4 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60 text-foreground/85">
              {isLoading ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-muted-foreground">
                    <RefreshCw className="w-6 h-6 animate-spin text-sky-400 mx-auto mb-2" />
                    <span>Loading distributed grid workers...</span>
                  </td>
                </tr>
              ) : filteredWorkers.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-muted-foreground">
                    <Server className="w-8 h-8 text-muted-foreground mx-auto mb-2" />
                    <p className="text-sm font-medium text-muted-foreground">No grid workers found</p>
                    <p className="text-xs text-muted-foreground mt-1">
                      {searchQuery || statusFilter !== 'ALL'
                        ? 'Try clearing your search or status filters.'
                        : 'Start a worker daemon using "mvn exec:java -pl worker" to connect to the Control Plane.'}
                    </p>
                  </td>
                </tr>
              ) : (
                filteredWorkers.map((worker) => {
                  const isTerminated = worker.status === 'TERMINATED';
                  const isDraining = worker.status === 'DRAINING';
                  const isWorking = actionInProgress === worker.workerId;

                  return (
                    <tr
                      key={`${worker.workerId}-${worker.workerIncarnationId}`}
                      className="hover:bg-surface-raised/80 transition-colors"
                    >
                      {/* Worker Identity */}
                      <td className="py-3 px-4">
                        <div className="flex flex-col">
                          <span className="font-bold text-foreground font-mono text-sm">{worker.workerId}</span>
                          <span className="text-[11px] text-muted-foreground font-mono">
                            {worker.hostname} {worker.ipAddress ? `(${worker.ipAddress})` : ''}
                          </span>
                        </div>
                      </td>

                      {/* Status */}
                      <td className="py-3 px-4">{renderStatusBadge(worker.status)}</td>

                      {/* Concurrency Slots */}
                      <td className="py-3 px-4">
                        <div className="w-32">
                          <div className="flex justify-between text-[11px] font-mono text-foreground/85 mb-1">
                            <span>
                              {worker.activeConcurrency} / {worker.maxConcurrency}
                            </span>
                            <span>
                              {Math.round((worker.activeConcurrency / (worker.maxConcurrency || 1)) * 100)}%
                            </span>
                          </div>
                          <div className="w-full bg-surface-raised rounded-full h-1.5 overflow-hidden">
                            <div
                              className="bg-sky-400 h-full rounded-full transition-all"
                              style={{
                                width: `${Math.min(
                                  100,
                                  Math.round((worker.activeConcurrency / (worker.maxConcurrency || 1)) * 100)
                                )}%`,
                              }}
                            />
                          </div>
                        </div>
                      </td>

                      {/* Browser Engines */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-1.5 flex-wrap">
                          {worker.capabilities && worker.capabilities.length > 0 ? (
                            worker.capabilities.map((c) => renderEngineBadge(c.browserEngine))
                          ) : (
                            <span className="text-muted-foreground text-[11px]">None</span>
                          )}
                        </div>
                      </td>

                      {/* Host Specs */}
                      <td className="py-3 px-4 font-mono text-[11px] text-muted-foreground">
                        <div>
                          {worker.os} {worker.architecture}
                        </div>
                        <div className="text-muted-foreground">
                          {worker.cpuCores} cores • {(worker.memoryMb / 1024).toFixed(1)} GB
                        </div>
                      </td>

                      {/* Heartbeat */}
                      <td className="py-3 px-4 font-mono text-[11px] text-muted-foreground">
                        <span className="flex items-center gap-1">
                          <Clock className="w-3 h-3 text-muted-foreground" />
                          {formatRelativeTime(worker.lastHeartbeatAt)}
                        </span>
                      </td>

                      {/* Actions */}
                      <td className="py-3 px-4 text-right">
                        <div className="flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => setSelectedWorker(worker)}
                            className="px-2.5 py-1 rounded bg-surface-raised hover:bg-surface-raised text-foreground border border-border text-xs font-medium transition-colors"
                          >
                            Details
                          </button>

                          {!isTerminated && (
                            <>
                              {isDraining ? (
                                <button
                                  type="button"
                                  onClick={() => handleResume(worker.workerId)}
                                  disabled={isWorking}
                                  className="px-2.5 py-1 rounded bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30 text-xs font-medium transition-colors disabled:opacity-50"
                                >
                                  Resume
                                </button>
                              ) : (
                                <button
                                  type="button"
                                  onClick={() => handleDrain(worker.workerId)}
                                  disabled={isWorking}
                                  className="px-2.5 py-1 rounded bg-orange-500/10 hover:bg-orange-500/20 text-orange-700 dark:text-orange-300 border border-orange-500/30 text-xs font-medium transition-colors disabled:opacity-50"
                                >
                                  Drain
                                </button>
                              )}

                              <button
                                type="button"
                                onClick={() => setWorkerToTerminate(worker)}
                                disabled={isWorking}
                                className="px-2 py-1 rounded bg-rose-500/10 hover:bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/30 text-xs font-medium transition-colors disabled:opacity-50"
                                title="Terminate worker"
                              >
                                <Trash2 className="w-3.5 h-3.5" />
                              </button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Slide-out Worker Details Drawer */}
      {selectedWorker && (
        <div
          className="fixed inset-0 z-50 flex justify-end bg-surface/60 backdrop-blur-sm animate-fadeIn"
          role="dialog"
          aria-modal="true"
        >
          <div className="w-full max-w-xl bg-card border-l border-border h-full overflow-y-auto p-6 space-y-6 shadow-2xl">
            {/* Drawer Header */}
            <div className="flex items-center justify-between pb-4 border-b border-border">
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-xl bg-sky-500/10 border border-sky-500/20 text-sky-400">
                  <Server className="w-6 h-6" />
                </div>
                <div>
                  <h3 className="text-lg font-bold text-foreground font-mono">{selectedWorker.workerId}</h3>
                  <div className="flex items-center gap-2 mt-0.5">
                    {renderStatusBadge(selectedWorker.status)}
                    <span className="text-xs text-muted-foreground">{selectedWorker.hostname}</span>
                  </div>
                </div>
              </div>

              <button
                type="button"
                onClick={() => setSelectedWorker(null)}
                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Hardware & System Info */}
            <div className="space-y-3">
              <h4 className="text-xs font-bold uppercase tracking-wider text-muted-foreground">Hardware &amp; System</h4>
              <div className="grid grid-cols-2 gap-3 text-xs">
                <div className="p-3 rounded-xl bg-surface-raised/80 border border-border">
                  <span className="text-muted-foreground block text-[11px]">Operating System</span>
                  <span className="font-semibold text-foreground">
                    {selectedWorker.os} {selectedWorker.osVersion || ''} ({selectedWorker.architecture})
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-surface-raised/80 border border-border">
                  <span className="text-muted-foreground block text-[11px]">Compute Specs</span>
                  <span className="font-semibold text-foreground">
                    {selectedWorker.cpuCores} Cores • {(selectedWorker.memoryMb / 1024).toFixed(1)} GB RAM
                  </span>
                </div>
                <div className="p-3 rounded-xl bg-surface-raised/80 border border-border">
                  <span className="text-muted-foreground block text-[11px]">IP Address</span>
                  <span className="font-mono text-foreground">{selectedWorker.ipAddress || 'Unknown'}</span>
                </div>
                <div className="p-3 rounded-xl bg-surface-raised/80 border border-border">
                  <span className="text-muted-foreground block text-[11px]">Max Concurrency</span>
                  <span className="font-semibold text-foreground">{selectedWorker.maxConcurrency} slots</span>
                </div>
              </div>
            </div>

            {/* Lifecycle & Session */}
            <div className="space-y-3">
              <h4 className="text-xs font-bold uppercase tracking-wider text-muted-foreground">Lifecycle &amp; Session</h4>
              <div className="p-3 rounded-xl bg-surface-raised/80 border border-border space-y-2 text-xs font-mono">
                <div className="flex justify-between">
                  <span className="text-muted-foreground">Incarnation ID:</span>
                  <span className="text-foreground/85">{selectedWorker.workerIncarnationId}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-muted-foreground">Registered:</span>
                  <span className="text-foreground/85">{new Date(selectedWorker.registeredAt).toLocaleString()}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-muted-foreground">Last Heartbeat:</span>
                  <span className="text-foreground/85">
                    {selectedWorker.lastHeartbeatAt
                      ? `${formatRelativeTime(selectedWorker.lastHeartbeatAt)} (${new Date(
                          selectedWorker.lastHeartbeatAt
                        ).toLocaleTimeString()})`
                      : 'None'}
                  </span>
                </div>
              </div>
            </div>

            {/* Browser Capabilities Table */}
            <div className="space-y-3">
              <h4 className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
                Advertised Browser Capabilities ({selectedWorker.capabilities?.length || 0})
              </h4>
              <div className="border border-border rounded-xl overflow-hidden bg-card/85">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-border bg-surface-raised/80 text-muted-foreground font-semibold text-[11px]">
                      <th className="py-2.5 px-3">Engine</th>
                      <th className="py-2.5 px-3">Version</th>
                      <th className="py-2.5 px-3">Modes</th>
                      <th className="py-2.5 px-3">Revision</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border/60 text-foreground/85 font-mono text-[11px]">
                    {selectedWorker.capabilities?.map((c, i) => (
                      <tr key={i} className="hover:bg-surface-raised/80">
                        <td className="py-2.5 px-3 font-bold text-foreground">{c.browserEngine}</td>
                        <td className="py-2.5 px-3 text-muted-foreground">{c.browserVersion || 'Default'}</td>
                        <td className="py-2.5 px-3">
                          <span className="inline-flex gap-1 text-[10px]">
                            {c.supportsHeadless && (
                              <span className="px-1.5 py-0.5 rounded bg-sky-500/10 dark:bg-sky-950/60 text-sky-400 border border-sky-800/40">
                                Headless
                              </span>
                            )}
                            {c.supportsHeaded && (
                              <span className="px-1.5 py-0.5 rounded bg-purple-500/10 dark:bg-purple-950/60 text-purple-400 border border-purple-800/40">
                                Headed
                              </span>
                            )}
                          </span>
                        </td>
                        <td className="py-2.5 px-3 text-muted-foreground">{c.playwrightRevision || 'N/A'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {/* Labels & Tags */}
            {selectedWorker.labels && selectedWorker.labels.length > 0 && (
              <div className="space-y-2">
                <h4 className="text-xs font-bold uppercase tracking-wider text-muted-foreground">Worker Labels</h4>
                <div className="flex items-center gap-1.5 flex-wrap">
                  {selectedWorker.labels.map((lbl, i) => (
                    <span
                      key={i}
                      className="px-2 py-0.5 rounded-full text-[11px] font-mono bg-surface-raised text-foreground/85 border border-border"
                    >
                      {lbl}
                    </span>
                  ))}
                </div>
              </div>
            )}

            {/* Quick Actions in Drawer */}
            {selectedWorker.status !== 'TERMINATED' && (
              <div className="pt-4 border-t border-border flex items-center justify-end gap-2.5">
                {selectedWorker.status === 'DRAINING' ? (
                  <button
                    type="button"
                    onClick={() => handleResume(selectedWorker.workerId)}
                    disabled={actionInProgress === selectedWorker.workerId}
                    className="px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white font-semibold text-xs transition-colors"
                  >
                    Resume Worker
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={() => handleDrain(selectedWorker.workerId)}
                    disabled={actionInProgress === selectedWorker.workerId}
                    className="px-4 py-2 rounded-xl bg-orange-600 hover:bg-orange-500 text-white font-semibold text-xs transition-colors"
                  >
                    Drain Worker
                  </button>
                )}

                <button
                  type="button"
                  onClick={() => setWorkerToTerminate(selectedWorker)}
                  disabled={actionInProgress === selectedWorker.workerId}
                  className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-500 text-white font-semibold text-xs transition-colors"
                >
                  Terminate Worker
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Terminate Confirmation Modal */}
      {workerToTerminate && (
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
                <h3 className="font-bold text-foreground text-base">Terminate Worker</h3>
                <p className="text-xs text-muted-foreground">Administrative fencing confirmation</p>
              </div>
            </div>

            <p className="text-xs text-foreground/85 leading-relaxed">
              Are you sure you want to terminate worker <strong className="font-mono text-foreground">{workerToTerminate.workerId}</strong>?
            </p>

            <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-700 dark:text-rose-300 text-xs leading-tight">
              Terminating a worker immediately revokes its session token and fences all active assignments. Any in-flight tasks will be re-queued by the recovery sweeper.
            </div>

            <div className="flex items-center justify-end gap-3 pt-2">
              <button
                type="button"
                onClick={() => setWorkerToTerminate(null)}
                className="px-4 py-2 rounded-xl bg-surface-raised hover:bg-surface-raised text-foreground/85 text-xs font-semibold transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleTerminateConfirm}
                disabled={actionInProgress === workerToTerminate.workerId}
                className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-500 text-white text-xs font-semibold transition-colors disabled:opacity-50"
              >
                {actionInProgress === workerToTerminate.workerId ? 'Terminating...' : 'Yes, Terminate'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

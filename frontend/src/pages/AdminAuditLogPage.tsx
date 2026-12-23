import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  History,
  Search,
  RefreshCw,
  Download,
  Filter,
  X,
  Copy,
  Check,
  AlertCircle,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Shield,
  User,
  FolderKanban,
  Code2,
} from 'lucide-react';
import { api } from '../api/client';
import { getUserFriendlyError } from '../utils/errorHandler';
import { isAbortError, withAbortSignal } from '../utils/abort';
import { SecurityAuditEvent, AuditQueryParams } from '../types';
import { copyToClipboard } from '../utils/clipboard';

const COMMON_EVENT_TYPES = [
  'ALL',
  'LOGIN_SUCCESS',
  'LOGIN_FAILURE',
  'AUTHENTICATION_FAILURE',
  'PASSWORD_RESET_COMPLETED',
  'USER_CREATED',
  'USER_STATUS_UPDATED',
  'USER_ROLES_UPDATED',
  'PERSONAL_TOKEN_CREATED',
  'PERSONAL_TOKEN_REVOKED',
  'API_TOKEN_CREATED',
  'API_TOKEN_ROTATED',
  'API_TOKEN_REVOKED',
  'PROJECT_CREATED',
  'PROJECT_OWNERSHIP_TRANSFERRED',
  'ORPHANED_WORKSPACE_QUARANTINED',
  'ORPHANED_DIRECTORY_PURGED',
];

export const AdminAuditLogPage: React.FC = () => {
  const [events, setEvents] = useState<SecurityAuditEvent[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [pageSize, setPageSize] = useState(25);

  // Filter input states
  const [fromInput, setFromInput] = useState('');
  const [toInput, setToInput] = useState('');
  const [actorInput, setActorInput] = useState('');
  const [eventTypeInput, setEventTypeInput] = useState('ALL');
  const [projectIdInput, setProjectIdInput] = useState('');

  // Active committed filters
  const [appliedFilters, setAppliedFilters] = useState<AuditQueryParams>({});

  const [isLoading, setIsLoading] = useState(true);
  const [isExporting, setIsExporting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [dateValidationError, setDateValidationError] = useState<string | null>(null);

  // Detail Modal State
  const [selectedEvent, setSelectedEvent] = useState<SecurityAuditEvent | null>(null);
  const [hasCopiedDetails, setHasCopiedDetails] = useState(false);
  const [copyDetailsError, setCopyDetailsError] = useState<string | null>(null);

  const fetchEvents = useCallback(
    async (targetPage = 0, currentFilters = appliedFilters) => {
      setIsLoading(true);
      const controller = new AbortController();
      auditAbortRef.current?.abort();
      auditAbortRef.current = controller;
      setErrorMessage(null);
      try {
        const queryParams: AuditQueryParams = {
          ...currentFilters,
          page: targetPage,
          size: pageSize,
        };
        const data = await withAbortSignal(controller.signal, () =>
          api.queryAuditEvents(queryParams)
        );
        if (controller.signal.aborted) return;
        setEvents(data.content);
        setTotalElements(data.totalElements);
        setPage(data.page);
        setTotalPages(data.totalPages);
      } catch (err: unknown) {
        if (controller.signal.aborted || isAbortError(err)) return;
        setErrorMessage(
          getUserFriendlyError(err, 'Unable to query security audit trail. Please try again.', 'AdminAuditLogPage.fetchLogs'),
        );
      } finally {
        if (!controller.signal.aborted) {
          setIsLoading(false);
        }
      }
    },
    [appliedFilters, pageSize]
  );

  const auditAbortRef = useRef<AbortController | null>(null);

  useEffect(() => {
    fetchEvents(0, appliedFilters);
    return () => {
      auditAbortRef.current?.abort();
    };
  }, [fetchEvents, appliedFilters]);

  const handleApplyFilters = (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    setDateValidationError(null);

    let fromIso: string | undefined;
    let toIso: string | undefined;

    if (fromInput) {
      const fromDate = new Date(fromInput);
      if (isNaN(fromDate.getTime())) {
        setDateValidationError('Invalid Start Date format');
        return;
      }
      fromIso = fromDate.toISOString();
    }

    if (toInput) {
      const toDate = new Date(toInput);
      if (isNaN(toDate.getTime())) {
        setDateValidationError('Invalid End Date format');
        return;
      }
      toIso = toDate.toISOString();
    }

    if (fromIso && toIso && fromIso > toIso) {
      setDateValidationError('Start date must be before or equal to End date');
      return;
    }

    const nextFilters: AuditQueryParams = {
      from: fromIso,
      to: toIso,
      actor: actorInput.trim() || undefined,
      eventType: eventTypeInput !== 'ALL' ? eventTypeInput : undefined,
      projectId: projectIdInput.trim() || undefined,
    };

    setAppliedFilters(nextFilters);
    setPage(0);
  };

  const handleResetFilters = () => {
    setFromInput('');
    setToInput('');
    setActorInput('');
    setEventTypeInput('ALL');
    setProjectIdInput('');
    setDateValidationError(null);
    setAppliedFilters({});
    setPage(0);
  };

  const handleExportCsv = async () => {
    setIsExporting(true);
    setErrorMessage(null);
    try {
      const blob = await api.exportAuditEventsCsv(appliedFilters);
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `audit-events-${Date.now()}.csv`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      window.URL.revokeObjectURL(url);
      setSuccessMessage('Audit log CSV exported successfully.');
      setTimeout(() => setSuccessMessage(null), 4000);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to export audit log CSV. Please try again.', 'AdminAuditLogPage.exportCsv'),
      );
    } finally {
      setIsExporting(false);
    }
  };

  const copyDetailsJson = async () => {
    if (!selectedEvent?.details) return;
    setCopyDetailsError(null);
    let formatted = selectedEvent.details;
    try {
      formatted = JSON.stringify(JSON.parse(selectedEvent.details), null, 2);
    } catch {
      // use raw if not parseable
    }
    const res = await copyToClipboard(formatted);
    if (res.success) {
      setHasCopiedDetails(true);
      setTimeout(() => setHasCopiedDetails(false), 2000);
    } else {
      setCopyDetailsError('Failed to copy to clipboard.');
      setTimeout(() => setCopyDetailsError(null), 3000);
    }
  };

  const getEventTypeBadgeClass = (eventType: string) => {
    if (eventType.includes('FAILURE') || eventType.includes('PURGED')) {
      return 'bg-rose-500/10 text-rose-400 border-rose-500/20';
    }
    if (eventType.includes('REVOKED') || eventType.includes('SUSPENDED') || eventType.includes('QUARANTINED')) {
      return 'bg-amber-500/10 text-amber-400 border-amber-500/20';
    }
    if (eventType.includes('SUCCESS') || eventType.includes('CREATED')) {
      return 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20';
    }
    if (eventType.includes('ROTATED') || eventType.includes('TRANSFERRED') || eventType.includes('UPDATED')) {
      return 'bg-purple-500/10 text-purple-400 border-purple-500/20';
    }
    return 'bg-surface-raised text-foreground/85 border-border';
  };

  const formatTimestamp = (iso: string) => {
    try {
      const d = new Date(iso);
      return d.toLocaleString(undefined, {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
      });
    } catch {
      return iso;
    }
  };

  const renderDetailsFormatted = (detailsJson?: string | null) => {
    if (!detailsJson) return <span className="text-muted-foreground italic">No details recorded</span>;
    try {
      const parsed = JSON.parse(detailsJson);
      return (
        <pre className="font-mono text-xs text-foreground bg-surface p-4 rounded-xl border border-border overflow-x-auto whitespace-pre-wrap leading-relaxed">
          {JSON.stringify(parsed, null, 2)}
        </pre>
      );
    } catch {
      return (
        <pre className="font-mono text-xs text-foreground bg-surface p-4 rounded-xl border border-border overflow-x-auto whitespace-pre-wrap">
          {detailsJson}
        </pre>
      );
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn max-w-7xl mx-auto pb-12">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-border">
        <div>
          <h1 className="text-2xl font-bold text-foreground tracking-tight flex items-center gap-2.5">
            <History className="w-7 h-7 text-purple-400" />
            <span>Audit Log Explorer</span>
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Immutable platform audit trail, administrative security telemetry, and compliance activity logs.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => fetchEvents(page)}
            disabled={isLoading}
            className="p-2.5 rounded-xl bg-surface-raised/80 hover:bg-surface-raised text-foreground/85 hover:text-foreground border border-border transition-colors disabled:opacity-50"
            title="Refresh Audit Logs"
            aria-label="Refresh Audit Logs"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
          </button>

          <button
            type="button"
            onClick={handleExportCsv}
            disabled={isExporting || totalElements === 0}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-gradient-to-r from-purple-600 to-indigo-600 hover:from-purple-500 hover:to-indigo-500 text-white font-semibold text-xs tracking-wide shadow-lg shadow-purple-600/20 transition-all cursor-pointer disabled:opacity-50"
          >
            {isExporting ? (
              <>
                <RefreshCw className="w-4 h-4 animate-spin" />
                <span>Exporting...</span>
              </>
            ) : (
              <>
                <Download className="w-4 h-4" />
                <span>Export CSV</span>
              </>
            )}
          </button>
        </div>
      </div>

      {/* Success Notification */}
      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-xs text-emerald-700 dark:text-emerald-300 flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
            <span>{successMessage}</span>
          </div>
        </div>
      )}

      {/* Date Validation Alert */}
      {dateValidationError && (
        <div className="p-4 rounded-xl bg-amber-500/10 border border-amber-500/20 text-xs text-amber-700 dark:text-amber-300 flex items-center gap-2.5 animate-fadeIn">
          <AlertCircle className="w-4 h-4 text-amber-400 shrink-0" />
          <span>{dateValidationError}</span>
        </div>
      )}

      {/* Error Alert */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/20 text-xs text-rose-700 dark:text-rose-300 flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2.5">
            <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => fetchEvents(page)}
            className="px-2.5 py-1 rounded bg-rose-500/20 hover:bg-rose-500/30 text-rose-800 dark:text-rose-200 text-xs font-medium transition-colors"
          >
            Retry
          </button>
        </div>
      )}

      {/* Filter Toolbar Card */}
      <div className="p-5 rounded-2xl bg-card border border-border shadow-xl space-y-4">
        <div className="flex items-center gap-2 text-xs font-semibold text-purple-400 uppercase tracking-wider">
          <Filter className="w-4 h-4" />
          <span>Search &amp; Filter Criteria</span>
        </div>

        <form onSubmit={handleApplyFilters} className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-5 gap-3.5">
          {/* From Date */}
          <div>
            <label htmlFor="audit-from-date" className="block text-xs font-medium text-muted-foreground mb-1">
              Start Timestamp (From)
            </label>
            <input
              id="audit-from-date"
              type="datetime-local"
              value={fromInput}
              onChange={(e) => setFromInput(e.target.value)}
              className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground focus:outline-none focus:border-purple-500 focus:ring-1 focus:ring-purple-500 transition-colors"
            />
          </div>

          {/* To Date */}
          <div>
            <label htmlFor="audit-to-date" className="block text-xs font-medium text-muted-foreground mb-1">
              End Timestamp (To)
            </label>
            <input
              id="audit-to-date"
              type="datetime-local"
              value={toInput}
              onChange={(e) => setToInput(e.target.value)}
              className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground focus:outline-none focus:border-purple-500 focus:ring-1 focus:ring-purple-500 transition-colors"
            />
          </div>

          {/* Actor */}
          <div>
            <label htmlFor="audit-actor" className="block text-xs font-medium text-muted-foreground mb-1">
              Actor (Email Prefix or UUID)
            </label>
            <input
              id="audit-actor"
              type="text"
              placeholder="e.g. admin or 550e8400..."
              value={actorInput}
              onChange={(e) => setActorInput(e.target.value)}
              className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-purple-500 focus:ring-1 focus:ring-purple-500 transition-colors"
            />
          </div>

          {/* Event Type */}
          <div>
            <label htmlFor="audit-event-type" className="block text-xs font-medium text-muted-foreground mb-1">
              Event Type
            </label>
            <select
              id="audit-event-type"
              value={eventTypeInput}
              onChange={(e) => setEventTypeInput(e.target.value)}
              className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground focus:outline-none focus:border-purple-500 focus:ring-1 focus:ring-purple-500 transition-colors cursor-pointer"
            >
              {COMMON_EVENT_TYPES.map((type) => (
                <option key={type} value={type}>
                  {type === 'ALL' ? 'All Event Types' : type}
                </option>
              ))}
            </select>
          </div>

          {/* Project ID */}
          <div>
            <label htmlFor="audit-project-id" className="block text-xs font-medium text-muted-foreground mb-1">
              Project ID
            </label>
            <input
              id="audit-project-id"
              type="text"
              placeholder="e.g. my-project-id"
              value={projectIdInput}
              onChange={(e) => setProjectIdInput(e.target.value)}
              className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-purple-500 focus:ring-1 focus:ring-purple-500 transition-colors"
            />
          </div>

          {/* Action Buttons */}
          <div className="md:col-span-2 lg:col-span-5 flex items-center justify-end gap-2.5 pt-2">
            <button
              type="button"
              onClick={handleResetFilters}
              className="px-3.5 py-1.5 rounded-xl text-xs font-semibold text-muted-foreground hover:text-foreground bg-surface-raised/80 hover:bg-surface-raised border border-border transition-colors cursor-pointer"
            >
              Reset Filters
            </button>
            <button
              type="submit"
              className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded-xl text-xs font-semibold text-white bg-purple-600 hover:bg-purple-500 shadow-md shadow-purple-600/20 transition-all cursor-pointer"
            >
              <Search className="w-3.5 h-3.5" />
              <span>Apply Filters</span>
            </button>
          </div>
        </form>
      </div>

      {/* Audit Log Table Card */}
      <div className="rounded-2xl bg-card border border-border shadow-xl overflow-hidden">
        {isLoading ? (
          <div className="p-16 text-center text-muted-foreground space-y-3">
            <RefreshCw className="w-6 h-6 animate-spin mx-auto text-purple-400" />
            <p className="text-xs">Querying security audit events...</p>
          </div>
        ) : events.length === 0 ? (
          <div className="p-16 text-center space-y-3">
            <div className="w-12 h-12 rounded-2xl bg-surface-raised/80 border border-border flex items-center justify-center mx-auto text-muted-foreground">
              <History className="w-6 h-6 text-purple-400" />
            </div>
            <h3 className="text-sm font-bold text-foreground">No Audit Events Found</h3>
            <p className="text-xs text-muted-foreground max-w-sm mx-auto">
              No security audit events match the specified filter criteria. Try adjusting the date range or clearing filters.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="border-b border-border bg-surface/60 text-muted-foreground text-[11px] uppercase tracking-wider font-semibold">
                  <th className="py-3 px-4">Timestamp</th>
                  <th className="py-3 px-4">Event Type</th>
                  <th className="py-3 px-4">Actor</th>
                  <th className="py-3 px-4">IP &amp; Client</th>
                  <th className="py-3 px-4">Project</th>
                  <th className="py-3 px-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/60 text-foreground/85">
                {events.map((ev) => (
                  <tr key={ev.id} className="hover:bg-surface-raised/80 transition-colors">
                    {/* Timestamp */}
                    <td className="py-3.5 px-4 whitespace-nowrap text-muted-foreground font-mono text-[11px]">
                      {formatTimestamp(ev.createdAt)}
                    </td>

                    {/* Event Type */}
                    <td className="py-3.5 px-4 whitespace-nowrap">
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-md text-[10px] font-semibold border ${getEventTypeBadgeClass(
                          ev.eventType
                        )}`}
                      >
                        {ev.eventType}
                      </span>
                    </td>

                    {/* Actor */}
                    <td className="py-3.5 px-4 min-w-[180px]">
                      {ev.userEmail ? (
                        <div>
                          <div className="font-medium text-foreground flex items-center gap-1.5">
                            <User className="w-3.5 h-3.5 text-muted-foreground" />
                            <span>{ev.userEmail}</span>
                          </div>
                          {ev.userId && (
                            <span className="font-mono text-[10px] text-muted-foreground block">
                              {ev.userId}
                            </span>
                          )}
                        </div>
                      ) : ev.serviceAccountId ? (
                        <div className="font-mono text-[11px] text-purple-700 dark:text-purple-300">
                          SA: {ev.serviceAccountId}
                        </div>
                      ) : (
                        <span className="text-muted-foreground italic">System / Anonymous</span>
                      )}
                    </td>

                    {/* IP & User Agent */}
                    <td className="py-3.5 px-4 whitespace-nowrap text-[11px] text-muted-foreground">
                      <div>{ev.ipAddress || '—'}</div>
                      {ev.userAgent && (
                        <div
                          className="text-[10px] text-muted-foreground max-w-[150px] truncate"
                          title={ev.userAgent}
                        >
                          {ev.userAgent}
                        </div>
                      )}
                    </td>

                    {/* Project */}
                    <td className="py-3.5 px-4 whitespace-nowrap text-[11px]">
                      {ev.projectId ? (
                        <span className="inline-flex items-center gap-1 font-mono text-purple-700 dark:text-purple-300">
                          <FolderKanban className="w-3 h-3 text-purple-600 dark:text-purple-400" />
                          <span>{ev.projectId}</span>
                        </span>
                      ) : (
                        <span className="text-muted-foreground">—</span>
                      )}
                    </td>

                    {/* Action */}
                    <td className="py-3.5 px-4 text-right whitespace-nowrap">
                      <button
                        type="button"
                        onClick={() => setSelectedEvent(ev)}
                        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-purple-500/10 hover:bg-purple-500/20 text-purple-700 dark:text-purple-300 border border-purple-500/25 transition-colors text-xs font-medium cursor-pointer"
                      >
                        <Code2 className="w-3 h-3" />
                        <span>Details</span>
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {/* Pagination Bar */}
        {totalElements > 0 && (
          <div className="flex flex-col sm:flex-row items-center justify-between gap-4 p-4 border-t border-border bg-surface/60 text-xs text-muted-foreground">
            <div className="flex items-center gap-2">
              <span>
                Showing <strong className="text-foreground">{page * pageSize + 1}</strong> to{' '}
                <strong className="text-foreground">{Math.min((page + 1) * pageSize, totalElements)}</strong> of{' '}
                <strong className="text-foreground">{totalElements}</strong> events
              </span>
              <span className="text-muted-foreground">|</span>
              <div className="flex items-center gap-1.5">
                <span>Page Size:</span>
                <select
                  value={pageSize}
                  onChange={(e) => {
                    setPageSize(Number(e.target.value));
                    setPage(0);
                  }}
                  className="px-2 py-1 bg-card border border-border rounded-lg text-foreground text-xs cursor-pointer focus:outline-none focus:border-purple-500"
                >
                  <option value={10}>10</option>
                  <option value={25}>25</option>
                  <option value={50}>50</option>
                  <option value={100}>100</option>
                </select>
              </div>
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => fetchEvents(page - 1)}
                disabled={page <= 0 || isLoading}
                className="p-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground/85 disabled:opacity-40 transition-colors cursor-pointer"
                aria-label="Previous Page"
              >
                <ChevronLeft className="w-4 h-4" />
              </button>
              <span className="font-medium text-foreground/85 px-2">
                Page {page + 1} of {Math.max(1, totalPages)}
              </span>
              <button
                type="button"
                onClick={() => fetchEvents(page + 1)}
                disabled={page >= totalPages - 1 || isLoading}
                className="p-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground/85 disabled:opacity-40 transition-colors cursor-pointer"
                aria-label="Next Page"
              >
                <ChevronRight className="w-4 h-4" />
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Details Slide-Over / Modal */}
      {selectedEvent && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 backdrop-blur-sm p-4 animate-fadeIn"
          role="dialog"
          aria-modal="true"
          aria-labelledby="audit-detail-title"
        >
          <div className="bg-card border border-border rounded-2xl max-w-2xl w-full p-6 space-y-4 shadow-2xl max-h-[90vh] flex flex-col">
            <div className="flex items-start justify-between pb-3 border-b border-border">
              <div>
                <h3 id="audit-detail-title" className="text-base font-bold text-foreground flex items-center gap-2">
                  <Shield className="w-5 h-5 text-purple-400" />
                  <span>Audit Event Detail</span>
                </h3>
                <span className="font-mono text-[10px] text-muted-foreground">
                  ID: {selectedEvent.id}
                </span>
              </div>
              <button
                type="button"
                onClick={() => setSelectedEvent(null)}
                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                aria-label="Close Dialog"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-4 overflow-y-auto flex-1 pr-1">
              {/* Event Attributes Grid */}
              <div className="grid grid-cols-2 gap-3 p-3.5 bg-surface/60 rounded-xl border border-border/70 text-xs">
                <div>
                  <span className="text-muted-foreground block text-[10px] uppercase">Event Type</span>
                  <span className="font-semibold text-foreground">{selectedEvent.eventType}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block text-[10px] uppercase">Timestamp</span>
                  <span className="font-mono text-foreground/85">{formatTimestamp(selectedEvent.createdAt)}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block text-[10px] uppercase">Actor Email</span>
                  <span className="text-foreground">{selectedEvent.userEmail || '—'}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block text-[10px] uppercase">Actor User ID</span>
                  <span className="font-mono text-[11px] text-muted-foreground">{selectedEvent.userId || '—'}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block text-[10px] uppercase">IP Address</span>
                  <span className="font-mono text-foreground/85">{selectedEvent.ipAddress || '—'}</span>
                </div>
                <div>
                  <span className="text-muted-foreground block text-[10px] uppercase">Project Scope</span>
                  <span className="font-mono text-foreground/85">{selectedEvent.projectId || 'Global / Platform'}</span>
                </div>
              </div>

              {/* JSON Details */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs text-muted-foreground">
                  <span className="font-semibold text-foreground/85 flex items-center gap-1.5">
                    <Code2 className="w-3.5 h-3.5 text-purple-400" />
                    <span>Payload Details (JSONB)</span>
                  </span>
                  {selectedEvent.details && (
                    <button
                      type="button"
                      onClick={copyDetailsJson}
                      className="text-[11px] text-purple-400 hover:text-purple-700 dark:text-purple-300 flex items-center gap-1 transition-colors cursor-pointer"
                    >
                      {hasCopiedDetails ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                      <span>{hasCopiedDetails ? 'Copied!' : 'Copy JSON'}</span>
                    </button>
                  )}
                </div>
                {copyDetailsError && (
                  <p className="text-[11px] text-rose-400 flex items-center gap-1">
                    <AlertCircle className="w-3 h-3" />
                    <span>{copyDetailsError}</span>
                  </p>
                )}
                {renderDetailsFormatted(selectedEvent.details)}
              </div>
            </div>

            <div className="flex justify-end pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setSelectedEvent(null)}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-xl text-xs font-semibold transition-colors cursor-pointer"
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

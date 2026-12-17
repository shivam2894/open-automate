import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Laptop,
  RefreshCw,
  Search,
  ShieldAlert,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';
import { authFetch, handleResponse } from '../../api/client';

interface ErrorReportRecord {
  id: string;
  workerId: string | null;
  platformOs: string;
  osVersion: string | null;
  architecture: string | null;
  appVersion: string;
  agentVersion: string | null;
  action: string;
  serverUrl: string | null;
  friendlyMessage: string;
  rawError: string;
  userNote: string | null;
  status: 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED';
  occurredAt: string | null;
  reportedAt: string | null;
  acknowledgedBy: string | null;
  resolvedAt: string | null;
}

interface ErrorReportSummary {
  total: number;
  open: number;
  acknowledged: number;
  resolved: number;
  platforms: string[];
  versions: string[];
}

interface ListResponse {
  reports: ErrorReportRecord[];
  summary: ErrorReportSummary;
}

export const LocalAgentErrorReportsPage: React.FC = () => {
  const [reports, setReports] = useState<ErrorReportRecord[]>([]);
  const [summary, setSummary] = useState<ErrorReportSummary>({
    total: 0,
    open: 0,
    acknowledged: 0,
    resolved: 0,
    platforms: [],
    versions: [],
  });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [platformFilter, setPlatformFilter] = useState('ALL');
  const [versionFilter, setVersionFilter] = useState('ALL');
  const [search, setSearch] = useState('');
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [updatingId, setUpdatingId] = useState<string | null>(null);

  const loadReports = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const params = new URLSearchParams();
      if (statusFilter !== 'ALL') params.set('status', statusFilter);
      if (platformFilter !== 'ALL') params.set('platform', platformFilter);
      if (versionFilter !== 'ALL') params.set('version', versionFilter);
      if (search.trim()) params.set('search', search.trim());
      const res = await authFetch(`/api/v1/admin/local-agent-error-reports?${params.toString()}`);
      const data = await handleResponse<ListResponse>(res);
      setReports(data.reports ?? []);
      if (data.summary) {
        setSummary(data.summary);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load Local Agent error reports');
    } finally {
      setLoading(false);
    }
  }, [statusFilter, platformFilter, versionFilter, search]);

  useEffect(() => {
    void loadReports();
  }, [loadReports]);

  const handleStatusChange = async (id: string, nextStatus: 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED') => {
    setUpdatingId(id);
    try {
      const res = await authFetch(`/api/v1/admin/local-agent-error-reports/${id}/status`, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status: nextStatus }),
      });
      await handleResponse(res);
      await loadReports();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update status');
    } finally {
      setUpdatingId(null);
    }
  };

  const formatTs = (iso: string | null) => {
    if (!iso) return '—';
    try {
      return new Date(iso).toLocaleString();
    } catch {
      return iso;
    }
  };

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <ShieldAlert className="w-5 h-5 text-rose-400" />
            <span>Local Agent Error Reports</span>
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            User-submitted crash and pairing diagnostics from the OpenAutomate Local Agent desktop app.
          </p>
        </div>
        <button
          type="button"
          onClick={() => void loadReports()}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-medium border border-border bg-surface hover:bg-surface-raised text-foreground transition-colors"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
          Refresh
        </button>
      </div>

      {/* Summary Cards */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
        <SummaryCard label="Total Reports" value={summary.total} tone="default" />
        <SummaryCard label="Open" value={summary.open} tone="rose" />
        <SummaryCard label="Acknowledged" value={summary.acknowledged} tone="amber" />
        <SummaryCard label="Resolved" value={summary.resolved} tone="emerald" />
      </div>

      {/* Filters */}
      <div className="p-4 rounded-2xl bg-surface border border-border flex flex-wrap items-center gap-3">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search error text, action, platform, worker ID, note..."
            className="w-full pl-8 pr-3 py-1.5 rounded-xl bg-background border border-border text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-sky-500"
          />
        </div>

        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          aria-label="Filter by status"
          className="px-3 py-1.5 rounded-xl bg-background border border-border text-xs text-foreground"
        >
          <option value="ALL">All Statuses</option>
          <option value="OPEN">Open</option>
          <option value="ACKNOWLEDGED">Acknowledged</option>
          <option value="RESOLVED">Resolved</option>
        </select>

        <select
          value={platformFilter}
          onChange={(e) => setPlatformFilter(e.target.value)}
          aria-label="Filter by platform"
          className="px-3 py-1.5 rounded-xl bg-background border border-border text-xs text-foreground"
        >
          <option value="ALL">All Platforms</option>
          {summary.platforms.map((p) => (
            <option key={p} value={p}>
              {p}
            </option>
          ))}
        </select>

        <select
          value={versionFilter}
          onChange={(e) => setVersionFilter(e.target.value)}
          aria-label="Filter by version"
          className="px-3 py-1.5 rounded-xl bg-background border border-border text-xs text-foreground"
        >
          <option value="ALL">All Versions</option>
          {summary.versions.map((v) => (
            <option key={v} value={v}>
              v{v}
            </option>
          ))}
        </select>
      </div>

      {error && (
        <div role="alert" className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/30 text-xs text-rose-800 dark:text-rose-200 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {/* Reports List */}
      <div className="space-y-3">
        {!loading && reports.length === 0 && (
          <div className="p-8 rounded-2xl bg-surface border border-border text-center text-xs text-muted-foreground">
            No Local Agent error reports match the current filters.
          </div>
        )}

        {reports.map((report) => {
          const isExpanded = expandedId === report.id;
          return (
            <div key={report.id} className="rounded-2xl bg-surface border border-border overflow-hidden">
              <div className="p-4 flex flex-wrap items-start justify-between gap-3">
                <div className="space-y-1.5 min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge status={report.status} />
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-background border border-border text-[11px] font-medium text-foreground">
                      <Laptop className="w-3 h-3 text-sky-400" />
                      {report.platformOs}
                      {report.architecture ? ` · ${report.architecture}` : ''}
                    </span>
                    <span className="px-2 py-0.5 rounded-md bg-background border border-border text-[11px] font-mono text-sky-700 dark:text-sky-300">
                      App v{report.appVersion}
                      {report.agentVersion && report.agentVersion !== report.appVersion
                        ? ` / Agent v${report.agentVersion}`
                        : ''}
                    </span>
                    <span className="text-xs font-semibold text-foreground">{report.action}</span>
                  </div>

                  <p className="text-xs text-rose-700 dark:text-rose-300 leading-relaxed">{report.friendlyMessage}</p>

                  <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-[11px] text-muted-foreground">
                    <span className="inline-flex items-center gap-1">
                      <Clock className="w-3 h-3" />
                      Occurred: {formatTs(report.occurredAt)}
                    </span>
                    <span>Reported: {formatTs(report.reportedAt)}</span>
                    {report.osVersion && <span>OS: {report.osVersion}</span>}
                    {report.workerId && <span className="font-mono">Worker: {report.workerId}</span>}
                  </div>
                </div>

                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  {report.status === 'OPEN' && (
                    <button
                      type="button"
                      disabled={updatingId === report.id}
                      onClick={() => void handleStatusChange(report.id, 'ACKNOWLEDGED')}
                      className="px-2.5 py-1 rounded-lg text-[11px] font-medium bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30 hover:bg-amber-500/25 disabled:opacity-50"
                    >
                      Acknowledge
                    </button>
                  )}
                  {report.status !== 'RESOLVED' && (
                    <button
                      type="button"
                      disabled={updatingId === report.id}
                      onClick={() => void handleStatusChange(report.id, 'RESOLVED')}
                      className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-medium bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30 hover:bg-emerald-500/25 disabled:opacity-50"
                    >
                      <CheckCircle2 className="w-3 h-3" />
                      Resolve
                    </button>
                  )}
                  {report.status === 'RESOLVED' && (
                    <button
                      type="button"
                      disabled={updatingId === report.id}
                      onClick={() => void handleStatusChange(report.id, 'OPEN')}
                      className="px-2.5 py-1 rounded-lg text-[11px] font-medium bg-background border border-border text-muted-foreground hover:text-foreground disabled:opacity-50"
                    >
                      Reopen
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setExpandedId(isExpanded ? null : report.id)}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-medium bg-background border border-border text-foreground hover:bg-surface-raised"
                  >
                    {isExpanded ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
                    Details
                  </button>
                </div>
              </div>

              {isExpanded && (
                <div className="px-4 pb-4 pt-2 border-t border-border bg-background/40 space-y-3 text-xs">
                  {report.userNote && (
                    <div>
                      <div className="text-[11px] font-semibold text-muted-foreground mb-1">User Note</div>
                      <div className="p-2.5 rounded-lg bg-background border border-border text-foreground">
                        {report.userNote}
                      </div>
                    </div>
                  )}
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 text-[11px]">
                    <div>
                      <span className="text-muted-foreground">Server URL: </span>
                      <span className="font-mono text-foreground">{report.serverUrl || '—'}</span>
                    </div>
                    <div>
                      <span className="text-muted-foreground">Acknowledged By: </span>
                      <span className="text-foreground">{report.acknowledgedBy || '—'}</span>
                    </div>
                    <div>
                      <span className="text-muted-foreground">Resolved At: </span>
                      <span className="text-foreground">{formatTs(report.resolvedAt)}</span>
                    </div>
                  </div>
                  <div>
                    <div className="text-[11px] font-semibold text-muted-foreground mb-1">Exact Technical Error</div>
                    <pre className="p-3 rounded-xl bg-surface border border-border text-[11px] font-mono text-rose-800 dark:text-rose-200 whitespace-pre-wrap break-all">
                      {report.rawError}
                    </pre>
                  </div>
                </div>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
};

const SummaryCard: React.FC<{ label: string; value: number; tone: 'default' | 'rose' | 'amber' | 'emerald' }> = ({
  label,
  value,
  tone,
}) => {
  const toneClass =
    tone === 'rose'
      ? 'text-rose-400'
      : tone === 'amber'
        ? 'text-amber-700 dark:text-amber-300'
        : tone === 'emerald'
          ? 'text-emerald-400'
          : 'text-foreground';
  return (
    <div className="p-4 rounded-2xl bg-surface border border-border">
      <div className="text-[11px] text-muted-foreground">{label}</div>
      <div className={`text-2xl font-bold mt-1 ${toneClass}`}>{value}</div>
    </div>
  );
};

const StatusBadge: React.FC<{ status: string }> = ({ status }) => {
  const cls =
    status === 'RESOLVED'
      ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
      : status === 'ACKNOWLEDGED'
        ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
        : 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/30';
  return (
    <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold border ${cls}`}>
      {status}
    </span>
  );
};

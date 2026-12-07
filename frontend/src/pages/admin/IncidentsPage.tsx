import React, { useState, useEffect, useRef } from 'react';
import { isAbortError, withAbortSignal } from '../../utils/abort';
import {
  Search,
  ShieldAlert,
  RefreshCw,
  Info,
} from 'lucide-react';
import {
  fetchIncidents,
  acknowledgeIncident,
  investigateIncident,
  resolveIncident,
  closeIncident,
  IncidentRecord,
} from '../../api/adminIncidents';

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
  position = 'bottom',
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
    <div className="relative group inline-flex items-center select-none ml-1.5 align-middle">
      <span
        tabIndex={0}
        role="button"
        aria-label={title || 'Information'}
        className="cursor-help text-muted-foreground hover:text-amber-400 transition-colors p-0.5 rounded hover:bg-surface-raised focus:outline-none focus:ring-1 focus:ring-amber-500/40 inline-flex items-center"
      >
        <Info className="w-4 h-4" />
      </span>

      <div
        role="tooltip"
        className={`absolute ${posClasses} hidden group-hover:block group-focus-within:block z-50 w-80 sm:w-96 p-3.5 rounded-xl bg-slate-950/95 border border-slate-700/80 text-xs text-slate-300 shadow-2xl backdrop-blur-md pointer-events-none transition-all duration-150 ${alignClasses}`}
      >
        {title && (
          <div className="font-semibold text-white mb-2 flex items-center gap-1.5 text-xs border-b border-slate-800/90 pb-1.5">
            <span className="w-2 h-2 rounded-full bg-amber-400" />
            <span>{title}</span>
          </div>
        )}
        <p className="leading-relaxed text-[11px] text-slate-300 font-normal">{description}</p>
      </div>
    </div>
  );
};

export const IncidentsPage: React.FC = () => {
  const [incidents, setIncidents] = useState<IncidentRecord[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState<string>('');
  const [severityFilter, setSeverityFilter] = useState<string>('');
  const [searchQuery, setSearchQuery] = useState('');

  // Modals state
  const [resolvingId, setResolvingId] = useState<string | null>(null);
  const [resolutionNotes, setResolutionNotes] = useState('');
  const [closingId, setClosingId] = useState<string | null>(null);
  const [postMortemNotes, setPostMortemNotes] = useState('');
  const [actionInProgress, setActionInProgress] = useState(false);

  const incidentsAbortRef = useRef<AbortController | null>(null);

  const loadData = async () => {
    incidentsAbortRef.current?.abort();
    const controller = new AbortController();
    incidentsAbortRef.current = controller;
    setIsLoading(true);
    setError(null);
    try {
      const data = await withAbortSignal(controller.signal, () =>
        fetchIncidents(statusFilter || undefined, severityFilter || undefined)
      );
      if (controller.signal.aborted) return;
      setIncidents(data);
    } catch (err: any) {
      if (controller.signal.aborted || isAbortError(err)) return;
      setError(err?.message || 'Failed to load incidents');
    } finally {
      if (!controller.signal.aborted) {
        setIsLoading(false);
      }
    }
  };

  useEffect(() => {
    loadData();
    return () => {
      incidentsAbortRef.current?.abort();
    };
  }, [statusFilter, severityFilter]);

  const handleAcknowledge = async (id: string) => {
    try {
      await acknowledgeIncident(id);
      loadData();
    } catch (err: any) {
      setError(err?.message || 'Failed to acknowledge incident');
    }
  };

  const handleInvestigate = async (id: string) => {
    try {
      await investigateIncident(id);
      loadData();
    } catch (err: any) {
      setError(err?.message || 'Failed to investigate incident');
    }
  };

  const handleConfirmResolve = async () => {
    if (!resolvingId) return;
    setActionInProgress(true);
    try {
      await resolveIncident(resolvingId, resolutionNotes);
      setResolvingId(null);
      setResolutionNotes('');
      loadData();
    } catch (err: any) {
      setError(err?.message || 'Failed to resolve incident');
    } finally {
      setActionInProgress(false);
    }
  };

  const handleConfirmClose = async () => {
    if (!closingId) return;
    setActionInProgress(true);
    try {
      await closeIncident(closingId, postMortemNotes);
      setClosingId(null);
      setPostMortemNotes('');
      loadData();
    } catch (err: any) {
      setError(err?.message || 'Failed to close incident');
    } finally {
      setActionInProgress(false);
    }
  };

  const filtered = incidents.filter((inc) => {
    const q = searchQuery.toLowerCase();
    return (
      inc.title.toLowerCase().includes(q) ||
      inc.fingerprint.toLowerCase().includes(q) ||
      inc.sourceService.toLowerCase().includes(q)
    );
  });

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-foreground flex items-center gap-2">
            <ShieldAlert className="w-6 h-6 text-amber-500" />
            <span>Infrastructure Incident Center</span>
            <InfoTooltip
              title="Infrastructure Incident Command & Alert Ledger"
              description="Authoritative operational center bridging Prometheus Alertmanager alerts into durable PostgreSQL incident ledgers. Provides real-time cluster health anomaly ingestion, SHA-256 fingerprint deduplication, incident lifecycle triage (Ack, Investigate, Resolve, Close), SLA/SLO breach tracking, and audit-compliant post-mortem history across all platform services, databases, and browser worker nodes."
              align="left"
              position="bottom"
            />
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Authoritative durable incident management bridging Alertmanager alerts with PostgreSQL records.
          </p>
        </div>
        <button
          onClick={loadData}
          className="flex items-center gap-2 px-3 py-1.5 rounded-lg border border-border bg-surface hover:bg-surface-raised text-xs font-medium text-foreground transition-all cursor-pointer"
        >
          <RefreshCw className="w-3.5 h-3.5" />
          Refresh
        </button>
      </div>

      {error && (
        <div className="p-4 rounded-xl border border-destructive/40 bg-destructive/10 text-destructive text-sm">
          {error}
        </div>
      )}

      {/* Filters and Search Bar */}
      <div className="flex flex-wrap items-center gap-3">
        <div className="relative flex-1 min-w-[240px]">
          <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
          <input
            type="text"
            placeholder="Search by title, fingerprint, or service..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full pl-9 pr-3 py-1.5 rounded-lg border border-border bg-surface text-xs focus:outline-none focus:ring-1 focus:ring-primary"
          />
        </div>

        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          aria-label="Filter by Status"
          className="px-3 py-1.5 rounded-lg border border-border bg-surface text-xs text-foreground focus:outline-none"
        >
          <option value="">All Statuses</option>
          <option value="OPEN">OPEN</option>
          <option value="ACKNOWLEDGED">ACKNOWLEDGED</option>
          <option value="INVESTIGATING">INVESTIGATING</option>
          <option value="RESOLVED">RESOLVED</option>
          <option value="CLOSED">CLOSED</option>
          <option value="SUPERSEDED">SUPERSEDED</option>
        </select>

        <select
          value={severityFilter}
          onChange={(e) => setSeverityFilter(e.target.value)}
          aria-label="Filter by Severity"
          className="px-3 py-1.5 rounded-lg border border-border bg-surface text-xs text-foreground focus:outline-none"
        >
          <option value="">All Severities</option>
          <option value="CRITICAL">CRITICAL</option>
          <option value="WARNING">WARNING</option>
          <option value="INFO">INFO</option>
        </select>
      </div>

      {/* Incidents Table */}
      <div className="rounded-xl border border-border bg-surface overflow-hidden shadow-sm">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="bg-surface-raised border-b border-border text-muted-foreground uppercase font-semibold">
              <tr>
                <th className="px-4 py-3">Severity</th>
                <th className="px-4 py-3">Title & Fingerprint</th>
                <th className="px-4 py-3">Service</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">First Seen</th>
                <th className="px-4 py-3">Last Seen</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {isLoading ? (
                <tr>
                  <td colSpan={7} className="px-4 py-8 text-center text-muted-foreground">
                    Loading incidents...
                  </td>
                </tr>
              ) : filtered.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-4 py-8 text-center text-muted-foreground">
                    No matching infrastructure incidents found.
                  </td>
                </tr>
              ) : (
                filtered.map((inc) => (
                  <tr key={inc.id} className="hover:bg-surface-raised/40 transition-colors">
                    <td className="px-4 py-3">
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-bold ${
                          inc.severity === 'CRITICAL'
                            ? 'bg-red-500/10 text-red-400 border border-red-500/30'
                            : inc.severity === 'WARNING'
                            ? 'bg-amber-500/10 text-amber-400 border border-amber-500/30'
                            : 'bg-blue-500/10 text-blue-400 border border-blue-500/30'
                        }`}
                      >
                        {inc.severity}
                      </span>
                    </td>
                    <td className="px-4 py-3 max-w-xs">
                      <div className="font-semibold text-foreground truncate">{inc.title}</div>
                      <div className="font-mono text-[10px] text-muted-foreground truncate" title={inc.fingerprint}>
                        {inc.fingerprint}
                      </div>
                    </td>
                    <td className="px-4 py-3 text-muted-foreground">{inc.sourceService}</td>
                    <td className="px-4 py-3">
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                          inc.status === 'OPEN'
                            ? 'bg-rose-500/10 text-rose-400 border border-rose-500/30'
                            : inc.status === 'ACKNOWLEDGED'
                            ? 'bg-amber-500/10 text-amber-300 border border-amber-500/30'
                            : inc.status === 'INVESTIGATING'
                            ? 'bg-purple-500/10 text-purple-300 border border-purple-500/30'
                            : inc.status === 'RESOLVED'
                            ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/30'
                            : inc.status === 'SUPERSEDED'
                            ? 'bg-indigo-500/10 text-indigo-400 border border-indigo-500/30'
                            : 'bg-muted/30 text-muted-foreground border border-border'
                        }`}
                      >
                        {inc.status}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-muted-foreground whitespace-nowrap">
                      {new Date(inc.firstSeenAt).toLocaleTimeString()}
                    </td>
                    <td className="px-4 py-3 text-muted-foreground whitespace-nowrap">
                      {new Date(inc.lastSeenAt).toLocaleTimeString()}
                    </td>
                    <td className="px-4 py-3 text-right whitespace-nowrap space-x-1.5">
                      {inc.status === 'OPEN' && (
                        <button
                          onClick={() => handleAcknowledge(inc.id)}
                          className="px-2 py-1 rounded border border-amber-500/40 text-amber-300 hover:bg-amber-500/10 text-[11px] font-medium transition-all"
                        >
                          Ack
                        </button>
                      )}
                      {(inc.status === 'OPEN' || inc.status === 'ACKNOWLEDGED') && (
                        <button
                          onClick={() => handleInvestigate(inc.id)}
                          className="px-2 py-1 rounded border border-purple-500/40 text-purple-300 hover:bg-purple-500/10 text-[11px] font-medium transition-all"
                        >
                          Investigate
                        </button>
                      )}
                      {inc.status !== 'RESOLVED' && inc.status !== 'CLOSED' && (
                        <button
                          onClick={() => {
                            setResolvingId(inc.id);
                            setResolutionNotes('');
                          }}
                          className="px-2 py-1 rounded border border-emerald-500/40 text-emerald-300 hover:bg-emerald-500/10 text-[11px] font-medium transition-all"
                        >
                          Resolve
                        </button>
                      )}
                      {inc.status === 'RESOLVED' && (
                        <button
                          onClick={() => {
                            setClosingId(inc.id);
                            setPostMortemNotes('');
                          }}
                          className="px-2 py-1 rounded border border-blue-500/40 text-blue-300 hover:bg-blue-500/10 text-[11px] font-medium transition-all"
                        >
                          Close
                        </button>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Resolve Modal */}
      {resolvingId && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="bg-surface border border-border rounded-xl max-w-md w-full p-6 space-y-4 shadow-xl">
            <h3 className="text-base font-bold text-foreground">Resolve Incident</h3>
            <p className="text-xs text-muted-foreground">
              Mark this incident resolved. Enter the mitigation summary or resolution steps:
            </p>
            <textarea
              rows={3}
              placeholder="e.g. Cleared stuck broker consumer and restarted worker pool."
              value={resolutionNotes}
              onChange={(e) => setResolutionNotes(e.target.value)}
              className="w-full p-2.5 rounded-lg border border-border bg-surface-raised text-xs focus:outline-none focus:ring-1 focus:ring-primary text-foreground"
            />
            <div className="flex justify-end gap-2">
              <button
                disabled={actionInProgress}
                onClick={() => setResolvingId(null)}
                className="px-3 py-1.5 rounded-lg border border-border text-xs font-medium hover:bg-surface-raised"
              >
                Cancel
              </button>
              <button
                disabled={actionInProgress}
                onClick={handleConfirmResolve}
                className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold"
              >
                {actionInProgress ? 'Resolving...' : 'Confirm Resolve'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Close Modal */}
      {closingId && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="bg-surface border border-border rounded-xl max-w-md w-full p-6 space-y-4 shadow-xl">
            <h3 className="text-base font-bold text-foreground">Administrative Post-Mortem Closure</h3>
            <p className="text-xs text-muted-foreground">
              Final signoff. Closed incidents become permanent immutable records:
            </p>
            <textarea
              rows={3}
              placeholder="Post-mortem root cause and corrective preventative measures..."
              value={postMortemNotes}
              onChange={(e) => setPostMortemNotes(e.target.value)}
              className="w-full p-2.5 rounded-lg border border-border bg-surface-raised text-xs focus:outline-none focus:ring-1 focus:ring-primary text-foreground"
            />
            <div className="flex justify-end gap-2">
              <button
                disabled={actionInProgress}
                onClick={() => setClosingId(null)}
                className="px-3 py-1.5 rounded-lg border border-border text-xs font-medium hover:bg-surface-raised"
              >
                Cancel
              </button>
              <button
                disabled={actionInProgress}
                onClick={handleConfirmClose}
                className="px-3 py-1.5 rounded-lg bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold"
              >
                {actionInProgress ? 'Closing...' : 'Close & Archive'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default IncidentsPage;


import React, { useState, useEffect, useRef } from 'react';
import { isAbortError, withAbortSignal } from '../../utils/abort';
import { useToast } from '../../context/ToastContext';
import {
  Inbox,
  Search,
  RefreshCw,
  Eye,
  RotateCcw,
  Trash2,
  ShieldCheck,
} from 'lucide-react';
import {
  fetchDlqRecords,
  inspectDlqRecord,
  replayDlqRecord,
  discardDlqRecord,
  DlqRecord,
  InspectResult,
} from '../../api/adminDlq';

export const DlqRecordsPage: React.FC = () => {
  const toast = useToast();
  const [records, setRecords] = useState<DlqRecord[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState<string>('');
  const [searchQuery, setSearchQuery] = useState('');

  // Modals state
  const [inspectData, setInspectData] = useState<InspectResult | null>(null);
  const [isInspecting, setIsInspecting] = useState(false);
  const [replayingRecord, setReplayingRecord] = useState<DlqRecord | null>(null);
  const [replayReason, setReplayReason] = useState('');
  const [discardingRecord, setDiscardingRecord] = useState<DlqRecord | null>(null);
  const [discardReason, setDiscardReason] = useState('');
  const [actionLoading, setActionLoading] = useState(false);

  const dlqAbortRef = useRef<AbortController | null>(null);

  const loadData = async () => {
    dlqAbortRef.current?.abort();
    const controller = new AbortController();
    dlqAbortRef.current = controller;
    setIsLoading(true);
    setError(null);
    try {
      const data = await withAbortSignal(controller.signal, () =>
        fetchDlqRecords(statusFilter || undefined)
      );
      if (controller.signal.aborted) return;
      setRecords(data);
    } catch (err: any) {
      if (controller.signal.aborted || isAbortError(err)) return;
      setError(err?.message || 'Failed to fetch DLQ records');
    } finally {
      if (!controller.signal.aborted) {
        setIsLoading(false);
      }
    }
  };

  useEffect(() => {
    loadData();
    return () => {
      dlqAbortRef.current?.abort();
    };
  }, [statusFilter]);

  const handleInspect = async (id: string) => {
    setIsInspecting(true);
    try {
      const result = await inspectDlqRecord(id);
      setInspectData(result);
    } catch (err: any) {
      setError(err?.message || 'Failed to inspect payload');
    } finally {
      setIsInspecting(false);
    }
  };

  const handleConfirmReplay = async () => {
    if (!replayingRecord || !replayReason.trim()) return;
    setActionLoading(true);
    try {
      await replayDlqRecord(replayingRecord.id, replayReason.trim());
      toast.success('DLQ record queued for replay.', 'Replay Scheduled');
      setReplayingRecord(null);
      setReplayReason('');
      loadData();
    } catch (err: any) {
      const msg = err?.message || 'Failed to replay record';
      setError(msg);
      toast.error(msg, 'Replay Failed');
    } finally {
      setActionLoading(false);
    }
  };

  const handleConfirmDiscard = async () => {
    if (!discardingRecord || !discardReason.trim()) return;
    setActionLoading(true);
    try {
      await discardDlqRecord(discardingRecord.id, discardReason.trim());
      toast.info('DLQ record marked as discarded.', 'Record Discarded');
      setDiscardingRecord(null);
      setDiscardReason('');
      loadData();
    } catch (err: any) {
      const msg = err?.message || 'Failed to discard record';
      setError(msg);
      toast.error(msg, 'Discard Failed');
    } finally {
      setActionLoading(false);
    }
  };

  const filtered = records.filter((r) => {
    const q = searchQuery.toLowerCase();
    return (
      r.originalMessageId.toLowerCase().includes(q) ||
      r.exchangeName.toLowerCase().includes(q) ||
      r.routingKey.toLowerCase().includes(q) ||
      (r.failureReason && r.failureReason.toLowerCase().includes(q))
    );
  });

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-foreground flex items-center gap-2">
            <Inbox className="w-6 h-6 text-rose-500" />
            Dead-Letter Queue (DLQ) Center
          </h1>
          <p className="text-sm text-muted-foreground mt-1">
            Safe diagnostic inspection, AES-256-GCM verification, recursive privacy redaction, and transactional replay.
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

      {/* Filter and Search */}
      <div className="flex flex-wrap items-center gap-3">
        <div className="relative flex-1 min-w-[240px]">
          <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
          <input
            type="text"
            placeholder="Search by message ID, routing key, or failure reason..."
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
          <option value="ARCHIVED">ARCHIVED</option>
          <option value="REPLAY_QUEUED">REPLAY_QUEUED</option>
          <option value="REPLAYED">REPLAYED</option>
          <option value="DISCARDED">DISCARDED</option>
        </select>
      </div>

      {/* Records Table */}
      <div className="rounded-xl border border-border bg-surface overflow-hidden shadow-sm">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="bg-surface-raised border-b border-border text-muted-foreground uppercase font-semibold">
              <tr>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Original Message ID</th>
                <th className="px-4 py-3">Exchange & Routing Key</th>
                <th className="px-4 py-3">Failure Reason</th>
                <th className="px-4 py-3">Archived At</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {isLoading ? (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-muted-foreground">
                    Loading DLQ records...
                  </td>
                </tr>
              ) : filtered.length === 0 ? (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-muted-foreground">
                    No dead-letter records found.
                  </td>
                </tr>
              ) : (
                filtered.map((record) => (
                  <tr key={record.id} className="hover:bg-surface-raised/40 transition-colors">
                    <td className="px-4 py-3">
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-bold ${
                          record.status === 'ARCHIVED'
                            ? 'bg-rose-500/10 text-rose-400 border border-rose-500/30'
                            : record.status === 'REPLAY_QUEUED'
                            ? 'bg-amber-500/10 text-amber-300 border border-amber-500/30'
                            : record.status === 'REPLAYED'
                            ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/30'
                            : 'bg-muted/30 text-muted-foreground border border-border'
                        }`}
                      >
                        {record.status}
                      </span>
                    </td>
                    <td className="px-4 py-3 font-mono text-foreground">{record.originalMessageId}</td>
                    <td className="px-4 py-3 text-muted-foreground max-w-xs truncate">
                      <span className="font-semibold text-foreground/80">{record.exchangeName}</span>
                      <span className="text-[10px] text-muted-foreground block">{record.routingKey}</span>
                    </td>
                    <td className="px-4 py-3 text-muted-foreground max-w-xs truncate" title={record.failureReason}>
                      {record.failureReason}
                    </td>
                    <td className="px-4 py-3 text-muted-foreground whitespace-nowrap">
                      {new Date(record.createdAt).toLocaleString()}
                    </td>
                    <td className="px-4 py-3 text-right whitespace-nowrap space-x-1.5">
                      <button
                        onClick={() => handleInspect(record.id)}
                        disabled={isInspecting}
                        className="px-2 py-1 rounded border border-border hover:bg-surface-raised disabled:opacity-50 text-[11px] font-medium text-foreground transition-all inline-flex items-center gap-1"
                      >
                        <Eye className="w-3 h-3" />
                        {isInspecting ? 'Inspecting...' : 'Inspect'}
                      </button>
                      {record.status === 'ARCHIVED' && (
                        <>
                          <button
                            onClick={() => {
                              setReplayingRecord(record);
                              setReplayReason('');
                            }}
                            className="px-2 py-1 rounded border border-emerald-500/40 text-emerald-400 hover:bg-emerald-500/10 text-[11px] font-semibold transition-all"
                          >
                            Replay
                          </button>
                          <button
                            onClick={() => {
                              setDiscardingRecord(record);
                              setDiscardReason('');
                            }}
                            className="px-2 py-1 rounded border border-rose-500/40 text-rose-400 hover:bg-rose-500/10 text-[11px] font-semibold transition-all"
                          >
                            Discard
                          </button>
                        </>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Inspect Modal */}
      {inspectData && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="bg-surface border border-border rounded-xl max-w-2xl w-full p-6 space-y-4 shadow-xl">
            <div className="flex items-center justify-between border-b border-border pb-3">
              <div className="flex items-center gap-2">
                <ShieldCheck className="w-5 h-5 text-emerald-400" />
                <h3 className="text-base font-bold text-foreground">Verified Decrypted Payload</h3>
              </div>
              <button
                onClick={() => setInspectData(null)}
                className="text-xs text-muted-foreground hover:text-foreground"
              >
                Close
              </button>
            </div>
            <div className="text-xs space-y-2">
              <div className="flex items-center gap-2 text-muted-foreground">
                <span>SHA-256 Digest:</span>
                <span className="font-mono text-foreground font-semibold text-[10px] bg-surface-raised px-1.5 py-0.5 rounded">
                  {inspectData.payloadSha256}
                </span>
                <span className="text-emerald-400 font-bold text-[10px]">Verified Authenticated</span>
              </div>
              <div className="text-[11px] text-muted-foreground">
                Sensitive keys have been recursively redacted for privacy protection.
              </div>
            </div>
            <pre className="p-3 rounded-lg border border-border bg-surface-raised font-mono text-xs overflow-auto max-h-80 text-foreground">
              {JSON.stringify(inspectData.redactedPayload, null, 2)}
            </pre>
            <div className="flex justify-end">
              <button
                onClick={() => setInspectData(null)}
                className="px-4 py-1.5 rounded-lg bg-surface-raised border border-border text-xs font-medium hover:bg-surface"
              >
                Done
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Replay Modal */}
      {replayingRecord && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="bg-surface border border-border rounded-xl max-w-md w-full p-6 space-y-4 shadow-xl">
            <h3 className="text-base font-bold text-foreground flex items-center gap-2">
              <RotateCcw className="w-5 h-5 text-emerald-400" />
              Replay Dead-Letter Message
            </h3>
            <p className="text-xs text-muted-foreground">
              Stages a fresh transactional outbox event with a new UUID and current CloudEvents timestamp. Replay justification is mandatory:
            </p>
            <textarea
              rows={3}
              placeholder="e.g. Worker bug patched, upstream network recovered."
              value={replayReason}
              onChange={(e) => setReplayReason(e.target.value)}
              className="w-full p-2.5 rounded-lg border border-border bg-surface-raised text-xs focus:outline-none focus:ring-1 focus:ring-primary text-foreground"
            />
            <div className="flex justify-end gap-2">
              <button
                disabled={actionLoading}
                onClick={() => setReplayingRecord(null)}
                className="px-3 py-1.5 rounded-lg border border-border text-xs font-medium hover:bg-surface-raised"
              >
                Cancel
              </button>
              <button
                disabled={actionLoading || !replayReason.trim()}
                onClick={handleConfirmReplay}
                className="px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold disabled:opacity-50"
              >
                {actionLoading ? 'Replaying...' : 'Confirm Replay'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Discard Modal */}
      {discardingRecord && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="bg-surface border border-border rounded-xl max-w-md w-full p-6 space-y-4 shadow-xl">
            <h3 className="text-base font-bold text-foreground flex items-center gap-2">
              <Trash2 className="w-5 h-5 text-rose-400" />
              Discard Poison Message
            </h3>
            <p className="text-xs text-muted-foreground">
              Transitions record to terminal DISCARDED state. Discard justification is mandatory:
            </p>
            <textarea
              rows={3}
              placeholder="e.g. Malformed schema, irreparable data."
              value={discardReason}
              onChange={(e) => setDiscardReason(e.target.value)}
              className="w-full p-2.5 rounded-lg border border-border bg-surface-raised text-xs focus:outline-none focus:ring-1 focus:ring-primary text-foreground"
            />
            <div className="flex justify-end gap-2">
              <button
                disabled={actionLoading}
                onClick={() => setDiscardingRecord(null)}
                className="px-3 py-1.5 rounded-lg border border-border text-xs font-medium hover:bg-surface-raised"
              >
                Cancel
              </button>
              <button
                disabled={actionLoading || !discardReason.trim()}
                onClick={handleConfirmDiscard}
                className="px-3 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-500 text-white text-xs font-semibold disabled:opacity-50"
              >
                {actionLoading ? 'Discarding...' : 'Confirm Discard'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default DlqRecordsPage;


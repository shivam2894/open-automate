import React, { useState } from 'react';
import { Download, RefreshCw, ShieldCheck, AlertTriangle, CheckCircle2, Send } from 'lucide-react';
import type {
  AgentDiagnosticsReport,
  ErrorReportRequest,
  ErrorReportResponse,
  LocalErrorLogEntry,
} from '../types';

interface DiagnosticsScreenProps {
  diagnostics: AgentDiagnosticsReport | null;
  errorLog?: LocalErrorLogEntry[];
  serverUrl?: string;
  onRefresh: () => Promise<void>;
  onExport: () => Promise<{ savedPath: string | null; redacted: boolean }>;
  onSendErrorReport?: (req: ErrorReportRequest) => Promise<ErrorReportResponse>;
}

export const DiagnosticsScreen: React.FC<DiagnosticsScreenProps> = ({
  diagnostics,
  errorLog = [],
  serverUrl = 'https://egov-oam.pune.cdac.in',
  onRefresh,
  onExport,
  onSendErrorReport,
}) => {
  const [exportMsg, setExportMsg] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [sendingId, setSendingId] = useState<string | null>(null);
  const [reportFeedback, setReportFeedback] = useState<Record<string, string>>({});

  const handleSendLoggedError = async (entry: LocalErrorLogEntry) => {
    if (!onSendErrorReport) return;
    setSendingId(entry.id);
    try {
      const res = await onSendErrorReport({
        id: entry.id,
        serverUrl: entry.serverUrl || serverUrl,
        action: entry.action,
        friendlyMessage: entry.friendlyMessage,
        rawError: entry.rawError,
        occurredAt: entry.occurredAt,
      });
      setReportFeedback((prev) => ({ ...prev, [entry.id]: `Sent (Ref: ${res.id.slice(0, 8)})` }));
    } catch (err) {
      setReportFeedback((prev) => ({
        ...prev,
        [entry.id]: err instanceof Error ? err.message : 'Failed to send report',
      }));
    } finally {
      setSendingId(null);
    }
  };

  const handleExport = async () => {
    setError(null);
    setExportMsg(null);
    try {
      const res = await onExport();
      if (res.savedPath) {
        setExportMsg(`Redacted diagnostic bundle saved to ${res.savedPath}`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Diagnostic export failed.');
    }
  };

  if (!diagnostics) {
    return (
      <div className="p-5 rounded-2xl bg-surface border border-border text-xs text-muted-foreground">
        Loading diagnostics...
      </div>
    );
  }

  return (
    <div className="space-y-5 max-w-3xl">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-foreground">Diagnostics</h2>
          <p className="text-xs text-muted-foreground mt-1">
            System health and redacted diagnostics. Pairing tokens, passwords, and session credentials are never included.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => void onRefresh()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-medium border border-border bg-surface hover:bg-surface-raised text-foreground transition-colors"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Refresh
          </button>
          <button
            type="button"
            onClick={() => void handleExport()}
            className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:opacity-90 transition-all duration-150 active:scale-[0.98]"
          >
            <Download className="w-3.5 h-3.5" />
            Export Redacted Diagnostics
          </button>
        </div>
      </div>

      {error && (
        <div role="alert" className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/30 text-xs text-rose-300 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {exportMsg && (
        <div role="status" className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-xs text-emerald-300 flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>{exportMsg}</span>
        </div>
      )}

      <div className="p-5 rounded-2xl bg-surface border border-border grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
        <DiagItem label="Agent Version" value={`v${diagnostics.agentVersion} (Protocol ${diagnostics.protocolVersion})`} />
        <DiagItem label="Connection State" value={diagnostics.connectionState} />
        <DiagItem label="Last Heartbeat" value={diagnostics.lastHeartbeatAt || 'None'} />
        <DiagItem label="Credential Store" value={`${diagnostics.credentialStoreType} (${diagnostics.credentialPresent ? 'Present' : 'Not present'})`} />
        <DiagItem label="Browser Readiness" value={diagnostics.installedBrowsers.length > 0 ? diagnostics.installedBrowsers.join(', ') : 'None installed'} />
        <DiagItem label="State Directory Health" value={`${diagnostics.stateDirHealthy ? 'Healthy' : 'Missing/Unwritable'} (${diagnostics.stateDir})`} />
      </div>

      {diagnostics.suggestions.length > 0 && (
        <div className="p-4 rounded-2xl bg-surface border border-border space-y-2">
          <div className="text-xs font-semibold text-foreground flex items-center gap-1.5">
            <ShieldCheck className="w-4 h-4 text-cyan" />
            Suggested Corrective Actions
          </div>
          <ul className="list-disc pl-5 space-y-1 text-xs text-muted-foreground">
            {diagnostics.suggestions.map((s) => (
              <li key={s}>{s}</li>
            ))}
          </ul>
        </div>
      )}

      <div className="p-4 rounded-2xl bg-surface border border-border space-y-2.5">
        <div className="text-xs font-semibold text-foreground">App Error Log &amp; Admin Reporting</div>
        {errorLog.length === 0 ? (
          <p className="text-xs text-muted-foreground">No desktop application errors logged.</p>
        ) : (
          <div className="space-y-2 max-h-64 overflow-y-auto">
            {errorLog.map((entry) => (
              <div key={entry.id} className="p-3 rounded-xl bg-background border border-border space-y-1.5 text-xs">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-semibold text-foreground">{entry.action}</span>
                  <span className="text-[11px] text-muted-foreground">{entry.occurredAt}</span>
                </div>
                <p className="text-rose-300 text-[11px]">{entry.friendlyMessage}</p>
                <details className="text-[10px] text-muted-foreground">
                  <summary className="cursor-pointer hover:text-foreground">Technical details</summary>
                  <pre className="mt-1 p-2 rounded bg-surface border border-border whitespace-pre-wrap break-all font-mono">
                    {entry.rawError}
                  </pre>
                </details>
                {onSendErrorReport && (
                  <div className="pt-1 flex items-center justify-between gap-2">
                    {entry.reportedAt || reportFeedback[entry.id] ? (
                      <span className="text-[11px] text-emerald-400">
                        {reportFeedback[entry.id] || `Reported at ${entry.reportedAt}`}
                      </span>
                    ) : (
                      <button
                        type="button"
                        disabled={sendingId === entry.id}
                        onClick={() => void handleSendLoggedError(entry)}
                        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-[11px] font-medium bg-primary/15 text-primary border border-primary/30 hover:bg-primary/25 disabled:opacity-50"
                      >
                        <Send className="w-3 h-3" />
                        {sendingId === entry.id ? 'Sending...' : 'Send Error Report to Admin'}
                      </button>
                    )}
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="p-4 rounded-2xl bg-surface border border-border space-y-2">
        <div className="text-xs font-semibold text-foreground">Recent Masked Errors</div>
        {diagnostics.recentErrors.length === 0 ? (
          <p className="text-xs text-muted-foreground">No recent daemon errors recorded.</p>
        ) : (
          <div className="space-y-1.5 max-h-48 overflow-y-auto">
            {diagnostics.recentErrors.map((err, i) => (
              <div key={`${err.timestamp}-${i}`} className="p-2.5 rounded-lg bg-background border border-border text-[11px] font-mono">
                <span className="text-muted-foreground">{err.timestamp} [{err.source}] </span>
                <span className="text-rose-300">{err.message}</span>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};

const DiagItem: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div>
    <div className="text-muted-foreground">{label}</div>
    <div className="font-mono text-foreground break-all mt-0.5">{value}</div>
  </div>
);

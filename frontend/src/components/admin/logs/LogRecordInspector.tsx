import React, { useState, useEffect } from 'react';
import {
  X,
  Copy,
  Check,
  Filter,
  Code,
  AlertCircle,
  Compass,
  FileText,
  Clock,
  ExternalLink,
} from 'lucide-react';
import { LogEntry } from '../../../types/logs';
import { formatFullDateTime } from '../../../utils/logFormatters';
import { copyToClipboard } from '../../../utils/clipboard';

interface LogRecordInspectorProps {
  entry: LogEntry | null;
  onClose: () => void;
  onFilterByCorrelationId?: (corrId: string) => void;
  onFilterByExecutionId?: (execId: string) => void;
  onFilterByLogger?: (logger: string) => void;
  onViewContext?: (entry: LogEntry) => void;
}

export const LogRecordInspector: React.FC<LogRecordInspectorProps> = ({
  entry,
  onClose,
  onFilterByCorrelationId,
  onFilterByExecutionId,
  onFilterByLogger,
  onViewContext,
}) => {
  const [copiedField, setCopiedField] = useState<string | null>(null);
  const [copyError, setCopyError] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<'overview' | 'stackTrace' | 'json'>('overview');

  // Handle Escape key to close inspector
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [onClose]);

  if (!entry) {
    return null;
  }

  const handleCopy = async (text: string, fieldName: string) => {
    setCopyError(null);
    const res = await copyToClipboard(text);
    if (res.success) {
      setCopiedField(fieldName);
      setTimeout(() => setCopiedField(null), 2000);
    } else {
      setCopyError(`Failed to copy ${fieldName} to clipboard`);
      setTimeout(() => setCopyError(null), 3000);
    }
  };

  const getSeverityBadgeClass = (level: string) => {
    switch (level?.toUpperCase()) {
      case 'ERROR':
      case 'FATAL':
        return 'bg-red-500/20 text-red-700 dark:text-red-300 border-red-500/40 shadow-red-500/10 shadow-sm';
      case 'WARN':
        return 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border-amber-500/40 shadow-amber-500/10 shadow-sm';
      case 'INFO':
        return 'bg-sky-500/20 text-sky-700 dark:text-sky-300 border-sky-500/40 shadow-sky-500/10 shadow-sm';
      case 'DEBUG':
        return 'bg-surface-raised text-foreground/85 border-border';
      case 'TRACE':
      default:
        return 'bg-card text-muted-foreground border-border';
    }
  };

  const hasException = Boolean(entry.exception || entry.stackTrace);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Log Record Inspector"
      className="fixed inset-0 z-50 flex items-center justify-center p-3 sm:p-6 bg-black/70 backdrop-blur-md animate-in fade-in duration-200"
      onClick={onClose}
    >
      <div
        className="bg-card border border-slate-750 rounded-2xl shadow-2xl flex flex-col w-full max-w-4xl max-h-[90vh] overflow-hidden animate-in zoom-in-95 duration-200"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Modal Header */}
        <div className="px-6 py-4 border-b border-border bg-surface/60 flex items-center justify-between shrink-0">
          <div className="flex items-center gap-3 min-w-0">
            <span
              className={`px-2.5 py-1 rounded-lg text-xs font-mono font-bold border ${getSeverityBadgeClass(
                entry.level
              )}`}
            >
              {entry.level}
            </span>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h2 className="text-base font-bold text-foreground tracking-tight truncate">
                  Log Event Details
                </h2>
                <span className="px-2 py-0.5 rounded text-[11px] font-mono bg-surface-raised border border-border text-foreground/85">
                  {entry.source}
                </span>
                {entry.appName && (
                  <span className="text-xs text-muted-foreground font-mono hidden sm:inline">
                    {entry.appName} {entry.appVersion ? `v${entry.appVersion}` : ''}
                  </span>
                )}
              </div>
              <p className="text-xs text-muted-foreground font-mono mt-0.5 flex items-center gap-1.5">
                <Clock className="w-3 h-3 text-muted-foreground" />
                <span>{formatFullDateTime(entry.timestamp)}</span>
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0 ml-4">
            <button
              type="button"
              onClick={onClose}
              aria-label="Close Inspector"
              title="Close Inspector (Esc)"
              className="p-2 rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Diagnostic Actions & View Tabs Bar */}
        <div className="px-6 py-2.5 bg-surface/60 border-b border-border flex items-center justify-between flex-wrap gap-2 text-xs shrink-0">
          {/* Tabs Switcher */}
          <div className="flex items-center bg-card border border-border rounded-xl p-0.5">
            <button
              type="button"
              onClick={() => setActiveTab('overview')}
              className={`flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-medium transition-all ${
                activeTab === 'overview'
                  ? 'bg-brand-500 text-white shadow-sm'
                  : 'text-muted-foreground hover:text-foreground'
              }`}
            >
              <FileText className="w-3.5 h-3.5" />
              <span>Overview</span>
            </button>

            {hasException && (
              <button
                type="button"
                onClick={() => setActiveTab('stackTrace')}
                className={`flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-medium transition-all ${
                  activeTab === 'stackTrace'
                    ? 'bg-red-600 text-white shadow-sm'
                    : 'text-red-400 hover:text-red-800 dark:text-red-200'
                }`}
              >
                <AlertCircle className="w-3.5 h-3.5" />
                <span>Stack Trace</span>
              </button>
            )}

            <button
              type="button"
              onClick={() => setActiveTab('json')}
              className={`flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-medium transition-all ${
                activeTab === 'json'
                  ? 'bg-surface-raised text-foreground shadow-sm'
                  : 'text-muted-foreground hover:text-foreground'
              }`}
            >
              <Code className="w-3.5 h-3.5" />
              <span>Raw JSON</span>
            </button>
          </div>

          {/* Quick Action Buttons */}
          <div className="flex items-center gap-1.5 flex-wrap">
            <button
              type="button"
              onClick={() => handleCopy(JSON.stringify(entry, null, 2), 'json')}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-surface-raised/80 hover:bg-surface-raised text-foreground/85 border border-border text-xs transition-colors"
              title="Copy entire log event as JSON"
            >
              {copiedField === 'json' ? (
                <Check className="w-3.5 h-3.5 text-emerald-400" />
              ) : (
                <Copy className="w-3.5 h-3.5 text-muted-foreground" />
              )}
              <span>{copiedField === 'json' ? 'Copied' : 'Copy JSON'}</span>
            </button>

            {onViewContext && (
              <button
                type="button"
                onClick={() => onViewContext(entry)}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-brand-500/15 hover:bg-brand-500/25 text-brand-700 dark:text-brand-300 border border-brand-500/30 text-xs transition-colors"
                title="Inspect surrounding events before and after this timestamp"
              >
                <Compass className="w-3.5 h-3.5" />
                <span>View Context</span>
              </button>
            )}

            {entry.correlationId && onFilterByCorrelationId && (
              <button
                type="button"
                onClick={() => onFilterByCorrelationId(entry.correlationId!)}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-purple-500/15 hover:bg-purple-500/25 text-purple-700 dark:text-purple-300 border border-purple-500/30 text-xs transition-colors"
                title="Filter all events matching this Correlation ID across subsystems"
              >
                <Filter className="w-3.5 h-3.5" />
                <span>Trace Correlation</span>
              </button>
            )}

            {entry.executionId && onFilterByExecutionId && (
              <button
                type="button"
                onClick={() => onFilterByExecutionId(entry.executionId!)}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-500/15 hover:bg-indigo-500/25 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30 text-xs transition-colors"
                title="Filter all events recorded during this Test Execution"
              >
                <Filter className="w-3.5 h-3.5" />
                <span>Filter Execution</span>
              </button>
            )}
          </div>
        </div>

        {/* Copy Error Banner */}
        {copyError && (
          <div className="px-6 py-2 bg-red-950/60 border-b border-red-800 text-red-700 dark:text-red-300 text-xs flex items-center justify-between">
            <span>{copyError}</span>
            <button
              type="button"
              onClick={() => setCopyError(null)}
              className="text-red-400 hover:text-foreground underline text-xs"
            >
              Dismiss
            </button>
          </div>
        )}

        {/* Modal Scrollable Body */}
        <div className="flex-1 overflow-y-auto p-6 space-y-6">
          {activeTab === 'overview' && (
            <>
              {/* Message Block */}
              <div>
                <div className="flex items-center justify-between text-xs font-semibold text-muted-foreground mb-2">
                  <span className="uppercase tracking-wider">Log Message</span>
                  <button
                    type="button"
                    onClick={() => handleCopy(entry.message, 'message')}
                    className="text-xs text-muted-foreground hover:text-foreground flex items-center gap-1 transition-colors"
                  >
                    {copiedField === 'message' ? (
                      <>
                        <Check className="w-3.5 h-3.5 text-emerald-400" />
                        <span className="text-emerald-400">Copied</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" />
                        <span>Copy Message</span>
                      </>
                    )}
                  </button>
                </div>
                <div className="p-4 rounded-xl bg-surface border border-border text-sm text-foreground font-mono break-words whitespace-pre-wrap leading-relaxed select-text shadow-inner">
                  {entry.message}
                </div>
              </div>

              {/* Exception Banner if Present */}
              {hasException && (
                <div className="p-4 rounded-xl bg-red-950/30 border border-red-800/60 flex items-start gap-3">
                  <div className="p-2 rounded-lg bg-red-500/20 text-red-400 shrink-0">
                    <AlertCircle className="w-5 h-5" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <h4 className="text-sm font-bold text-red-700 dark:text-red-300 font-mono truncate">
                        {entry.exception || 'Application Exception'}
                      </h4>
                      <button
                        type="button"
                        onClick={() => setActiveTab('stackTrace')}
                        className="text-xs text-red-400 hover:text-foreground font-medium underline flex items-center gap-1 shrink-0"
                      >
                        <span>View Full Stack Trace</span>
                        <ExternalLink className="w-3 h-3" />
                      </button>
                    </div>
                    {entry.exceptionMessage && (
                      <p className="text-xs text-red-800 dark:text-red-200 mt-1 font-mono break-words">
                        {entry.exceptionMessage}
                      </p>
                    )}
                  </div>
                </div>
              )}

              {/* Structured Metadata Fields Grid */}
              <div>
                <div className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-2.5">
                  Metadata Fields
                </div>
                <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs font-mono">
                  {/* Timestamp */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between gap-2">
                    <span className="text-muted-foreground font-sans">Timestamp</span>
                    <div className="flex flex-col items-end">
                      <span className="text-foreground select-all font-semibold" title={entry.timestamp}>
                        {formatFullDateTime(entry.timestamp)}
                      </span>
                      <span className="text-[10px] text-muted-foreground select-all">
                        {entry.timestamp}
                      </span>
                    </div>
                  </div>

                  {/* Logger */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between gap-2">
                    <span className="text-muted-foreground font-sans">Logger</span>
                    <div className="flex items-center gap-1.5 min-w-0">
                      <span className="text-foreground/85 truncate" title={entry.logger}>
                        {entry.logger}
                      </span>
                      {onFilterByLogger && (
                        <button
                          type="button"
                          onClick={() => onFilterByLogger(entry.logger)}
                          className="p-1 rounded text-muted-foreground hover:text-brand-400 hover:bg-surface-raised shrink-0"
                          title="Filter logs by this logger"
                        >
                          <Filter className="w-3 h-3" />
                        </button>
                      )}
                    </div>
                  </div>

                  {/* Thread Name */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between">
                    <span className="text-muted-foreground font-sans">Thread</span>
                    <span className="text-foreground/85 truncate">{entry.threadName || '—'}</span>
                  </div>

                  {/* Node ID */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between">
                    <span className="text-muted-foreground font-sans">Cluster Node</span>
                    <span className="text-foreground/85">{entry.nodeId || '—'}</span>
                  </div>

                  {/* Correlation ID */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between gap-2">
                    <span className="text-muted-foreground font-sans">Correlation ID</span>
                    <div className="flex items-center gap-1.5">
                      <span className="text-purple-700 dark:text-purple-300 select-all font-semibold">
                        {entry.correlationId || '—'}
                      </span>
                      {entry.correlationId && (
                        <button
                          type="button"
                          onClick={() => handleCopy(entry.correlationId!, 'corr')}
                          className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                          title="Copy Correlation ID"
                        >
                          {copiedField === 'corr' ? (
                            <Check className="w-3 h-3 text-emerald-400" />
                          ) : (
                            <Copy className="w-3 h-3" />
                          )}
                        </button>
                      )}
                    </div>
                  </div>

                  {/* Execution ID */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between gap-2">
                    <span className="text-muted-foreground font-sans">Execution ID</span>
                    <div className="flex items-center gap-1.5">
                      <span className="text-indigo-700 dark:text-indigo-300 select-all font-semibold">
                        {entry.executionId || '—'}
                      </span>
                      {entry.executionId && (
                        <button
                          type="button"
                          onClick={() => handleCopy(entry.executionId!, 'exec')}
                          className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised"
                          title="Copy Execution ID"
                        >
                          {copiedField === 'exec' ? (
                            <Check className="w-3 h-3 text-emerald-400" />
                          ) : (
                            <Copy className="w-3 h-3" />
                          )}
                        </button>
                      )}
                    </div>
                  </div>

                  {/* Project ID */}
                  {entry.projectId && (
                    <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between">
                      <span className="text-muted-foreground font-sans">Project ID</span>
                      <span className="text-brand-700 dark:text-brand-300 select-all">{entry.projectId}</span>
                    </div>
                  )}

                  {/* Suite ID */}
                  {entry.suiteId && (
                    <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between">
                      <span className="text-muted-foreground font-sans">Suite ID</span>
                      <span className="text-foreground/85 select-all">{entry.suiteId}</span>
                    </div>
                  )}

                  {/* Test Case ID */}
                  {entry.testCaseId && (
                    <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between">
                      <span className="text-muted-foreground font-sans">Test Case ID</span>
                      <span className="text-foreground/85 select-all">{entry.testCaseId}</span>
                    </div>
                  )}

                  {/* Application Info */}
                  <div className="p-3 rounded-xl border border-border bg-surface/80 flex items-center justify-between">
                    <span className="text-muted-foreground font-sans">Application</span>
                    <span className="text-foreground/85">
                      {entry.appName} {entry.appVersion ? `v${entry.appVersion}` : ''}
                    </span>
                  </div>
                </div>
              </div>
            </>
          )}

          {activeTab === 'stackTrace' && (
            <div className="space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-sm font-bold text-red-700 dark:text-red-300 font-mono">
                    {entry.exception || 'Diagnostic Stack Trace'}
                  </h3>
                  {entry.exceptionMessage && (
                    <p className="text-xs text-red-800 dark:text-red-200/90 font-mono mt-0.5">
                      {entry.exceptionMessage}
                    </p>
                  )}
                </div>

                {entry.stackTrace && (
                  <button
                    type="button"
                    onClick={() => handleCopy(entry.stackTrace!, 'trace')}
                    className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-red-950/80 hover:bg-red-900/80 text-red-800 dark:text-red-200 border border-red-800/80 text-xs font-mono transition-colors shadow"
                  >
                    {copiedField === 'trace' ? (
                      <>
                        <Check className="w-3.5 h-3.5 text-emerald-400" />
                        <span className="text-emerald-400">Copied Trace</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" />
                        <span>Copy Trace</span>
                      </>
                    )}
                  </button>
                )}
              </div>

              {entry.stackTrace ? (
                <div className="rounded-xl border border-red-900/50 bg-surface p-4 overflow-hidden shadow-inner">
                  <pre className="text-xs text-red-700 dark:text-red-300/95 font-mono leading-relaxed whitespace-pre-wrap break-words select-text max-h-[55vh] overflow-y-auto">
                    {entry.stackTrace}
                  </pre>
                </div>
              ) : (
                <div className="p-8 text-center text-muted-foreground font-sans">
                  No stack trace recorded for this event.
                </div>
              )}
            </div>
          )}

          {activeTab === 'json' && (
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                  Complete Serialized Event Payload
                </span>
                <button
                  type="button"
                  onClick={() => handleCopy(JSON.stringify(entry, null, 2), 'rawJson')}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground border border-border text-xs transition-colors"
                >
                  {copiedField === 'rawJson' ? (
                    <>
                      <Check className="w-3.5 h-3.5 text-emerald-400" />
                      <span className="text-emerald-400">Copied JSON</span>
                    </>
                  ) : (
                    <>
                      <Copy className="w-3.5 h-3.5" />
                      <span>Copy JSON</span>
                    </>
                  )}
                </button>
              </div>

              <div className="rounded-xl border border-border bg-surface p-4 font-mono text-xs shadow-inner">
                <pre className="overflow-x-auto text-emerald-700 dark:text-emerald-300/90 whitespace-pre leading-relaxed select-text max-h-[55vh] overflow-y-auto">
                  {JSON.stringify(entry, null, 2)}
                </pre>
              </div>
            </div>
          )}
        </div>

        {/* Modal Footer */}
        <div className="px-6 py-3 border-t border-border bg-surface/60 flex items-center justify-between text-xs text-muted-foreground shrink-0">
          <span className="font-mono text-[11px] text-muted-foreground">
            ID: {entry.id}
          </span>
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-1.5 rounded-xl bg-surface-raised hover:bg-surface-raised text-foreground font-medium transition-colors"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};

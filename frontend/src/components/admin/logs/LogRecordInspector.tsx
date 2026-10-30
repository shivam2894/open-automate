import React, { useState, useEffect } from 'react';
import {
  X,
  Copy,
  Check,
  Filter,
  ChevronDown,
  ChevronRight,
  Code,
  AlertCircle,
  Compass,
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
  const [isStackTraceExpanded, setIsStackTraceExpanded] = useState(true);
  const [isRawJsonExpanded, setIsRawJsonExpanded] = useState(false);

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
        return 'bg-red-500/20 text-red-300 border-red-500/40';
      case 'WARN':
        return 'bg-amber-500/20 text-amber-300 border-amber-500/40';
      case 'INFO':
        return 'bg-sky-500/20 text-sky-300 border-sky-500/40';
      case 'DEBUG':
        return 'bg-slate-800 text-slate-300 border-slate-700';
      case 'TRACE':
      default:
        return 'bg-slate-900 text-slate-400 border-slate-800';
    }
  };

  return (
    <aside
      role="region"
      aria-label="Log Record Inspector"
      className="w-full md:w-96 lg:w-[480px] border-l border-slate-800 bg-slate-900/95 shadow-2xl flex flex-col z-20 overflow-hidden animate-slideLeft"
    >
      {/* Header */}
      <div className="p-4 border-b border-slate-800 flex items-center justify-between bg-slate-950/60">
        <div className="flex items-center gap-2.5">
          <span
            className={`px-2 py-0.5 rounded text-xs font-mono font-bold border ${getSeverityBadgeClass(
              entry.level
            )}`}
          >
            {entry.level}
          </span>
          <span className="text-xs font-medium text-slate-400 font-mono">
            {entry.source}
          </span>
        </div>

        <button
          type="button"
          onClick={onClose}
          aria-label="Close Inspector"
          className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
          title="Close Inspector (Esc)"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      {/* Quick Diagnostic Actions Bar */}
      <div className="px-4 py-2 bg-slate-950/40 border-b border-slate-800/80 flex items-center flex-wrap gap-1.5 text-xs">
        <button
          type="button"
          onClick={() => handleCopy(JSON.stringify(entry, null, 2), 'json')}
          className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-slate-800/80 hover:bg-slate-800 text-slate-300 border border-slate-700/60 text-[11px] transition-colors"
        >
          {copiedField === 'json' ? (
            <Check className="w-3 h-3 text-emerald-400" />
          ) : (
            <Copy className="w-3 h-3 text-slate-400" />
          )}
          <span>{copiedField === 'json' ? 'Copied' : 'Copy JSON'}</span>
        </button>

        {onViewContext && (
          <button
            type="button"
            onClick={() => onViewContext(entry)}
            className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-brand-500/15 hover:bg-brand-500/25 text-brand-300 border border-brand-500/30 text-[11px] transition-colors"
            title="Inspect surrounding events before and after"
          >
            <Compass className="w-3 h-3" />
            <span>View Context</span>
          </button>
        )}

        {entry.correlationId && onFilterByCorrelationId && (
          <button
            type="button"
            onClick={() => onFilterByCorrelationId(entry.correlationId!)}
            className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-purple-500/15 hover:bg-purple-500/25 text-purple-300 border border-purple-500/30 text-[11px] transition-colors"
            title="Filter all events by this Correlation ID"
          >
            <Filter className="w-3 h-3" />
            <span>Trace Correlation</span>
          </button>
        )}

        {entry.executionId && onFilterByExecutionId && (
          <button
            type="button"
            onClick={() => onFilterByExecutionId(entry.executionId!)}
            className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-indigo-500/15 hover:bg-indigo-500/25 text-indigo-300 border border-indigo-500/30 text-[11px] transition-colors"
            title="Filter all events by this Execution ID"
          >
            <Filter className="w-3 h-3" />
            <span>Filter Execution</span>
          </button>
        )}
      </div>

      {/* Content Area */}
      <div className="flex-1 overflow-y-auto p-4 space-y-4">
        {/* Message Panel */}
        <div>
          <div className="flex items-center justify-between text-xs font-semibold text-slate-400 mb-1.5">
            <span>Message</span>
            <button
              type="button"
              onClick={() => handleCopy(entry.message, 'message')}
              className="text-[11px] text-slate-400 hover:text-slate-200 flex items-center gap-1"
            >
              {copiedField === 'message' ? (
                <>
                  <Check className="w-3 h-3 text-emerald-400" />
                  <span className="text-emerald-400">Copied</span>
                </>
              ) : (
                <>
                  <Copy className="w-3 h-3" />
                  <span>Copy</span>
                </>
              )}
            </button>
          </div>
          <div className="p-3 rounded-xl bg-slate-950 border border-slate-800 text-xs text-slate-200 font-sans break-words whitespace-pre-wrap leading-relaxed select-text">
            {entry.message}
          </div>
        </div>

        {/* Structured Context Fields */}
        <div>
          <div className="text-xs font-semibold text-slate-400 uppercase tracking-wider mb-2">
            Metadata Fields
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-950 divide-y divide-slate-850 text-xs font-mono">
            {/* Timestamp */}
            <div className="p-2.5 flex items-center justify-between gap-2">
              <span className="text-slate-500">Timestamp</span>
              <div className="flex flex-col items-end">
                <span className="text-slate-200 select-all font-semibold" title={entry.timestamp}>
                  {formatFullDateTime(entry.timestamp)}
                </span>
                <span className="text-[10px] text-slate-500 font-mono select-all">
                  {entry.timestamp}
                </span>
              </div>
            </div>

            {/* Logger */}
            <div className="p-2.5 flex items-center justify-between gap-2">
              <span className="text-slate-500">Logger</span>
              <div className="flex items-center gap-1.5 min-w-0">
                <span className="text-slate-300 truncate" title={entry.logger}>
                  {entry.logger}
                </span>
                {onFilterByLogger && (
                  <button
                    type="button"
                    onClick={() => onFilterByLogger(entry.logger)}
                    className="text-slate-500 hover:text-brand-400 shrink-0"
                    title="Filter by this logger"
                  >
                    <Filter className="w-3 h-3" />
                  </button>
                )}
              </div>
            </div>

            {/* Thread Name */}
            {entry.threadName && (
              <div className="p-2.5 flex items-center justify-between">
                <span className="text-slate-500">Thread</span>
                <span className="text-slate-300">{entry.threadName}</span>
              </div>
            )}

            {/* Node ID */}
            {entry.nodeId && (
              <div className="p-2.5 flex items-center justify-between">
                <span className="text-slate-500">Node</span>
                <span className="text-slate-300">{entry.nodeId}</span>
              </div>
            )}

            {/* Correlation ID */}
            {entry.correlationId && (
              <div className="p-2.5 flex items-center justify-between gap-2">
                <span className="text-slate-500">Correlation ID</span>
                <div className="flex items-center gap-1.5">
                  <span className="text-purple-300 select-all">{entry.correlationId}</span>
                  <button
                    type="button"
                    onClick={() => handleCopy(entry.correlationId!, 'corr')}
                    className="text-slate-500 hover:text-white"
                  >
                    {copiedField === 'corr' ? (
                      <Check className="w-3 h-3 text-emerald-400" />
                    ) : (
                      <Copy className="w-3 h-3" />
                    )}
                  </button>
                </div>
              </div>
            )}

            {/* Project ID */}
            {entry.projectId && (
              <div className="p-2.5 flex items-center justify-between">
                <span className="text-slate-500">Project ID</span>
                <span className="text-brand-300 select-all">{entry.projectId}</span>
              </div>
            )}

            {/* Execution ID */}
            {entry.executionId && (
              <div className="p-2.5 flex items-center justify-between gap-2">
                <span className="text-slate-500">Execution ID</span>
                <div className="flex items-center gap-1.5">
                  <span className="text-indigo-300 select-all">{entry.executionId}</span>
                  <button
                    type="button"
                    onClick={() => handleCopy(entry.executionId!, 'exec')}
                    className="text-slate-500 hover:text-white"
                  >
                    {copiedField === 'exec' ? (
                      <Check className="w-3 h-3 text-emerald-400" />
                    ) : (
                      <Copy className="w-3 h-3" />
                    )}
                  </button>
                </div>
              </div>
            )}

            {/* Suite ID */}
            {entry.suiteId && (
              <div className="p-2.5 flex items-center justify-between">
                <span className="text-slate-500">Suite ID</span>
                <span className="text-slate-300 select-all">{entry.suiteId}</span>
              </div>
            )}

            {/* Test Case ID */}
            {entry.testCaseId && (
              <div className="p-2.5 flex items-center justify-between">
                <span className="text-slate-500">Test Case ID</span>
                <span className="text-slate-300 select-all">{entry.testCaseId}</span>
              </div>
            )}

            {/* App Metadata */}
            <div className="p-2.5 flex items-center justify-between">
              <span className="text-slate-500">Application</span>
              <span className="text-slate-300">
                {entry.appName} {entry.appVersion ? `v${entry.appVersion}` : ''}
              </span>
            </div>
          </div>
        </div>

        {/* Exception & Stack Trace Section */}
        {(entry.exception || entry.stackTrace) && (
          <div className="rounded-xl border border-red-900/60 bg-red-950/20 overflow-hidden">
            <button
              type="button"
              onClick={() => setIsStackTraceExpanded((prev) => !prev)}
              className="w-full p-3 flex items-center justify-between text-left text-xs font-semibold text-red-300 bg-red-950/40 hover:bg-red-950/60 transition-colors"
            >
              <div className="flex items-center gap-2">
                <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
                <span>
                  {entry.exception || 'Diagnostic Stack Trace'}
                </span>
              </div>
              {isStackTraceExpanded ? (
                <ChevronDown className="w-4 h-4" />
              ) : (
                <ChevronRight className="w-4 h-4" />
              )}
            </button>

            {isStackTraceExpanded && (
              <div className="p-3 space-y-2 border-t border-red-900/40 font-mono text-xs">
                {entry.exceptionMessage && (
                  <div className="p-2 rounded-lg bg-red-950/60 border border-red-800/40 text-red-200">
                    {entry.exceptionMessage}
                  </div>
                )}

                {entry.stackTrace && (
                  <div className="relative">
                    <button
                      type="button"
                      onClick={() => handleCopy(entry.stackTrace!, 'trace')}
                      className="absolute right-2 top-2 px-2 py-1 rounded bg-slate-900/90 text-slate-300 hover:text-white border border-slate-700 text-[10px] flex items-center gap-1 shadow"
                    >
                      {copiedField === 'trace' ? (
                        <>
                          <Check className="w-2.5 h-2.5 text-emerald-400" />
                          <span className="text-emerald-400">Copied</span>
                        </>
                      ) : (
                        <>
                          <Copy className="w-2.5 h-2.5" />
                          <span>Copy Trace</span>
                        </>
                      )}
                    </button>
                    <pre className="p-3 rounded-lg bg-slate-950 border border-slate-800 text-[11px] text-red-300/90 overflow-x-auto whitespace-pre font-mono leading-relaxed max-h-80 select-text">
                      {entry.stackTrace}
                    </pre>
                  </div>
                )}
              </div>
            )}
          </div>
        )}

        {/* Collapsible Raw JSON */}
        <div className="rounded-xl border border-slate-800 bg-slate-950 overflow-hidden">
          <button
            type="button"
            onClick={() => setIsRawJsonExpanded((prev) => !prev)}
            className="w-full p-2.5 flex items-center justify-between text-left text-xs font-medium text-slate-400 hover:text-slate-200 hover:bg-slate-900 transition-colors"
          >
            <div className="flex items-center gap-2">
              <Code className="w-3.5 h-3.5" />
              <span>Raw Record JSON</span>
            </div>
            {isRawJsonExpanded ? (
              <ChevronDown className="w-3.5 h-3.5" />
            ) : (
              <ChevronRight className="w-3.5 h-3.5" />
            )}
          </button>

          {isRawJsonExpanded && (
            <div className="p-3 border-t border-slate-800 font-mono text-[11px]">
              <pre className="overflow-x-auto text-slate-300 whitespace-pre leading-relaxed select-text">
                {JSON.stringify(entry, null, 2)}
              </pre>
            </div>
          )}
        </div>
      </div>
    </aside>
  );
};

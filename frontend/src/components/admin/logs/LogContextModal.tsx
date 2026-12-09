import React, { useEffect, useState } from 'react';
import { X, Compass, Loader2 } from 'lucide-react';
import { LogEntry } from '../../../types/logs';
import { fetchNearbyEntries } from '../../../api/adminLogs';
import { isAbortError, withAbortSignal } from '../../../utils/abort';
import { getUserFriendlyError } from '../../../utils/errorHandler';
import { formatLogDate, formatLogTime, formatFullDateTime } from '../../../utils/logFormatters';

interface LogContextModalProps {
  targetEntry: LogEntry | null;
  onClose: () => void;
  onSelectEntry: (entry: LogEntry) => void;
}

export const LogContextModal: React.FC<LogContextModalProps> = ({
  targetEntry,
  onClose,
  onSelectEntry,
}) => {
  const [entries, setEntries] = useState<LogEntry[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!targetEntry) return;

    const controller = new AbortController();
    setIsLoading(true);
    setError(null);

    withAbortSignal(controller.signal, () =>
      fetchNearbyEntries(targetEntry.source, targetEntry.timestamp, 10)
    )
      .then((data) => {
        if (!controller.signal.aborted) {
          setEntries(data);
          setIsLoading(false);
        }
      })
      .catch((err) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        setError(getUserFriendlyError(err, 'Unable to load surrounding log context. Please try again.', 'LogContextModal.fetchContext'));
        setIsLoading(false);
      });

    return () => {
      controller.abort();
    };
  }, [targetEntry]);

  // Handle Escape key to close modal
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [onClose]);

  if (!targetEntry) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="context-explorer-title"
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-fadeIn"
    >
      <div className="w-full max-w-4xl max-h-[85vh] rounded-2xl bg-slate-900 border border-slate-800 shadow-2xl flex flex-col overflow-hidden text-left">
        {/* Modal Header */}
        <div className="p-4 border-b border-slate-800 flex items-center justify-between bg-slate-950/60">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-brand-500/10 text-brand-400 border border-brand-500/20">
              <Compass className="w-4 h-4" />
            </div>
            <div>
              <h2 id="context-explorer-title" className="text-sm font-bold text-white">Event Context Explorer</h2>
              <p className="text-xs text-slate-400">
                Surrounding log events around <span className="text-slate-200 font-semibold">{formatFullDateTime(targetEntry.timestamp)}</span> in source "{targetEntry.source}"
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close context modal"
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Content Table */}
        <div className="flex-1 overflow-y-auto p-4 font-mono text-xs">
          {isLoading ? (
            <div className="py-20 flex flex-col items-center justify-center text-slate-400 font-sans">
              <Loader2 className="w-6 h-6 animate-spin text-brand-400 mb-2" />
              <span>Loading surrounding logs...</span>
            </div>
          ) : error ? (
            <div className="p-4 rounded-xl bg-red-950/40 border border-red-800/40 text-red-300 font-sans">
              {error}
            </div>
          ) : (
            <div className="divide-y divide-slate-800 border border-slate-800 rounded-xl bg-slate-950 overflow-hidden">
              {entries.map((entry) => {
                const isTarget = entry.id === targetEntry.id;

                return (
                  <div
                    key={entry.id}
                    onClick={() => {
                      onSelectEntry(entry);
                      onClose();
                    }}
                    className={`p-3 flex items-start gap-3 cursor-pointer transition-colors ${
                      isTarget
                        ? 'bg-brand-500/15 border-l-4 border-brand-400 font-semibold'
                        : 'hover:bg-slate-900/80'
                    }`}
                  >
                    <div className="w-28 text-[11px] whitespace-nowrap pt-0.5 flex flex-col leading-tight">
                      <span className="text-slate-500 text-[10px]">{formatLogDate(entry.timestamp)}</span>
                      <span className="text-slate-200 font-bold">{formatLogTime(entry.timestamp, true)}</span>
                    </div>

                    <div className="w-16 whitespace-nowrap pt-0.5">
                      <span
                        className={`inline-block px-1.5 py-0.2 rounded text-[10px] font-mono ${
                          entry.level === 'ERROR'
                            ? 'bg-red-500/20 text-red-300'
                            : entry.level === 'WARN'
                            ? 'bg-amber-500/20 text-amber-300'
                            : 'bg-sky-500/20 text-sky-300'
                        }`}
                      >
                        {entry.level}
                      </span>
                    </div>

                    <div className="flex-1 min-w-0">
                      <div className="text-slate-300 font-sans text-xs break-all">
                        {entry.message}
                      </div>
                      {entry.exception && (
                        <div className="text-[11px] text-red-400/80 mt-1">
                          Exception: {entry.exception}
                        </div>
                      )}
                    </div>

                    {isTarget && (
                      <span className="px-2 py-0.5 rounded text-[10px] bg-brand-500/20 text-brand-300 border border-brand-500/30 uppercase font-sans font-bold">
                        Target Event
                      </span>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="p-3 border-t border-slate-800 bg-slate-950 flex items-center justify-between text-xs text-slate-400">
          <span>Click any event to inspect its full details.</span>
          <button
            type="button"
            onClick={onClose}
            className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 transition-colors"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};

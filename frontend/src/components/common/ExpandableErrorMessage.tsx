import React, { useState, useEffect } from 'react';
import { AlertCircle, Copy, Check, X } from 'lucide-react';
import { copyToClipboard } from '../../utils/clipboard';

export interface ExpandableErrorMessageProps {
  message: string | null | undefined;
  maxPreviewLength?: number;
  className?: string;
  contextTitle?: string;
}

/**
 * Masks any sensitive tokens/passwords in the error text presentation.
 */
function maskSensitive(text: string): string {
  if (!text) return '';
  return text
    .replace(/(password['"]?\s*[:=]\s*['"])([^'"]+)(['"])/gi, '$1[PROTECTED]$3')
    .replace(/(token['"]?\s*[:=]\s*['"])([^'"]+)(['"])/gi, '$1[PROTECTED]$3');
}

export const ExpandableErrorMessage: React.FC<ExpandableErrorMessageProps> = ({
  message,
  maxPreviewLength = 45,
  className = '',
  contextTitle = 'Failure Diagnostics',
}) => {
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [copied, setCopied] = useState(false);

  // Close modal on Escape
  useEffect(() => {
    if (!isModalOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setIsModalOpen(false);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isModalOpen]);

  if (!message || !message.trim()) return null;

  const sanitized = maskSensitive(message.trim());
  const isLong = sanitized.length > maxPreviewLength;

  if (!isLong) {
    return (
      <div className={`text-xs text-rose-700 dark:text-rose-400 font-mono truncate max-w-[200px] ${className}`} title={sanitized}>
        {sanitized}
      </div>
    );
  }

  const preview = sanitized.substring(0, Math.max(10, maxPreviewLength - 3)).trim() + '...';

  const handleCopy = async () => {
    const res = await copyToClipboard(sanitized);
    if (res.success) {
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    }
  };

  return (
    <>
      <div className={`relative inline-block max-w-full group ${className}`}>
        <button
          type="button"
          onClick={() => setIsModalOpen(true)}
          className="inline-flex items-center gap-1.5 text-left text-xs font-mono text-rose-700 dark:text-rose-400 hover:text-rose-900 dark:hover:text-rose-300 bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 hover:border-rose-500/50 px-2 py-0.5 rounded-md transition-all cursor-pointer focus:outline-none focus:ring-1 focus:ring-rose-500 max-w-full"
          title="Click to view full un-truncated error message"
          aria-label="Click to view full un-truncated error message"
        >
          <AlertCircle className="w-3.5 h-3.5 text-rose-600 dark:text-rose-400 shrink-0" />
          <span className="truncate max-w-[150px] sm:max-w-[190px]">{preview}</span>
          <span className="text-[10px] font-bold text-rose-800 dark:text-rose-300 bg-rose-500/15 px-1 rounded border border-rose-500/30 shrink-0 whitespace-nowrap">
            View Full
          </span>
        </button>

        {/* Hover Tooltip Overlay */}
        <div className="hidden group-hover:block absolute z-[60] bottom-full left-0 mb-2 w-max max-w-md sm:max-w-lg p-3 bg-card border border-border rounded-lg shadow-2xl text-[11px] font-mono text-rose-700 dark:text-rose-300 whitespace-pre-wrap break-words leading-relaxed pointer-events-none animate-fadeIn">
          <div className="font-sans font-bold text-[10px] text-muted-foreground uppercase tracking-wider mb-1">
            Complete Failure Message (Click to copy)
          </div>
          {sanitized}
        </div>
      </div>

      {/* Full Error Dialog Modal */}
      {isModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={contextTitle}
          className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-fadeIn"
          onClick={(e) => {
            if (e.target === e.currentTarget) setIsModalOpen(false);
          }}
        >
          <div className="relative w-full max-w-2xl bg-slate-900 border border-slate-700 rounded-2xl shadow-2xl overflow-hidden flex flex-col text-slate-100 max-h-[85vh]">
            {/* Modal Header */}
            <div className="flex items-center justify-between px-5 py-4 border-b border-slate-800 bg-slate-950/90 shrink-0">
              <div className="flex items-center gap-3 min-w-0">
                <div className="p-2 bg-rose-500/15 text-rose-400 rounded-xl border border-rose-500/25 shrink-0">
                  <AlertCircle className="w-5 h-5" />
                </div>
                <div className="min-w-0">
                  <h3 className="text-base font-bold text-white truncate">{contextTitle}</h3>
                  <p className="text-xs text-slate-400">
                    Complete un-truncated error diagnostics and details
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setIsModalOpen(false)}
                className="p-1.5 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-lg transition-colors shrink-0"
                aria-label="Close error dialog"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Modal Body */}
            <div className="p-5 overflow-y-auto max-h-[55vh]">
              <pre className="font-mono text-xs text-rose-300 bg-slate-950 p-4 rounded-xl border border-rose-950/60 whitespace-pre-wrap break-words leading-relaxed select-text shadow-inner">
                {sanitized}
              </pre>
            </div>

            {/* Modal Footer */}
            <div className="flex items-center justify-end gap-2.5 px-5 py-3.5 border-t border-slate-800 bg-slate-950/90 shrink-0">
              <button
                type="button"
                onClick={handleCopy}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold text-slate-300 bg-slate-800 hover:bg-slate-700 rounded-lg border border-slate-700 transition-colors"
                title="Copy error message to clipboard"
              >
                {copied ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-emerald-400" />
                    <span className="text-emerald-400">Copied!</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5 text-slate-400" />
                    <span>Copy Message</span>
                  </>
                )}
              </button>
              <button
                type="button"
                onClick={() => setIsModalOpen(false)}
                className="px-4 py-1.5 text-xs font-semibold text-white bg-slate-800 hover:bg-slate-700 rounded-lg border border-slate-700 transition-colors shadow-sm"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};

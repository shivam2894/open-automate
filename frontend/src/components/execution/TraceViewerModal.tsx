import React, { useState, useEffect } from 'react';
import {
  X,
  Maximize2,
  Minimize2,
  ExternalLink,
  Download,
  AlertTriangle,
  RefreshCw,
  Activity,
  CheckCircle2,
} from 'lucide-react';
import { api } from '../../api/client';
import { TraceArtifact } from '../../types';

export interface TraceViewerModalProps {
  isOpen: boolean;
  projectId: string;
  executionId?: string;
  testCaseName?: string;
  traceArtifact?: TraceArtifact | null;
  customViewerUrl?: string;
  customDownloadUrl?: string;
  customDownloadFilename?: string;
  sourceType?: 'EXECUTION' | 'EXTERNAL_IMPORT';
  traceSizeFormatted?: string;
  onClose: () => void;
}

export const TraceViewerModal: React.FC<TraceViewerModalProps> = ({
  isOpen,
  projectId,
  executionId,
  testCaseName,
  traceArtifact,
  customViewerUrl,
  customDownloadUrl,
  customDownloadFilename,
  sourceType = 'EXECUTION',
  traceSizeFormatted,
  onClose,
}) => {
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [iframeLoading, setIframeLoading] = useState(true);
  const [iframeError, setIframeError] = useState<string | null>(null);
  const [key, setKey] = useState(0); // For retry reloading

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && isOpen) {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  // Reset loading state when executionId, customViewerUrl, or key changes
  useEffect(() => {
    if (isOpen) {
      setIframeLoading(true);
      setIframeError(null);
    }
  }, [isOpen, executionId, customViewerUrl, key]);

  if (!isOpen) return null;

  const rawFilename = customDownloadFilename || traceArtifact?.filename || 'trace.zip';
  const downloadFilename = rawFilename.endsWith('.zip') ? rawFilename : `${rawFilename}.zip`;

  const downloadUrl = customDownloadUrl
    ? customDownloadUrl
    : executionId
    ? api.getExecutionTraceUrl(projectId, executionId, downloadFilename)
    : '';

  /**
   * Ensures that if a viewerUrl contains a ?trace= parameter, that trace URL
   * starts with http://, https://, or blob: (using window.location.origin if relative).
   * The Playwright Trace Viewer ServiceWorker (sw.bundle.js) requires the trace URL to
   * start with http or blob, otherwise it treats it as a local file (file?path=...)
   * which fails with a 404.
   */
  const ensureAbsoluteTraceViewerUrl = (url: string): string => {
    if (!url || typeof window === 'undefined') return url;
    try {
      const parsed = new URL(url, window.location.origin);
      const traceParam = parsed.searchParams.get('trace');
      if (
        traceParam &&
        !traceParam.startsWith('http://') &&
        !traceParam.startsWith('https://') &&
        !traceParam.startsWith('blob:')
      ) {
        const absoluteTraceUrl = new URL(traceParam, window.location.origin).toString();
        parsed.searchParams.set('trace', absoluteTraceUrl);
        return parsed.pathname + parsed.search + parsed.hash;
      }
      return url;
    } catch {
      return url;
    }
  };

  const rawViewerUrl = customViewerUrl
    ? customViewerUrl
    : executionId
    ? api.getEmbeddedTraceViewerUrl(projectId, executionId, downloadFilename)
    : '';

  const viewerUrl = ensureAbsoluteTraceViewerUrl(rawViewerUrl);

  const isTraceAvailable =
    sourceType === 'EXTERNAL_IMPORT'
      ? Boolean(viewerUrl)
      : !traceArtifact || traceArtifact.status === 'RECORDED';

  const displayTitle =
    testCaseName ||
    (sourceType === 'EXTERNAL_IMPORT'
      ? customDownloadFilename || 'Imported Trace'
      : executionId || 'Trace');

  const formattedSize =
    traceSizeFormatted ||
    (traceArtifact?.fileSizeBytes
      ? `${Math.max(1, Math.round(traceArtifact.fileSizeBytes / 1024))} KB`
      : null);

  const handleRetry = () => {
    setIframeLoading(true);
    setIframeError(null);
    setKey((prev) => prev + 1);
  };

  const handleIframeLoad = () => {
    setIframeLoading(false);
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="trace-viewer-title"
      className="fixed inset-0 z-[70] flex items-center justify-center p-2 sm:p-4 bg-slate-950/80 backdrop-blur-md animate-in fade-in duration-200"
    >
      <div
        className={`bg-slate-900 border border-slate-700/80 rounded-2xl shadow-2xl flex flex-col overflow-hidden transition-all duration-300 ${
          isFullscreen
            ? 'w-full h-full fixed inset-0 rounded-none border-0'
            : 'w-full max-w-[96vw] h-[92vh]'
        }`}
      >
        {/* Header Bar */}
        <div className="flex items-center justify-between px-5 py-3.5 border-b border-slate-800 bg-slate-950/70 shrink-0">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-8 h-8 rounded-lg bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-400 shrink-0">
              <Activity className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h2
                  id="trace-viewer-title"
                  className="text-base font-bold text-white truncate max-w-md sm:max-w-xl"
                  title={displayTitle}
                >
                  Trace: {displayTitle}
                </h2>
                <span className="px-2 py-0.5 text-[10px] font-semibold bg-indigo-950/60 text-indigo-300 border border-indigo-800/60 rounded-full shrink-0">
                  Playwright Trace Viewer v1.48.0
                </span>
                {sourceType === 'EXTERNAL_IMPORT' && (
                  <span className="px-2 py-0.5 text-[10px] font-semibold bg-cyan-950/60 text-cyan-300 border border-cyan-800/60 rounded-full shrink-0">
                    External Import
                  </span>
                )}
                {formattedSize && (
                  <span className="flex items-center gap-1 px-2 py-0.5 text-[10px] font-medium bg-emerald-950/60 text-emerald-400 border border-emerald-800/60 rounded-full shrink-0">
                    <CheckCircle2 className="w-3 h-3" />
                    <span>{formattedSize}</span>
                  </span>
                )}
              </div>
              <p className="text-xs text-slate-400 font-mono truncate">
                {sourceType === 'EXTERNAL_IMPORT'
                  ? 'Source: External Playwright Import'
                  : executionId
                  ? `Execution: ${executionId}`
                  : ''}
              </p>
            </div>
          </div>

          {/* Action buttons */}
          <div className="flex items-center gap-2 shrink-0 ml-4">
            {isTraceAvailable && (
              <>
                <a
                  href={downloadUrl}
                  download={downloadFilename}
                  className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-300 bg-slate-800/80 hover:bg-slate-700 hover:text-white rounded-lg border border-slate-700 transition-colors"
                  title="Download raw trace.zip archive"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">Download ZIP</span>
                </a>

                <a
                  href={viewerUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-indigo-300 bg-indigo-950/50 hover:bg-indigo-900/60 hover:text-white rounded-lg border border-indigo-800/60 transition-colors"
                  title="Open official Trace Viewer in separate browser window"
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">New Tab</span>
                </a>
              </>
            )}

            <button
              type="button"
              onClick={() => setIsFullscreen(!isFullscreen)}
              className="p-1.5 text-slate-400 hover:text-white hover:bg-slate-800 rounded-lg transition-colors"
              title={isFullscreen ? 'Exit Fullscreen' : 'Fullscreen'}
            >
              {isFullscreen ? (
                <Minimize2 className="w-4 h-4" />
              ) : (
                <Maximize2 className="w-4 h-4" />
              )}
            </button>

            <button
              type="button"
              onClick={onClose}
              className="p-1.5 text-slate-400 hover:text-white hover:bg-slate-800 rounded-lg transition-colors ml-1"
              title="Close Trace Viewer (Esc)"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Content Body */}
        <div className="flex-1 relative bg-slate-950 overflow-hidden">
          {!isTraceAvailable ? (
            <div className="flex flex-col items-center justify-center h-full p-8 text-center max-w-lg mx-auto">
              <div className="w-14 h-14 rounded-2xl bg-amber-500/10 border border-amber-500/20 flex items-center justify-center text-amber-400 mb-4">
                <AlertTriangle className="w-7 h-7" />
              </div>
              <h3 className="text-lg font-bold text-white mb-2">Trace Archive Not Retained</h3>
              <p className="text-sm text-slate-400 mb-6 leading-relaxed">
                {traceArtifact?.status === 'DISCARDED'
                  ? 'The test execution completed without failure. Under trace mode ON_FAILURE, traces are automatically discarded on successful runs to preserve disk space.'
                  : traceArtifact?.status === 'DISABLED'
                  ? 'Trace recording was disabled (TraceRecordingMode: OFF) for this execution.'
                  : traceArtifact?.errorMessage
                  ? `Trace capture failed: ${traceArtifact.errorMessage}`
                  : 'No trace archive was retained for this execution.'}
              </p>
              <button
                type="button"
                onClick={onClose}
                className="px-5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 text-sm font-medium rounded-xl transition-colors"
              >
                Back to Report
              </button>
            </div>
          ) : iframeError ? (
            <div className="flex flex-col items-center justify-center h-full p-8 text-center max-w-lg mx-auto">
              <div className="w-14 h-14 rounded-2xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400 mb-4">
                <AlertTriangle className="w-7 h-7" />
              </div>
              <h3 className="text-lg font-bold text-white mb-2">Failed to Load Trace Viewer</h3>
              <p className="text-sm text-slate-400 mb-6 leading-relaxed">{iframeError}</p>
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  onClick={handleRetry}
                  className="flex items-center gap-2 px-5 py-2 bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-semibold rounded-xl transition-colors shadow-lg shadow-indigo-500/20"
                >
                  <RefreshCw className="w-4 h-4" />
                  <span>Retry</span>
                </button>
                <a
                  href={viewerUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex items-center gap-2 px-5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 text-sm font-medium rounded-xl transition-colors"
                >
                  <ExternalLink className="w-4 h-4" />
                  <span>Open in Tab</span>
                </a>
              </div>
            </div>
          ) : (
            <>
              {iframeLoading && (
                <div className="absolute inset-0 z-10 flex flex-col items-center justify-center bg-slate-950/90 backdrop-blur-sm">
                  <div className="relative">
                    <div className="w-12 h-12 rounded-full border-4 border-slate-800 border-t-indigo-500 animate-spin" />
                    <Activity className="w-5 h-5 text-indigo-400 absolute inset-0 m-auto" />
                  </div>
                  <p className="mt-4 text-sm font-medium text-slate-200">
                    Loading Playwright Trace Viewer...
                  </p>
                  <p className="mt-1 text-xs text-slate-500">
                    Parsing DOM snapshots, network recordings, and timeline actions
                  </p>
                </div>
              )}

              <iframe
                key={key}
                src={viewerUrl}
                title="Playwright Trace Viewer"
                onLoad={handleIframeLoad}
                onError={() => {
                  setIframeLoading(false);
                  setIframeError(
                    'Failed to initialize the embedded trace viewer. Ensure the backend and frontend are running.'
                  );
                }}
                className="w-full h-full border-0 bg-slate-950"
                allow="clipboard-read; clipboard-write"
              />
            </>
          )}
        </div>
      </div>
    </div>
  );
};

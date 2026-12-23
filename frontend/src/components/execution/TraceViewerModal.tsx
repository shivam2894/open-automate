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
  HelpCircle,
  Copy,
  Check,
} from 'lucide-react';
import { api } from '../../api/client';
import { TraceArtifact } from '../../types';
import { copyToClipboard } from '../../utils/clipboard';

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
  const [key, setKey] = useState(0);
  const iframeRef = React.useRef<HTMLIFrameElement | null>(null);
  const tracePollTimerRef = React.useRef<number | null>(null); // For retry reloading
  const [showCertHelpModal, setShowCertHelpModal] = useState(false);
  const [helpOsTab, setHelpOsTab] = useState<'windows' | 'mac'>(() =>
    typeof navigator !== 'undefined' && /Mac|iPhone|iPad/i.test(navigator.platform || navigator.userAgent)
      ? 'mac'
      : 'windows'
  );
  const [copiedSnippet, setCopiedSnippet] = useState<string | null>(null);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && isOpen) {
        if (showCertHelpModal) {
          setShowCertHelpModal(false);
        } else {
          onClose();
        }
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, showCertHelpModal, onClose]);

  // Reset loading state when executionId, customViewerUrl, or key changes
  useEffect(() => {
    if (isOpen) {
      setIframeLoading(true);
      setIframeError(null);
    }
    return () => {
      if (tracePollTimerRef.current !== null) {
        window.clearInterval(tracePollTimerRef.current);
        tracePollTimerRef.current = null;
      }
    };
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
    if (tracePollTimerRef.current !== null) {
      window.clearInterval(tracePollTimerRef.current);
      tracePollTimerRef.current = null;
    }

    const isTracePopulated = (): boolean => {
      try {
        const doc = iframeRef.current?.contentDocument;
        if (!doc || !doc.body) return false;
        // Playwright Trace Viewer renders action rows once the trace archive finishes downloading & extracting.
        const entries = doc.querySelectorAll('.list-view-entry, [role="listitem"], [role="treeitem"]');
        if (entries.length > 0) {
          return true;
        }
        // Fallback: if Playwright shows an explicit error banner inside the viewer, reveal it immediately.
        const text = doc.body.innerText || '';
        if (text.includes('Could not load trace') || text.includes('Failed to fetch')) {
          return true;
        }
        return false;
      } catch {
        // Cross-origin iframe fallback: reveal immediately
        return true;
      }
    };

    if (isTracePopulated()) {
      setIframeLoading(false);
      return;
    }

    const startedAt = Date.now();
    const maxWaitMs = 20000;
    tracePollTimerRef.current = window.setInterval(() => {
      if (isTracePopulated() || Date.now() - startedAt >= maxWaitMs) {
        if (tracePollTimerRef.current !== null) {
          window.clearInterval(tracePollTimerRef.current);
          tracePollTimerRef.current = null;
        }
        setIframeLoading(false);
      }
    }, 250);
  };

  const currentOrigin =
    typeof window !== 'undefined' ? window.location.origin : 'https://egov-oam.pune.cdac.in';
  const currentHost =
    typeof window !== 'undefined' ? window.location.hostname : 'egov-oam.pune.cdac.in';

  const windowsPowershellCmd = `[Net.ServicePointManager]::ServerCertificateValidationCallback = { $true }
$req = [Net.HttpWebRequest]::Create("${currentOrigin}")
try { $req.GetResponse().Close() } catch {}
$cert = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2($req.ServicePoint.Certificate)
$store = New-Object System.Security.Cryptography.X509Certificates.X509Store("Root", "CurrentUser")
$store.Open("ReadWrite"); $store.Add($cert); $store.Close()`;

  const macTerminalCmd = `openssl s_client -connect ${currentHost}:443 -servername ${currentHost} </dev/null 2>/dev/null | openssl x509 -out /tmp/openautomate-cert.crt
sudo security add-trusted-cert -d -r trustRoot -k /Library/Keychains/System.keychain /tmp/openautomate-cert.crt`;

  const handleCopyCommand = async (id: string, text: string) => {
    await copyToClipboard(text);
    setCopiedSnippet(id);
    setTimeout(() => setCopiedSnippet((prev) => (prev === id ? null : prev)), 2000);
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="trace-viewer-title"
      className="fixed inset-0 z-[70] flex items-center justify-center p-2 sm:p-4 bg-black/60 backdrop-blur-md animate-in fade-in duration-200"
    >
      <div
        className={`bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl flex flex-col overflow-hidden transition-all duration-300 ${
          isFullscreen
            ? 'w-full h-full fixed inset-0 rounded-none border-0'
            : 'w-full max-w-[96vw] h-[92vh]'
        }`}
      >
        {/* Header Bar */}
        <div className="flex items-center justify-between px-5 py-3.5 border-b border-border bg-surface/70 shrink-0">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-8 h-8 rounded-lg bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-400 shrink-0">
              <Activity className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h2
                  id="trace-viewer-title"
                  className="text-base font-bold text-foreground truncate max-w-md sm:max-w-xl"
                  title={displayTitle}
                >
                  Trace: {displayTitle}
                </h2>
                <span className="px-2 py-0.5 text-[10px] font-semibold bg-indigo-500/10 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 border border-indigo-800/60 rounded-full shrink-0">
                  Playwright Trace Viewer v1.48.0
                </span>
                {sourceType === 'EXTERNAL_IMPORT' && (
                  <span className="px-2 py-0.5 text-[10px] font-semibold bg-cyan-500/10 dark:bg-cyan-950/60 text-cyan-700 dark:text-cyan-300 border border-cyan-800/60 rounded-full shrink-0">
                    External Import
                  </span>
                )}
                {formattedSize && (
                  <span className="flex items-center gap-1 px-2 py-0.5 text-[10px] font-medium bg-emerald-500/10 dark:bg-emerald-950/60 text-emerald-400 border border-emerald-800/60 rounded-full shrink-0">
                    <CheckCircle2 className="w-3 h-3" />
                    <span>{formattedSize}</span>
                  </span>
                )}
              </div>
              <p className="text-xs text-muted-foreground font-mono truncate">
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
            <button
              type="button"
              onClick={() => setShowCertHelpModal(true)}
              className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-amber-700 dark:text-amber-300 bg-amber-500/10 dark:bg-amber-950/40 hover:bg-amber-500/10 dark:bg-amber-900/50 hover:text-amber-800 dark:text-amber-200 rounded-lg border border-amber-700/50 transition-colors"
              title="Troubleshoot blank trace viewer screen"
            >
              <HelpCircle className="w-3.5 h-3.5" />
              <span>Blank screen / Not loading?</span>
            </button>

            {isTraceAvailable && (
              <>
                <a
                  href={downloadUrl}
                  download={downloadFilename}
                  className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-foreground bg-[var(--surface-card)] hover:bg-surface-raised hover:text-foreground rounded-lg border border-border transition-colors"
                  title="Download raw trace.zip archive"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">Download ZIP</span>
                </a>

                <a
                  href={viewerUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-indigo-700 dark:text-indigo-300 bg-indigo-500/10 dark:bg-indigo-950/50 hover:bg-indigo-500/10 dark:bg-indigo-900/60 hover:text-foreground rounded-lg border border-indigo-800/60 transition-colors"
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
              className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg transition-colors"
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
              className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg transition-colors ml-1"
              title="Close Trace Viewer (Esc)"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Content Body */}
        <div className="flex-1 relative bg-surface overflow-hidden">
          {!isTraceAvailable ? (
            <div className="flex flex-col items-center justify-center h-full p-8 text-center max-w-lg mx-auto">
              <div className="w-14 h-14 rounded-2xl bg-amber-500/10 border border-amber-500/20 flex items-center justify-center text-amber-400 mb-4">
                <AlertTriangle className="w-7 h-7" />
              </div>
              <h3 className="text-lg font-bold text-foreground mb-2">Trace Archive Not Retained</h3>
              <p className="text-sm text-muted-foreground mb-6 leading-relaxed">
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
                className="px-5 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-sm font-medium rounded-xl transition-colors"
              >
                Back to Report
              </button>
            </div>
          ) : iframeError ? (
            <div className="flex flex-col items-center justify-center h-full p-8 text-center max-w-lg mx-auto">
              <div className="w-14 h-14 rounded-2xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400 mb-4">
                <AlertTriangle className="w-7 h-7" />
              </div>
              <h3 className="text-lg font-bold text-foreground mb-2">Failed to Load Trace Viewer</h3>
              <p className="text-sm text-muted-foreground mb-6 leading-relaxed">{iframeError}</p>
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
                  className="flex items-center gap-2 px-5 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-sm font-medium rounded-xl transition-colors"
                >
                  <ExternalLink className="w-4 h-4" />
                  <span>Open in Tab</span>
                </a>
              </div>
            </div>
          ) : (
            <>
              {iframeLoading && (
                <div className="absolute inset-0 z-10 flex flex-col items-center justify-center bg-[var(--surface-card)] backdrop-blur-sm">
                  <div className="relative">
                    <div className="w-12 h-12 rounded-full border-4 border-border border-t-indigo-500 animate-spin" />
                    <Activity className="w-5 h-5 text-indigo-400 absolute inset-0 m-auto" />
                  </div>
                  <p className="mt-4 text-sm font-medium text-foreground">
                    {formattedSize
                      ? `Loading Playwright Trace Viewer (${formattedSize})...`
                      : 'Loading Playwright Trace Viewer...'}
                  </p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    Downloading &amp; extracting DOM snapshots, network recordings, and timeline actions
                  </p>
                </div>
              )}

              <iframe
                ref={iframeRef}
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
                className="w-full h-full border-0 bg-surface"
                sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-downloads"
                allow="clipboard-read; clipboard-write"
              />
            </>
          )}
        </div>
      </div>

      {showCertHelpModal && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="trace-cert-help-title"
          className="fixed inset-0 z-[80] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
          onClick={() => setShowCertHelpModal(false)}
        >
          <div
            className="w-full max-w-2xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[88vh]"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between px-5 py-3.5 border-b border-border bg-surface/70">
              <div className="flex items-center gap-2.5">
                <HelpCircle className="w-5 h-5 text-amber-400 shrink-0" />
                <div>
                  <h3 id="trace-cert-help-title" className="text-sm font-bold text-foreground">
                    Trace Viewer Showing a Blank Screen?
                  </h3>
                  <p className="text-[11px] text-muted-foreground">
                    One-time browser setup to allow Playwright Trace Viewer on self-signed HTTPS
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowCertHelpModal(false)}
                className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg"
                title="Close help"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-5 overflow-y-auto space-y-4 text-xs text-foreground">
              <div className="p-3 rounded-xl bg-amber-500/10 dark:bg-amber-950/30 border border-amber-700/40 text-amber-800 dark:text-amber-200/90 leading-relaxed">
                <span className="font-semibold text-amber-700 dark:text-amber-300">Why this happens:</span> Playwright Trace Viewer uses a browser{' '}
                <span className="font-semibold">Service Worker</span> to unzip and display <code className="font-mono">trace.zip</code>.
                If your browser address bar says <span className="font-semibold">Not Secure</span> (because this server uses an internal/self-signed HTTPS certificate), Chrome and Edge block Service Workers until you trust the certificate once on your computer.
              </div>

              <div className="flex items-center gap-2 border-b border-border pb-2">
                <button
                  type="button"
                  onClick={() => setHelpOsTab('windows')}
                  className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                    helpOsTab === 'windows'
                      ? 'bg-indigo-600 text-white'
                      : 'bg-surface-raised text-foreground hover:bg-surface-raised'
                  }`}
                >
                  Windows (PowerShell / CMD)
                </button>
                <button
                  type="button"
                  onClick={() => setHelpOsTab('mac')}
                  className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                    helpOsTab === 'mac'
                      ? 'bg-indigo-600 text-white'
                      : 'bg-surface-raised text-foreground hover:bg-surface-raised'
                  }`}
                >
                  macOS (Terminal)
                </button>
              </div>

              {helpOsTab === 'windows' ? (
                <div className="space-y-3">
                  <ol className="list-decimal list-inside space-y-2 text-foreground">
                    <li>
                      Press the <span className="font-semibold text-foreground">Windows key</span>, type{' '}
                      <code className="px-1.5 py-0.5 rounded bg-surface-raised font-mono text-indigo-700 dark:text-indigo-300">PowerShell</code>, and open{' '}
                      <span className="font-semibold text-foreground">Windows PowerShell</span> (no Administrator required).
                    </li>
                    <li>Copy and paste this command into PowerShell and press <span className="font-semibold text-foreground">Enter</span>:</li>
                  </ol>

                  <div className="relative rounded-xl bg-surface border border-border p-3">
                    <button
                      type="button"
                      onClick={() => handleCopyCommand('win-ps', windowsPowershellCmd)}
                      className="absolute top-2.5 right-2.5 inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-surface-raised hover:bg-surface-raised text-foreground text-[11px] font-medium border border-border"
                    >
                      {copiedSnippet === 'win-ps' ? (
                        <>
                          <Check className="w-3 h-3 text-emerald-400" />
                          <span>Copied</span>
                        </>
                      ) : (
                        <>
                          <Copy className="w-3 h-3" />
                          <span>Copy</span>
                        </>
                      )}
                    </button>
                    <pre className="text-[11px] font-mono text-emerald-700 dark:text-emerald-300 whitespace-pre-wrap break-all pr-16">
                      {windowsPowershellCmd}
                    </pre>
                  </div>

                  <ol start={3} className="list-decimal list-inside space-y-1.5 text-foreground">
                    <li>
                      If Windows asks <span className="italic">&ldquo;Do you want to install this certificate?&rdquo;</span>, click{' '}
                      <span className="font-semibold text-foreground">Yes</span>.
                    </li>
                    <li>
                      <span className="font-semibold text-foreground">Close all Chrome / Edge windows completely</span> and reopen this page.
                    </li>
                  </ol>

                  <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border text-[11px] text-muted-foreground">
                    <span className="font-semibold text-foreground">Using Command Prompt (CMD) with a downloaded .crt file?</span>{' '}
                    Run: <code className="font-mono text-foreground">certutil -user -addstore -f &quot;Root&quot; egov-oam.crt</code>
                  </div>
                </div>
              ) : (
                <div className="space-y-3">
                  <ol className="list-decimal list-inside space-y-2 text-foreground">
                    <li>
                      Open the <span className="font-semibold text-foreground">Terminal</span> app (press{' '}
                      <code className="px-1.5 py-0.5 rounded bg-surface-raised font-mono text-indigo-700 dark:text-indigo-300">Cmd + Space</code>, type{' '}
                      <code className="px-1.5 py-0.5 rounded bg-surface-raised font-mono text-indigo-700 dark:text-indigo-300">Terminal</code>, and press Enter).
                    </li>
                    <li>
                      Copy and paste these commands into Terminal, press <span className="font-semibold text-foreground">Enter</span>, and type your Mac login password when prompted:
                    </li>
                  </ol>

                  <div className="relative rounded-xl bg-surface border border-border p-3">
                    <button
                      type="button"
                      onClick={() => handleCopyCommand('mac-term', macTerminalCmd)}
                      className="absolute top-2.5 right-2.5 inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-surface-raised hover:bg-surface-raised text-foreground text-[11px] font-medium border border-border"
                    >
                      {copiedSnippet === 'mac-term' ? (
                        <>
                          <Check className="w-3 h-3 text-emerald-400" />
                          <span>Copied</span>
                        </>
                      ) : (
                        <>
                          <Copy className="w-3 h-3" />
                          <span>Copy</span>
                        </>
                      )}
                    </button>
                    <pre className="text-[11px] font-mono text-emerald-700 dark:text-emerald-300 whitespace-pre-wrap break-all pr-16">
                      {macTerminalCmd}
                    </pre>
                  </div>

                  <ol start={3} className="list-decimal list-inside space-y-1.5 text-foreground">
                    <li>
                      <span className="font-semibold text-foreground">Quit Chrome completely</span> (<code className="font-mono text-indigo-700 dark:text-indigo-300">Cmd + Q</code>) and reopen this page.
                    </li>
                  </ol>
                </div>
              )}

              <div className="p-3 rounded-xl bg-[var(--surface-card)] border border-border text-[11px] text-foreground">
                <span className="font-semibold text-foreground">Alternative without installing anything:</span> Click{' '}
                <span className="font-semibold text-indigo-700 dark:text-indigo-300">Download ZIP</span> in the Trace Viewer header and open the downloaded file at{' '}
                <code className="font-mono text-indigo-700 dark:text-indigo-300">https://trace.playwright.dev</code>.
              </div>
            </div>

            <div className="px-5 py-3 border-t border-border bg-surface/70 flex justify-end">
              <button
                type="button"
                onClick={() => setShowCertHelpModal(false)}
                className="px-4 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium border border-border"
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

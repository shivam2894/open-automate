import React, { useState } from 'react';
import {
  X,
  Puzzle,
  CheckCircle2,
  AlertTriangle,
  ShieldCheck,
  Download,
  RefreshCw,
  FileArchive,
} from 'lucide-react';
import type { PairingStatus, ExtensionConnectionState } from '../../hooks/useExtensionBridge';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';

export interface ExtensionPairingModalProps {
  isOpen: boolean;
  onClose: () => void;
  isExtensionDetected: boolean;
  pairingStatus: PairingStatus;
  connectionState?: ExtensionConnectionState;
  pairedOrigin: string | null;
  pairedProjectId: string | null;
  extensionVersion: string | null;
  activeProjectId?: string | null;
  activeProjectName?: string | null;
  isPairingLoading: boolean;
  errorMessage: string | null;
  onRequestPairing: (projectId?: string, projectName?: string) => void;
  onUnpair: () => void;
  onCancelPairing?: () => void;
  onPing: () => void;
}

export const ExtensionPairingModal: React.FC<ExtensionPairingModalProps> = ({
  isOpen,
  onClose,
  isExtensionDetected,
  pairingStatus,
  connectionState = isExtensionDetected
    ? pairingStatus === 'PAIRED'
      ? 'PAIRED'
      : pairingStatus === 'PAIRING_PENDING'
      ? 'PAIRING_PENDING'
      : 'DETECTED_UNPAIRED'
    : 'NOT_DETECTED',
  pairedOrigin,
  pairedProjectId,
  extensionVersion,
  activeProjectId,
  activeProjectName,
  isPairingLoading,
  errorMessage,
  onRequestPairing,
  onUnpair,
  onCancelPairing,
  onPing,
}) => {
  const [isDownloading, setIsDownloading] = useState(false);
  const [downloadError, setDownloadError] = useState<string | null>(null);

  if (!isOpen) return null;

  const isConnectionLost = connectionState === 'CONNECTION_LOST';
  const isPaired = !isConnectionLost && (connectionState === 'PAIRED' || pairingStatus === 'PAIRED');
  const isPending = !isConnectionLost && (connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING');
  const isDetected = !isConnectionLost && (isExtensionDetected || isPaired || isPending || connectionState === 'DETECTED_UNPAIRED');

  const handleDownloadZip = async () => {
    try {
      setIsDownloading(true);
      setDownloadError(null);
      const blob = await api.downloadExtensionZip();
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'openautomate-extension.zip';
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
    } catch (err: unknown) {
      const msg = getUserFriendlyError(
        err,
        'Unable to download the extension package. Please try again.',
        'ExtensionPairingModal.downloadExtension',
      );
      setDownloadError(msg);
    } finally {
      setIsDownloading(false);
    }
  };

  const handleModalClose = () => {
    try {
      sessionStorage.setItem('openautomate_extension_modal_dismissed', 'true');
    } catch {}
    onClose();
  };

  return (
    <div className="fixed inset-0 !mt-0 z-[60] flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-in fade-in duration-200">
      <div
        className="relative w-full max-w-lg bg-card border border-border rounded-2xl shadow-2xl overflow-hidden max-h-[90vh] flex flex-col text-card-foreground oa-modal-enter"
        role="dialog"
        aria-modal="true"
        aria-labelledby="modal-headline"
      >
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-surface/80 flex-shrink-0">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-teal-500/10 border border-teal-500/20 text-teal-600 dark:text-teal-400">
              <Puzzle className="w-5 h-5" />
            </div>
            <div>
              <h3 id="modal-headline" className="text-sm font-semibold text-foreground">
                Browser Extension Pairing
              </h3>
              <p className="text-xs text-muted-foreground">In-Browser Recording & Object Spy</p>
            </div>
          </div>
          <button
            type="button"
            onClick={handleModalClose}
            className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg transition-colors"
            aria-label="Close modal"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Body */}
        <div className="p-6 space-y-4 overflow-y-auto">
          {/* Status Indicator Banner */}
          <div
            className={`p-4 rounded-xl border flex items-start gap-3 ${
              isPaired
                ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-700 dark:text-emerald-300'
                : isPending
                ? 'bg-amber-500/10 border-amber-500/30 text-amber-800 dark:text-amber-300'
                : isConnectionLost
                ? 'bg-rose-500/10 border-rose-500/30 text-rose-700 dark:text-rose-300'
                : isDetected
                ? 'bg-teal-500/10 border-teal-500/30 text-teal-700 dark:text-teal-300'
                : 'bg-surface border-border text-foreground/85'
            }`}
          >
            {isPaired ? (
              <CheckCircle2 className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
            ) : isPending ? (
              <AlertTriangle className="w-5 h-5 text-amber-600 dark:text-amber-400 shrink-0 mt-0.5 animate-pulse" />
            ) : isConnectionLost ? (
              <AlertTriangle className="w-5 h-5 text-rose-600 dark:text-rose-400 shrink-0 mt-0.5 animate-pulse" />
            ) : isDetected ? (
              <ShieldCheck className="w-5 h-5 text-teal-600 dark:text-teal-400 shrink-0 mt-0.5" />
            ) : (
              <Puzzle className="w-5 h-5 text-muted-foreground shrink-0 mt-0.5" />
            )}

            <div className="flex-1 text-xs">
              <div className="font-semibold text-sm">
                {isPaired
                  ? 'Extension Paired & Active'
                  : isPending
                  ? 'Pairing Approval Pending'
                  : isConnectionLost
                  ? 'Extension Connection Lost'
                  : isDetected
                  ? `Extension Detected (v${extensionVersion || '1.0.0'})`
                  : 'Extension Not Detected'}
              </div>
              <p className="mt-1 opacity-90 leading-relaxed">
                {isPaired
                  ? 'Bound to this workspace. Element spying and web recording operate directly in your browser.'
                  : isPending
                  ? 'Pairing request sent! Look for the "PAIR" badge on the OpenAutomate extension icon in your browser toolbar, click it, and select "Accept Pairing".'
                  : isConnectionLost
                  ? 'The extension was previously connected but stopped responding. Check that the browser tab or extension has not been closed.'
                  : isDetected
                  ? 'Extension is installed and ready to pair with this OpenAutomate project.'
                  : 'Download and load the unpacked extension in Chrome or Edge to enable browser-based recording.'}
              </p>
            </div>
          </div>

          {/* Connection Lost Recovery Banner */}
          {isConnectionLost && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl text-xs flex items-center justify-between gap-3">
              <span className="text-rose-800 dark:text-rose-200">
                Extension not answering heartbeats. Click Recheck once the extension or browser tab is active.
              </span>
              <button
                type="button"
                onClick={onPing}
                className="flex items-center gap-1.5 px-3 py-1.5 bg-rose-600 hover:bg-rose-500 text-white rounded-lg text-xs font-semibold shrink-0 transition-colors"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                Recheck
              </button>
            </div>
          )}

          {/* Context Details (When Detected or Paired) */}
          {isDetected && !isConnectionLost && (
            <div className="bg-surface border border-border rounded-xl p-3.5 space-y-2 text-xs">
              <div className="flex justify-between items-center py-1 border-b border-border/60">
                <span className="text-muted-foreground">Current Origin:</span>
                <span className="font-mono text-foreground">{typeof window !== 'undefined' ? window.location.origin : ''}</span>
              </div>
              <div className="flex justify-between items-center py-1 border-b border-border/60">
                <span className="text-muted-foreground">Active Project:</span>
                <span className="font-medium text-foreground truncate max-w-[220px]">
                  {activeProjectName || activeProjectId || 'None selected'}
                </span>
              </div>
              {isPaired && (
                <>
                  <div className="flex justify-between items-center py-1 border-b border-border/60">
                    <span className="text-muted-foreground">Paired Host:</span>
                    <span className="font-mono text-emerald-700 dark:text-emerald-400">{pairedOrigin || 'Local'}</span>
                  </div>
                  {pairedProjectId && (
                    <div className="flex justify-between items-center py-1">
                      <span className="text-muted-foreground">Bound Project ID:</span>
                      <span className="font-mono text-foreground/85">{pairedProjectId}</span>
                    </div>
                  )}
                </>
              )}
            </div>
          )}

          {/* Error Banner */}
          {errorMessage && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl text-xs text-rose-700 dark:text-rose-300 flex items-start gap-2">
              <AlertTriangle className="w-4 h-4 text-rose-600 dark:text-rose-400 shrink-0 mt-0.5" />
              <span>{errorMessage}</span>
            </div>
          )}

          {/* Download Error Banner */}
          {downloadError && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl text-xs text-rose-700 dark:text-rose-300 flex items-start gap-2">
              <AlertTriangle className="w-4 h-4 text-rose-600 dark:text-rose-400 shrink-0 mt-0.5" />
              <span>{downloadError}</span>
            </div>
          )}

          {/* In-App Distribution & Installation Guide (Shown when not detected or user wants package) */}
          {!isPaired && (
            <div className="bg-surface border border-border rounded-xl p-4 text-xs space-y-4">
              <div className="flex items-center justify-between gap-3 pb-3 border-b border-border">
                <div>
                  <h4 className="font-semibold text-foreground flex items-center gap-1.5">
                    <FileArchive className="w-4 h-4 text-teal-600 dark:text-teal-400" />
                    <span>Download Extension Package</span>
                  </h4>
                  <p className="text-[11px] text-muted-foreground mt-0.5">
                    Pre-packaged Manifest V3 ZIP (~48 KB)
                  </p>
                </div>
                <button
                  type="button"
                  onClick={handleDownloadZip}
                  disabled={isDownloading}
                  className="flex items-center gap-2 px-3.5 py-2 bg-teal-600 hover:bg-teal-500 text-white rounded-xl text-xs font-bold transition-all shadow-md disabled:opacity-50 shrink-0"
                >
                  {isDownloading ? (
                    <>
                      <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                      <span>Downloading...</span>
                    </>
                  ) : (
                    <>
                      <Download className="w-3.5 h-3.5" />
                      <span>Download ZIP</span>
                    </>
                  )}
                </button>
              </div>

              {/* Step-by-Step Installation Instructions */}
              <div className="space-y-2.5">
                <div>
                  <h5 className="font-semibold text-foreground/90">
                    Unpacked Installation (30 Seconds)
                  </h5>
                  <p className="text-[11px] text-muted-foreground mt-0.5">
                    Chrome & Edge Developer Mode Guide:
                  </p>
                </div>
                <ol className="space-y-2 text-muted-foreground leading-relaxed pl-1">
                  <li className="flex items-start gap-2">
                    <span className="flex-shrink-0 w-4 h-4 rounded-full bg-surface-raised border border-border text-teal-700 dark:text-teal-400 font-bold text-[10px] flex items-center justify-center mt-0.5">
                      1
                    </span>
                    <span>
                      <strong className="text-foreground">Extract the ZIP:</strong> Unpack the downloaded <code className="text-teal-700 dark:text-teal-300 font-mono">openautomate-extension.zip</code> into a local directory on your machine.
                    </span>
                  </li>
                  <li className="flex items-start gap-2">
                    <span className="flex-shrink-0 w-4 h-4 rounded-full bg-surface-raised border border-border text-teal-700 dark:text-teal-400 font-bold text-[10px] flex items-center justify-center mt-0.5">
                      2
                    </span>
                    <span>
                      <strong className="text-foreground">Open Extensions:</strong> In Chrome visit <code className="text-foreground font-mono">chrome://extensions</code>, or in Edge visit <code className="text-foreground font-mono">edge://extensions</code>.
                    </span>
                  </li>
                  <li className="flex items-start gap-2">
                    <span className="flex-shrink-0 w-4 h-4 rounded-full bg-surface-raised border border-border text-teal-700 dark:text-teal-400 font-bold text-[10px] flex items-center justify-center mt-0.5">
                      3
                    </span>
                    <span>
                      <strong className="text-foreground">Enable Developer mode:</strong> Toggle the switch in the upper-right (Chrome) or left sidebar (Edge).
                    </span>
                  </li>
                  <li className="flex items-start gap-2">
                    <span className="flex-shrink-0 w-4 h-4 rounded-full bg-surface-raised border border-border text-teal-700 dark:text-teal-400 font-bold text-[10px] flex items-center justify-center mt-0.5">
                      4
                    </span>
                    <span>
                      <strong className="text-foreground">Load unpacked:</strong> Click <strong className="text-foreground">Load unpacked</strong> and select the <strong className="text-amber-700 dark:text-amber-300">extracted folder containing manifest.json</strong> (do not select the ZIP archive).
                    </span>
                  </li>
                  <li className="flex items-start gap-2">
                    <span className="flex-shrink-0 w-4 h-4 rounded-full bg-surface-raised border border-border text-teal-700 dark:text-teal-400 font-bold text-[10px] flex items-center justify-center mt-0.5">
                      5
                    </span>
                    <span>
                      <strong className="text-amber-700 dark:text-amber-300">Refresh this tab:</strong> Press <strong className="text-foreground">Cmd+R (Mac) or F5</strong> to activate the extension bridge on this OpenAutomate page.
                    </span>
                  </li>
                </ol>
              </div>

              <div className="pt-2 flex items-center justify-between border-t border-border">
                <span className="text-[11px] text-muted-foreground">
                  After reloading the tab, click Check Connection.
                </span>
                <button
                  type="button"
                  onClick={onPing}
                  className="flex items-center gap-1.5 px-3 py-1.5 bg-surface-raised hover:bg-card border border-border text-foreground rounded-lg text-xs font-medium transition-colors"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  Check Connection
                </button>
              </div>
            </div>
          )}
        </div>

        {/* Footer Actions */}
        <div className="px-6 py-4 border-t border-border bg-surface/80 flex items-center justify-between flex-shrink-0">
          <button
            type="button"
            onClick={handleModalClose}
            className="px-4 py-2 text-xs font-medium text-muted-foreground hover:text-foreground transition-colors"
          >
            Close
          </button>

          {!isDetected ? (
            <button
              type="button"
              onClick={() => {
                onPing();
                onRequestPairing(activeProjectId || undefined, activeProjectName || undefined);
              }}
              disabled={isPairingLoading}
              className="px-4 py-2 bg-surface-raised hover:bg-card text-teal-700 dark:text-teal-300 border border-teal-500/30 rounded-xl text-xs font-semibold transition-all flex items-center gap-2"
              title="Ping extension and request pairing popup"
            >
              {isPairingLoading && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
              Check & Pair Extension
            </button>
          ) : (
            <div className="flex items-center gap-2">
              {isPaired ? (
                <button
                  type="button"
                  onClick={onUnpair}
                  disabled={isPairingLoading}
                  className="px-4 py-2 bg-surface-raised hover:bg-card text-foreground border border-border rounded-xl text-xs font-semibold transition-all disabled:opacity-50"
                >
                  {isPairingLoading ? 'Disconnecting...' : 'Unpair Extension'}
                </button>
              ) : isPending ? (
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={onCancelPairing || onUnpair}
                    disabled={isPairingLoading}
                    className="px-3 py-2 bg-surface-raised hover:bg-card text-foreground/85 border border-border rounded-xl text-xs font-medium transition-all"
                    title="Cancel pending pairing request"
                  >
                    Cancel
                  </button>
                  <button
                    type="button"
                    disabled
                    className="px-4 py-2 bg-amber-600/80 text-white rounded-xl text-xs font-semibold cursor-not-allowed flex items-center gap-1.5"
                  >
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    Waiting for Extension...
                  </button>
                </div>
              ) : (
                <button
                  type="button"
                  onClick={() => onRequestPairing(activeProjectId || undefined, activeProjectName || undefined)}
                  disabled={isPairingLoading}
                  className="px-4 py-2 bg-teal-600 hover:bg-teal-500 text-white font-semibold rounded-xl text-xs transition-all shadow-md disabled:opacity-50 flex items-center gap-2"
                >
                  {isPairingLoading && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                  Pair with Extension
                </button>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

import React, { useState, useEffect, useCallback } from 'react';
import {
  HardDrive,
  RefreshCw,
  AlertTriangle,
  CheckCircle2,
  AlertCircle,
  Trash2,
  Archive,
  FolderX,
  ChevronLeft,
  ChevronRight,
  ShieldAlert,
  Info,
  X,
  Clock,
  User,
} from 'lucide-react';
import { api } from '../api/client';
import { getUserFriendlyError } from '../utils/errorHandler';
import {
  OrphanedDirectoryInfo,
  QuarantinedDirectoryInfo,
  QuarantinedPageResponse,
} from '../types';

function formatBytes(bytes: number): string {
  if (bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(1024));
  return `${(bytes / Math.pow(1024, i)).toFixed(1)} ${units[i]}`;
}

export const AdminMaintenancePage: React.FC = () => {
  const [activeTab, setActiveTab] = useState<'quarantine' | 'orphans'>('quarantine');

  // Quarantine inventory state
  const [quarantinedPage, setQuarantinedPage] = useState<QuarantinedPageResponse | null>(null);
  const [quarantinePageNum, setQuarantinePageNum] = useState(0);
  const pageSize = 15;
  const [isQuarantineLoading, setIsQuarantineLoading] = useState(true);

  // Orphans inventory state
  const [orphans, setOrphans] = useState<OrphanedDirectoryInfo[]>([]);
  const [isOrphansLoading, setIsOrphansLoading] = useState(false);
  const [quarantiningDir, setQuarantiningDir] = useState<string | null>(null);

  // Global feedback state
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Review Details Modal State
  const [inspectingEntry, setInspectingEntry] = useState<QuarantinedDirectoryInfo | null>(null);

  // Purge Confirmation Modal State
  const [purgeTarget, setPurgeTarget] = useState<QuarantinedDirectoryInfo | null>(null);
  const [confirmInput, setConfirmInput] = useState('');
  const [isPurging, setIsPurging] = useState(false);
  const [purgeError, setPurgeError] = useState<string | null>(null);

  const fetchQuarantined = useCallback(async (page: number) => {
    setIsQuarantineLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listQuarantinedDirectories(page, pageSize);
      setQuarantinedPage(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load quarantined directory inventory. Please try again.', 'AdminMaintenancePage.fetchQuarantined'),
      );
    } finally {
      setIsQuarantineLoading(false);
    }
  }, [pageSize]);

  const fetchOrphans = useCallback(async () => {
    setIsOrphansLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listOrphanedDirectories();
      setOrphans(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to scan orphaned directories. Please try again.', 'AdminMaintenancePage.fetchOrphans'),
      );
    } finally {
      setIsOrphansLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchQuarantined(quarantinePageNum);
    fetchOrphans();
  }, [fetchQuarantined, fetchOrphans, quarantinePageNum]);

  const handleRefresh = () => {
    if (activeTab === 'quarantine') {
      fetchQuarantined(quarantinePageNum);
    } else {
      fetchOrphans();
    }
  };

  const handleQuarantineOrphan = async (dirName: string) => {
    setQuarantiningDir(dirName);
    setErrorMessage(null);
    try {
      await api.quarantineOrphanedDirectory(dirName);
      setSuccessMessage(`Successfully quarantined directory '${dirName}'.`);
      fetchOrphans();
      fetchQuarantined(0);
      setQuarantinePageNum(0);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, `Unable to quarantine directory '${dirName}'. Please try again.`, 'AdminMaintenancePage.quarantineOrphan'),
      );
    } finally {
      setQuarantiningDir(null);
    }
  };

  const openPurgeModal = (entry: QuarantinedDirectoryInfo) => {
    setPurgeTarget(entry);
    setConfirmInput('');
    setPurgeError(null);
  };

  const closePurgeModal = () => {
    setPurgeTarget(null);
    setConfirmInput('');
    setPurgeError(null);
    setIsPurging(false);
  };

  const executePurge = async () => {
    if (!purgeTarget) return;

    setIsPurging(true);
    setPurgeError(null);
    try {
      await api.purgeQuarantinedDirectory(purgeTarget.quarantineId, confirmInput.trim());
      setSuccessMessage(`Quarantined directory '${purgeTarget.originalDirName}' permanently purged.`);
      closePurgeModal();
      fetchQuarantined(quarantinePageNum);
    } catch (err: unknown) {
      setPurgeError(
        getUserFriendlyError(err, 'Unable to execute permanent purge. Please try again.', 'AdminMaintenancePage.purgeQuarantine'),
      );
    } finally {
      setIsPurging(false);
    }
  };

  const isConfirmationValid = purgeTarget
    ? confirmInput.trim() === purgeTarget.originalDirName || confirmInput.trim() === purgeTarget.quarantineId
    : false;

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-2 border-b border-border">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-red-500/10 border border-red-500/20 rounded-xl text-red-400">
              <HardDrive className="w-5 h-5" />
            </div>
            <h1 className="text-xl font-bold text-foreground tracking-tight">
              Workspace Maintenance Dashboard
            </h1>
          </div>
          <p className="text-xs text-muted-foreground mt-1">
            Reconcile unmanaged disk storage, inspect quarantined directories, and safely purge decommissioned workspaces.
          </p>
        </div>

        <button
          type="button"
          onClick={handleRefresh}
          disabled={isQuarantineLoading || isOrphansLoading}
          className="flex items-center gap-2 px-3.5 py-2 rounded-xl bg-surface-raised hover:bg-surface-raised text-xs font-semibold text-foreground border border-border transition-colors shadow-sm disabled:opacity-50 cursor-pointer"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${isQuarantineLoading || isOrphansLoading ? 'animate-spin' : ''}`} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Global Alerts */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-xs flex items-start gap-3 shadow-sm">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <div className="flex-1">
            <p className="font-semibold">Maintenance Error</p>
            <p className="mt-0.5 text-red-200/80">{errorMessage}</p>
          </div>
          <button
            type="button"
            onClick={() => setErrorMessage(null)}
            className="text-red-400 hover:text-red-300"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-700 dark:text-emerald-300 text-xs flex items-start gap-3 shadow-sm">
          <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
          <div className="flex-1">
            <p className="font-semibold">Operation Completed</p>
            <p className="mt-0.5 text-emerald-800 dark:text-emerald-200/80">{successMessage}</p>
          </div>
          <button
            type="button"
            onClick={() => setSuccessMessage(null)}
            className="text-emerald-400 hover:text-emerald-700 dark:text-emerald-300"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Tab Navigation */}
      <div className="flex items-center gap-2 border-b border-border">
        <button
          type="button"
          onClick={() => setActiveTab('quarantine')}
          className={`flex items-center gap-2 px-4 py-2.5 text-xs font-semibold border-b-2 transition-all cursor-pointer ${
            activeTab === 'quarantine'
              ? 'border-red-500 text-white bg-red-500/5'
              : 'border-transparent text-muted-foreground hover:text-foreground hover:border-border'
          }`}
        >
          <Archive className="w-4 h-4" />
          <span>Quarantine Staging</span>
          {quarantinedPage && (
            <span className="px-1.5 py-0.5 text-[10px] rounded-full bg-surface-raised text-foreground font-mono">
              {quarantinedPage.totalElements}
            </span>
          )}
        </button>

        <button
          type="button"
          onClick={() => setActiveTab('orphans')}
          className={`flex items-center gap-2 px-4 py-2.5 text-xs font-semibold border-b-2 transition-all cursor-pointer ${
            activeTab === 'orphans'
              ? 'border-amber-500 text-white bg-amber-500/5'
              : 'border-transparent text-muted-foreground hover:text-foreground hover:border-border'
          }`}
        >
          <FolderX className="w-4 h-4" />
          <span>Detected Orphans</span>
          {orphans.length > 0 && (
            <span className="px-1.5 py-0.5 text-[10px] rounded-full bg-amber-500/20 text-amber-800 dark:text-amber-300 font-mono font-bold">
              {orphans.length}
            </span>
          )}
        </button>
      </div>

      {/* TAB 1: QUARANTINE STAGING */}
      {activeTab === 'quarantine' && (
        <div className="space-y-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <p>Quarantined workspace directories isolated from active project registry.</p>
            {quarantinedPage && (
              <span>Showing {quarantinedPage.content.length} of {quarantinedPage.totalElements} entries</span>
            )}
          </div>

          <div className="bg-[var(--surface-card)] border border-border rounded-xl overflow-hidden shadow-sm">
            {isQuarantineLoading ? (
              <div className="p-12 text-center text-muted-foreground text-xs flex flex-col items-center justify-center gap-3">
                <RefreshCw className="w-5 h-5 animate-spin text-muted-foreground" />
                <span>Loading quarantined directory inventory...</span>
              </div>
            ) : !quarantinedPage || quarantinedPage.content.length === 0 ? (
              <div className="p-12 text-center text-muted-foreground text-xs flex flex-col items-center justify-center gap-2">
                <CheckCircle2 className="w-8 h-8 text-emerald-400/80 mb-1" />
                <p className="font-semibold text-foreground">Quarantine Directory is Clean</p>
                <p className="text-muted-foreground max-w-md">
                  No quarantined workspaces exist in storage. Any orphaned directories quarantined during maintenance will appear here for review.
                </p>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse text-xs">
                  <thead>
                    <tr className="border-b border-border bg-[var(--surface-card-muted)] text-muted-foreground font-medium">
                      <th className="py-3 px-4">Original Name / ID</th>
                      <th className="py-3 px-4">Quarantined At / By</th>
                      <th className="py-3 px-4">Size / Files</th>
                      <th className="py-3 px-4">Classification</th>
                      <th className="py-3 px-4">Eligibility Status</th>
                      <th className="py-3 px-4 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border">
                    {quarantinedPage.content.map((entry) => (
                      <tr key={entry.quarantineId} className="hover:bg-surface-raised/70 transition-colors">
                        <td className="py-3.5 px-4">
                          <div className="font-semibold text-foreground">{entry.originalDirName}</div>
                          <div className="text-[11px] text-muted-foreground font-mono mt-0.5 truncate max-w-xs" title={entry.quarantineId}>
                            {entry.quarantineId}
                          </div>
                        </td>
                        <td className="py-3.5 px-4 text-foreground">
                          <div>{entry.quarantinedAt ? new Date(entry.quarantinedAt).toLocaleString() : 'Unknown'}</div>
                          <div className="text-[11px] text-muted-foreground mt-0.5 flex items-center gap-1">
                            <User className="w-3 h-3" />
                            <span>{entry.quarantinedBy || 'System'}</span>
                          </div>
                        </td>
                        <td className="py-3.5 px-4 text-foreground font-mono">
                          <div>{formatBytes(entry.directorySizeBytes)}</div>
                          <div className="text-[11px] text-muted-foreground mt-0.5 font-sans">
                            {entry.fileCount} file{entry.fileCount !== 1 ? 's' : ''}
                          </div>
                        </td>
                        <td className="py-3.5 px-4">
                          <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-mono bg-surface-raised text-foreground border border-border">
                            {entry.classification}
                          </span>
                        </td>
                        <td className="py-3.5 px-4">
                          {entry.purgeEligible ? (
                            <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/20">
                              <CheckCircle2 className="w-3 h-3" />
                              Purge Eligible
                            </span>
                          ) : (
                            <div className="inline-flex flex-col gap-0.5">
                              <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20" title={entry.ineligibilityReason || 'Metadata verification failed'}>
                                <AlertTriangle className="w-3 h-3" />
                                Ineligible for Purge
                              </span>
                              {entry.ineligibilityReason && (
                                <span className="text-[10px] text-muted-foreground max-w-xs truncate" title={entry.ineligibilityReason}>
                                  {entry.ineligibilityReason}
                                </span>
                              )}
                            </div>
                          )}
                        </td>
                        <td className="py-3.5 px-4 text-right">
                          <div className="flex items-center justify-end gap-2">
                            <button
                              type="button"
                              onClick={() => setInspectingEntry(entry)}
                              className="px-2.5 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground hover:text-foreground transition-colors cursor-pointer text-xs flex items-center gap-1"
                              title="Inspect Metadata Details"
                            >
                              <Info className="w-3.5 h-3.5" />
                              <span>Details</span>
                            </button>

                            <button
                              type="button"
                              onClick={() => openPurgeModal(entry)}
                              disabled={!entry.purgeEligible}
                              className={`px-2.5 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 cursor-pointer ${
                                entry.purgeEligible
                                  ? 'bg-red-500/10 hover:bg-red-500/20 text-red-300 border border-red-500/30'
                                  : 'bg-surface-raised/70 text-muted-foreground border border-border cursor-not-allowed opacity-50'
                              }`}
                              title={entry.purgeEligible ? 'Permanently Purge Directory' : 'Entry ineligible for purge'}
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                              <span>Purge</span>
                            </button>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            {/* Pagination */}
            {quarantinedPage && quarantinedPage.totalPages > 1 && (
              <div className="p-3 border-t border-border bg-[var(--surface-card-muted)] flex items-center justify-between text-xs text-muted-foreground">
                <span>
                  Page {quarantinedPage.page + 1} of {quarantinedPage.totalPages}
                </span>
                <div className="flex items-center gap-1">
                  <button
                    type="button"
                    onClick={() => setQuarantinePageNum((prev) => Math.max(0, prev - 1))}
                    disabled={quarantinedPage.page === 0}
                    className="p-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground disabled:opacity-40 disabled:hover:bg-surface-raised cursor-pointer"
                  >
                    <ChevronLeft className="w-4 h-4" />
                  </button>
                  <button
                    type="button"
                    onClick={() => setQuarantinePageNum((prev) => prev + 1)}
                    disabled={quarantinedPage.last}
                    className="p-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground disabled:opacity-40 disabled:hover:bg-surface-raised cursor-pointer"
                  >
                    <ChevronRight className="w-4 h-4" />
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* TAB 2: DETECTED ORPHANS */}
      {activeTab === 'orphans' && (
        <div className="space-y-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <p>
              Directories found on the workspace filesystem that do not correspond to any active project registration.
            </p>
            <span className="font-semibold text-foreground">{orphans.length} orphan candidate{orphans.length !== 1 ? 's' : ''} detected</span>
          </div>

          <div className="bg-[var(--surface-card)] border border-border rounded-xl overflow-hidden shadow-sm">
            {isOrphansLoading ? (
              <div className="p-12 text-center text-muted-foreground text-xs flex flex-col items-center justify-center gap-3">
                <RefreshCw className="w-5 h-5 animate-spin text-muted-foreground" />
                <span>Scanning filesystem for unmanaged directories...</span>
              </div>
            ) : orphans.length === 0 ? (
              <div className="p-12 text-center text-muted-foreground text-xs flex flex-col items-center justify-center gap-2">
                <CheckCircle2 className="w-8 h-8 text-emerald-400/80 mb-1" />
                <p className="font-semibold text-foreground">No Orphaned Directories</p>
                <p className="text-muted-foreground max-w-md">
                  All directories on the workspace filesystem correspond to registered projects or valid internal storage.
                </p>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse text-xs">
                  <thead>
                    <tr className="border-b border-border bg-[var(--surface-card-muted)] text-muted-foreground font-medium">
                      <th className="py-3 px-4">Directory Name</th>
                      <th className="py-3 px-4">Classification</th>
                      <th className="py-3 px-4">Lease Status</th>
                      <th className="py-3 px-4">Last Modified</th>
                      <th className="py-3 px-4 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border">
                    {orphans.map((orphan) => (
                      <tr key={orphan.dirName} className="hover:bg-surface-raised/70 transition-colors">
                        <td className="py-3.5 px-4">
                          <div className="font-semibold text-foreground">{orphan.dirName}</div>
                          <div className="text-[11px] text-muted-foreground font-mono mt-0.5 truncate max-w-md" title={orphan.path}>
                            {orphan.path}
                          </div>
                        </td>
                        <td className="py-3.5 px-4">
                          <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-mono bg-surface-raised text-foreground border border-border">
                            {orphan.classification}
                          </span>
                        </td>
                        <td className="py-3.5 px-4">
                          {orphan.hasLease && !orphan.leaseExpired ? (
                            <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20">
                              <AlertTriangle className="w-3 h-3" />
                              Active Lease
                            </span>
                          ) : orphan.leaseExpired ? (
                            <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-surface-raised text-muted-foreground border border-border">
                              <Clock className="w-3 h-3" />
                              Expired Lease
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/20">
                              <CheckCircle2 className="w-3 h-3" />
                              Unleased
                            </span>
                          )}
                        </td>
                        <td className="py-3.5 px-4 text-foreground">
                          {orphan.lastModified ? new Date(orphan.lastModified).toLocaleString() : 'N/A'}
                        </td>
                        <td className="py-3.5 px-4 text-right">
                          <button
                            type="button"
                            data-testid={`quarantine-btn-${orphan.dirName}`}
                            onClick={() => handleQuarantineOrphan(orphan.dirName)}
                            disabled={quarantiningDir === orphan.dirName}
                            className="px-3 py-1.5 rounded-lg bg-amber-500/10 hover:bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/30 text-xs font-semibold transition-all inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
                            title="Move directory to .quarantine staging"
                          >
                            <Archive className={`w-3.5 h-3.5 ${quarantiningDir === orphan.dirName ? 'animate-spin' : ''}`} />
                            <span>{quarantiningDir === orphan.dirName ? 'Quarantining...' : 'Quarantine'}</span>
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}

      {/* INSPECT METADATA DETAILS MODAL */}
      {inspectingEntry && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-xs">
          <div className="bg-[var(--surface-card)] border border-border rounded-2xl max-w-xl w-full p-6 space-y-4 shadow-2xl animate-in fade-in duration-150">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2">
                <Info className="w-5 h-5 text-purple-400" />
                <h3 className="font-semibold text-foreground text-base">Quarantined Workspace Details</h3>
              </div>
              <button
                type="button"
                onClick={() => setInspectingEntry(null)}
                className="text-muted-foreground hover:text-foreground transition-colors"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Original Directory:</span>
                <span className="col-span-2 font-semibold text-foreground font-mono">{inspectingEntry.originalDirName}</span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Quarantine ID:</span>
                <span className="col-span-2 text-foreground font-mono break-all">{inspectingEntry.quarantineId}</span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Quarantine Date:</span>
                <span className="col-span-2 text-foreground">
                  {inspectingEntry.quarantinedAt ? new Date(inspectingEntry.quarantinedAt).toLocaleString() : 'Unknown'}
                </span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Quarantined By:</span>
                <span className="col-span-2 text-foreground">{inspectingEntry.quarantinedBy || 'System'}</span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Classification:</span>
                <span className="col-span-2 text-foreground font-mono">{inspectingEntry.classification}</span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Quarantine Reason:</span>
                <span className="col-span-2 text-foreground">{inspectingEntry.reason || 'None specified'}</span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Size & Files:</span>
                <span className="col-span-2 text-foreground font-mono">
                  {formatBytes(inspectingEntry.directorySizeBytes)} ({inspectingEntry.fileCount} files)
                </span>
              </div>
              <div className="grid grid-cols-3 gap-2 py-2 border-b border-border">
                <span className="text-muted-foreground">Purge Eligibility:</span>
                <span className="col-span-2">
                  {inspectingEntry.purgeEligible ? (
                    <span className="text-emerald-400 font-medium">Eligible for permanent purge</span>
                  ) : (
                    <span className="text-amber-400 font-medium">
                      Ineligible — {inspectingEntry.ineligibilityReason || 'Metadata verification failed'}
                    </span>
                  )}
                </span>
              </div>
            </div>

            <div className="flex justify-end pt-2">
              <button
                type="button"
                onClick={() => setInspectingEntry(null)}
                className="px-4 py-2 rounded-xl bg-surface-raised hover:bg-surface-raised text-xs font-semibold text-foreground transition-colors cursor-pointer"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* TWO-STEP TYPED CONFIRMATION PURGE MODAL */}
      {purgeTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-xs">
          <div className="bg-[var(--surface-card)] border border-red-500/30 rounded-2xl max-w-lg w-full p-6 space-y-5 shadow-2xl animate-in fade-in duration-150">
            {/* Modal Header */}
            <div className="flex items-start gap-3">
              <div className="p-2.5 bg-red-500/15 border border-red-500/30 rounded-xl text-red-400 shrink-0">
                <ShieldAlert className="w-6 h-6" />
              </div>
              <div>
                <h3 className="text-base font-bold text-foreground tracking-tight">
                  Permanent Purge Confirmation
                </h3>
                <p className="text-xs text-red-300/90 mt-1">
                  Irreversible Destructive Action: This will permanently delete the quarantined workspace directory and all files within it from disk.
                </p>
              </div>
            </div>

            {/* Target Summary Box */}
            <div className="p-3.5 rounded-xl bg-surface border border-border text-xs space-y-1.5 font-mono">
              <div className="flex justify-between">
                <span className="text-muted-foreground font-sans">Target Directory:</span>
                <span className="font-bold text-foreground">{purgeTarget.originalDirName}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-muted-foreground font-sans">Quarantine ID:</span>
                <span className="text-muted-foreground truncate max-w-xs">{purgeTarget.quarantineId}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-muted-foreground font-sans">Payload Size:</span>
                <span className="text-foreground">{formatBytes(purgeTarget.directorySizeBytes)} ({purgeTarget.fileCount} files)</span>
              </div>
            </div>

            {/* Error in modal if any */}
            {purgeError && (
              <div className="p-3 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-xs flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0" />
                <span>{purgeError}</span>
              </div>
            )}

            {/* Typed Confirmation Step */}
            <div className="space-y-2">
              <label htmlFor="purge-confirm-input" className="block text-xs text-foreground font-medium">
                To confirm permanent deletion, type <strong className="text-red-400 font-mono select-all">{purgeTarget.originalDirName}</strong> below:
              </label>
              <input
                id="purge-confirm-input"
                data-testid="purge-confirm-input"
                type="text"
                value={confirmInput}
                onChange={(e) => setConfirmInput(e.target.value)}
                placeholder={purgeTarget.originalDirName}
                autoFocus
                disabled={isPurging}
                className="w-full px-3.5 py-2.5 rounded-xl bg-surface border border-border text-foreground placeholder-slate-600 text-xs font-mono focus:outline-none focus:ring-2 focus:ring-red-500/40 focus:border-red-500 transition-all"
              />
            </div>

            {/* Modal Actions */}
            <div className="flex items-center justify-end gap-2.5 pt-2 border-t border-border">
              <button
                type="button"
                onClick={closePurgeModal}
                disabled={isPurging}
                className="px-4 py-2 rounded-xl bg-surface-raised hover:bg-surface-raised text-xs font-semibold text-foreground transition-colors cursor-pointer disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                type="button"
                data-testid="confirm-purge-btn"
                onClick={executePurge}
                disabled={!isConfirmationValid || isPurging}
                className={`px-4 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-2 ${
                  isConfirmationValid && !isPurging
                    ? 'bg-red-600 hover:bg-red-500 text-white shadow-lg shadow-red-600/30 cursor-pointer'
                    : 'bg-surface-raised text-muted-foreground cursor-not-allowed border border-border'
                }`}
              >
                {isPurging ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Purging from Disk...</span>
                  </>
                ) : (
                  <>
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Permanently Purge</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

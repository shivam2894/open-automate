import React, { useState, useEffect } from 'react';
import {
  GitBranch as GitBranchIcon,
  GitCommit,
  GitPullRequest,
  Globe,
  RefreshCw,
  AlertCircle,
  CheckCircle2,
  AlertTriangle,
  UploadCloud,
  DownloadCloud,
  Layers,
  Copy,
  Check,
  Plus,
  Clock,
  ArrowRight,
  Eye,
  X,
  Key,
  ShieldCheck,
  Trash2,
  FolderGit2,
  FilePlus,
  FileX,
  FileEdit,
  RotateCcw,
  History,
} from 'lucide-react';
import {
  GitStatusResponse,
  GitCommitSummary,
  GitCommitDetail,
  GitDiffEntry,
  GitBranch,
  GitRemote,
  GitConflictFile,
  GitCredentialsPreview,
} from '../../types';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { DiffViewer } from './DiffViewer';
import { BranchManagementModal } from './BranchManagementModal';
import { RemoteManagementModal } from './RemoteManagementModal';
import { ConflictResolutionModal } from './ConflictResolutionModal';
import { copyToClipboard } from '../../utils/clipboard';
import { ForcePushConfirmModal } from './ForcePushConfirmModal';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface GitCollaborationSectionProps {
  projectId: string;
}

export const GitCollaborationSection: React.FC<GitCollaborationSectionProps> = ({ projectId }) => {
  const [status, setStatus] = useState<GitStatusResponse | null>(null);
  const [history, setHistory] = useState<GitCommitSummary[]>([]);
  const [branches, setBranches] = useState<GitBranch[]>([]);
  const [remotes, setRemotes] = useState<GitRemote[]>([]);
  const [conflicts, setConflicts] = useState<GitConflictFile[]>([]);
  const [workingTreeDiff, setWorkingTreeDiff] = useState<GitDiffEntry[]>([]);
  const [credentialsPreview, setCredentialsPreview] = useState<GitCredentialsPreview | null>(null);

  const [isLoading, setIsLoading] = useState(true);
  const [isInitializing, setIsInitializing] = useState(false);
  const [initBranchName, setInitBranchName] = useState('main');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [actionNotice, setActionNotice] = useState<string | null>(null);

  // Modals
  const [isBranchModalOpen, setIsBranchModalOpen] = useState(false);
  const [isRemoteModalOpen, setIsRemoteModalOpen] = useState(false);
  const [isConflictModalOpen, setIsConflictModalOpen] = useState(false);
  const [isForcePushModalOpen, setIsForcePushModalOpen] = useState(false);
  const [hasRejectedPush, setHasRejectedPush] = useState(false);
  const [selectedCommitSha, setSelectedCommitSha] = useState<string | null>(null);
  const [commitDetail, setCommitDetail] = useState<GitCommitDetail | null>(null);
  const [isLoadingCommitDetail, setIsLoadingCommitDetail] = useState(false);

  // Sync credentials state
  const [syncUsername, setSyncUsername] = useState('');
  const [syncToken, setSyncToken] = useState('');
  const [saveCredsChecked, setSaveCredsChecked] = useState(false);
  const [showSyncAuth, setShowSyncAuth] = useState(false);
  const [isSyncing, setIsSyncing] = useState(false);
  const [isSavingCreds, setIsSavingCreds] = useState(false);

  // Active view tab inside Git collaboration
  const [activeSubTab, setActiveSubTab] = useState<'history' | 'changes' | 'branches' | 'remotes'>('history');
  const [changeTypeFilter, setChangeTypeFilter] = useState<'ALL' | 'MODIFY' | 'ADD' | 'DELETE'>('ALL');

  // Compare revisions state
  const [compareOldSha, setCompareOldSha] = useState<string>('');
  const [compareNewSha, setCompareNewSha] = useState<string>('');
  const [comparisonDiff, setComparisonDiff] = useState<GitDiffEntry[] | null>(null);
  const [isComparing, setIsComparing] = useState(false);

  // Revert & Restore actions state
  const [revertCommitTarget, setRevertCommitTarget] = useState<GitCommitSummary | null>(null);
  const [restoreCommitTarget, setRestoreCommitTarget] = useState<GitCommitSummary | null>(null);
  const [customActionMessage, setCustomActionMessage] = useState('');
  const [isReverting, setIsReverting] = useState(false);
  const [isRestoring, setIsRestoring] = useState(false);
  const [revertModalError, setRevertModalError] = useState<string | null>(null);
  const [restoreModalError, setRestoreModalError] = useState<string | null>(null);
  const [confirmRestoreAcknowledged, setConfirmRestoreAcknowledged] = useState(false);

  const [copiedSha, setCopiedSha] = useState(false);

  const fetchAllGitData = async (preserveMessages: boolean = false) => {
    setIsLoading(true);
    if (!preserveMessages) {
      setErrorMessage(null);
    }
    try {
      const [statusRes, credsRes] = await Promise.all([
        api.getGitStatus(projectId),
        typeof api.getGitCredentials === 'function'
          ? api.getGitCredentials(projectId).catch(() => ({ hasSavedCredentials: false }))
          : Promise.resolve({ hasSavedCredentials: false }),
      ]);

      setStatus(statusRes);
      setCredentialsPreview(credsRes);

      // If repository is uninitialized, stop here
      if (statusRes.initialized === false) {
        setHistory([]);
        setBranches([]);
        setRemotes([]);
        setConflicts([]);
        setWorkingTreeDiff([]);
        setIsLoading(false);
        return;
      }

      const [historyRes, branchRes, remoteRes] = await Promise.all([
        api.getGitHistory(projectId, 50).catch(() => []),
        api.getGitBranches(projectId).catch(() => []),
        api.getGitRemotes(projectId).catch(() => []),
      ]);

      setHistory(historyRes);
      setBranches(branchRes);
      setRemotes(remoteRes);

      // If conflicts exist, fetch conflict details
      if (statusRes.hasConflicts || (statusRes.conflictingFiles && statusRes.conflictingFiles.length > 0)) {
        const confList = await api.getGitConflicts(projectId).catch(() => []);
        setConflicts(confList);
      } else {
        setConflicts([]);
      }

      // Fetch working tree diff
      const diffList = await api.getGitDiff(projectId).catch(() => []);
      setWorkingTreeDiff(diffList);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load Git repository state. Please try again.', 'GitCollaborationSection.fetchAllGitData'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchAllGitData();
  }, [projectId]);

  const handleInitGit = async () => {
    setIsInitializing(true);
    setErrorMessage(null);
    setActionNotice(null);
    try {
      const newStatus = await api.initGit(projectId, initBranchName.trim() || 'main');
      setStatus(newStatus);
      setActionNotice(`Initialized Git repository on branch '${initBranchName.trim() || 'main'}' with initial baseline commit.`);
      await fetchAllGitData(true);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to initialize Git repository. Please try again.', 'GitCollaborationSection.initRepo'),
      );
    } finally {
      setIsInitializing(false);
    }
  };

  const handleSaveCredentials = async () => {
    if (!syncToken.trim()) {
      setErrorMessage('Please enter a Personal Access Token or password to save.');
      return;
    }
    setIsSavingCreds(true);
    setErrorMessage(null);
    try {
      const updated = await api.saveGitCredentials(projectId, {
        username: syncUsername.trim() || undefined,
        token: syncToken.trim(),
      });
      setCredentialsPreview(updated);
      setSyncToken('');
      setSaveCredsChecked(false);
      setActionNotice('Git credentials encrypted and saved securely with AES-256-GCM.');
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to save Git credentials. Please try again.', 'GitCollaborationSection.saveCredentials'),
      );
    } finally {
      setIsSavingCreds(false);
    }
  };

  const handleDeleteCredentials = async () => {
    setIsSavingCreds(true);
    setErrorMessage(null);
    try {
      await api.deleteGitCredentials(projectId);
      setCredentialsPreview({ hasSavedCredentials: false });
      setActionNotice('Stored Git credentials removed.');
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to remove saved Git credentials. Please try again.', 'GitCollaborationSection.deleteCredentials'),
      );
    } finally {
      setIsSavingCreds(false);
    }
  };

  const handleCopySha = async (sha: string) => {
    const res = await copyToClipboard(sha);
    if (res.success) {
      setCopiedSha(true);
      setTimeout(() => setCopiedSha(false), 2000);
    }
  };

  const handleViewCommit = async (sha: string) => {
    setSelectedCommitSha(sha);
    setIsLoadingCommitDetail(true);
    try {
      const details = await api.getGitCommitDetails(projectId, sha);
      setCommitDetail(details);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load commit details. Please try again.', 'GitCollaborationSection.loadCommitDetails'),
      );
    } finally {
      setIsLoadingCommitDetail(false);
    }
  };

  const handleOpenRevert = (commit: GitCommitSummary) => {
    setRevertCommitTarget(commit);
    setCustomActionMessage('');
    setRevertModalError(null);
    setErrorMessage(null);
  };

  const handleCloseRevert = () => {
    if (isReverting) return;
    setRevertCommitTarget(null);
    setRevertModalError(null);
    setCustomActionMessage('');
  };

  const handleOpenRestore = (commit: GitCommitSummary) => {
    setRestoreCommitTarget(commit);
    setCustomActionMessage('');
    setConfirmRestoreAcknowledged(false);
    setRestoreModalError(null);
    setErrorMessage(null);
  };

  const handleCloseRestore = () => {
    if (isRestoring) return;
    setRestoreCommitTarget(null);
    setRestoreModalError(null);
    setCustomActionMessage('');
    setConfirmRestoreAcknowledged(false);
  };

  const handleExecuteRevert = async () => {
    if (!revertCommitTarget || isReverting) return;
    setIsReverting(true);
    setRevertModalError(null);
    setErrorMessage(null);
    try {
      const res = await api.revertGitCommit(projectId, revertCommitTarget.sha, {
        commitMessage: customActionMessage.trim() || undefined,
      });
      setActionNotice(`Successfully reverted commit ${revertCommitTarget.sha.substring(0, 7)} (created new recovery commit ${res.sha.substring(0, 7)}).`);
      setRevertCommitTarget(null);
      setRevertModalError(null);
      await fetchAllGitData(true);
    } catch (err: unknown) {
      const msg = getUserFriendlyError(err, 'Unable to revert commit. Please try again.', 'GitCollaborationSection.revertCommit');
      setRevertModalError(msg);
      setErrorMessage(msg);
    } finally {
      setIsReverting(false);
    }
  };

  const handleExecuteRestore = async () => {
    if (!restoreCommitTarget || isRestoring) return;
    setIsRestoring(true);
    setRestoreModalError(null);
    setErrorMessage(null);
    try {
      const res = await api.restoreGitToRevision(projectId, restoreCommitTarget.sha, {
        commitMessage: customActionMessage.trim() || undefined,
      });
      setActionNotice(`Successfully restored project definitions to revision ${restoreCommitTarget.sha.substring(0, 7)} (new commit ${res.sha.substring(0, 7)}).`);
      setRestoreCommitTarget(null);
      setRestoreModalError(null);
      await fetchAllGitData(true);
    } catch (err: unknown) {
      const msg = getUserFriendlyError(err, 'Unable to restore project definitions. Please try again.', 'GitCollaborationSection.restoreCommit');
      setRestoreModalError(msg);
      setErrorMessage(msg);
    } finally {
      setIsRestoring(false);
    }
  };

  const handleFetch = async () => {
    setIsSyncing(true);
    setErrorMessage(null);
    setActionNotice(null);
    try {
      // If save creds checked and token provided, save first
      if (saveCredsChecked && syncToken.trim()) {
        await api.saveGitCredentials(projectId, {
          username: syncUsername.trim() || undefined,
          token: syncToken.trim(),
        });
        const updated = await api.getGitCredentials(projectId);
        setCredentialsPreview(updated);
      }

      const res = await api.fetchGitRemote(projectId, {
        username: syncUsername || undefined,
        token: syncToken || undefined,
      });
      setActionNotice(res.message);
      await fetchAllGitData(true);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to fetch from remote repository. Please check your credentials and remote URL.', 'GitCollaborationSection.fetch'),
      );
    } finally {
      setIsSyncing(false);
    }
  };

  const handlePull = async () => {
    setIsSyncing(true);
    setErrorMessage(null);
    setActionNotice(null);
    try {
      if (saveCredsChecked && syncToken.trim()) {
        await api.saveGitCredentials(projectId, {
          username: syncUsername.trim() || undefined,
          token: syncToken.trim(),
        });
        const updated = await api.getGitCredentials(projectId);
        setCredentialsPreview(updated);
      }

      const res = await api.pullGitRemote(projectId, {
        username: syncUsername || undefined,
        token: syncToken || undefined,
      });
      setActionNotice(res.message);
      if (res.status === 'CONFLICT') {
        setIsConflictModalOpen(true);
      }
      await fetchAllGitData(true);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to pull from remote repository. Please check for conflicts or credential issues.', 'GitCollaborationSection.pull'),
      );
    } finally {
      setIsSyncing(false);
    }
  };

  const handlePush = async (force: boolean = false) => {
    setIsSyncing(true);
    setErrorMessage(null);
    setActionNotice(null);
    try {
      if (saveCredsChecked && syncToken.trim()) {
        await api.saveGitCredentials(projectId, {
          username: syncUsername.trim() || undefined,
          token: syncToken.trim(),
        });
        const updated = await api.getGitCredentials(projectId);
        setCredentialsPreview(updated);
      }

      const res = await api.pushGitRemote(projectId, {
        username: syncUsername || undefined,
        token: syncToken || undefined,
        force,
      });
      if (res.success) {
        setActionNotice(res.message);
        setHasRejectedPush(false);
        setIsForcePushModalOpen(false);
      } else {
        setErrorMessage(res.message);
        if (res.rejectedNonFastForward) {
          setHasRejectedPush(true);
        }
      }
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to push to remote repository. Please pull latest changes and check credentials.', 'GitCollaborationSection.push'),
      );
    } finally {
      setIsSyncing(false);
    }
    await fetchAllGitData(true);
  };

  const handleCompareRevisions = async () => {
    if (!compareOldSha || !compareNewSha) return;
    setIsComparing(true);
    setErrorMessage(null);
    try {
      const diff = await api.getGitDiff(projectId, compareOldSha, compareNewSha);
      setComparisonDiff(diff);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to compare revisions. Please verify both commit SHAs.', 'GitCollaborationSection.compareRevisions'),
      );
    } finally {
      setIsComparing(false);
    }
  };

  const formatTime = (iso?: string | null) => {
    if (!iso) return '-';
    try {
      const d = new Date(iso);
      return d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) + ' ' + d.toLocaleDateString();
    } catch {
      return iso;
    }
  };

  // Filtered diff entries
  const filteredDiff = workingTreeDiff.filter((diff) => {
    if (changeTypeFilter === 'ALL') return true;
    return diff.changeType === changeTypeFilter;
  });

  const modifiedCount = workingTreeDiff.filter((d) => d.changeType === 'MODIFY').length;
  const addedCount = workingTreeDiff.filter((d) => d.changeType === 'ADD').length;
  const deletedCount = workingTreeDiff.filter((d) => d.changeType === 'DELETE').length;

  const isWorkingTreeDirty = Boolean(status && !status.clean) || workingTreeDiff.length > 0;
  const dirtyCount = Math.max(
    workingTreeDiff.length,
    (status?.modifiedFiles?.length || 0) + (status?.untrackedFiles?.length || 0)
  );

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Deferred Git Banner if uninitialized */}
      {status && status.initialized === false && (
        <div className="p-6 rounded-2xl bg-gradient-to-r from-slate-900 via-slate-800 to-slate-900 border border-brand-500/30 shadow-xl space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <div className="p-3.5 rounded-xl bg-brand-500/10 text-brand-400 border border-brand-500/20 shrink-0">
                <FolderGit2 className="w-7 h-7" />
              </div>
              <div>
                <h3 className="text-lg font-bold text-foreground tracking-tight">Git Version Control Not Initialized</h3>
                <p className="text-xs text-foreground mt-1 max-w-2xl leading-relaxed">
                  This project was created with deferred Git version control. You can initialize a local Git repository anytime to enable
                  automatic atomic commits, branches, remote synchronization, and conflict resolution.
                </p>
              </div>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row sm:items-center gap-3 pt-2 border-t border-border">
            <div className="flex items-center gap-2">
              <label htmlFor="init-branch-input" className="text-xs font-semibold text-foreground shrink-0">Initial Branch:</label>
              <input
                id="init-branch-input"
                type="text"
                value={initBranchName}
                onChange={(e) => setInitBranchName(e.target.value)}
                placeholder="main"
                className="w-36 px-3 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-brand-500"
              />
            </div>
            <button
              onClick={handleInitGit}
              disabled={isInitializing}
              className="inline-flex items-center gap-2 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-bold transition-all shadow-md disabled:opacity-50"
            >
              <GitBranchIcon className="w-4 h-4" />
              <span>{isInitializing ? 'Initializing Git...' : 'Initialize Local Git Repository'}</span>
            </button>
          </div>
        </div>
      )}

      {/* Main Git Overview & Action Bar */}
      <div className={`p-6 ${ds.card.base} space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="p-3 rounded-xl bg-primary/10 text-primary border border-primary/20 shadow-[0_0_15px_-3px_var(--glow-primary)]">
              <GitBranchIcon className="w-6 h-6" />
            </div>
            <div>
              <div className="flex items-center gap-2.5 flex-wrap">
                <h2 className="text-xl font-bold text-foreground tracking-tight">Git Collaboration</h2>

                {status?.initialized !== false && status?.branch && (
                  <span className="font-mono text-xs px-2.5 py-0.5 rounded-full bg-background/80 border border-border text-primary font-semibold flex items-center gap-1.5 shadow-sm">
                    <GitBranchIcon className="w-3.5 h-3.5" />
                    <span>{status.branch}</span>
                  </span>
                )}

                {/* Upstream tracking branch & Ahead/Behind badges */}
                {status?.upstreamBranch && (
                  <div className="flex items-center gap-1.5 flex-wrap">
                    <span className="font-mono text-xs px-2 py-0.5 rounded-md bg-background/80 border border-border text-foreground font-medium flex items-center gap-1" title="Remote Tracking Branch">
                      <Globe className="w-3 h-3 text-cyan" />
                      <span>{status.upstreamBranch}</span>
                    </span>
                    {(status.aheadCount ?? 0) > 0 && (
                      <span className="px-2 py-0.5 rounded-md bg-primary/20 text-primary border border-primary/30 text-[11px] font-mono font-semibold flex items-center gap-1">
                        <UploadCloud className="w-3 h-3" />
                        <span>{status.aheadCount} ahead</span>
                      </span>
                    )}
                    {(status.behindCount ?? 0) > 0 && (
                      <span className="px-2 py-0.5 rounded-md bg-cyan/20 text-cyan border border-cyan/30 text-[11px] font-mono font-semibold flex items-center gap-1">
                        <DownloadCloud className="w-3 h-3" />
                        <span>{status.behindCount} behind</span>
                      </span>
                    )}
                    {(status.aheadCount ?? 0) === 0 && (status.behindCount ?? 0) === 0 && (
                      <span className="px-2 py-0.5 rounded-md bg-background/80 text-muted-foreground border border-border text-[11px] font-mono font-medium flex items-center gap-1">
                        <Check className="w-3 h-3 text-emerald-400" />
                        <span>In sync</span>
                      </span>
                    )}
                  </div>
                )}

                {status?.initialized !== false && (
                  status?.clean ? (
                    <span className="inline-flex items-center gap-1 font-mono text-[11px] px-2 py-0.5 rounded-md bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 font-medium">
                      <CheckCircle2 className="w-3 h-3" />
                      <span>Working Tree Clean</span>
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 font-mono text-[11px] px-2 py-0.5 rounded-md bg-amber-500/10 text-amber-400 border border-amber-500/20 font-medium">
                      <AlertTriangle className="w-3 h-3" />
                      <span>{(status?.modifiedFiles?.length || 0) + (status?.untrackedFiles?.length || 0)} Uncommitted</span>
                    </span>
                  )
                )}

                {/* Stored credentials badge */}
                {credentialsPreview?.hasSavedCredentials && (
                  <span className="inline-flex items-center gap-1 text-[11px] px-2 py-0.5 rounded-md bg-primary/10 border border-primary/25 text-primary font-mono" title="Authenticated Git Credentials Saved (AES-256-GCM)">
                    <ShieldCheck className="w-3 h-3 text-emerald-400" />
                    <span>{credentialsPreview.usernamePreview ? `${credentialsPreview.usernamePreview} • ` : ''}{credentialsPreview.tokenPreview}</span>
                  </span>
                )}
              </div>
              <p className="text-xs text-muted-foreground mt-1">
                Embedded driverless JGit version control with automatic commit-on-write and optimistic concurrency.
              </p>
            </div>
          </div>

          {/* Action Toolbar */}
          <div className="flex items-center gap-2 flex-wrap">
            <button
              onClick={() => setShowSyncAuth(!showSyncAuth)}
              className={`inline-flex items-center gap-1.5 px-2.5 py-2 rounded-lg text-xs font-semibold border transition-colors ${
                showSyncAuth
                  ? 'bg-brand-500/20 text-brand-300 border-brand-500/40'
                  : credentialsPreview?.hasSavedCredentials
                    ? 'bg-indigo-500/10 dark:bg-indigo-950/50 text-indigo-700 dark:text-indigo-300 border-indigo-700/50 hover:bg-indigo-500/10 dark:bg-indigo-900/50'
                    : 'bg-surface-raised text-foreground border-border hover:bg-surface-raised'
              }`}
              title="Remote credentials configuration"
            >
              <Key className="w-3.5 h-3.5 text-brand-400" />
              <span>Credentials</span>
            </button>
            <button
              onClick={handleFetch}
              disabled={isSyncing || status?.initialized === false || remotes.length === 0}
              className="inline-flex items-center gap-1.5 px-3 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg text-xs font-semibold border border-border transition-colors disabled:opacity-40"
              title="Fetch remote changes without modifying working tree"
            >
              <DownloadCloud className={`w-3.5 h-3.5 ${isSyncing ? 'animate-bounce' : ''}`} />
              <span>Fetch</span>
            </button>
            <button
              onClick={handlePull}
              disabled={isSyncing || status?.initialized === false || remotes.length === 0}
              className="inline-flex items-center gap-1.5 px-3 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg text-xs font-semibold border border-border transition-colors disabled:opacity-40"
              title="Pull remote changes into current branch"
            >
              <GitPullRequest className="w-3.5 h-3.5 text-indigo-400" />
              <span>Pull</span>
            </button>
            <button
              onClick={() => handlePush(false)}
              disabled={isSyncing || status?.initialized === false || remotes.length === 0}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors disabled:opacity-40 shadow-sm"
              title="Push current branch commits to remote (safe, non-force push)"
            >
              <UploadCloud className="w-3.5 h-3.5" />
              <span>Push</span>
            </button>
            {hasRejectedPush && (
              <button
                onClick={() => setIsForcePushModalOpen(true)}
                disabled={isSyncing || remotes.length === 0}
                className="inline-flex items-center gap-1.5 px-3 py-2 bg-rose-600/20 hover:bg-rose-600/30 text-rose-700 dark:text-rose-300 border border-rose-500/40 rounded-lg text-xs font-semibold transition-colors disabled:opacity-50 shadow-sm"
                title="Open explicit force push confirmation"
              >
                <AlertTriangle className="w-3.5 h-3.5 text-rose-400" />
                <span>Force Push...</span>
              </button>
            )}
            <button
              onClick={() => fetchAllGitData()}
              disabled={isLoading}
              className="p-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg border border-border transition-colors"
              title="Refresh repository state"
            >
              <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin text-brand-400' : ''}`} />
            </button>
          </div>
        </div>

        {/* Credentials dropdown bar */}
        {showSyncAuth && (
          <div className="p-4 rounded-xl bg-[var(--surface-card)] border border-border text-xs space-y-3 animate-fadeIn">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Key className="w-4 h-4 text-brand-400" />
                <span className="font-semibold text-foreground">Git Remote Authentication</span>
              </div>
              <span className="text-[10px] text-muted-foreground">Encrypted with AES-256-GCM when saved</span>
            </div>

            {/* If credentials are saved, show status & clear button */}
            {credentialsPreview?.hasSavedCredentials && (
              <div className="p-2.5 rounded-lg bg-emerald-500/10 dark:bg-emerald-950/30 border border-emerald-800/40 flex items-center justify-between gap-3 text-xs">
                <div className="flex items-center gap-2">
                  <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
                  <span className="text-emerald-800 dark:text-emerald-200">
                    Saved Credentials Active: <code className="font-mono font-bold text-foreground">{credentialsPreview.usernamePreview ? `${credentialsPreview.usernamePreview} • ` : ''}{credentialsPreview.tokenPreview}</code>
                  </span>
                </div>
                <button
                  onClick={handleDeleteCredentials}
                  disabled={isSavingCreds}
                  className="px-2 py-1 bg-rose-600/20 hover:bg-rose-600/40 text-rose-700 dark:text-rose-300 border border-rose-500/40 rounded text-[11px] font-semibold transition-colors flex items-center gap-1 shrink-0"
                >
                  <Trash2 className="w-3 h-3" />
                  <span>Clear Credentials</span>
                </button>
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              <input
                type="text"
                value={syncUsername}
                onChange={(e) => setSyncUsername(e.target.value)}
                placeholder="Username (e.g. shivam or git)"
                className="px-3 py-1.5 bg-surface border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 font-mono"
              />
              <input
                type="password"
                value={syncToken}
                onChange={(e) => setSyncToken(e.target.value)}
                placeholder={credentialsPreview?.hasSavedCredentials ? 'Replace Saved Token / PAT' : 'Personal Access Token (PAT) / Password'}
                className="px-3 py-1.5 bg-surface border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 font-mono"
              />
            </div>

            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-1">
              <label className="flex items-center gap-2 text-foreground cursor-pointer text-xs">
                <input
                  type="checkbox"
                  checked={saveCredsChecked}
                  onChange={(e) => setSaveCredsChecked(e.target.checked)}
                  className="w-3.5 h-3.5 rounded bg-surface border-border text-brand-600 focus:ring-0"
                />
                <span>Save credentials securely for this project (AES-256-GCM)</span>
              </label>

              <div className="flex items-center gap-2">
                <button
                  onClick={handleSaveCredentials}
                  disabled={isSavingCreds || !syncToken.trim()}
                  className="px-3 py-1.5 bg-surface-raised hover:bg-surface-raised disabled:opacity-40 text-foreground border border-border rounded-lg text-xs font-semibold transition-colors"
                >
                  Save Credentials Now
                </button>
                <button
                  onClick={() => setShowSyncAuth(false)}
                  className="px-2.5 py-1.5 text-muted-foreground hover:text-foreground text-xs font-medium"
                >
                  Close
                </button>
              </div>
            </div>
          </div>
        )}

        {/* Notice & Error Banners */}
        {actionNotice && (
          <div className="p-3 rounded-xl bg-emerald-500/10 dark:bg-emerald-950/40 border border-emerald-800/50 text-emerald-800 dark:text-emerald-200 text-xs flex items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
              <span>{actionNotice}</span>
            </div>
            <button onClick={() => setActionNotice(null)} className="text-emerald-400 hover:text-foreground">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        )}

        {errorMessage && (
          <div className="p-3 rounded-xl bg-red-500/10 dark:bg-red-950/40 border border-red-800/50 text-red-800 dark:text-red-200 text-xs flex items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
              <span>{errorMessage}</span>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              {hasRejectedPush && (
                <button
                  onClick={() => setIsForcePushModalOpen(true)}
                  className="px-2.5 py-1 bg-rose-600/30 hover:bg-rose-600/50 border border-rose-500/50 text-rose-200 rounded text-[11px] font-semibold transition-colors"
                >
                  Force Push...
                </button>
              )}
              <button onClick={() => { setErrorMessage(null); setHasRejectedPush(false); }} className="text-red-400 hover:text-foreground">
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        )}

        {/* Conflict Warning Banner */}
        {status?.hasConflicts && (
          <div className="p-4 rounded-xl bg-amber-500/10 dark:bg-amber-950/60 border border-amber-600/70 text-amber-900 dark:text-amber-200 text-xs flex items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <AlertTriangle className="w-6 h-6 text-amber-400 shrink-0" />
              <div>
                <p className="font-bold text-foreground text-sm">Merge Conflicts Detected</p>
                <p className="text-amber-900 dark:text-amber-200/90 text-xs mt-0.5">
                  {status.conflictingFiles?.length || conflicts.length} file(s) require interactive resolution before executions or mutations can proceed.
                </p>
              </div>
            </div>
            <button
              onClick={() => setIsConflictModalOpen(true)}
              className="px-4 py-2 bg-amber-600 hover:bg-amber-500 text-white font-bold text-xs rounded-lg shadow transition-colors shrink-0"
            >
              Resolve Conflicts
            </button>
          </div>
        )}

        {/* Status Quick Metrics */}
        {status && status.initialized !== false && (
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 pt-2 text-xs">
            <div className="p-3 rounded-xl bg-[var(--surface-card-muted)] border border-border">
              <span className="text-[10px] text-muted-foreground uppercase font-medium block">Current Revision</span>
              <div className="flex items-center gap-2 mt-1">
                <code className="font-mono text-xs text-brand-300 font-bold truncate">
                  {status.headCommitSha ? status.headCommitSha.substring(0, 8) : 'None'}
                </code>
                {status.headCommitSha && (
                  <button
                    onClick={() => handleCopySha(status.headCommitSha!)}
                    className="text-muted-foreground hover:text-foreground transition-colors"
                    title="Copy full SHA"
                  >
                    {copiedSha ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                  </button>
                )}
              </div>
            </div>

            <div className="p-3 rounded-xl bg-[var(--surface-card-muted)] border border-border">
              <span className="text-[10px] text-muted-foreground uppercase font-medium block">Total Commits</span>
              <span className="text-sm font-bold text-foreground mt-0.5 block">{status.totalCommits}</span>
            </div>

            <div className="p-3 rounded-xl bg-[var(--surface-card-muted)] border border-border">
              <span className="text-[10px] text-muted-foreground uppercase font-medium block">Branches</span>
              <button
                onClick={() => setIsBranchModalOpen(true)}
                className="text-sm font-bold text-brand-400 hover:underline mt-0.5 block"
              >
                {branches.length} available
              </button>
            </div>

            <div className="p-3 rounded-xl bg-[var(--surface-card-muted)] border border-border">
              <span className="text-[10px] text-muted-foreground uppercase font-medium block">Remotes</span>
              <button
                onClick={() => setIsRemoteModalOpen(true)}
                className="text-sm font-bold text-brand-400 hover:underline mt-0.5 block"
              >
                {remotes.length} configured
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Subtabs Navigation */}
      {status?.initialized !== false && (
        <>
          <div className="flex items-center gap-2 border-b border-border pb-px text-xs font-semibold">
            <button
              onClick={() => setActiveSubTab('history')}
              className={`flex items-center gap-1.5 px-4 py-2 rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeSubTab === 'history'
                  ? 'text-brand-400 border-brand-500 bg-[var(--surface-card)]'
                  : 'text-muted-foreground border-transparent hover:text-foreground'
              }`}
            >
              <GitCommit className="w-4 h-4" />
              <span>Commit History ({history.length})</span>
            </button>
            <button
              onClick={() => setActiveSubTab('changes')}
              className={`flex items-center gap-1.5 px-4 py-2 rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeSubTab === 'changes'
                  ? 'text-brand-400 border-brand-500 bg-[var(--surface-card)]'
                  : 'text-muted-foreground border-transparent hover:text-foreground'
              }`}
            >
              <Layers className="w-4 h-4" />
              <span>Working Tree Changes ({workingTreeDiff.length})</span>
            </button>
            <button
              onClick={() => setActiveSubTab('branches')}
              className={`flex items-center gap-1.5 px-4 py-2 rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeSubTab === 'branches'
                  ? 'text-brand-400 border-brand-500 bg-[var(--surface-card)]'
                  : 'text-muted-foreground border-transparent hover:text-foreground'
              }`}
            >
              <GitBranchIcon className="w-4 h-4" />
              <span>Branches ({branches.length})</span>
            </button>
            <button
              onClick={() => setActiveSubTab('remotes')}
              className={`flex items-center gap-1.5 px-4 py-2 rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeSubTab === 'remotes'
                  ? 'text-brand-400 border-brand-500 bg-[var(--surface-card)]'
                  : 'text-muted-foreground border-transparent hover:text-foreground'
              }`}
            >
              <Globe className="w-4 h-4" />
              <span>Remotes ({remotes.length})</span>
            </button>
          </div>

          {/* Subtab Content: History */}
          {activeSubTab === 'history' && (
            <div className="space-y-4">
              {/* Revision Comparison Bar */}
              <div className="p-4 rounded-xl border border-border bg-[var(--surface-card-muted)] text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <span className="font-semibold text-foreground">Compare Revisions:</span>
                <div className="flex items-center gap-2 flex-wrap">
                  <input
                    type="text"
                    placeholder="Old SHA"
                    value={compareOldSha}
                    onChange={(e) => setCompareOldSha(e.target.value)}
                    className="w-32 px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground font-mono"
                  />
                  <ArrowRight className="w-3.5 h-3.5 text-muted-foreground" />
                  <input
                    type="text"
                    placeholder="New SHA"
                    value={compareNewSha}
                    onChange={(e) => setCompareNewSha(e.target.value)}
                    className="w-32 px-2.5 py-1.5 bg-surface border border-border rounded text-xs text-foreground font-mono"
                  />
                  <button
                    onClick={handleCompareRevisions}
                    disabled={isComparing || !compareOldSha || !compareNewSha}
                    className="px-3 py-1.5 bg-brand-600 hover:bg-brand-500 disabled:opacity-50 text-white rounded font-semibold text-xs transition-colors"
                  >
                    Compare
                  </button>
                </div>
              </div>

              {/* Comparison Results */}
              {comparisonDiff && (
                <div className="space-y-3 p-4 rounded-xl bg-[var(--surface-card)] border border-border">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-foreground text-xs">
                      Diff: {compareOldSha.substring(0, 7)} .. {compareNewSha.substring(0, 7)} ({comparisonDiff.length} files)
                    </span>
                    <button
                      onClick={() => setComparisonDiff(null)}
                      className="text-xs text-muted-foreground hover:text-foreground"
                    >
                      Clear Diff
                    </button>
                  </div>
                  <div className="space-y-3">
                    {comparisonDiff.map((diff) => (
                      <DiffViewer key={diff.relativePath} diffEntry={diff} />
                    ))}
                  </div>
                </div>
              )}

              {/* Commit List */}
              <div className="border border-border rounded-2xl overflow-hidden divide-y divide-border bg-[var(--surface-card-muted)]">
                {history.length === 0 ? (
                  <div className="p-8 text-center text-xs text-muted-foreground">
                    No commits found in current branch history.
                  </div>
                ) : (
                  history.map((c) => (
                    <div
                      key={c.sha}
                      className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 hover:bg-surface-raised/70 transition-colors"
                    >
                      <div className="min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="font-mono text-xs font-bold text-brand-300 bg-brand-950/60 px-2 py-0.5 rounded border border-brand-700/50">
                            {c.sha.substring(0, 7)}
                          </span>
                          <h4 className="text-sm font-semibold text-foreground truncate max-w-lg">
                            {c.shortMessage}
                          </h4>
                        </div>
                        <div className="flex items-center gap-3 text-xs text-muted-foreground mt-1 flex-wrap">
                          <span>{c.authorName}</span>
                          <span>•</span>
                          <span className="flex items-center gap-1 font-mono text-[11px]">
                            <Clock className="w-3 h-3 text-muted-foreground" />
                            {formatTime(c.committedAt)}
                          </span>
                        </div>
                      </div>

                      <div className="flex items-center gap-2 self-start sm:self-auto shrink-0 flex-wrap">
                        <button
                          onClick={() => handleViewCommit(c.sha)}
                          className="px-2.5 py-1.5 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium rounded-lg border border-border transition-colors flex items-center gap-1.5"
                          title="Inspect commit diff"
                        >
                          <Eye className="w-3.5 h-3.5 text-brand-400" />
                          <span>Inspect Diff</span>
                        </button>
                        <button
                          onClick={() => handleOpenRevert(c)}
                          className="px-2.5 py-1.5 bg-surface-raised hover:bg-amber-500/10 dark:bg-amber-900/30 text-amber-800 dark:text-amber-300 hover:text-amber-900 dark:text-amber-200 text-xs font-medium rounded-lg border border-border hover:border-amber-600/50 transition-colors flex items-center gap-1.5"
                          title="Revert this commit (safe forward-commit reversal)"
                        >
                          <RotateCcw className="w-3.5 h-3.5 text-amber-400" />
                          <span>Revert</span>
                        </button>
                        <button
                          onClick={() => handleOpenRestore(c)}
                          className="px-2.5 py-1.5 bg-surface-raised hover:bg-rose-500/10 dark:bg-rose-900/30 text-rose-700 dark:text-rose-300 hover:text-rose-200 text-xs font-medium rounded-lg border border-border hover:border-rose-600/50 transition-colors flex items-center gap-1.5"
                          title="Restore project definitions to this historical revision"
                        >
                          <History className="w-3.5 h-3.5 text-rose-400" />
                          <span>Restore</span>
                        </button>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          )}

          {/* Subtab Content: Working Tree Changes */}
          {activeSubTab === 'changes' && (
            <div className="space-y-4">
              {workingTreeDiff.length === 0 ? (
                <div className="p-12 text-center border border-dashed border-border rounded-2xl bg-[var(--surface-card-muted)] text-muted-foreground text-xs">
                  <CheckCircle2 className="w-8 h-8 text-emerald-400 mx-auto mb-2" />
                  <p className="font-bold text-foreground text-sm">Working tree is clean</p>
                  <p className="mt-1">All Object Repository, test case, and test suite changes are committed to Git.</p>
                </div>
              ) : (
                <div className="space-y-4">
                  {/* Category Status Filters */}
                  <div className="flex items-center justify-between flex-wrap gap-2 pb-1">
                    <div className="flex items-center gap-2 flex-wrap">
                      <button
                        onClick={() => setChangeTypeFilter('ALL')}
                        className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                          changeTypeFilter === 'ALL'
                            ? 'bg-brand-600 text-white'
                            : 'bg-surface-raised text-foreground hover:bg-surface-raised'
                        }`}
                      >
                        All ({workingTreeDiff.length})
                      </button>
                      {modifiedCount > 0 && (
                        <button
                          onClick={() => setChangeTypeFilter('MODIFY')}
                          className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${
                            changeTypeFilter === 'MODIFY'
                              ? 'bg-amber-600 text-white'
                              : 'bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20 hover:bg-amber-500/20'
                          }`}
                        >
                          <FileEdit className="w-3.5 h-3.5" />
                          <span>Modified ({modifiedCount})</span>
                        </button>
                      )}
                      {addedCount > 0 && (
                        <button
                          onClick={() => setChangeTypeFilter('ADD')}
                          className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${
                            changeTypeFilter === 'ADD'
                              ? 'bg-emerald-600 text-white'
                              : 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/20 hover:bg-emerald-500/20'
                          }`}
                        >
                          <FilePlus className="w-3.5 h-3.5" />
                          <span>Added ({addedCount})</span>
                        </button>
                      )}
                      {deletedCount > 0 && (
                        <button
                          onClick={() => setChangeTypeFilter('DELETE')}
                          className={`px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${
                            changeTypeFilter === 'DELETE'
                              ? 'bg-rose-600 text-white'
                              : 'bg-rose-500/10 text-rose-700 dark:text-rose-300 border border-rose-500/20 hover:bg-rose-500/20'
                          }`}
                        >
                          <FileX className="w-3.5 h-3.5" />
                          <span>Deleted ({deletedCount})</span>
                        </button>
                      )}
                    </div>
                  </div>

                  <div className="space-y-4">
                    {filteredDiff.map((diff) => (
                      <DiffViewer key={diff.relativePath} diffEntry={diff} />
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}

          {/* Subtab Content: Branches */}
          {activeSubTab === 'branches' && (
            <div className="space-y-4">
              <div className="flex justify-between items-center">
                <span className="text-xs text-muted-foreground">Manage local and remote-tracking branches:</span>
                <button
                  onClick={() => setIsBranchModalOpen(true)}
                  className="px-3.5 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>New Branch</span>
                </button>
              </div>

              <div className="divide-y divide-border border border-border rounded-2xl overflow-hidden bg-[var(--surface-card-muted)]">
                {branches.map((b) => (
                  <div key={b.name} className="p-4 flex items-center justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <GitBranchIcon className={`w-4 h-4 ${b.current ? 'text-emerald-400' : 'text-muted-foreground'}`} />
                        <span className="font-mono text-sm font-bold text-foreground">{b.name}</span>
                        {b.current && (
                          <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30">
                            CHECKED OUT
                          </span>
                        )}
                      </div>
                      {b.commitSha && (
                        <p className="font-mono text-xs text-muted-foreground mt-1 truncate">
                          HEAD: {b.commitSha.substring(0, 7)} — {b.commitMessage || '-'}
                        </p>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Subtab Content: Remotes */}
          {activeSubTab === 'remotes' && (
            <div className="space-y-4">
              <div className="flex justify-between items-center">
                <span className="text-xs text-muted-foreground">Configure remote upstream synchronization:</span>
                <button
                  onClick={() => setIsRemoteModalOpen(true)}
                  className="px-3.5 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Configure Remotes</span>
                </button>
              </div>

              <div className="divide-y divide-border border border-border rounded-2xl overflow-hidden bg-[var(--surface-card-muted)]">
                {remotes.length === 0 ? (
                  <div className="p-8 text-center text-xs text-muted-foreground">
                    No remotes configured. Click "Configure Remotes" to add an upstream repository.
                  </div>
                ) : (
                  remotes.map((r) => (
                    <div key={r.name} className="p-4 flex items-center justify-between gap-3">
                      <div>
                        <span className="font-mono text-sm font-bold text-foreground">{r.name}</span>
                        <p className="font-mono text-xs text-muted-foreground mt-1">{r.fetchUrl}</p>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          )}
        </>
      )}

      {/* Commit Detail Modal */}
      {selectedCommitSha && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn"
          role="dialog"
          aria-modal="true"
        >
          <div className="relative w-full max-w-4xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden text-foreground">
            <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-[var(--surface-card)]">
              <div className="flex items-center gap-2.5">
                <GitCommit className="w-5 h-5 text-brand-400" />
                <span className="font-mono text-sm font-bold text-foreground">
                  Commit: {selectedCommitSha.substring(0, 8)}
                </span>
              </div>
              <button
                onClick={() => {
                  setSelectedCommitSha(null);
                  setCommitDetail(null);
                }}
                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-6 space-y-4 max-h-[75vh] overflow-y-auto">
              {isLoadingCommitDetail ? (
                <div className="p-12 text-center text-muted-foreground text-xs">
                  <RefreshCw className="w-6 h-6 animate-spin mx-auto mb-2 text-brand-400" />
                  Loading commit details...
                </div>
              ) : commitDetail ? (
                <div className="space-y-4">
                  <div className="p-4 rounded-xl bg-black/60 border border-border space-y-2">
                    <h3 className="font-bold text-foreground text-sm">{commitDetail.shortMessage}</h3>
                    {commitDetail.fullMessage && commitDetail.fullMessage !== commitDetail.shortMessage && (
                      <p className="text-xs text-foreground whitespace-pre-wrap">{commitDetail.fullMessage}</p>
                    )}
                    <div className="flex items-center gap-3 text-xs text-muted-foreground pt-2 border-t border-border">
                      <span>Author: {commitDetail.authorName} &lt;{commitDetail.authorEmail}&gt;</span>
                      <span>•</span>
                      <span>{formatTime(commitDetail.committedAt)}</span>
                    </div>
                  </div>

                  <span className="text-xs font-semibold text-foreground block">
                    Changed Files ({commitDetail.changedFiles.length}):
                  </span>
                  <div className="space-y-3">
                    {commitDetail.changedFiles.map((diff) => (
                      <DiffViewer key={diff.relativePath} diffEntry={diff} />
                    ))}
                  </div>
                </div>
              ) : null}
            </div>
          </div>
        </div>
      )}

      {/* Branch Modal */}
      <BranchManagementModal
        isOpen={isBranchModalOpen}
        projectId={projectId}
        branches={branches}
        currentBranch={status?.branch || branches.find(b => b.current)?.name || ''}
        onClose={() => setIsBranchModalOpen(false)}
        onRefresh={fetchAllGitData}
      />

      {/* Remote Modal */}
      <RemoteManagementModal
        isOpen={isRemoteModalOpen}
        projectId={projectId}
        remotes={remotes}
        onClose={() => setIsRemoteModalOpen(false)}
        onRefresh={fetchAllGitData}
      />

      {/* Conflict Modal */}
      <ConflictResolutionModal
        isOpen={isConflictModalOpen}
        projectId={projectId}
        conflicts={conflicts}
        onClose={() => setIsConflictModalOpen(false)}
        onResolved={fetchAllGitData}
      />

      {/* Force Push Confirmation Modal */}
      <ForcePushConfirmModal
        isOpen={isForcePushModalOpen}
        branchName={status?.branch || 'main'}
        remoteName={remotes[0]?.name || 'origin'}
        isPushing={isSyncing}
        onClose={() => setIsForcePushModalOpen(false)}
        onConfirm={async () => {
          await handlePush(true);
        }}
      />

      {/* Revert Commit Confirmation Modal */}
      {revertCommitTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fade-in">
          <div className="bg-[var(--surface-card)] border border-border rounded-2xl w-full max-w-lg p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2 text-amber-400 font-semibold text-sm">
                <RotateCcw className="w-4 h-4" />
                <span>Revert Commit</span>
              </div>
              <button
                onClick={handleCloseRevert}
                disabled={isReverting}
                className="text-muted-foreground hover:text-foreground p-1 rounded-lg disabled:opacity-50"
                aria-label="Close"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs text-foreground">
              <p>
                Reverting creates a new forward commit that applies the inverse of the selected commit's changes.
                Existing Git history is never rewritten or deleted.
              </p>

              <div className="p-3 bg-surface/70 border border-border rounded-xl space-y-1.5 font-mono text-[11px]">
                <div className="flex items-center gap-2">
                  <span className="text-muted-foreground">SHA:</span>
                  <span className="text-brand-300 font-bold">{revertCommitTarget.sha}</span>
                </div>
                <div className="flex items-start gap-2">
                  <span className="text-muted-foreground">Message:</span>
                  <span className="text-foreground font-sans">{revertCommitTarget.shortMessage}</span>
                </div>
              </div>

              {revertModalError && (
                <div
                  role="alert"
                  className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl flex items-start gap-2.5 text-xs text-rose-200 animate-fadeIn"
                >
                  <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
                  <div className="flex-1 min-w-0">
                    <p className="font-semibold text-rose-400">Revert Failed</p>
                    <p className="text-rose-700 dark:text-rose-300/90 mt-0.5 break-words">{revertModalError}</p>
                  </div>
                </div>
              )}

              {isWorkingTreeDirty && (
                <div className="p-3 bg-amber-500/10 border border-amber-500/30 rounded-xl flex items-start gap-2.5 text-xs text-amber-900 dark:text-amber-200">
                  <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
                  <div>
                    <p className="font-semibold">Working tree contains uncommitted changes ({dirtyCount} file{dirtyCount === 1 ? '' : 's'})</p>
                    <p className="text-amber-800 dark:text-amber-300/80 mt-0.5">Reverting requires a clean working tree. Please commit, discard, or save changes in the Changes tab before proceeding.</p>
                  </div>
                </div>
              )}

              <div>
                <label className="block text-muted-foreground mb-1 font-sans">Custom Commit Message (optional)</label>
                <input
                  type="text"
                  value={customActionMessage}
                  onChange={(e) => setCustomActionMessage(e.target.value)}
                  placeholder={`Revert "${revertCommitTarget.shortMessage}"`}
                  className="w-full bg-surface border border-border rounded-xl px-3 py-2 text-xs text-foreground focus:outline-none focus:border-brand-500"
                />
              </div>
            </div>

            <div className="flex justify-end gap-3 pt-3 border-t border-border">
              <button
                onClick={handleCloseRevert}
                disabled={isReverting}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-semibold rounded-xl disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                onClick={handleExecuteRevert}
                disabled={isReverting || isWorkingTreeDirty}
                className="px-4 py-2 bg-amber-600 hover:bg-amber-500 disabled:opacity-50 text-white text-xs font-semibold rounded-xl flex items-center gap-1.5 shadow-lg shadow-amber-950/50"
              >
                {isReverting ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Reverting...</span>
                  </>
                ) : (
                  <>
                    <RotateCcw className="w-3.5 h-3.5" />
                    <span>Confirm Revert</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Restore Revision Confirmation Modal */}
      {restoreCommitTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-surface/85 backdrop-blur-sm animate-fade-in">
          <div className="bg-[var(--surface-card)] border border-rose-900/40 rounded-2xl w-full max-w-lg p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2 text-rose-400 font-semibold text-sm">
                <History className="w-4 h-4" />
                <span>Restore Project Definitions</span>
              </div>
              <button
                onClick={handleCloseRestore}
                disabled={isRestoring}
                className="text-muted-foreground hover:text-foreground p-1 rounded-lg disabled:opacity-50"
                aria-label="Close"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs text-foreground">
              <div className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl flex items-start gap-2.5 text-xs text-rose-200">
                <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
                <div>
                  <p className="font-semibold">Notice: Restoring Historical Definitions</p>
                  <p className="text-rose-700 dark:text-rose-300/80 mt-0.5">
                    This will restore all Git-managed definitions (Object Repository, Test Cases, Test Suites, and project configuration) to the exact state of commit {restoreCommitTarget.sha.substring(0, 7)}.
                  </p>
                  <p className="text-rose-700 dark:text-rose-300/80 mt-1">
                    A new recovery commit will be created on top of HEAD. Existing Git history, test execution records, and persistent database artifacts are safely preserved.
                  </p>
                </div>
              </div>

              <div className="p-3 bg-surface/70 border border-border rounded-xl space-y-1.5 font-mono text-[11px]">
                <div className="flex items-center gap-2">
                  <span className="text-muted-foreground">Target Revision:</span>
                  <span className="text-rose-700 dark:text-rose-300 font-bold">{restoreCommitTarget.sha}</span>
                </div>
                <div className="flex items-start gap-2">
                  <span className="text-muted-foreground">Message:</span>
                  <span className="text-foreground font-sans">{restoreCommitTarget.shortMessage}</span>
                </div>
              </div>

              {restoreModalError && (
                <div
                  role="alert"
                  className="p-3 bg-rose-500/10 border border-rose-500/30 rounded-xl flex items-start gap-2.5 text-xs text-rose-200 animate-fadeIn"
                >
                  <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
                  <div className="flex-1 min-w-0">
                    <p className="font-semibold text-rose-400">Restore Failed</p>
                    <p className="text-rose-700 dark:text-rose-300/90 mt-0.5 break-words">{restoreModalError}</p>
                  </div>
                </div>
              )}

              {isWorkingTreeDirty && (
                <div className="p-3 bg-amber-500/10 border border-amber-500/30 rounded-xl flex items-start gap-2.5 text-xs text-amber-900 dark:text-amber-200">
                  <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
                  <div>
                    <p className="font-semibold">Working tree contains uncommitted changes ({dirtyCount} file{dirtyCount === 1 ? '' : 's'})</p>
                    <p className="text-amber-800 dark:text-amber-300/80 mt-0.5">Restore requires a clean working tree. Please commit, discard, or save changes in the Changes tab before proceeding.</p>
                  </div>
                </div>
              )}

              <div>
                <label className="block text-muted-foreground mb-1 font-sans">Custom Restore Commit Message (optional)</label>
                <input
                  type="text"
                  value={customActionMessage}
                  onChange={(e) => setCustomActionMessage(e.target.value)}
                  placeholder={`Restore project definitions to revision ${restoreCommitTarget.sha.substring(0, 7)}`}
                  className="w-full bg-surface border border-border rounded-xl px-3 py-2 text-xs text-foreground focus:outline-none focus:border-rose-500"
                />
              </div>

              <label className="flex items-start gap-2 pt-1 cursor-pointer">
                <input
                  type="checkbox"
                  checked={confirmRestoreAcknowledged}
                  onChange={(e) => setConfirmRestoreAcknowledged(e.target.checked)}
                  className="rounded border-border bg-surface text-rose-500 focus:ring-rose-500 mt-0.5"
                />
                <span className="text-foreground select-none">
                  I understand that project definitions will be rolled back to this historical state and committed as a forward recovery revision.
                </span>
              </label>
            </div>

            <div className="flex justify-end gap-3 pt-3 border-t border-border">
              <button
                onClick={handleCloseRestore}
                disabled={isRestoring}
                className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-semibold rounded-xl disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                onClick={handleExecuteRestore}
                disabled={isRestoring || isWorkingTreeDirty || !confirmRestoreAcknowledged}
                className="px-4 py-2 bg-rose-600 hover:bg-rose-500 disabled:opacity-50 text-white text-xs font-semibold rounded-xl flex items-center gap-1.5 shadow-lg shadow-rose-950/50"
              >
                {isRestoring ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Restoring...</span>
                  </>
                ) : (
                  <>
                    <History className="w-3.5 h-3.5" />
                    <span>Restore to This Revision</span>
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

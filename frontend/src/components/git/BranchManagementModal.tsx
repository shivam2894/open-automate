import React, { useState } from 'react';
import {
  X,
  GitBranch as GitBranchIcon,
  Plus,
  Check,
  Trash2,
  ArrowRightCircle,
  AlertCircle,
  Globe,
  Radio,
  CheckCircle2,
} from 'lucide-react';
import { GitBranch } from '../../types';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';

interface BranchManagementModalProps {
  isOpen: boolean;
  projectId: string;
  branches: GitBranch[];
  currentBranch: string;
  onClose: () => void;
  onRefresh: () => Promise<void>;
}

interface RemoteActionPrompt {
  remoteBranch: string;
  candidateLocalName: string;
  alreadyExists: boolean;
}

export const BranchManagementModal: React.FC<BranchManagementModalProps> = ({
  isOpen,
  projectId,
  branches,
  currentBranch,
  onClose,
  onRefresh,
}) => {
  const [newBranchName, setNewBranchName] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Modal / prompt state when selecting a remote branch
  const [remotePrompt, setRemotePrompt] = useState<RemoteActionPrompt | null>(null);
  const [customTrackingLocalName, setCustomTrackingLocalName] = useState('');

  if (!isOpen) return null;

  // Separate local and remote-tracking branches (filtering out /HEAD pointers)
  const localBranches = branches.filter((b) => !b.remote);
  const remoteBranches = branches.filter((b) => b.remote && !b.name.endsWith('/HEAD'));

  // The actual current branch is identified directly by JGit's isCurrent flag or matching prop
  const activeBranchName = localBranches.find((b) => b.current)?.name || currentBranch;

  const handleCreateBranch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newBranchName.trim()) return;

    setIsSubmitting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await api.createGitBranch(projectId, newBranchName.trim());
      setSuccessMessage(`Branch '${newBranchName.trim()}' created successfully.`);
      setNewBranchName('');
      await onRefresh();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to create branch. Please check the branch name.', 'BranchManagementModal.createBranch'));
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleLocalCheckout = async (branchName: string) => {
    if (branchName === activeBranchName) return;

    setIsSubmitting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await api.checkoutGitBranch(projectId, branchName);
      setSuccessMessage(`Switched to branch '${branchName}'.`);
      await onRefresh();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to switch branch. Please commit or discard local changes first.', 'BranchManagementModal.switchBranch'));
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleRemoteClick = (remoteBranchName: string) => {
    setErrorMessage(null);
    setSuccessMessage(null);

    // Extract default local candidate name: "origin/main" -> "main"
    const candidate = remoteBranchName.includes('/')
      ? remoteBranchName.substring(remoteBranchName.indexOf('/') + 1)
      : remoteBranchName;

    const exists = localBranches.some((lb) => lb.name === candidate);
    setRemotePrompt({
      remoteBranch: remoteBranchName,
      candidateLocalName: candidate,
      alreadyExists: exists,
    });
    setCustomTrackingLocalName(candidate);
  };

  const handleConfirmRemoteAction = async () => {
    if (!remotePrompt) return;

    setIsSubmitting(true);
    setErrorMessage(null);
    setSuccessMessage(null);

    try {
      if (remotePrompt.alreadyExists) {
        // Switch to the existing local branch
        await api.checkoutGitBranch(projectId, remotePrompt.candidateLocalName);
        setSuccessMessage(`Switched to existing local branch '${remotePrompt.candidateLocalName}'.`);
      } else {
        // Create local tracking branch from remote
        const targetLocal = customTrackingLocalName.trim() || remotePrompt.candidateLocalName;
        await api.checkoutGitBranch(projectId, targetLocal, true, remotePrompt.remoteBranch);
        setSuccessMessage(`Created and checked out local branch '${targetLocal}' tracking '${remotePrompt.remoteBranch}'.`);
      }
      setRemotePrompt(null);
      await onRefresh();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to process remote branch action. Please try again.', 'BranchManagementModal.remoteBranchAction'));
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDelete = async (branchName: string) => {
    if (branchName === activeBranchName) return;
    if (!window.confirm(`Are you sure you want to delete branch '${branchName}'?`)) return;

    setIsSubmitting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await api.deleteGitBranch(projectId, branchName, true);
      setSuccessMessage(`Deleted branch '${branchName}'.`);
      await onRefresh();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to delete branch. Please try again.', 'BranchManagementModal.deleteBranch'));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn"
      role="dialog"
      aria-modal="true"
    >
      <div className="relative w-full max-w-xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden text-foreground flex flex-col max-h-[85vh]">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-[var(--surface-card)] flex-shrink-0">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-400">
              <GitBranchIcon className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground leading-tight">Branch Management</h2>
              <p className="text-xs text-muted-foreground">Switch, track, create, or delete Git branches</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Scrollable Body */}
        <div className="p-6 space-y-5 overflow-y-auto flex-1">
          {/* Notifications */}
          {errorMessage && (
            <div className="p-3 rounded-xl bg-red-500/10 dark:bg-red-950/40 border border-red-800/50 text-red-800 dark:text-red-200 text-xs flex items-center gap-2">
              <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
              <span>{errorMessage}</span>
            </div>
          )}

          {successMessage && (
            <div className="p-3 rounded-xl bg-emerald-500/10 dark:bg-emerald-950/40 border border-emerald-800/50 text-emerald-800 dark:text-emerald-200 text-xs flex items-center gap-2">
              <Check className="w-4 h-4 text-emerald-400 shrink-0" />
              <span>{successMessage}</span>
            </div>
          )}

          {/* Remote Action Modal / Confirmation Dialog */}
          {remotePrompt && (
            <div className="p-4 rounded-xl bg-surface border border-brand-500/40 space-y-3 animate-fadeIn">
              <div className="flex items-center justify-between">
                <span className="text-xs font-bold text-brand-700 dark:text-brand-300 flex items-center gap-1.5">
                  <Globe className="w-3.5 h-3.5" />
                  {remotePrompt.alreadyExists
                    ? `Switch to Local Branch '${remotePrompt.candidateLocalName}'?`
                    : `Track Remote Branch '${remotePrompt.remoteBranch}'`}
                </span>
                <button
                  type="button"
                  onClick={() => setRemotePrompt(null)}
                  className="text-muted-foreground hover:text-foreground text-xs"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>

              {remotePrompt.alreadyExists ? (
                <p className="text-xs text-foreground">
                  A corresponding local branch <code className="text-brand-700 dark:text-brand-300 font-mono font-semibold">{remotePrompt.candidateLocalName}</code> already exists. Would you like to switch to it and configure tracking to <code className="text-muted-foreground font-mono">{remotePrompt.remoteBranch}</code>?
                </p>
              ) : (
                <div className="space-y-2">
                  <p className="text-xs text-foreground">
                    No local branch tracks <code className="text-brand-700 dark:text-brand-300 font-mono font-semibold">{remotePrompt.remoteBranch}</code> yet. Specify a local branch name to create and checkout:
                  </p>
                  <div>
                    <label className="text-[11px] text-muted-foreground block mb-1">Local Branch Name</label>
                    <input
                      type="text"
                      value={customTrackingLocalName}
                      onChange={(e) => setCustomTrackingLocalName(e.target.value)}
                      placeholder={remotePrompt.candidateLocalName}
                      disabled={isSubmitting}
                      className="w-full px-3 py-1.5 bg-[var(--surface-card)] border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-brand-500"
                    />
                  </div>
                </div>
              )}

              <div className="flex items-center justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setRemotePrompt(null)}
                  disabled={isSubmitting}
                  className="px-3 py-1.5 bg-surface-raised hover:bg-surface-raised text-foreground text-xs rounded-lg transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={handleConfirmRemoteAction}
                  disabled={isSubmitting || (!remotePrompt.alreadyExists && !customTrackingLocalName.trim())}
                  className="px-3.5 py-1.5 bg-brand-600 hover:bg-brand-500 text-white text-xs font-semibold rounded-lg flex items-center gap-1.5 transition-colors disabled:opacity-50"
                >
                  <CheckCircle2 className="w-3.5 h-3.5" />
                  <span>
                    {remotePrompt.alreadyExists
                      ? `Switch to '${remotePrompt.candidateLocalName}'`
                      : `Create & Checkout '${customTrackingLocalName.trim() || remotePrompt.candidateLocalName}'`}
                  </span>
                </button>
              </div>
            </div>
          )}

          {/* Create Branch Form */}
          <form onSubmit={handleCreateBranch} className="space-y-2">
            <label className="text-xs font-semibold text-foreground block">Create New Branch</label>
            <div className="flex gap-2">
              <input
                type="text"
                value={newBranchName}
                onChange={(e) => setNewBranchName(e.target.value)}
                placeholder="e.g. feature/checkout-flow"
                disabled={isSubmitting}
                className="flex-1 px-3 py-2 bg-surface border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
              />
              <button
                type="submit"
                disabled={isSubmitting || !newBranchName.trim()}
                className="px-4 py-2 bg-brand-600 hover:bg-brand-500 disabled:opacity-50 text-white text-xs font-semibold rounded-lg flex items-center gap-1.5 transition-colors"
              >
                <Plus className="w-4 h-4" />
                <span>Create</span>
              </button>
            </div>
          </form>

          {/* Section 1: Local Branches */}
          <div className="space-y-2 pt-1">
            <div className="flex items-center justify-between">
              <label className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                <GitBranchIcon className="w-3.5 h-3.5 text-brand-400" />
                <span>Local Branches ({localBranches.length})</span>
              </label>
              <span className="text-[10px] text-muted-foreground">Current checkout active</span>
            </div>

            <div className="divide-y divide-border border border-border rounded-xl overflow-hidden bg-[var(--surface-card-muted)]">
              {localBranches.length === 0 ? (
                <div className="p-3 text-center text-xs text-muted-foreground">No local branches found</div>
              ) : (
                localBranches.map((b) => {
                  const isCurrent = b.current || b.name === activeBranchName;
                  const isProtected = b.name.toLowerCase() === 'main' || b.name.toLowerCase() === 'master';

                  return (
                    <div
                      key={b.name}
                      className={`p-3 flex items-center justify-between gap-3 transition-colors ${
                        isCurrent ? 'bg-brand-950/20' : 'hover:bg-surface-raised/70'
                      }`}
                    >
                      <div className="flex items-center gap-2 min-w-0">
                        <GitBranchIcon
                          className={`w-4 h-4 shrink-0 ${isCurrent ? 'text-emerald-400' : 'text-muted-foreground'}`}
                        />
                        <span
                          className={`font-mono text-xs truncate ${isCurrent ? 'font-bold text-foreground' : 'text-foreground'}`}
                        >
                          {b.name}
                        </span>
                        {isCurrent && (
                          <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30">
                            CURRENT
                          </span>
                        )}
                        {b.upstreamBranch && (
                          <span
                            className="px-1.5 py-0.5 rounded text-[10px] font-mono text-muted-foreground bg-[var(--surface-card)] border border-border flex items-center gap-1"
                            title={`Tracks remote branch ${b.upstreamBranch}`}
                          >
                            <Globe className="w-2.5 h-2.5 text-brand-400" />
                            <span>tracks {b.upstreamBranch}</span>
                          </span>
                        )}
                      </div>

                      <div className="flex items-center gap-2 shrink-0">
                        {!isCurrent && (
                          <button
                            type="button"
                            onClick={() => handleLocalCheckout(b.name)}
                            disabled={isSubmitting}
                            className="px-2.5 py-1 bg-surface-raised hover:bg-surface-raised text-foreground text-xs font-medium rounded transition-colors flex items-center gap-1"
                            title="Switch to this local branch"
                          >
                            <ArrowRightCircle className="w-3.5 h-3.5 text-brand-400" />
                            <span>Switch</span>
                          </button>
                        )}

                        {!isCurrent && !isProtected && (
                          <button
                            type="button"
                            onClick={() => handleDelete(b.name)}
                            disabled={isSubmitting}
                            className="p-1 text-muted-foreground hover:text-rose-400 transition-colors rounded hover:bg-rose-500/10 dark:bg-rose-950/30"
                            title="Delete branch"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>

          {/* Section 2: Remote-Tracking Branches */}
          <div className="space-y-2 pt-2">
            <div className="flex items-center justify-between">
              <label className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                <Globe className="w-3.5 h-3.5 text-indigo-400" />
                <span>Remote-Tracking Branches ({remoteBranches.length})</span>
              </label>
              <span className="text-[10px] text-muted-foreground">Click to track or switch</span>
            </div>

            <div className="divide-y divide-border border border-border rounded-xl overflow-hidden bg-[var(--surface-card-muted)]">
              {remoteBranches.length === 0 ? (
                <div className="p-3 text-center text-xs text-muted-foreground">
                  No remote branches fetched. Run 'Fetch' or 'Pull' from remote.
                </div>
              ) : (
                remoteBranches.map((b) => {
                  const candidate = b.name.includes('/') ? b.name.substring(b.name.indexOf('/') + 1) : b.name;
                  const matchingLocal = localBranches.find((lb) => lb.name === candidate);
                  const isTrackedAndCurrent = matchingLocal && (matchingLocal.current || matchingLocal.name === activeBranchName);

                  return (
                    <div
                      key={b.name}
                      className="p-3 flex items-center justify-between gap-3 hover:bg-surface-raised/70 transition-colors"
                    >
                      <div className="flex items-center gap-2 min-w-0">
                        <Globe className="w-4 h-4 shrink-0 text-indigo-400" />
                        <span className="font-mono text-xs text-foreground truncate">{b.name}</span>
                        <span className="px-1.5 py-0.5 rounded text-[10px] font-medium bg-indigo-500/10 dark:bg-indigo-950/40 text-indigo-700 dark:text-indigo-300 border border-indigo-800/50">
                          REMOTE
                        </span>
                        {isTrackedAndCurrent && (
                          <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30">
                            TRACKED (CURRENT)
                          </span>
                        )}
                      </div>

                      <div className="flex items-center gap-2 shrink-0">
                        {matchingLocal ? (
                          !isTrackedAndCurrent && (
                            <button
                              type="button"
                              onClick={() => handleRemoteClick(b.name)}
                              disabled={isSubmitting}
                              className="px-2.5 py-1 bg-surface-raised hover:bg-surface-raised text-brand-700 dark:text-brand-300 text-xs font-medium rounded transition-colors flex items-center gap-1"
                              title={`Local branch '${candidate}' exists. Click to switch.`}
                            >
                              <ArrowRightCircle className="w-3.5 h-3.5 text-brand-400" />
                              <span>Switch to '{candidate}'</span>
                            </button>
                          )
                        ) : (
                          <button
                            type="button"
                            onClick={() => handleRemoteClick(b.name)}
                            disabled={isSubmitting}
                            className="px-2.5 py-1 bg-indigo-500/10 dark:bg-indigo-950/50 hover:bg-indigo-500/10 dark:bg-indigo-900/60 text-indigo-800 dark:text-indigo-200 text-xs font-semibold rounded border border-indigo-700/60 transition-colors flex items-center gap-1.5"
                            title={`Create local tracking branch for ${b.name}`}
                          >
                            <Radio className="w-3.5 h-3.5 text-indigo-400" />
                            <span>Checkout / Track</span>
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

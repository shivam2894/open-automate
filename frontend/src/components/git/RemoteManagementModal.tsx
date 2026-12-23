import React, { useState } from 'react';
import { X, Globe, Plus, Trash2, Check, AlertCircle } from 'lucide-react';
import { GitRemote } from '../../types';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';

interface RemoteManagementModalProps {
  isOpen: boolean;
  projectId: string;
  remotes: GitRemote[];
  onClose: () => void;
  onRefresh: () => Promise<void>;
}

export const RemoteManagementModal: React.FC<RemoteManagementModalProps> = ({
  isOpen,
  projectId,
  remotes,
  onClose,
  onRefresh,
}) => {
  const [remoteName, setRemoteName] = useState('origin');
  const [remoteUrl, setRemoteUrl] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  if (!isOpen) return null;

  const handleAddRemote = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!remoteName.trim() || !remoteUrl.trim()) return;

    setIsSubmitting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await api.addGitRemote(projectId, remoteName.trim(), remoteUrl.trim());
      setSuccessMessage(`Remote '${remoteName.trim()}' added successfully.`);
      setRemoteUrl('');
      await onRefresh();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to add remote repository. Please check the remote name and URL.', 'RemoteManagementModal.addRemote'));
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleRemoveRemote = async (name: string) => {
    if (!window.confirm(`Are you sure you want to remove remote '${name}'?`)) return;

    setIsSubmitting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await api.removeGitRemote(projectId, name);
      setSuccessMessage(`Remote '${name}' removed.`);
      await onRefresh();
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to remove remote repository. Please try again.', 'RemoteManagementModal.removeRemote'));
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
      <div className="relative w-full max-w-lg bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden text-foreground">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-[var(--surface-card)]">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-indigo-500/10 border border-indigo-500/20 text-indigo-400">
              <Globe className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground leading-tight">Remote Repositories</h2>
              <p className="text-xs text-muted-foreground">Configure upstream Git remotes for synchronization</p>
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

        {/* Body */}
        <div className="p-6 space-y-5 max-h-[75vh] overflow-y-auto">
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

          {/* Add Remote Form */}
          <form onSubmit={handleAddRemote} className="space-y-3 p-4 rounded-xl border border-border bg-[var(--surface-card-muted)]">
            <h3 className="text-xs font-semibold text-foreground">Add New Remote</h3>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
              <input
                type="text"
                value={remoteName}
                onChange={(e) => setRemoteName(e.target.value)}
                placeholder="origin"
                disabled={isSubmitting}
                className="px-3 py-2 bg-surface border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 font-mono"
              />
              <input
                type="text"
                value={remoteUrl}
                onChange={(e) => setRemoteUrl(e.target.value)}
                placeholder="https://github.com/org/repo.git"
                disabled={isSubmitting}
                className="sm:col-span-2 px-3 py-2 bg-surface border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 font-mono"
              />
            </div>
            <button
              type="submit"
              disabled={isSubmitting || !remoteName.trim() || !remoteUrl.trim()}
              className="px-4 py-2 bg-brand-600 hover:bg-brand-500 disabled:opacity-50 text-white text-xs font-semibold rounded-lg flex items-center gap-1.5 transition-colors"
            >
              <Plus className="w-4 h-4" />
              <span>Add Remote</span>
            </button>
          </form>

          {/* Remotes List */}
          <div className="space-y-2">
            <label className="text-xs font-semibold text-foreground block">
              Configured Remotes ({remotes.length})
            </label>
            {remotes.length === 0 ? (
              <div className="p-6 text-center text-xs text-muted-foreground border border-dashed border-border rounded-xl">
                No remotes configured. Add one above to enable fetch, pull, and push.
              </div>
            ) : (
              <div className="divide-y divide-border border border-border rounded-xl overflow-hidden bg-[var(--surface-card-muted)]">
                {remotes.map((r) => (
                  <div key={r.name} className="p-3 flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <Globe className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
                        <span className="font-mono text-xs font-bold text-foreground">{r.name}</span>
                      </div>
                      <p className="font-mono text-[11px] text-muted-foreground truncate mt-1">
                        Fetch: {r.fetchUrl || '-'}
                      </p>
                      {r.pushUrl && r.pushUrl !== r.fetchUrl && (
                        <p className="font-mono text-[11px] text-muted-foreground truncate">
                          Push: {r.pushUrl}
                        </p>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => handleRemoveRemote(r.name)}
                      disabled={isSubmitting}
                      className="p-1 text-muted-foreground hover:text-rose-400 transition-colors rounded hover:bg-rose-500/10 dark:bg-rose-950/30"
                      title="Remove remote"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

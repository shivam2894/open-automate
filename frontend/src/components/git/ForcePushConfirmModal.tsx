import React, { useState } from 'react';
import { AlertOctagon, X, ArrowUpRight } from 'lucide-react';

interface ForcePushConfirmModalProps {
  isOpen: boolean;
  onClose: () => void;
  onConfirm: () => Promise<void>;
  branchName: string;
  remoteName?: string;
  isPushing?: boolean;
}

export const ForcePushConfirmModal: React.FC<ForcePushConfirmModalProps> = ({
  isOpen,
  onClose,
  onConfirm,
  branchName,
  remoteName = 'origin',
  isPushing = false,
}) => {
  const [confirmed, setConfirmed] = useState(false);
  const [confirmText, setConfirmText] = useState('');

  if (!isOpen) return null;

  const canSubmit = confirmed && confirmText.trim().toUpperCase() === 'FORCE PUSH';

  const handleConfirm = async () => {
    if (!canSubmit) return;
    await onConfirm();
    setConfirmed(false);
    setConfirmText('');
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="bg-[var(--surface-card)] border border-rose-500/50 rounded-2xl max-w-md w-full p-6 shadow-2xl relative text-foreground animate-in fade-in zoom-in-95 duration-150">
        <button
          onClick={onClose}
          disabled={isPushing}
          className="absolute top-4 right-4 p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </button>

        <div className="flex items-center gap-3 mb-4">
          <div className="w-10 h-10 rounded-xl bg-rose-500/20 border border-rose-500/30 flex items-center justify-center text-rose-400 shrink-0">
            <AlertOctagon className="w-6 h-6" />
          </div>
          <div>
            <h3 className="text-base font-bold text-rose-700 dark:text-rose-300">
              Confirm Force Push
            </h3>
            <p className="text-xs text-muted-foreground">
              History-rewriting destructive operation
            </p>
          </div>
        </div>

        <div className="p-3.5 rounded-xl bg-rose-500/10 dark:bg-rose-950/30 border border-rose-900/50 text-xs text-rose-800 dark:text-rose-200 leading-relaxed mb-4">
          <p className="font-semibold mb-1 flex items-center gap-1.5 text-rose-700 dark:text-rose-300">
            <span>High Risk Operation</span>
          </p>
          <p>
            Force-pushing to <strong className="font-mono text-foreground">{remoteName}/{branchName}</strong> will overwrite the remote repository history with your local commits.
            Any commits on the remote branch not present in your local branch will be permanently lost for all team members.
          </p>
        </div>

        <div className="space-y-4 mb-6">
          <label className="flex items-start gap-2.5 cursor-pointer select-none">
            <input
              type="checkbox"
              checked={confirmed}
              onChange={(e) => setConfirmed(e.target.checked)}
              className="mt-0.5 rounded border-border text-rose-500 focus:ring-rose-500/30 bg-surface-raised"
            />
            <span className="text-xs text-foreground">
              I understand that force-pushing overwrites remote history and cannot be recovered.
            </span>
          </label>

          <div>
            <label className="block text-xs font-semibold text-foreground mb-1.5">
              Type <code className="text-rose-400 bg-surface px-1 py-0.5 rounded text-[11px]">FORCE PUSH</code> to confirm:
            </label>
            <input
              type="text"
              value={confirmText}
              onChange={(e) => setConfirmText(e.target.value)}
              placeholder="FORCE PUSH"
              className="w-full px-3 py-2 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:border-rose-500 focus:ring-1 focus:ring-rose-500 outline-none"
            />
          </div>
        </div>

        <div className="flex items-center justify-end gap-2.5">
          <button
            type="button"
            onClick={onClose}
            disabled={isPushing}
            className="px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg text-xs font-semibold transition-colors disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={handleConfirm}
            disabled={!canSubmit || isPushing}
            className="inline-flex items-center gap-1.5 px-4 py-2 bg-rose-600 hover:bg-rose-500 disabled:bg-rose-500/10 dark:bg-rose-950/50 disabled:text-rose-800 text-white rounded-lg text-xs font-semibold transition-colors disabled:cursor-not-allowed shadow-sm"
          >
            <ArrowUpRight className="w-4 h-4" />
            <span>{isPushing ? 'Force Pushing...' : 'Confirm Force Push'}</span>
          </button>
        </div>
      </div>
    </div>
  );
};

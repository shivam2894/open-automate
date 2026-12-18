import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Info, ShieldAlert, X, XCircle } from 'lucide-react';
import { HealingProposal } from '../../types/healing';
import { ActionRiskBadge, HealingStatusBadge } from './HealingStatusBadge';
import { TruncatedValue } from './TruncatedValue';

interface ApproveDialogProps {
  isOpen: boolean;
  proposal: HealingProposal | null;
  objectName?: string;
  isSubmitting: boolean;
  errorMessage: string | null;
  onConfirm: (promoteToPrimary: boolean, reason?: string) => void;
  onClose: () => void;
}

export const ApproveProposalDialog: React.FC<ApproveDialogProps> = ({
  isOpen,
  proposal,
  objectName,
  isSubmitting,
  errorMessage,
  onConfirm,
  onClose,
}) => {
  const [promoteToPrimary, setPromoteToPrimary] = useState(true);
  const [note, setNote] = useState('');

  useEffect(() => {
    if (isOpen) {
      setPromoteToPrimary(true);
      setNote('');
    }
  }, [isOpen, proposal?.id]);

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !isSubmitting) onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, isSubmitting, onClose]);

  if (!isOpen || !proposal) return null;

  const isHighRisk = (proposal.actionRisk || '').toUpperCase() === 'HIGH';
  const isRecoverableGitApplied = proposal.status === 'GIT_APPLIED';
  const confPct =
    proposal.confidenceScore != null
      ? `${(Number(proposal.confidenceScore) * 100).toFixed(1)}%`
      : 'Unavailable';

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/55 backdrop-blur-[2px] p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="approve-proposal-title"
    >
      <div className="w-full max-w-xl rounded-xl border border-border bg-card text-card-foreground shadow-2xl overflow-hidden animate-in fade-in-0 zoom-in-95 duration-200 ease-[cubic-bezier(0.23,1,0.32,1)] motion-reduce:animate-none">
        <div className="flex items-center justify-between px-5 py-4 border-b border-border">
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="w-5 h-5 text-emerald-500 shrink-0" aria-hidden="true" />
            <h3 id="approve-proposal-title" className="text-base font-semibold">
              {isRecoverableGitApplied
                ? 'Finalize Recoverable Healing Approval'
                : 'Approve Self-Healing Proposal'}
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close approval dialog"
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition-colors disabled:opacity-50"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-4 text-sm max-h-[75vh] overflow-y-auto">
          <div className="rounded-lg border border-blue-500/30 bg-blue-500/10 px-3.5 py-2.5 text-xs text-blue-700 dark:text-blue-300 flex items-start gap-2">
            <Info className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
            <span>
              Approving this proposal updates the saved locator for this TestObject so future test
              runs use the new selector automatically.
            </span>
          </div>

          {isHighRisk && (
            <div className="rounded-lg border border-rose-500/40 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-700 dark:text-rose-300 flex items-start gap-2">
              <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <div>
                <p className="font-semibold">HIGH-RISK ACTION WARNING</p>
                <p className="mt-0.5">
                  This action targets a sensitive or destructive control (such as delete, submit, or
                  payment). Double-check the proposed locator before approving.
                </p>
              </div>
            </div>
          )}

          {isRecoverableGitApplied && (
            <div className="rounded-lg border border-amber-500/35 bg-amber-500/10 px-3.5 py-2.5 text-xs text-amber-700 dark:text-amber-300 flex items-start gap-2">
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>
                The updated locator has already been saved to this TestObject. Confirming will
                finish marking this proposal as approved.
              </span>
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 rounded-lg border border-border bg-muted/30 p-3.5 text-xs">
            <div className="min-w-0">
              <span className="text-muted-foreground block">TestObject</span>
              <TruncatedValue
                value={objectName || proposal.objectId}
                mono={!objectName}
                className="font-medium mt-0.5"
              />
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Status & Risk</span>
              <div className="flex flex-wrap items-center gap-1.5 mt-1">
                <HealingStatusBadge status={proposal.status} compact />
                <ActionRiskBadge risk={proposal.actionRisk} />
              </div>
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Confidence</span>
              <span className="font-mono font-semibold tabular-nums mt-0.5 block">{confPct}</span>
            </div>
            <div className="min-w-0">
              <span className="text-muted-foreground block">Captured Object Revision</span>
              <TruncatedValue
                value={proposal.objectRevision}
                fallback="None recorded"
                className="mt-0.5"
              />
            </div>
          </div>

          <div className="space-y-2 text-xs">
            <div className="rounded-lg border border-border bg-muted/20 p-3">
              <span className="text-muted-foreground font-mono uppercase text-[10px]">
                Original Locator ({proposal.originalStrategy})
              </span>
              <pre className="mt-1 font-mono text-foreground whitespace-pre-wrap break-all">
                {proposal.originalValue}
              </pre>
            </div>
            <div className="rounded-lg border border-emerald-500/35 bg-emerald-500/5 p-3">
              <span className="text-emerald-700 dark:text-emerald-300 font-mono uppercase text-[10px]">
                Proposed Replacement ({proposal.proposedStrategy})
              </span>
              <pre className="mt-1 font-mono text-foreground whitespace-pre-wrap break-all">
                {proposal.proposedValue}
              </pre>
            </div>
          </div>

          {!isRecoverableGitApplied && (
            <label className="flex items-start gap-2.5 text-xs cursor-pointer select-none">
              <input
                type="checkbox"
                checked={promoteToPrimary}
                onChange={(e) => setPromoteToPrimary(e.target.checked)}
                disabled={isSubmitting}
                className="mt-0.5 rounded border-border text-primary focus:ring-primary"
              />
              <span>
                <span className="font-medium text-foreground block">
                  Promote proposed locator to Priority 1 (Primary)
                </span>
                <span className="text-muted-foreground">
                  Uncheck to add it as a secondary fallback locator instead of replacing primary order.
                </span>
              </span>
            </label>
          )}

          <div>
            <label htmlFor="approve-note" className="block text-xs font-medium text-muted-foreground mb-1">
              Approval note (optional)
            </label>
            <input
              id="approve-note"
              type="text"
              maxLength={512}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              disabled={isSubmitting}
              placeholder="Optional audit note for this approval..."
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/50"
            />
          </div>

          {errorMessage && (
            <div
              role="alert"
              className="rounded-lg border border-rose-500/40 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-700 dark:text-rose-300"
            >
              {errorMessage}
            </div>
          )}
        </div>

        <div className="flex items-center justify-end gap-2.5 px-5 py-3.5 border-t border-border bg-muted/20">
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            className="px-3.5 py-1.5 rounded-lg border border-border text-xs font-medium text-foreground hover:bg-muted transition-[background-color,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)] active:scale-[0.97] disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => onConfirm(promoteToPrimary, note.trim() || undefined)}
            disabled={isSubmitting}
            className="px-4 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-medium transition-[background-color,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)] active:scale-[0.97] disabled:opacity-50"
          >
            {isSubmitting
              ? 'Applying...'
              : isRecoverableGitApplied
                ? 'Finalize Approval'
                : 'Confirm Approval'}
          </button>
        </div>
      </div>
    </div>
  );
};

interface RejectDialogProps {
  isOpen: boolean;
  proposal: HealingProposal | null;
  objectName?: string;
  isSubmitting: boolean;
  errorMessage: string | null;
  onConfirm: (reason?: string) => void;
  onClose: () => void;
}

export const RejectProposalDialog: React.FC<RejectDialogProps> = ({
  isOpen,
  proposal,
  objectName,
  isSubmitting,
  errorMessage,
  onConfirm,
  onClose,
}) => {
  const [reason, setReason] = useState('');

  useEffect(() => {
    if (isOpen) setReason('');
  }, [isOpen, proposal?.id]);

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !isSubmitting) onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, isSubmitting, onClose]);

  if (!isOpen || !proposal) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/55 backdrop-blur-[2px] p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="reject-proposal-title"
    >
      <div className="w-full max-w-lg rounded-xl border border-border bg-card text-card-foreground shadow-2xl overflow-hidden animate-in fade-in-0 zoom-in-95 duration-200 ease-[cubic-bezier(0.23,1,0.32,1)] motion-reduce:animate-none">
        <div className="flex items-center justify-between px-5 py-4 border-b border-border">
          <div className="flex items-center gap-2.5">
            <XCircle className="w-5 h-5 text-rose-500 shrink-0" aria-hidden="true" />
            <h3 id="reject-proposal-title" className="text-base font-semibold">
              Reject Self-Healing Proposal
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close rejection dialog"
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition-colors disabled:opacity-50"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-4 text-sm">
          <p className="text-xs text-muted-foreground">
            Rejecting this proposal preserves it in the audit history and leaves{' '}
            <strong className="text-foreground">{objectName || proposal.objectId}</strong> unchanged
            in the Object Repository.
          </p>

          <div className="rounded-lg border border-border bg-muted/20 p-3 text-xs">
            <span className="text-muted-foreground font-mono uppercase text-[10px]">
              Proposed ({proposal.proposedStrategy})
            </span>
            <pre className="mt-1 font-mono text-foreground whitespace-pre-wrap break-all">
              {proposal.proposedValue}
            </pre>
          </div>

          <div>
            <label htmlFor="reject-reason" className="block text-xs font-medium text-foreground mb-1">
              Rejection reason (optional, max 512 chars)
            </label>
            <textarea
              id="reject-reason"
              rows={3}
              maxLength={512}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              disabled={isSubmitting}
              placeholder="Explain why this candidate is incorrect or unsafe..."
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/50"
            />
          </div>

          {errorMessage && (
            <div
              role="alert"
              className="rounded-lg border border-rose-500/40 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-700 dark:text-rose-300"
            >
              {errorMessage}
            </div>
          )}
        </div>

        <div className="flex items-center justify-end gap-2.5 px-5 py-3.5 border-t border-border bg-muted/20">
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            className="px-3.5 py-1.5 rounded-lg border border-border text-xs font-medium text-foreground hover:bg-muted transition-[background-color,transform] duration-150 ease-[cubic-bezier(0.23,1,0.32,1)] active:scale-[0.97] disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => onConfirm(reason.trim() || undefined)}
            disabled={isSubmitting}
            className="px-4 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-xs font-medium transition-colors active:scale-[0.98] disabled:opacity-50"
          >
            {isSubmitting ? 'Rejecting...' : 'Confirm Rejection'}
          </button>
        </div>
      </div>
    </div>
  );
};

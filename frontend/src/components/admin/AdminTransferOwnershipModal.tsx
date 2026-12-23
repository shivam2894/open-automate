import React, { useState, useEffect } from 'react';
import { X, ShieldAlert, ArrowRight, Loader2, AlertCircle, Users } from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { isAbortError, withAbortSignal } from '../../utils/abort';
import { AdminProjectSummary, AdminProjectMember } from '../../types';

interface AdminTransferOwnershipModalProps {
  isOpen: boolean;
  onClose: () => void;
  project: AdminProjectSummary;
  onSuccess: () => void;
}

export const AdminTransferOwnershipModal: React.FC<AdminTransferOwnershipModalProps> = ({
  isOpen,
  onClose,
  project,
  onSuccess,
}) => {
  const [members, setMembers] = useState<AdminProjectMember[]>([]);
  const [selectedMemberId, setSelectedMemberId] = useState<string>('');
  const [reason, setReason] = useState<string>('');
  const [isLoadingMembers, setIsLoadingMembers] = useState(true);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen) {
      setMembers([]);
      setSelectedMemberId('');
      setReason('');
      setError(null);
      return;
    }

    const controller = new AbortController();
    setIsLoadingMembers(true);
    setError(null);

    withAbortSignal(controller.signal, () => api.adminGetProjectMembers(project.id))
      .then((data) => {
        if (!controller.signal.aborted) {
          setMembers(data);
          const eligible = data.filter((m) => m.userId !== project.ownerId && m.status === 'ACTIVE');
          if (eligible.length > 0) {
            setSelectedMemberId(eligible[0].userId);
          }
        }
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        setError(
          getUserFriendlyError(err, 'Unable to load project members. Please try again.', 'AdminTransferOwnershipModal.fetchMembers'),
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setIsLoadingMembers(false);
        }
      });

    return () => {
      controller.abort();
    };
  }, [isOpen, project.id, project.ownerId]);

  if (!isOpen) return null;

  const eligibleMembers = members.filter(
    (m) => m.userId !== project.ownerId && m.status === 'ACTIVE'
  );

  const selectedMember = eligibleMembers.find((m) => m.userId === selectedMemberId);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedMemberId) {
      setError('Please select an eligible project member to receive ownership');
      return;
    }
    if (!reason.trim()) {
      setError('A valid reason for administrative ownership override is required');
      return;
    }
    if (reason.trim().length > 500) {
      setError('Reason cannot exceed 500 characters');
      return;
    }

    setIsSubmitting(true);
    setError(null);

    try {
      await api.adminTransferProjectOwnership(project.id, {
        newOwnerUserId: selectedMemberId,
        reason: reason.trim(),
      });
      onSuccess();
      onClose();
    } catch (err: unknown) {
      setError(
        getUserFriendlyError(err, 'Unable to transfer project ownership. Please try again.', 'AdminTransferOwnershipModal.transfer'),
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-lg bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-[var(--surface-card-muted)]">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400">
              <ShieldAlert className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-foreground">Reassign Project Ownership</h2>
              <p className="text-xs text-muted-foreground">Administrative Governance Override</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Content */}
        <form onSubmit={handleSubmit} className="p-6 space-y-5">
          {error && (
            <div className="p-3 rounded-xl bg-red-500/10 border border-red-500/20 flex items-start gap-2.5 text-xs text-red-400">
              <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
              <span>{error}</span>
            </div>
          )}

          {/* Project & Current Owner Summary */}
          <div className="p-3.5 rounded-xl bg-[var(--surface-card-muted)] border border-border space-y-2 text-xs">
            <div className="flex justify-between items-center text-muted-foreground">
              <span>Target Project:</span>
              <span className="font-semibold text-foreground">{project.name}</span>
            </div>
            <div className="flex justify-between items-center text-muted-foreground">
              <span>Current Owner:</span>
              <span className="text-foreground">
                {project.ownerFullName} ({project.ownerEmail})
              </span>
            </div>
            <div className="flex justify-between items-center text-muted-foreground">
              <span>Owner Account Status:</span>
              <span
                className={`px-2 py-0.5 rounded text-[10px] font-bold ${
                  project.ownerStatus === 'ACTIVE'
                    ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                    : project.ownerStatus === 'SUSPENDED'
                    ? 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
                    : 'bg-red-500/10 text-red-400 border border-red-500/20'
                }`}
              >
                {project.ownerStatus}
              </span>
            </div>
          </div>

          {/* Eligible Member Selection */}
          <div className="space-y-1.5">
            <label className="block text-xs font-semibold text-foreground">
              New Project Owner <span className="text-brand-400">*</span>
            </label>
            {isLoadingMembers ? (
              <div className="flex items-center justify-center py-6 text-muted-foreground text-xs gap-2">
                <Loader2 className="w-4 h-4 animate-spin text-brand-400" />
                <span>Loading project members...</span>
              </div>
            ) : eligibleMembers.length === 0 ? (
              <div className="p-3.5 rounded-xl bg-amber-500/10 border border-amber-500/20 text-xs text-amber-700 dark:text-amber-300 space-y-1">
                <div className="font-semibold flex items-center gap-1.5">
                  <Users className="w-4 h-4" />
                  <span>No Eligible Transfer Candidates Found</span>
                </div>
                <p className="text-[11px] text-amber-700 dark:text-amber-300/80 leading-relaxed">
                  Ownership can only be transferred to an existing, active member of the project.
                  Currently, this project contains no other active members. Add an active team member to the project first before transferring ownership.
                </p>
              </div>
            ) : (
              <select
                value={selectedMemberId}
                onChange={(e) => setSelectedMemberId(e.target.value)}
                disabled={isSubmitting}
                className="w-full px-3.5 py-2.5 bg-surface border border-border rounded-xl text-xs text-foreground focus:outline-none focus:border-brand-500"
              >
                {eligibleMembers.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName} ({m.email}) — Current Role: {m.role}
                  </option>
                ))}
              </select>
            )}
          </div>

          {/* Reason Field */}
          <div className="space-y-1.5">
            <div className="flex justify-between items-center text-xs">
              <label className="font-semibold text-foreground">
                Governance Audit Reason <span className="text-brand-400">*</span>
              </label>
              <span className={`text-[10px] ${reason.length > 500 ? 'text-red-400 font-bold' : 'text-muted-foreground'}`}>
                {reason.length} / 500
              </span>
            </div>
            <textarea
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Provide a mandatory reason for this administrative ownership override (e.g. employee departure, reorganization)..."
              rows={3}
              maxLength={500}
              disabled={isSubmitting}
              className="w-full px-3.5 py-2.5 bg-surface border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 resize-none"
            />
          </div>

          {/* Impact Warning */}
          {selectedMember && (
            <div className="p-3 rounded-xl bg-[var(--surface-card-muted)] border border-amber-500/30 text-[11px] text-foreground space-y-1.5">
              <div className="font-semibold text-amber-400 flex items-center gap-1.5">
                <ShieldAlert className="w-3.5 h-3.5" />
                <span>Governance Consequences:</span>
              </div>
              <ul className="list-disc list-inside space-y-0.5 text-muted-foreground text-[11px]">
                <li>
                  <strong className="text-foreground">{selectedMember.fullName}</strong> will be promoted to primary project <strong className="text-brand-400">OWNER</strong>.
                </li>
                <li>
                  Former owner <strong className="text-foreground">{project.ownerFullName}</strong> will be demoted to <strong className="text-foreground">MAINTAINER</strong>.
                </li>
                <li>
                  This action is recorded in the immutable platform security audit log.
                </li>
              </ul>
            </div>
          )}

          {/* Footer buttons */}
          <div className="flex items-center justify-end gap-3 pt-2 border-t border-border">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-4 py-2 rounded-xl text-xs font-semibold text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isSubmitting || eligibleMembers.length === 0 || !selectedMemberId || !reason.trim() || reason.length > 500}
              className="inline-flex items-center gap-2 px-5 py-2 rounded-xl text-xs font-bold text-white bg-amber-600 hover:bg-amber-500 disabled:opacity-50 disabled:pointer-events-none transition-colors shadow-lg shadow-amber-600/20"
            >
              {isSubmitting ? (
                <>
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                  <span>Transferring...</span>
                </>
              ) : (
                <>
                  <span>Confirm Ownership Override</span>
                  <ArrowRight className="w-3.5 h-3.5" />
                </>
              )}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

import React, { useState, useEffect, useCallback } from 'react';
import {
  Users,
  UserPlus,
  Shield,
  ShieldAlert,
  Wrench,
  Eye,
  Trash2,
  RefreshCw,
  AlertCircle,
  CheckCircle2,
  ArrowRightLeft,
  X,
  Mail,
  Calendar,
  Lock,
} from 'lucide-react';
import { ProjectMember, ProjectRole } from '../../types';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { useAuth } from '../../context/AuthContext';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface ProjectMembersSectionProps {
  projectId: string;
}

export const ProjectMembersSection: React.FC<ProjectMembersSectionProps> = ({ projectId }) => {
  const { user: currentUser } = useAuth();

  const [members, setMembers] = useState<ProjectMember[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Add Member Modal State
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);
  const [addEmail, setAddEmail] = useState('');
  const [addRole, setAddRole] = useState<'MAINTAINER' | 'VIEWER'>('VIEWER');
  const [isSubmittingAdd, setIsSubmittingAdd] = useState(false);
  const [addError, setAddError] = useState<string | null>(null);

  // Transfer Ownership Modal State
  const [isTransferModalOpen, setIsTransferModalOpen] = useState(false);
  const [transferEmail, setTransferEmail] = useState('');
  const [isSubmittingTransfer, setIsSubmittingTransfer] = useState(false);
  const [transferError, setTransferError] = useState<string | null>(null);

  // Remove Member Modal State
  const [memberToRemove, setMemberToRemove] = useState<ProjectMember | null>(null);
  const [isSubmittingRemove, setIsSubmittingRemove] = useState(false);
  const [removeError, setRemoveError] = useState<string | null>(null);

  // Change Role Modal State
  const [memberToChangeRole, setMemberToChangeRole] = useState<ProjectMember | null>(null);
  const [newRole, setNewRole] = useState<'MAINTAINER' | 'VIEWER'>('VIEWER');
  const [isSubmittingRoleChange, setIsSubmittingRoleChange] = useState(false);
  const [roleChangeError, setRoleChangeError] = useState<string | null>(null);

  const fetchMembers = useCallback(async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.getProjectMembers(projectId);
      setMembers(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load project members. Please try again.', 'ProjectMembersSection.fetchMembers'),
      );
    } finally {
      setIsLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    fetchMembers();
  }, [fetchMembers]);

  // Determine current user's membership in this project
  const currentMembership = members.find((m) => m.userId === currentUser?.id || m.email === currentUser?.email);
  const isOwner = currentMembership?.role === 'OWNER';
  const canManageMembers = isOwner;

  // Handle Add Member
  const handleAddMember = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!addEmail.trim()) {
      setAddError('Email is required');
      return;
    }
    setIsSubmittingAdd(true);
    setAddError(null);
    try {
      await api.addProjectMember(projectId, {
        email: addEmail.trim(),
        role: addRole,
      });
      setIsAddModalOpen(false);
      setAddEmail('');
      setAddRole('VIEWER');
      setSuccessMessage('Member successfully added to project');
      fetchMembers();
    } catch (err: unknown) {
      setAddError(
        getUserFriendlyError(err, 'Unable to add member. Please check the email and try again.', 'ProjectMembersSection.addMember'),
      );
    } finally {
      setIsSubmittingAdd(false);
    }
  };

  // Handle Update Role
  const handleUpdateRole = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!memberToChangeRole) return;
    setIsSubmittingRoleChange(true);
    setRoleChangeError(null);
    try {
      const targetMembershipId = memberToChangeRole.membershipId || (memberToChangeRole as any).id;
      await api.updateProjectMemberRole(projectId, targetMembershipId, {
        role: newRole,
      });
      setMemberToChangeRole(null);
      setSuccessMessage(`Updated role for ${memberToChangeRole.email}`);
      fetchMembers();
    } catch (err: unknown) {
      setRoleChangeError(
        getUserFriendlyError(err, 'Unable to update member role. Please try again.', 'ProjectMembersSection.changeRole'),
      );
    } finally {
      setIsSubmittingRoleChange(false);
    }
  };

  // Handle Remove Member
  const handleRemoveMember = async () => {
    if (!memberToRemove) return;
    setIsSubmittingRemove(true);
    setRemoveError(null);
    try {
      const targetMembershipId = memberToRemove.membershipId || (memberToRemove as any).id;
      await api.removeProjectMember(projectId, targetMembershipId);
      setMemberToRemove(null);
      setSuccessMessage(`Removed ${memberToRemove.email} from project`);
      fetchMembers();
    } catch (err: unknown) {
      setRemoveError(
        getUserFriendlyError(err, 'Unable to remove member from the project. Please try again.', 'ProjectMembersSection.removeMember'),
      );
    } finally {
      setIsSubmittingRemove(false);
    }
  };

  // Handle Transfer Ownership
  const handleTransferOwnership = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!transferEmail.trim()) {
      setTransferError('Target user email is required');
      return;
    }
    setIsSubmittingTransfer(true);
    setTransferError(null);
    try {
      await api.transferProjectOwnership(projectId, {
        newOwnerEmail: transferEmail.trim(),
      });
      setIsTransferModalOpen(false);
      setTransferEmail('');
      setSuccessMessage('Project ownership transferred successfully');
      fetchMembers();
    } catch (err: unknown) {
      setTransferError(
        getUserFriendlyError(err, 'Unable to transfer project ownership. Please check the email and try again.', 'ProjectMembersSection.transferOwnership'),
      );
    } finally {
      setIsSubmittingTransfer(false);
    }
  };

  const getRoleBadge = (role: ProjectRole) => {
    switch (role) {
      case 'OWNER':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-purple-500/15 text-purple-700 dark:text-purple-300 border border-purple-500/30">
            <Shield className="w-3.5 h-3.5" />
            <span>Owner</span>
          </span>
        );
      case 'MAINTAINER':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-blue-500/15 text-blue-700 dark:text-blue-300 border border-blue-500/30">
            <Wrench className="w-3.5 h-3.5" />
            <span>Maintainer</span>
          </span>
        );
      case 'VIEWER':
      default:
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-slate-500/15 text-foreground border border-slate-500/30">
            <Eye className="w-3.5 h-3.5" />
            <span>Viewer</span>
          </span>
        );
    }
  };

  return (
    <div className="space-y-6">
      {/* Header bar */}
      <div className={`p-5 ${ds.card.base}`}>
        <TopCardHighlight />
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary border border-primary/20 shadow-[0_0_15px_-3px_var(--glow-primary)]">
              <Users className="w-6 h-6" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h2 className="text-xl font-bold text-foreground tracking-tight">Project Members</h2>
                <span className="text-xs font-mono px-2 py-0.5 rounded-md bg-card text-muted-foreground border border-border">
                  {members.length} {members.length === 1 ? 'member' : 'members'}
                </span>
              </div>
              <p className="text-xs text-muted-foreground mt-0.5">
                Manage member roles and collaborator access for this project.
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <button
              onClick={() => fetchMembers()}
              disabled={isLoading}
              className="p-2 rounded-lg text-muted-foreground hover:text-foreground bg-card hover:bg-card/80 border border-border transition-colors"
              title="Refresh members"
              aria-label="Refresh members"
            >
              <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
            </button>

            {canManageMembers && (
              <>
                <button
                  onClick={() => {
                    setTransferError(null);
                    setTransferEmail('');
                    setIsTransferModalOpen(true);
                  }}
                  className="inline-flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-semibold rounded-lg bg-purple-500/10 hover:bg-purple-500/20 text-purple-700 dark:text-purple-300 border border-purple-500/30 transition-colors"
                >
                  <ArrowRightLeft className="w-3.5 h-3.5" />
                  <span>Transfer Ownership</span>
                </button>

                <button
                  onClick={() => {
                    setAddError(null);
                    setAddEmail('');
                    setAddRole('VIEWER');
                    setIsAddModalOpen(true);
                  }}
                  className={ds.button.primary}
                >
                  <UserPlus className="w-4 h-4" />
                  <span>Add Member</span>
                </button>
              </>
            )}
          </div>
        </div>
      </div>

      {/* Success Notification */}
      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/30 flex items-center justify-between text-emerald-400 text-sm">
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="w-5 h-5 flex-shrink-0" />
            <span>{successMessage}</span>
          </div>
          <button
            onClick={() => setSuccessMessage(null)}
            className="text-emerald-400 hover:text-foreground"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Error Notification */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-destructive/10 border border-destructive/30 flex items-center justify-between text-destructive text-sm">
          <div className="flex items-center gap-2.5">
            <AlertCircle className="w-5 h-5 flex-shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            onClick={() => setErrorMessage(null)}
            className="text-destructive hover:text-foreground"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Members List Table */}
      <div className={`p-0 overflow-hidden ${ds.card.base}`}>
        <TopCardHighlight />
        {isLoading ? (
          <div className="p-8 text-center text-muted-foreground flex flex-col items-center justify-center gap-2">
            <RefreshCw className="w-6 h-6 animate-spin text-primary" />
            <span className="text-sm font-mono">Loading project members...</span>
          </div>
        ) : members.length === 0 ? (
          <div className="p-12 text-center text-muted-foreground">
            <Users className="w-10 h-10 text-muted-foreground/40 mx-auto mb-3" />
            <p className="text-base font-semibold text-foreground">No members found</p>
            <p className="text-xs text-muted-foreground mt-1">This project currently has no assigned members.</p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse text-xs">
              <thead>
                <tr className="border-b border-border bg-muted/30 text-muted-foreground uppercase tracking-wider font-mono text-[11px] font-semibold">
                  <th className="py-3 px-5">Member</th>
                  <th className="py-3 px-5">Role</th>
                  <th className="py-3 px-5">Added On</th>
                  <th className="py-3 px-5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/60">
                {members.map((member) => {
                  const isSelf = member.userId === currentUser?.id || member.email === currentUser?.email;
                  return (
                    <tr
                      key={member.membershipId}
                      className="hover:bg-surface-raised/30 transition-colors"
                    >
                      <td className="py-3.5 px-5">
                        <div className="flex items-center gap-3">
                          <div className="w-8 h-8 rounded-full bg-surface-raised flex items-center justify-center text-foreground font-semibold border border-border uppercase">
                            {member.fullName ? member.fullName.charAt(0) : member.email.charAt(0)}
                          </div>
                          <div>
                            <div className="flex items-center gap-2">
                              <span className="font-semibold text-foreground">
                                {member.fullName || 'User'}
                              </span>
                              {isSelf && (
                                <span className="text-[10px] uppercase font-bold tracking-wider px-1.5 py-0.5 rounded bg-brand-500/20 text-brand-700 dark:text-brand-300 border border-brand-500/30">
                                  You
                                </span>
                              )}
                            </div>
                            <div className="flex items-center gap-1.5 text-muted-foreground text-[11px] mt-0.5">
                              <Mail className="w-3 h-3 text-muted-foreground" />
                              <span>{member.email}</span>
                            </div>
                          </div>
                        </div>
                      </td>

                      <td className="py-3.5 px-5">
                        {getRoleBadge(member.role)}
                      </td>

                      <td className="py-3.5 px-5 text-muted-foreground">
                        <div className="flex items-center gap-1.5">
                          <Calendar className="w-3.5 h-3.5 text-muted-foreground" />
                          <span>
                            {member.createdAt
                              ? new Date(member.createdAt).toLocaleDateString()
                              : '—'}
                          </span>
                        </div>
                      </td>

                      <td className="py-3.5 px-5 text-right">
                        {canManageMembers ? (
                          <div className="inline-flex items-center gap-1.5">
                            {member.role !== 'OWNER' ? (
                              <>
                                <button
                                  onClick={() => {
                                    setRoleChangeError(null);
                                    setMemberToChangeRole(member);
                                    setNewRole(member.role === 'MAINTAINER' ? 'VIEWER' : 'MAINTAINER');
                                  }}
                                  className="px-2.5 py-1 rounded-lg bg-surface-raised/60 hover:bg-surface-raised text-foreground hover:text-foreground transition-colors"
                                  title="Change role"
                                >
                                  Change Role
                                </button>
                                <button
                                  onClick={() => {
                                    setRemoveError(null);
                                    setMemberToRemove(member);
                                  }}
                                  className="p-1.5 rounded-lg text-red-400 hover:text-red-800 dark:text-red-200 hover:bg-red-500/10 transition-colors"
                                  title="Remove member"
                                  aria-label={`Remove ${member.email}`}
                                >
                                  <Trash2 className="w-3.5 h-3.5" />
                                </button>
                              </>
                            ) : (
                              <span className="text-muted-foreground italic text-[11px]">Primary Owner</span>
                            )}
                          </div>
                        ) : (
                          <span className="text-muted-foreground text-[11px] flex items-center justify-end gap-1">
                            <Lock className="w-3 h-3" /> Read-only
                          </span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Add Member Modal */}
      {isAddModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
          <div className="w-full max-w-md rounded-2xl bg-[var(--surface-card)] border border-border shadow-2xl p-6">
            <div className="flex items-center justify-between pb-4 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="p-2 rounded-xl bg-brand-500/10 text-brand-400 border border-brand-500/20">
                  <UserPlus className="w-5 h-5" />
                </div>
                <h3 className="text-lg font-bold text-foreground">Add Project Member</h3>
              </div>
              <button
                onClick={() => setIsAddModalOpen(false)}
                className="text-muted-foreground hover:text-foreground"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleAddMember} className="mt-4 space-y-4">
              {addError && (
                <div className="p-3 rounded-xl bg-red-500/10 border border-red-500/30 text-red-700 dark:text-red-300 text-xs flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 flex-shrink-0" />
                  <span>{addError}</span>
                </div>
              )}

              <div>
                <label className="block text-xs font-semibold text-foreground mb-1">
                  User Email <span className="text-red-400">*</span>
                </label>
                <input
                  type="email"
                  value={addEmail}
                  onChange={(e) => setAddEmail(e.target.value)}
                  placeholder="collaborator@example.com"
                  required
                  className="w-full px-3.5 py-2.5 rounded-xl bg-surface-raised border border-border text-foreground placeholder:text-muted-foreground text-sm focus:outline-none focus:border-brand-500"
                />
                <p className="text-[11px] text-muted-foreground mt-1">
                  Must be an active OpenAutomate user account.
                </p>
              </div>

              <div>
                <label className="block text-xs font-semibold text-foreground mb-1">
                  Project Role <span className="text-red-400">*</span>
                </label>
                <select
                  value={addRole}
                  onChange={(e) => setAddRole(e.target.value as 'MAINTAINER' | 'VIEWER')}
                  className="w-full px-3.5 py-2.5 rounded-xl bg-surface-raised border border-border text-foreground text-sm focus:outline-none focus:border-brand-500"
                >
                  <option value="VIEWER">Viewer (Read-only test cases, objects, execution reports)</option>
                  <option value="MAINTAINER">Maintainer (Author tests, objects, run executions, Git sync)</option>
                </select>
                <p className="text-[11px] text-muted-foreground mt-1">
                  To assign ownership, use the Transfer Ownership workflow.
                </p>
              </div>

              <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
                <button
                  type="button"
                  onClick={() => setIsAddModalOpen(false)}
                  disabled={isSubmittingAdd}
                  className="px-4 py-2 text-xs font-semibold rounded-xl text-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isSubmittingAdd}
                  className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-brand-600 hover:bg-brand-500 text-white transition-colors disabled:opacity-50"
                >
                  {isSubmittingAdd && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                  <span>{isSubmittingAdd ? 'Adding...' : 'Confirm Add Member'}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Change Role Modal */}
      {memberToChangeRole && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
          <div className="w-full max-w-md rounded-2xl bg-[var(--surface-card)] border border-border shadow-2xl p-6">
            <div className="flex items-center justify-between pb-4 border-b border-border">
              <h3 className="text-lg font-bold text-foreground">Change Member Role</h3>
              <button
                onClick={() => setMemberToChangeRole(null)}
                className="text-muted-foreground hover:text-foreground"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleUpdateRole} className="mt-4 space-y-4">
              {roleChangeError && (
                <div className="p-3 rounded-xl bg-red-500/10 border border-red-500/30 text-red-700 dark:text-red-300 text-xs flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 flex-shrink-0" />
                  <span>{roleChangeError}</span>
                </div>
              )}

              <div>
                <p className="text-xs text-muted-foreground">
                  Changing role for: <span className="font-semibold text-foreground">{memberToChangeRole.email}</span>
                </p>
              </div>

              <div>
                <label className="block text-xs font-semibold text-foreground mb-1">
                  Select New Role
                </label>
                <select
                  value={newRole}
                  onChange={(e) => setNewRole(e.target.value as 'MAINTAINER' | 'VIEWER')}
                  className="w-full px-3.5 py-2.5 rounded-xl bg-surface-raised border border-border text-foreground text-sm focus:outline-none focus:border-brand-500"
                >
                  <option value="VIEWER">Viewer (Read-only access)</option>
                  <option value="MAINTAINER">Maintainer (Author tests, run suites, edit objects)</option>
                </select>
              </div>

              <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
                <button
                  type="button"
                  onClick={() => setMemberToChangeRole(null)}
                  disabled={isSubmittingRoleChange}
                  className="px-4 py-2 text-xs font-semibold rounded-xl text-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isSubmittingRoleChange}
                  className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-brand-600 hover:bg-brand-500 text-white transition-colors disabled:opacity-50"
                >
                  {isSubmittingRoleChange && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                  <span>{isSubmittingRoleChange ? 'Updating...' : 'Save Role'}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Remove Member Confirmation Modal */}
      {memberToRemove && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
          <div className="w-full max-w-md rounded-2xl bg-[var(--surface-card)] border border-border shadow-2xl p-6">
            <div className="flex items-center gap-3 text-red-400 pb-3 border-b border-border">
              <ShieldAlert className="w-6 h-6 flex-shrink-0" />
              <h3 className="text-lg font-bold text-foreground">Remove Project Member</h3>
            </div>

            <div className="mt-4 space-y-3">
              {removeError && (
                <div className="p-3 rounded-xl bg-red-500/10 border border-red-500/30 text-red-700 dark:text-red-300 text-xs flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 flex-shrink-0" />
                  <span>{removeError}</span>
                </div>
              )}

              <p className="text-xs text-foreground leading-relaxed">
                Are you sure you want to remove <span className="font-semibold text-foreground">{memberToRemove.email}</span> from this project?
              </p>
              <p className="text-xs text-muted-foreground">
                They will immediately lose access to all test cases, executions, and project resources on their next request.
              </p>
            </div>

            <div className="flex items-center justify-end gap-3 pt-5 mt-4 border-t border-border">
              <button
                type="button"
                onClick={() => setMemberToRemove(null)}
                disabled={isSubmittingRemove}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleRemoveMember}
                disabled={isSubmittingRemove}
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-red-600 hover:bg-red-500 text-white transition-colors disabled:opacity-50"
              >
                {isSubmittingRemove && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>{isSubmittingRemove ? 'Removing...' : 'Confirm Remove'}</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Transfer Ownership Modal */}
      {isTransferModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
          <div className="w-full max-w-md rounded-2xl bg-[var(--surface-card)] border border-border shadow-2xl p-6">
            <div className="flex items-center justify-between pb-4 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="p-2 rounded-xl bg-purple-500/10 text-purple-400 border border-purple-500/20">
                  <ArrowRightLeft className="w-5 h-5" />
                </div>
                <h3 className="text-lg font-bold text-foreground">Transfer Project Ownership</h3>
              </div>
              <button
                onClick={() => setIsTransferModalOpen(false)}
                className="text-muted-foreground hover:text-foreground"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleTransferOwnership} className="mt-4 space-y-4">
              {transferError && (
                <div className="p-3 rounded-xl bg-red-500/10 border border-red-500/30 text-red-700 dark:text-red-300 text-xs flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 flex-shrink-0" />
                  <span>{transferError}</span>
                </div>
              )}

              <p className="text-xs text-foreground leading-relaxed">
                Transferring ownership designates another active user as the authoritative project owner.
                The new owner will be granted an OWNER membership atomically.
              </p>

              <div>
                <label className="block text-xs font-semibold text-foreground mb-1">
                  New Owner Email <span className="text-red-400">*</span>
                </label>
                <input
                  type="email"
                  value={transferEmail}
                  onChange={(e) => setTransferEmail(e.target.value)}
                  placeholder="newowner@example.com"
                  required
                  className="w-full px-3.5 py-2.5 rounded-xl bg-surface-raised border border-border text-foreground placeholder:text-muted-foreground text-sm focus:outline-none focus:border-purple-500"
                />
              </div>

              <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
                <button
                  type="button"
                  onClick={() => setIsTransferModalOpen(false)}
                  disabled={isSubmittingTransfer}
                  className="px-4 py-2 text-xs font-semibold rounded-xl text-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isSubmittingTransfer}
                  className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-purple-600 hover:bg-purple-500 text-white transition-colors disabled:opacity-50"
                >
                  {isSubmittingTransfer && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                  <span>{isSubmittingTransfer ? 'Transferring...' : 'Confirm Transfer Ownership'}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

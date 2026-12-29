import React, { useState, useEffect, useCallback } from 'react';
import {
  Users,
  UserPlus,
  Shield,
  ShieldCheck,
  ShieldAlert,
  Search,
  RefreshCw,
  AlertCircle,
  AlertTriangle,
  KeyRound,
  Unlock,
  UserX,
  UserCheck,
  UserMinus,
  FolderKanban,
  CheckCircle2,
  Lock,
  X,
  Pencil,
  Crown,
  Trash2,
} from 'lucide-react';
import { api } from '../api/client';
import { getUserFriendlyError } from '../utils/errorHandler';
import { AdminUser, CreateUserResponse, ResetPasswordResponse } from '../types';
import { useAuth } from '../context/AuthContext';
import { CreateUserModal } from '../components/admin/CreateUserModal';
import { TemporaryCredentialModal } from '../components/admin/TemporaryCredentialModal';

export const UsersManagementPage: React.FC = () => {
  const { user: currentUser } = useAuth();

  const [users, setUsers] = useState<AdminUser[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [pageSize] = useState(15);

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED'>('ALL');

  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Modals state
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [credentialModalState, setCredentialModalState] = useState<{
    isOpen: boolean;
    email: string;
    temporaryPassword: string;
    isReset: boolean;
  }>({
    isOpen: false,
    email: '',
    temporaryPassword: '',
    isReset: false,
  });

  // Password reset confirmation modal state
  const [resetConfirmUser, setResetConfirmUser] = useState<AdminUser | null>(null);

  // Account status management modal state
  const [statusModalUser, setStatusModalUser] = useState<AdminUser | null>(null);
  const [selectedTargetStatus, setSelectedTargetStatus] = useState<'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED'>('ACTIVE');

  // Role edit modal state
  const [roleEditUser, setRoleEditUser] = useState<AdminUser | null>(null);
  const [roleEditIsAdmin, setRoleEditIsAdmin] = useState(false);

  // Profile (name / email) edit modal state
  const [editProfileUser, setEditProfileUser] = useState<AdminUser | null>(null);
  const [editFullName, setEditFullName] = useState('');
  const [editEmail, setEditEmail] = useState('');

  // Permanent delete confirmation modal state (deactivated users only)
  const [deleteConfirmUser, setDeleteConfirmUser] = useState<AdminUser | null>(null);

  // DevAdmin Transfer Modal state
  const [devAdminTransferUser, setDevAdminTransferUser] = useState<AdminUser | null>(null);
  const [devAdminTransferReason, setDevAdminTransferReason] = useState('');
  const [devAdminTransferConfirmText, setDevAdminTransferConfirmText] = useState('');
  const [isTransferringDevAdmin, setIsTransferringDevAdmin] = useState(false);

  // Action confirmations
  const [actionInProgressId, setActionInProgressId] = useState<string | null>(null);

  const fetchUsers = useCallback(async (targetPage = 0) => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.adminListUsers(searchQuery, statusFilter, targetPage, pageSize);
      setUsers(data.content);
      setTotalElements(data.totalElements);
      setPage(data.pageNumber);
      setTotalPages(data.totalPages);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to load users. Please try again.', 'UsersManagementPage.fetchUsers'));
    } finally {
      setIsLoading(false);
    }
  }, [searchQuery, statusFilter, pageSize]);

  useEffect(() => {
    fetchUsers(0);
  }, [fetchUsers]);

  const handleUserCreated = (res: CreateUserResponse) => {
    setIsCreateModalOpen(false);
    if (res.emailSent || !res.temporaryPassword) {
      setSuccessMessage(
        res.emailStatusMessage ||
          `User '${res.user.email}' created. Username and temporary password have been sent to ${res.user.email}.`,
      );
    } else {
      setCredentialModalState({
        isOpen: true,
        email: res.user.email,
        temporaryPassword: res.temporaryPassword,
        isReset: false,
      });
      setSuccessMessage(
        res.emailStatusMessage
          ? `User '${res.user.email}' created. ${res.emailStatusMessage}`
          : `User '${res.user.email}' provisioned successfully`,
      );
    }
    fetchUsers(0);
  };

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editProfileUser) return;

    const trimmedName = editFullName.trim();
    const trimmedEmail = editEmail.trim().toLowerCase();
    if (!trimmedName || !trimmedEmail) {
      setErrorMessage('Full name and username (email) are both required.');
      return;
    }

    setActionInProgressId(editProfileUser.id);
    setErrorMessage(null);
    setSuccessMessage(null);

    try {
      const updated = await api.adminUpdateUserProfile(editProfileUser.id, {
        fullName: trimmedName,
        email: trimmedEmail,
      });
      setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
      setSuccessMessage(`Updated details for '${updated.email}'.`);
      setEditProfileUser(null);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to update user details. Please try again.', 'UsersManagementPage.handleSaveProfile'));
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleConfirmDeleteUser = async () => {
    if (!deleteConfirmUser) return;

    setActionInProgressId(deleteConfirmUser.id);
    setErrorMessage(null);
    setSuccessMessage(null);

    try {
      await api.adminDeleteUser(deleteConfirmUser.id);
      setSuccessMessage(`Permanently deleted deactivated user '${deleteConfirmUser.email}'.`);
      setDeleteConfirmUser(null);
      await fetchUsers(page);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to delete user. Please try again.', 'UsersManagementPage.handleConfirmDeleteUser'));
      setDeleteConfirmUser(null);
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleConfirmStatusChange = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!statusModalUser) return;

    if (selectedTargetStatus !== 'ACTIVE' && statusModalUser.id === currentUser?.id) {
      setErrorMessage('Cannot deactivate or suspend your own administrator account.');
      setStatusModalUser(null);
      return;
    }

    if (selectedTargetStatus !== 'ACTIVE' && statusModalUser.ownedProjectCount > 0) {
      setErrorMessage(`Cannot deactivate or suspend user '${statusModalUser.email}' because they are the primary owner of ${statusModalUser.ownedProjectCount} project(s). Ownership must be transferred first.`);
      setStatusModalUser(null);
      return;
    }

    const targetUser = statusModalUser;
    setActionInProgressId(targetUser.id);
    setErrorMessage(null);
    try {
      await api.adminUpdateUserStatus(targetUser.id, { status: selectedTargetStatus });
      setSuccessMessage(`Account '${targetUser.email}' status updated to ${selectedTargetStatus} successfully.`);
      setStatusModalUser(null);
      await fetchUsers(page);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to update user status. Please try again.', 'UsersManagementPage.toggleUserStatus'));
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleConfirmResetPassword = async () => {
    if (!resetConfirmUser) return;
    const targetUser = resetConfirmUser;
    setResetConfirmUser(null);
    setActionInProgressId(targetUser.id);
    setErrorMessage(null);
    try {
      const res: ResetPasswordResponse = await api.adminResetPassword(targetUser.id);
      if (res.emailSent || !res.temporaryPassword) {
        setSuccessMessage(
          res.emailStatusMessage ||
            `Password reset complete. New temporary password has been sent to ${res.email}.`,
        );
      } else {
        setCredentialModalState({
          isOpen: true,
          email: res.email,
          temporaryPassword: res.temporaryPassword,
          isReset: true,
        });
        setSuccessMessage(
          res.emailStatusMessage
            ? `Temporary password reset generated for '${targetUser.email}'. ${res.emailStatusMessage}`
            : `Temporary password reset generated for '${targetUser.email}'.`,
        );
      }
      await fetchUsers(page);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to reset user password. Please try again.', 'UsersManagementPage.resetPassword'));
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleConfirmRoleChange = async () => {
    if (!roleEditUser) return;
    const targetUser = roleEditUser;

    // Self-demotion guard in client
    if (targetUser.id === currentUser?.id && !roleEditIsAdmin) {
      setErrorMessage('Cannot revoke administrator role from your own administrator account');
      return;
    }

    setActionInProgressId(targetUser.id);
    setErrorMessage(null);
    try {
      await api.adminUpdateUserRoles(targetUser.id, {
        admin: roleEditIsAdmin,
        roles: roleEditIsAdmin ? ['ROLE_ADMIN', 'ROLE_USER'] : ['ROLE_USER'],
      });
      setSuccessMessage(`Platform roles updated successfully for '${targetUser.email}'.`);
      setRoleEditUser(null);
      await fetchUsers(page);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to update user roles. Please try again.', 'UsersManagementPage.updateRoles'));
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleUnlockAccount = async (user: AdminUser) => {
    setActionInProgressId(user.id);
    setErrorMessage(null);
    try {
      await api.adminUnlockAccount(user.id);
      setSuccessMessage(`Account '${user.email}' unlocked successfully.`);
      await fetchUsers(page);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to unlock user account. Please try again.', 'UsersManagementPage.unlockUser'));
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleConfirmDevAdminTransfer = async () => {
    if (!devAdminTransferUser || devAdminTransferConfirmText !== 'TRANSFER') {
      return;
    }
    if (!devAdminTransferReason || devAdminTransferReason.trim().length < 5) {
      setErrorMessage('A transfer reason of at least 5 characters is required');
      return;
    }

    setActionInProgressId(devAdminTransferUser.id);
    setIsTransferringDevAdmin(true);
    setErrorMessage(null);

    try {
      await api.adminTransferDevAdmin(devAdminTransferUser.id, devAdminTransferReason.trim());
      setSuccessMessage(
        `DEV_ADMIN authority successfully transferred to ${devAdminTransferUser.fullName} (${devAdminTransferUser.email}). Your session has been revoked. Redirecting to login...`
      );
      setDevAdminTransferUser(null);
      setTimeout(() => {
        window.location.href = '/login';
      }, 2500);
    } catch (err: unknown) {
      setErrorMessage(getUserFriendlyError(err, 'Unable to transfer DEV_ADMIN ownership. Please try again.', 'UsersManagementPage.transferDevAdmin'));
    } finally {
      setIsTransferringDevAdmin(false);
      setActionInProgressId(null);
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-border">
        <div>
          <h1 className="text-2xl font-bold text-foreground tracking-tight flex items-center gap-2.5">
            <Users className="w-7 h-7 text-brand-400" />
            <span>User Directory & Lifecycle</span>
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Provision platform accounts, manage authentication status, and perform administrative recovery.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => fetchUsers(page)}
            disabled={isLoading}
            className="p-2.5 rounded-xl bg-surface-raised/80 hover:bg-surface-raised text-foreground/85 hover:text-foreground border border-border transition-colors disabled:opacity-50"
            title="Refresh Users"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
          </button>
          <button
            type="button"
            onClick={() => setIsCreateModalOpen(true)}
            className="flex items-center gap-2 px-4 py-2.5 rounded-xl text-xs font-semibold text-slate-950 bg-gradient-to-r from-brand-400 to-brand-500 hover:from-brand-300 hover:to-brand-400 transition-all shadow-lg shadow-brand-500/20"
          >
            <UserPlus className="w-4 h-4" />
            <span>Provision User</span>
          </button>
        </div>
      </div>

      {/* Messages */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-300 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2.5">
            <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => setErrorMessage(null)}
            className="text-rose-400 hover:text-rose-200 text-xs font-semibold"
          >
            Dismiss
          </button>
        </div>
      )}

      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-300 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
            <span>{successMessage}</span>
          </div>
          <button
            type="button"
            onClick={() => setSuccessMessage(null)}
            className="text-emerald-400 hover:text-emerald-200 text-xs font-semibold"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Filters Bar */}
      <div className="flex flex-col sm:flex-row gap-3 items-stretch sm:items-center justify-between bg-card/85 p-3 rounded-2xl border border-border">
        <div className="relative flex-1 max-w-md">
          <Search className="w-4 h-4 absolute left-3.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search users by name or email..."
            className="w-full pl-10 pr-4 py-2 bg-surface border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500/50"
          />
        </div>

        <div className="flex items-center gap-2">
          <span className="text-xs text-muted-foreground font-medium hidden sm:inline">Status:</span>
          {(['ALL', 'ACTIVE', 'SUSPENDED', 'DEACTIVATED'] as const).map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => setStatusFilter(s)}
              className={`px-3 py-1.5 rounded-xl text-xs font-semibold transition-colors ${
                statusFilter === s
                  ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                  : 'bg-surface-raised/80 text-muted-foreground hover:text-foreground border border-transparent'
              }`}
            >
              {s.charAt(0) + s.slice(1).toLowerCase()}
            </button>
          ))}
        </div>
      </div>

      {/* Users Table */}
      <div className="bg-card border border-border rounded-2xl shadow-xl overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-border bg-surface/60 text-muted-foreground font-semibold uppercase tracking-wider">
                <th className="py-3 px-4">User</th>
                <th className="py-3 px-4">Roles</th>
                <th className="py-3 px-4">Status</th>
                <th className="py-3 px-4">Projects Owned</th>
                <th className="py-3 px-4">Password State</th>
                <th className="py-3 px-4">Created / Last Login</th>
                <th className="py-3 px-4 text-center">Reset Password</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60 text-foreground/85 font-normal">
              {isLoading && users.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-muted-foreground">
                    <RefreshCw className="w-6 h-6 animate-spin mx-auto mb-2 text-brand-400" />
                    Loading platform user directory...
                  </td>
                </tr>
              ) : users.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-muted-foreground">
                    No platform users found matching your filters.
                  </td>
                </tr>
              ) : (
                users.map((u) => {
                  const isCurrent = u.id === currentUser?.id;
                  const isBusy = actionInProgressId === u.id;

                  return (
                    <tr key={u.id} className="hover:bg-surface-raised/80 transition-colors">
                      {/* Name & Email */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-2">
                          <div className="min-w-0">
                            <div className="font-semibold text-foreground flex items-center gap-2">
                              <span>{u.fullName}</span>
                              {isCurrent && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-brand-500/20 text-brand-300 border border-brand-500/30">
                                  You
                                </span>
                              )}
                            </div>
                            <div className="text-muted-foreground font-mono text-[11px] truncate max-w-[200px]">
                              {u.email}
                            </div>
                          </div>
                          <button
                            type="button"
                            onClick={() => {
                              setEditProfileUser(u);
                              setEditFullName(u.fullName);
                              setEditEmail(u.email);
                            }}
                            disabled={isBusy}
                            className="p-1 rounded-md text-muted-foreground hover:text-brand-300 hover:bg-brand-500/10 border border-transparent hover:border-brand-500/20 transition-all"
                            title={`Edit name or username for ${u.fullName || u.email}`}
                          >
                            <Pencil className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>

                      {/* Roles */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-2">
                          <div className="flex flex-wrap gap-1.5">
                            {u.roles.includes('ROLE_DEV_ADMIN') && (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-amber-500/15 text-amber-300 border border-amber-500/30 text-[11px] font-semibold shadow-sm">
                                <ShieldAlert className="w-3 h-3 text-amber-400" />
                                Dev Admin
                              </span>
                            )}
                            {u.roles.includes('ROLE_ADMIN') && (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-purple-500/10 text-purple-300 border border-purple-500/20 text-[11px] font-semibold">
                                <ShieldCheck className="w-3 h-3" />
                                Admin
                              </span>
                            )}
                            <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-surface-raised text-foreground/85 border border-border text-[11px]">
                              User
                            </span>
                          </div>
                          <button
                            type="button"
                            onClick={() => {
                              setRoleEditUser(u);
                              setRoleEditIsAdmin(u.roles.includes('ROLE_ADMIN'));
                            }}
                            className="p-1 rounded-md text-muted-foreground hover:text-purple-300 hover:bg-purple-500/10 border border-transparent hover:border-purple-500/20 transition-all"
                            title={`Change platform role for ${u.fullName || u.email}`}
                          >
                            <Pencil className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>

                      {/* Status */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-2">
                          <div className="flex items-center gap-1.5">
                            {u.status === 'ACTIVE' && (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 text-[11px] font-medium">
                                <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
                                Active
                              </span>
                            )}
                            {u.status === 'SUSPENDED' && (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-amber-500/10 text-amber-400 border border-amber-500/20 text-[11px] font-medium">
                                Suspended
                              </span>
                            )}
                            {u.status === 'DEACTIVATED' && (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-rose-500/10 text-rose-400 border border-rose-500/20 text-[11px] font-medium">
                                Deactivated
                              </span>
                            )}
                            {u.locked && (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-rose-500/20 text-rose-300 border border-rose-500/30 text-[11px] font-medium" title={`Locked until ${u.lockedUntil}`}>
                                <Lock className="w-3 h-3 text-rose-400" />
                                Locked
                              </span>
                            )}
                          </div>
                          <button
                            type="button"
                            onClick={() => {
                              setStatusModalUser(u);
                              setSelectedTargetStatus(u.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE');
                            }}
                            disabled={isBusy}
                            className="p-1 rounded-md text-muted-foreground hover:text-amber-300 hover:bg-amber-500/10 border border-transparent hover:border-amber-500/20 transition-all"
                            title={`Change account status (${u.status}) for ${u.fullName || u.email}`}
                          >
                            <Pencil className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>

                      {/* Projects Owned */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-1.5 font-medium text-foreground/85">
                          <FolderKanban className="w-3.5 h-3.5 text-muted-foreground" />
                          <span>{u.ownedProjectCount}</span>
                        </div>
                      </td>

                      {/* Password State */}
                      <td className="py-3 px-4">
                        {u.mustChangePassword ? (
                          <span className="px-2 py-0.5 rounded-md bg-amber-500/10 text-amber-300 border border-amber-500/20 text-[11px] font-medium">
                            Change Required
                          </span>
                        ) : (
                          <span className="text-muted-foreground text-[11px]">Established</span>
                        )}
                      </td>

                      {/* Created / Last Login */}
                      <td className="py-3 px-4 text-[11px] text-muted-foreground">
                        <div>Created {new Date(u.createdAt).toLocaleDateString()}</div>
                        <div className="text-[10px] text-muted-foreground">
                          {u.lastLoginAt ? `Login ${new Date(u.lastLoginAt).toLocaleDateString()}` : 'Never logged in'}
                        </div>
                      </td>

                      {/* Reset Password */}
                      <td className="py-3 px-4 text-center">
                        <div className="flex items-center justify-center gap-1.5">
                          {/* Unlock if locked */}
                          {u.locked && (
                            <button
                              type="button"
                              onClick={() => handleUnlockAccount(u)}
                              disabled={isBusy}
                              className="p-1.5 rounded-lg text-amber-400 hover:text-amber-200 hover:bg-amber-500/10 border border-amber-500/20 transition-colors disabled:opacity-50"
                              title="Unlock Account (Clear Failed Attempts)"
                            >
                              <Unlock className="w-3.5 h-3.5" />
                            </button>
                          )}

                          {/* Reset Password */}
                          <button
                            type="button"
                            onClick={() => setResetConfirmUser(u)}
                            disabled={isBusy}
                            className="p-1.5 rounded-lg text-foreground/85 hover:text-foreground hover:bg-surface-raised border border-border transition-colors disabled:opacity-50"
                            title="Reset User Password"
                          >
                            <KeyRound className="w-3.5 h-3.5" />
                          </button>

                          {/* Transfer DevAdmin Authority */}
                          {currentUser?.roles?.includes('ROLE_DEV_ADMIN') && !u.roles.includes('ROLE_DEV_ADMIN') && u.status === 'ACTIVE' && (
                            <button
                              type="button"
                              onClick={() => {
                                setDevAdminTransferUser(u);
                                setDevAdminTransferReason('');
                                setDevAdminTransferConfirmText('');
                              }}
                              disabled={isBusy}
                              className="p-1.5 rounded-lg text-amber-400 hover:text-amber-200 hover:bg-amber-500/15 border border-amber-500/30 transition-colors disabled:opacity-50"
                              title={`Transfer Platform Developer Administrator (DEV_ADMIN) Authority to ${u.fullName || u.email}`}
                            >
                              <Crown className="w-3.5 h-3.5" />
                            </button>
                          )}

                          {/* Permanently Delete Deactivated User */}
                          {u.status === 'DEACTIVATED' && !isCurrent && !u.roles.includes('ROLE_DEV_ADMIN') && (
                            <button
                              type="button"
                              onClick={() => setDeleteConfirmUser(u)}
                              disabled={isBusy}
                              className="p-1.5 rounded-lg text-rose-400 hover:text-rose-200 hover:bg-rose-500/15 border border-rose-500/30 transition-colors disabled:opacity-50"
                              title={`Permanently Delete Deactivated User (${u.email})`}
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination Footer */}
        {totalPages > 1 && (
          <div className="flex items-center justify-between px-4 py-3 border-t border-border bg-surface/60 text-xs text-muted-foreground">
            <div>
              Showing {users.length} of {totalElements} platform users
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => fetchUsers(page - 1)}
                disabled={page === 0 || isLoading}
                className="px-3 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground/85 disabled:opacity-50 transition-colors"
              >
                Previous
              </button>
              <span className="font-semibold text-foreground/85">
                Page {page + 1} of {totalPages}
              </span>
              <button
                type="button"
                onClick={() => fetchUsers(page + 1)}
                disabled={page >= totalPages - 1 || isLoading}
                className="px-3 py-1.5 rounded-lg bg-surface-raised hover:bg-surface-raised text-foreground/85 disabled:opacity-50 transition-colors"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Password Reset Confirmation Modal */}
      {resetConfirmUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn">
          <div className="relative w-full max-w-md bg-card border border-border rounded-2xl shadow-2xl overflow-hidden p-6 space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400 flex items-center justify-center">
                  <KeyRound className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-foreground">Reset Account Password</h3>
                  <p className="text-xs text-muted-foreground">Single disclosure temporary credential</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setResetConfirmUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs text-foreground/85">
              <p>
                Are you sure you want to generate a temporary password reset for{' '}
                <strong className="text-foreground">{resetConfirmUser.email}</strong>?
              </p>
              <div className="p-3 rounded-xl bg-surface border border-border space-y-1 text-muted-foreground">
                <div className="flex items-center justify-between">
                  <span>User Name:</span>
                  <span className="text-foreground font-medium">{resetConfirmUser.fullName || 'N/A'}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Current Status:</span>
                  <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${
                    resetConfirmUser.status === 'ACTIVE'
                      ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                      : resetConfirmUser.status === 'SUSPENDED'
                      ? 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
                      : 'bg-rose-500/10 text-rose-400 border border-rose-500/20'
                  }`}>
                    {resetConfirmUser.status}
                  </span>
                </div>
              </div>
              <p className="text-muted-foreground leading-relaxed">
                The user’s current password will be invalidated immediately. A one-time temporary password will be generated, and the user will be forced to change their password on their next login.
              </p>
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setResetConfirmUser(null)}
                disabled={actionInProgressId === resetConfirmUser.id}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmResetPassword}
                disabled={actionInProgressId === resetConfirmUser.id}
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-amber-500 hover:bg-amber-400 text-slate-950 transition-colors disabled:opacity-50"
              >
                {actionInProgressId === resetConfirmUser.id && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>Generate Password</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Account Status Management Modal */}
      {statusModalUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn">
          <div className="relative w-full max-w-lg bg-card border border-border rounded-2xl shadow-2xl overflow-hidden p-6 space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-indigo-500/10 border border-indigo-500/20 text-indigo-400 flex items-center justify-center">
                  <ShieldAlert className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-foreground">Manage Account Lifecycle Status</h3>
                  <p className="text-xs text-muted-foreground">Update platform access and session authorization</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setStatusModalUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {/* User Details Preview */}
            <div className="p-3 bg-surface/80 rounded-xl border border-border/70 text-xs space-y-1.5">
              <div className="flex items-center justify-between">
                <span className="text-muted-foreground">Target User:</span>
                <span className="text-foreground font-medium">{statusModalUser.fullName} ({statusModalUser.email})</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-muted-foreground">Current Status:</span>
                <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold ${
                  statusModalUser.status === 'ACTIVE'
                    ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                    : statusModalUser.status === 'SUSPENDED'
                    ? 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
                    : 'bg-rose-500/10 text-rose-400 border border-rose-500/20'
                }`}>
                  {statusModalUser.status}
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-muted-foreground">Primary Project Ownership:</span>
                <span className="text-foreground/85 font-medium">{statusModalUser.ownedProjectCount} project(s)</span>
              </div>
            </div>

            {/* Select Status Options */}
            <div className="space-y-2.5">
              <label className="block text-xs font-semibold text-foreground/85">
                Select New Account Status:
              </label>

              {/* Active Option */}
              <div
                onClick={() => setSelectedTargetStatus('ACTIVE')}
                className={`p-3 rounded-xl border cursor-pointer transition-all ${
                  selectedTargetStatus === 'ACTIVE'
                    ? 'bg-emerald-500/10 border-emerald-500/40 text-emerald-300'
                    : 'bg-surface/60 border-border hover:border-border text-foreground/85'
                }`}
              >
                <div className="flex items-center justify-between mb-1">
                  <span className="font-semibold text-xs flex items-center gap-2">
                    <UserCheck className="w-4 h-4 text-emerald-400" />
                    Active
                  </span>
                  {selectedTargetStatus === 'ACTIVE' && (
                    <span className="text-[10px] bg-emerald-500/20 text-emerald-300 px-2 py-0.5 rounded-full font-bold">Selected</span>
                  )}
                </div>
                <p className="text-[11px] text-muted-foreground leading-relaxed">
                  Full platform access. The user can authenticate, author tests, execute suites, and participate in projects.
                </p>
              </div>

              {/* Suspended Option */}
              <div
                onClick={() => setSelectedTargetStatus('SUSPENDED')}
                className={`p-3 rounded-xl border cursor-pointer transition-all ${
                  selectedTargetStatus === 'SUSPENDED'
                    ? 'bg-amber-500/10 border-amber-500/40 text-amber-300'
                    : 'bg-surface/60 border-border hover:border-border text-foreground/85'
                }`}
              >
                <div className="flex items-center justify-between mb-1">
                  <span className="font-semibold text-xs flex items-center gap-2">
                    <UserMinus className="w-4 h-4 text-amber-400" />
                    Suspended (Administrative Hold)
                  </span>
                  {selectedTargetStatus === 'SUSPENDED' && (
                    <span className="text-[10px] bg-amber-500/20 text-amber-300 px-2 py-0.5 rounded-full font-bold">Selected</span>
                  )}
                </div>
                <p className="text-[11px] text-muted-foreground leading-relaxed">
                  Temporary hold. Active sessions are revoked immediately on the next request, and login is blocked. The user retains their memberships and data for easy reinstatement once the hold is cleared.
                </p>
              </div>

              {/* Deactivated Option */}
              <div
                onClick={() => setSelectedTargetStatus('DEACTIVATED')}
                className={`p-3 rounded-xl border cursor-pointer transition-all ${
                  selectedTargetStatus === 'DEACTIVATED'
                    ? 'bg-rose-500/10 border-rose-500/40 text-rose-300'
                    : 'bg-surface/60 border-border hover:border-border text-foreground/85'
                }`}
              >
                <div className="flex items-center justify-between mb-1">
                  <span className="font-semibold text-xs flex items-center gap-2">
                    <UserX className="w-4 h-4 text-rose-400" />
                    Deactivated (Permanent Offboarding)
                  </span>
                  {selectedTargetStatus === 'DEACTIVATED' && (
                    <span className="text-[10px] bg-rose-500/20 text-rose-300 px-2 py-0.5 rounded-full font-bold">Selected</span>
                  )}
                </div>
                <p className="text-[11px] text-muted-foreground leading-relaxed">
                  Permanent offboarding. Active sessions are revoked immediately, authentication is disabled, and the user cannot be added to projects or designated as an owner.
                </p>
              </div>
            </div>

            {/* Invariant Warnings */}
            {statusModalUser.id === currentUser?.id && selectedTargetStatus !== 'ACTIVE' && (
              <div className="p-3 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex items-center gap-2">
                <AlertTriangle className="w-4 h-4 flex-shrink-0 text-amber-400" />
                <span>Cannot deactivate or suspend your own administrator account.</span>
              </div>
            )}

            {statusModalUser.ownedProjectCount > 0 && selectedTargetStatus !== 'ACTIVE' && (
              <div className="p-3 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex items-center gap-2">
                <AlertTriangle className="w-4 h-4 flex-shrink-0 text-amber-400" />
                <span>
                  Cannot deactivate or suspend user because they are the primary owner of{' '}
                  <strong>{statusModalUser.ownedProjectCount} project(s)</strong>. Transfer ownership in Project Governance first.
                </span>
              </div>
            )}

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setStatusModalUser(null)}
                disabled={actionInProgressId === statusModalUser.id}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmStatusChange}
                disabled={
                  actionInProgressId === statusModalUser.id ||
                  (statusModalUser.id === currentUser?.id && selectedTargetStatus !== 'ACTIVE') ||
                  (statusModalUser.ownedProjectCount > 0 && selectedTargetStatus !== 'ACTIVE') ||
                  statusModalUser.status === selectedTargetStatus
                }
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-brand-600 hover:bg-brand-500 text-white transition-colors disabled:opacity-50"
              >
                {actionInProgressId === statusModalUser.id && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>Confirm Status Change</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Role Management Modal */}
      {roleEditUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn">
          <div className="relative w-full max-w-md bg-card border border-border rounded-2xl shadow-2xl overflow-hidden p-6 space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-purple-500/10 border border-purple-500/20 text-purple-400 flex items-center justify-center">
                  <Shield className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-foreground">Edit Platform Roles</h3>
                  <p className="text-xs text-muted-foreground">Modify platform authorization privileges</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setRoleEditUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-4 text-xs">
              <div className="p-3 rounded-xl bg-surface border border-border space-y-1 text-muted-foreground">
                <div className="flex items-center justify-between">
                  <span>User:</span>
                  <span className="text-foreground font-medium">{roleEditUser.fullName}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Email:</span>
                  <span className="font-mono text-foreground/85">{roleEditUser.email}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Current Roles:</span>
                  <span className="text-purple-300 font-medium">
                    {roleEditUser.roles.includes('ROLE_DEV_ADMIN')
                      ? 'Dev Admin, Admin, User'
                      : roleEditUser.roles.includes('ROLE_ADMIN')
                      ? 'Admin, User'
                      : 'User'}
                  </span>
                </div>
              </div>

              {roleEditUser.roles.includes('ROLE_DEV_ADMIN') && (
                <div className="p-3 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex items-start gap-2">
                  <ShieldAlert className="w-4 h-4 text-amber-400 mt-0.5 shrink-0" />
                  <span>
                    This user holds the platform <strong>DEV_ADMIN</strong> singleton authority. DEV_ADMIN privileges cannot be revoked directly; they must be transferred to another active user.
                  </span>
                </div>
              )}

              <div className="space-y-2.5">
                <label className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider">
                  Platform Privileges
                </label>

                {/* Base Platform User (Mandatory) */}
                <div className="p-3.5 rounded-xl border border-border bg-surface/60 flex items-start gap-3 opacity-90">
                  <input
                    type="checkbox"
                    checked={true}
                    disabled={true}
                    className="mt-0.5 rounded border-border text-brand-500 focus:ring-0 cursor-not-allowed"
                  />
                  <div className="flex-1">
                    <div className="flex items-center justify-between">
                      <span className="font-semibold text-foreground">Platform User</span>
                      <span className="px-1.5 py-0.5 rounded text-[10px] bg-surface-raised text-muted-foreground border border-border font-medium">
                        Standard
                      </span>
                    </div>
                    <p className="text-muted-foreground text-[11px] mt-0.5 leading-relaxed">
                      Author tests, inspect web objects, execute test suites, and collaborate on assigned projects.
                    </p>
                  </div>
                </div>

                {/* Platform Administrator Toggle */}
                <label
                  className={`p-3.5 rounded-xl border transition-all flex items-start gap-3 cursor-pointer ${
                    roleEditIsAdmin
                      ? 'bg-purple-500/10 border-purple-500/30'
                      : 'bg-surface/60 border-border hover:border-border'
                  } ${roleEditUser.id === currentUser?.id ? 'cursor-not-allowed opacity-80' : ''}`}
                >
                  <input
                    type="checkbox"
                    checked={roleEditIsAdmin}
                    onChange={(e) => {
                      if (roleEditUser.id === currentUser?.id && !e.target.checked) {
                        return;
                      }
                      setRoleEditIsAdmin(e.target.checked);
                    }}
                    disabled={roleEditUser.id === currentUser?.id}
                    className="mt-0.5 rounded border-border text-purple-500 focus:ring-0 focus:ring-offset-0 disabled:cursor-not-allowed"
                  />
                  <div className="flex-1">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-1.5 font-semibold text-foreground">
                        <ShieldCheck className="w-3.5 h-3.5 text-purple-400" />
                        <span>Platform Administrator</span>
                      </div>
                      {roleEditIsAdmin && (
                        <span className="px-1.5 py-0.5 rounded text-[10px] bg-purple-500/20 text-purple-300 border border-purple-500/30 font-semibold">
                          Privileged
                        </span>
                      )}
                    </div>
                    <p className="text-muted-foreground text-[11px] mt-0.5 leading-relaxed">
                      Full access to User Directory, Project Governance, Account Unlocks, and System Security Audit Logs.
                    </p>
                  </div>
                </label>
              </div>

              {/* Self-demotion guard */}
              {roleEditUser.id === currentUser?.id && (
                <div className="p-3 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex items-start gap-2.5">
                  <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
                  <span>
                    You are editing your own administrator account. Self-demotion is restricted to prevent platform lockout.
                  </span>
                </div>
              )}

              {/* Demotion Warning */}
              {roleEditUser.roles.includes('ROLE_ADMIN') && !roleEditIsAdmin && (
                <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-300 text-xs flex items-start gap-2.5">
                  <AlertCircle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
                  <span>
                    Revoking administrator rights will immediately restrict this user from accessing platform administration and user provisioning.
                  </span>
                </div>
              )}
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setRoleEditUser(null)}
                disabled={actionInProgressId === roleEditUser.id}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmRoleChange}
                disabled={
                  actionInProgressId === roleEditUser.id ||
                  (roleEditUser.roles.includes('ROLE_ADMIN') === roleEditIsAdmin)
                }
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-purple-600 hover:bg-purple-500 text-white transition-colors disabled:opacity-50"
              >
                {actionInProgressId === roleEditUser.id && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>Save Roles</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* DevAdmin Transfer Modal */}
      {devAdminTransferUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn">
          <div className="relative w-full max-w-lg bg-card border border-amber-500/30 rounded-2xl shadow-2xl overflow-hidden p-6 space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-400 flex items-center justify-center">
                  <Crown className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-foreground">Transfer DEV_ADMIN Authority</h3>
                  <p className="text-xs text-amber-400/90 font-medium">Irreversible Singleton Authority Handover</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setDevAdminTransferUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              {/* Target User Info */}
              <div className="p-3 rounded-xl bg-surface border border-border space-y-1 text-muted-foreground">
                <div className="flex items-center justify-between">
                  <span>Target Recipient:</span>
                  <span className="text-foreground font-semibold">{devAdminTransferUser.fullName}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Recipient Email:</span>
                  <span className="font-mono text-foreground/85">{devAdminTransferUser.email}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Status:</span>
                  <span className="text-emerald-400 font-medium">Active</span>
                </div>
              </div>

              {/* Warning Notice */}
              <div className="p-3.5 rounded-xl bg-amber-500/10 border border-amber-500/30 text-amber-300 space-y-2">
                <div className="flex items-center gap-2 font-semibold text-xs text-amber-200">
                  <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
                  <span>Important Governance Notice:</span>
                </div>
                <ul className="list-disc list-inside space-y-1 text-[11px] text-amber-300/90 leading-relaxed pl-1">
                  <li>
                    There can only be <strong>one DEV_ADMIN</strong> on OpenAutomate at any time.
                  </li>
                  <li>
                    You will immediately forfeit your <strong>DEV_ADMIN</strong> authority and become a standard <strong>Administrator (ROLE_ADMIN)</strong>.
                  </li>
                  <li>
                    Active sessions for both users will be revoked immediately. You will be logged out and required to sign in again.
                  </li>
                </ul>
              </div>

              {/* Transfer Reason */}
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold text-foreground/85">
                  Mandatory Transfer Reason <span className="text-rose-400">*</span>
                </label>
                <textarea
                  value={devAdminTransferReason}
                  onChange={(e) => setDevAdminTransferReason(e.target.value)}
                  placeholder="Provide audit justification for handing over DEV_ADMIN ownership (min 5 characters)..."
                  rows={3}
                  className="w-full px-3 py-2 rounded-xl bg-surface border border-border text-foreground placeholder:text-muted-foreground text-xs focus:outline-none focus:border-amber-500/50 resize-none"
                />
              </div>

              {/* Confirmation Phrase */}
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold text-foreground/85">
                  Type <span className="font-mono text-amber-400 font-bold">TRANSFER</span> to confirm:
                </label>
                <input
                  type="text"
                  value={devAdminTransferConfirmText}
                  onChange={(e) => setDevAdminTransferConfirmText(e.target.value)}
                  placeholder="Type TRANSFER"
                  className="w-full px-3 py-2 rounded-xl bg-surface border border-border text-foreground placeholder:text-muted-foreground text-xs font-mono focus:outline-none focus:border-amber-500/50"
                />
              </div>
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setDevAdminTransferUser(null)}
                disabled={isTransferringDevAdmin}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmDevAdminTransfer}
                disabled={
                  isTransferringDevAdmin ||
                  devAdminTransferConfirmText !== 'TRANSFER' ||
                  devAdminTransferReason.trim().length < 5
                }
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-amber-600 hover:bg-amber-500 text-white transition-colors disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed shadow-md"
              >
                {isTransferringDevAdmin && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>Confirm Handover</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Edit User Name / Username Modal */}
      {editProfileUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn">
          <form
            onSubmit={handleSaveProfile}
            className="relative w-full max-w-md bg-card border border-border rounded-2xl shadow-2xl overflow-hidden p-6 space-y-4"
          >
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-400 flex items-center justify-center">
                  <Pencil className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-foreground">Edit User Details</h3>
                  <p className="text-xs text-muted-foreground">Update display name or username (email)</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setEditProfileUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3">
              <div>
                <label className="block text-xs font-semibold text-foreground/85 mb-1.5">
                  Full Name
                </label>
                <input
                  type="text"
                  required
                  maxLength={128}
                  value={editFullName}
                  onChange={(e) => setEditFullName(e.target.value)}
                  className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
                  placeholder="Enter full name"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-foreground/85 mb-1.5">
                  Username (Email)
                </label>
                <input
                  type="email"
                  required
                  maxLength={255}
                  value={editEmail}
                  onChange={(e) => setEditEmail(e.target.value)}
                  className="w-full px-3 py-2 bg-surface border border-border rounded-xl text-xs font-mono text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
                  placeholder="user@example.com"
                />
              </div>

              {editEmail.trim().toLowerCase() !== editProfileUser.email.toLowerCase() && (
                <div className="p-3 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex items-center gap-2">
                  <AlertTriangle className="w-4 h-4 flex-shrink-0 text-amber-400" />
                  <span>Changing the username (email) will revoke the user&apos;s active sessions so they sign in with the new username.</span>
                </div>
              )}
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setEditProfileUser(null)}
                disabled={actionInProgressId === editProfileUser.id}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={
                  actionInProgressId === editProfileUser.id ||
                  !editFullName.trim() ||
                  !editEmail.trim() ||
                  (editFullName.trim() === editProfileUser.fullName &&
                    editEmail.trim().toLowerCase() === editProfileUser.email.toLowerCase())
                }
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-brand-600 hover:bg-brand-500 text-white transition-colors disabled:opacity-50"
              >
                {actionInProgressId === editProfileUser.id && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>Save Changes</span>
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Permanently Delete Deactivated User Modal */}
      {deleteConfirmUser && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn">
          <div className="relative w-full max-w-md bg-card border border-rose-500/30 rounded-2xl shadow-2xl overflow-hidden p-6 space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-400 flex items-center justify-center">
                  <Trash2 className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-base font-bold text-foreground">Permanently Delete User</h3>
                  <p className="text-xs text-muted-foreground">This action cannot be undone</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setDeleteConfirmUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-3 text-xs text-foreground/85">
              <div className="p-3 rounded-xl bg-surface border border-border space-y-1 text-muted-foreground">
                <div className="flex items-center justify-between">
                  <span>Full Name:</span>
                  <span className="text-foreground font-medium">{deleteConfirmUser.fullName}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Username (Email):</span>
                  <span className="font-mono text-foreground/85">{deleteConfirmUser.email}</span>
                </div>
                <div className="flex items-center justify-between">
                  <span>Status:</span>
                  <span className="text-rose-400 font-semibold">{deleteConfirmUser.status}</span>
                </div>
              </div>

              <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-300 flex items-start gap-2 leading-relaxed">
                <AlertTriangle className="w-4 h-4 flex-shrink-0 text-rose-400 mt-0.5" />
                <span>
                  Permanently deleting this deactivated account will remove the user record, platform roles, personal API tokens, and project memberships. This cannot be reversed.
                </span>
              </div>
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-border">
              <button
                type="button"
                onClick={() => setDeleteConfirmUser(null)}
                disabled={actionInProgressId === deleteConfirmUser.id}
                className="px-4 py-2 text-xs font-semibold rounded-xl text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmDeleteUser}
                disabled={actionInProgressId === deleteConfirmUser.id}
                className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-rose-600 hover:bg-rose-500 text-white transition-colors disabled:opacity-50"
              >
                {actionInProgressId === deleteConfirmUser.id && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                <span>Permanently Delete User</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Create User Modal */}
      <CreateUserModal
        isOpen={isCreateModalOpen}
        onClose={() => setIsCreateModalOpen(false)}
        onUserCreated={handleUserCreated}
      />

      {/* Temporary Credential Modal */}
      <TemporaryCredentialModal
        isOpen={credentialModalState.isOpen}
        email={credentialModalState.email}
        temporaryPassword={credentialModalState.temporaryPassword}
        isPasswordReset={credentialModalState.isReset}
        onClose={() => {
          // Clear sensitive temporary password from state immediately when closed
          setCredentialModalState({
            isOpen: false,
            email: '',
            temporaryPassword: '',
            isReset: false,
          });
        }}
      />
    </div>
  );
};

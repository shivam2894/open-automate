import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import {
  Users,
  UserPlus,
  Shield,
  ShieldCheck,
  Search,
  RefreshCw,
  AlertCircle,
  KeyRound,
  Unlock,
  UserX,
  UserCheck,
  FolderKanban,
  CheckCircle2,
  Lock,
} from 'lucide-react';
import { api, ApiClientError } from '../api/client';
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
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message || 'Failed to fetch users');
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to connect to backend server');
      }
    } finally {
      setIsLoading(false);
    }
  }, [searchQuery, statusFilter, pageSize]);

  useEffect(() => {
    fetchUsers(0);
  }, [fetchUsers]);

  const handleUserCreated = (res: CreateUserResponse) => {
    setIsCreateModalOpen(false);
    setCredentialModalState({
      isOpen: true,
      email: res.user.email,
      temporaryPassword: res.temporaryPassword,
      isReset: false,
    });
    setSuccessMessage(`User '${res.user.email}' provisioned successfully`);
    fetchUsers(0);
  };

  const handleToggleStatus = async (user: AdminUser) => {
    const isDeactivating = user.status === 'ACTIVE';
    const newStatus = isDeactivating ? 'DEACTIVATED' : 'ACTIVE';

    if (isDeactivating && user.ownedProjectCount > 0) {
      setErrorMessage(`Cannot deactivate user '${user.email}' because they are the primary owner of ${user.ownedProjectCount} project(s). Ownership must be transferred first.`);
      return;
    }

    if (isDeactivating && user.id === currentUser?.id) {
      setErrorMessage('Cannot deactivate your own administrator account.');
      return;
    }

    const confirmMessage = isDeactivating
      ? `Are you sure you want to deactivate account '${user.email}'? Their sessions will be revoked immediately.`
      : `Are you sure you want to reactivate account '${user.email}'?`;

    if (!window.confirm(confirmMessage)) return;

    setActionInProgressId(user.id);
    setErrorMessage(null);
    try {
      await api.adminUpdateUserStatus(user.id, { status: newStatus });
      setSuccessMessage(`Account '${user.email}' ${isDeactivating ? 'deactivated' : 'reactivated'} successfully.`);
      await fetchUsers(page);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to update user status');
      }
    } finally {
      setActionInProgressId(null);
    }
  };

  const handleResetPassword = async (user: AdminUser) => {
    if (!window.confirm(`Generate a temporary password reset for '${user.email}'? They will be forced to change password on login.`)) {
      return;
    }

    setActionInProgressId(user.id);
    setErrorMessage(null);
    try {
      const res: ResetPasswordResponse = await api.adminResetPassword(user.id);
      setCredentialModalState({
        isOpen: true,
        email: res.email,
        temporaryPassword: res.temporaryPassword,
        isReset: true,
      });
      setSuccessMessage(`Temporary password reset generated for '${user.email}'.`);
      await fetchUsers(page);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to reset user password');
      }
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
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to unlock user account');
      }
    } finally {
      setActionInProgressId(null);
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-slate-800">
        <div>
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full bg-brand-500/10 border border-brand-500/20 text-brand-400 text-xs font-semibold uppercase tracking-wider mb-2">
            <Shield className="w-3.5 h-3.5" />
            Platform Administration
          </div>
          <h1 className="text-2xl font-bold text-white tracking-tight flex items-center gap-2.5">
            <Users className="w-7 h-7 text-brand-400" />
            <span>User Directory & Lifecycle</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Provision platform accounts, manage authentication status, and perform administrative recovery.
          </p>

          {/* Admin Navigation Tabs */}
          <div className="flex items-center gap-1.5 p-1 rounded-xl bg-slate-950 border border-slate-800 mt-4 w-fit">
            <div className="flex items-center gap-2 px-3.5 py-1.5 rounded-lg text-xs font-semibold bg-brand-500/20 text-brand-300 border border-brand-500/30">
              <Users className="w-4 h-4 text-brand-400" />
              <span>User Directory</span>
            </div>
            <Link
              to="/admin/projects"
              className="flex items-center gap-2 px-3.5 py-1.5 rounded-lg text-xs font-semibold text-slate-400 hover:text-white transition-colors"
            >
              <FolderKanban className="w-4 h-4" />
              <span>Project Governance</span>
            </Link>
          </div>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => fetchUsers(page)}
            disabled={isLoading}
            className="p-2.5 rounded-xl bg-slate-800/80 hover:bg-slate-700 text-slate-300 hover:text-white border border-slate-700 transition-colors disabled:opacity-50"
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
      <div className="flex flex-col sm:flex-row gap-3 items-stretch sm:items-center justify-between bg-slate-900/60 p-3 rounded-2xl border border-slate-800">
        <div className="relative flex-1 max-w-md">
          <Search className="w-4 h-4 absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-500" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search users by name or email..."
            className="w-full pl-10 pr-4 py-2 bg-slate-950 border border-slate-800 rounded-xl text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-brand-500/50"
          />
        </div>

        <div className="flex items-center gap-2">
          <span className="text-xs text-slate-400 font-medium hidden sm:inline">Status:</span>
          {(['ALL', 'ACTIVE', 'SUSPENDED', 'DEACTIVATED'] as const).map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => setStatusFilter(s)}
              className={`px-3 py-1.5 rounded-xl text-xs font-semibold transition-colors ${
                statusFilter === s
                  ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                  : 'bg-slate-800/50 text-slate-400 hover:text-slate-200 border border-transparent'
              }`}
            >
              {s.charAt(0) + s.slice(1).toLowerCase()}
            </button>
          ))}
        </div>
      </div>

      {/* Users Table */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl shadow-xl overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-slate-800 bg-slate-950/40 text-slate-400 font-semibold uppercase tracking-wider">
                <th className="py-3 px-4">User</th>
                <th className="py-3 px-4">Roles</th>
                <th className="py-3 px-4">Status</th>
                <th className="py-3 px-4">Projects Owned</th>
                <th className="py-3 px-4">Password State</th>
                <th className="py-3 px-4">Created / Last Login</th>
                <th className="py-3 px-4 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/60 text-slate-300 font-normal">
              {isLoading && users.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-slate-500">
                    <RefreshCw className="w-6 h-6 animate-spin mx-auto mb-2 text-brand-400" />
                    Loading platform user directory...
                  </td>
                </tr>
              ) : users.length === 0 ? (
                <tr>
                  <td colSpan={7} className="py-12 text-center text-slate-500">
                    No platform users found matching your filters.
                  </td>
                </tr>
              ) : (
                users.map((u) => {
                  const isCurrent = u.id === currentUser?.id;
                  const isBusy = actionInProgressId === u.id;

                  return (
                    <tr key={u.id} className="hover:bg-slate-800/30 transition-colors">
                      {/* Name & Email */}
                      <td className="py-3 px-4">
                        <div className="font-semibold text-white flex items-center gap-2">
                          <span>{u.fullName}</span>
                          {isCurrent && (
                            <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-brand-500/20 text-brand-300 border border-brand-500/30">
                              You
                            </span>
                          )}
                        </div>
                        <div className="text-slate-400 font-mono text-[11px] truncate max-w-[200px]">
                          {u.email}
                        </div>
                      </td>

                      {/* Roles */}
                      <td className="py-3 px-4">
                        <div className="flex flex-wrap gap-1.5">
                          {u.roles.includes('ROLE_ADMIN') && (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-purple-500/10 text-purple-300 border border-purple-500/20 text-[11px] font-semibold">
                              <ShieldCheck className="w-3 h-3" />
                              Admin
                            </span>
                          )}
                          <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-slate-800 text-slate-300 border border-slate-700 text-[11px]">
                            User
                          </span>
                        </div>
                      </td>

                      {/* Status */}
                      <td className="py-3 px-4">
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
                      </td>

                      {/* Projects Owned */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-1.5 font-medium text-slate-300">
                          <FolderKanban className="w-3.5 h-3.5 text-slate-500" />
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
                          <span className="text-slate-500 text-[11px]">Established</span>
                        )}
                      </td>

                      {/* Created / Last Login */}
                      <td className="py-3 px-4 text-[11px] text-slate-400">
                        <div>Created {new Date(u.createdAt).toLocaleDateString()}</div>
                        <div className="text-[10px] text-slate-500">
                          {u.lastLoginAt ? `Login ${new Date(u.lastLoginAt).toLocaleDateString()}` : 'Never logged in'}
                        </div>
                      </td>

                      {/* Actions */}
                      <td className="py-3 px-4 text-right">
                        <div className="flex items-center justify-end gap-1.5">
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
                            onClick={() => handleResetPassword(u)}
                            disabled={isBusy}
                            className="p-1.5 rounded-lg text-slate-300 hover:text-white hover:bg-slate-800 border border-slate-700 transition-colors disabled:opacity-50"
                            title="Generate Temporary Password Reset"
                          >
                            <KeyRound className="w-3.5 h-3.5" />
                          </button>

                          {/* Toggle Active / Deactivated */}
                          {u.status === 'ACTIVE' ? (
                            <button
                              type="button"
                              onClick={() => handleToggleStatus(u)}
                              disabled={isBusy || isCurrent || u.ownedProjectCount > 0}
                              className={`p-1.5 rounded-lg transition-colors ${
                                isCurrent || u.ownedProjectCount > 0
                                  ? 'text-slate-600 bg-transparent cursor-not-allowed'
                                  : 'text-rose-400 hover:text-rose-200 hover:bg-rose-500/10 border border-rose-500/20'
                              }`}
                              title={
                                isCurrent
                                  ? 'Cannot deactivate yourself'
                                  : u.ownedProjectCount > 0
                                  ? `User owns ${u.ownedProjectCount} project(s); transfer ownership first`
                                  : 'Deactivate Account'
                              }
                            >
                              <UserX className="w-3.5 h-3.5" />
                            </button>
                          ) : (
                            <button
                              type="button"
                              onClick={() => handleToggleStatus(u)}
                              disabled={isBusy}
                              className="p-1.5 rounded-lg text-emerald-400 hover:text-emerald-200 hover:bg-emerald-500/10 border border-emerald-500/20 transition-colors"
                              title="Reactivate Account"
                            >
                              <UserCheck className="w-3.5 h-3.5" />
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
          <div className="flex items-center justify-between px-4 py-3 border-t border-slate-800 bg-slate-950/30 text-xs text-slate-400">
            <div>
              Showing {users.length} of {totalElements} platform users
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => fetchUsers(page - 1)}
                disabled={page === 0 || isLoading}
                className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 disabled:opacity-50 transition-colors"
              >
                Previous
              </button>
              <span className="font-semibold text-slate-300">
                Page {page + 1} of {totalPages}
              </span>
              <button
                type="button"
                onClick={() => fetchUsers(page + 1)}
                disabled={page >= totalPages - 1 || isLoading}
                className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 disabled:opacity-50 transition-colors"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </div>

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

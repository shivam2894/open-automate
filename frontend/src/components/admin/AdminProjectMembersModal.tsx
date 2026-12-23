import React, { useState, useEffect, useMemo } from 'react';
import { X, Users, Crown, Shield, Eye, Search, RefreshCw, AlertCircle } from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { isAbortError, withAbortSignal } from '../../utils/abort';
import { AdminProjectSummary, AdminProjectMember } from '../../types';

interface AdminProjectMembersModalProps {
  isOpen: boolean;
  onClose: () => void;
  project: AdminProjectSummary | null;
  onOpenTransferOwnership?: (project: AdminProjectSummary) => void;
}

export const AdminProjectMembersModal: React.FC<AdminProjectMembersModalProps> = ({
  isOpen,
  onClose,
  project,
  onOpenTransferOwnership,
}) => {
  const [members, setMembers] = useState<AdminProjectMember[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [roleFilter, setRoleFilter] = useState<'ALL' | 'OWNER' | 'MAINTAINER' | 'VIEWER'>('ALL');

  useEffect(() => {
    if (!isOpen || !project) {
      setMembers([]);
      setSearchQuery('');
      setRoleFilter('ALL');
      setErrorMessage(null);
      return;
    }

    const controller = new AbortController();
    setIsLoading(true);
    setErrorMessage(null);

    withAbortSignal(controller.signal, () => api.adminGetProjectMembers(project.id))
      .then((data) => {
        if (!controller.signal.aborted) {
          setMembers(data);
        }
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted || isAbortError(err)) return;
        setErrorMessage(
          getUserFriendlyError(err, 'Unable to load project members. Please try again.', 'AdminProjectMembersModal.fetchMembers'),
        );
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setIsLoading(false);
        }
      });

    return () => {
      controller.abort();
    };
  }, [isOpen, project]);

  const filteredMembers = useMemo(() => {
    return members.filter((m) => {
      const matchesSearch =
        !searchQuery.trim() ||
        m.fullName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        m.email.toLowerCase().includes(searchQuery.toLowerCase());

      const matchesRole = roleFilter === 'ALL' || m.role === roleFilter;

      return matchesSearch && matchesRole;
    });
  }, [members, searchQuery, roleFilter]);

  if (!isOpen || !project) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-2xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[85vh]">
        {/* Modal Header */}
        <div className="flex items-center justify-between p-6 border-b border-border shrink-0">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-400 flex items-center justify-center">
              <Users className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-foreground flex items-center gap-2">
                <span>Project Members</span>
                <span className="px-2 py-0.5 rounded-full text-xs font-mono bg-surface-raised text-foreground border border-border">
                  {members.length} {members.length === 1 ? 'member' : 'members'}
                </span>
              </h3>
              <p className="text-xs text-muted-foreground font-mono mt-0.5">
                {project.name} &bull; <span className="text-muted-foreground">{project.id}</span>
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            title="Close modal"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Filter and Search Toolbar */}
        <div className="p-4 border-b border-border bg-[var(--surface-card-muted)] flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 shrink-0">
          <div className="relative flex-1">
            <Search className="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search members by name or email..."
              className="w-full pl-9 pr-3 py-1.5 bg-[var(--surface-card)] border border-border rounded-xl text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500/50"
            />
          </div>

          <div className="flex items-center gap-1.5">
            {(['ALL', 'OWNER', 'MAINTAINER', 'VIEWER'] as const).map((r) => (
              <button
                key={r}
                type="button"
                onClick={() => setRoleFilter(r)}
                className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold transition-colors ${
                  roleFilter === r
                    ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                    : 'bg-surface-raised/70 text-muted-foreground hover:text-foreground border border-transparent'
                }`}
              >
                {r === 'ALL' ? 'All Roles' : r.charAt(0) + r.slice(1).toLowerCase()}
              </button>
            ))}
          </div>
        </div>

        {/* Modal Body - Member List */}
        <div className="p-4 overflow-y-auto space-y-2 flex-1">
          {isLoading ? (
            <div className="py-12 text-center text-muted-foreground">
              <RefreshCw className="w-6 h-6 animate-spin mx-auto mb-2 text-brand-400" />
              <p className="text-xs">Loading project memberships...</p>
            </div>
          ) : errorMessage ? (
            <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-700 dark:text-rose-300 text-xs flex items-center gap-2.5">
              <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
              <span>{errorMessage}</span>
            </div>
          ) : filteredMembers.length === 0 ? (
            <div className="py-12 text-center text-muted-foreground text-xs">
              No project members match the selected filters.
            </div>
          ) : (
            <div className="divide-y divide-border border border-border rounded-xl overflow-hidden bg-[var(--surface-card-muted)]">
              {filteredMembers.map((m) => {
                const isOwner = m.role === 'OWNER';
                const isMaintainer = m.role === 'MAINTAINER';

                return (
                  <div
                    key={m.membershipId}
                    className="p-3.5 flex items-center justify-between gap-4 hover:bg-surface-raised/70 transition-colors"
                  >
                    {/* User Info */}
                    <div className="flex items-center gap-3 min-w-0">
                      <div
                        className={`w-9 h-9 rounded-xl flex items-center justify-center font-bold text-xs shrink-0 ${
                          isOwner
                            ? 'bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/30'
                            : isMaintainer
                            ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                            : 'bg-surface-raised text-muted-foreground border border-border'
                        }`}
                      >
                        {m.fullName ? m.fullName.charAt(0).toUpperCase() : 'U'}
                      </div>
                      <div className="min-w-0">
                        <div className="text-xs font-semibold text-foreground flex items-center gap-2 truncate">
                          <span>{m.fullName || 'Unknown User'}</span>
                          {isOwner && (
                            <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20 font-semibold">
                              <Crown className="w-3 h-3 text-amber-400" />
                              Primary Owner
                            </span>
                          )}
                        </div>
                        <div className="text-[11px] font-mono text-muted-foreground truncate">
                          {m.email}
                        </div>
                      </div>
                    </div>

                    {/* Roles & Status Badges */}
                    <div className="flex items-center gap-3 shrink-0">
                      {/* Project Role */}
                      {!isOwner && (
                        <span
                          className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[11px] font-medium border ${
                            isMaintainer
                              ? 'bg-brand-500/10 text-brand-300 border-brand-500/20'
                              : 'bg-surface-raised text-muted-foreground border-border'
                          }`}
                        >
                          {isMaintainer ? (
                            <Shield className="w-3 h-3 text-brand-400" />
                          ) : (
                            <Eye className="w-3 h-3 text-muted-foreground" />
                          )}
                          <span>{m.role}</span>
                        </span>
                      )}

                      {/* User Account Status */}
                      <span
                        className={`inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full text-[10px] font-bold border ${
                          m.status === 'ACTIVE'
                            ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20'
                            : m.status === 'SUSPENDED'
                            ? 'bg-amber-500/10 text-amber-400 border-amber-500/20'
                            : 'bg-rose-500/10 text-rose-400 border-rose-500/20'
                        }`}
                      >
                        <span
                          className={`w-1.5 h-1.5 rounded-full ${
                            m.status === 'ACTIVE'
                              ? 'bg-emerald-400'
                              : m.status === 'SUSPENDED'
                              ? 'bg-amber-400'
                              : 'bg-rose-400'
                          }`}
                        />
                        <span>{m.status || 'UNKNOWN'}</span>
                      </span>

                      {/* Joined Date if available */}
                      {m.joinedAt && (
                        <span className="text-[10px] text-muted-foreground hidden sm:inline">
                          Joined {new Date(m.joinedAt).toLocaleDateString()}
                        </span>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>

        {/* Modal Footer */}
        <div className="flex items-center justify-between p-4 border-t border-border bg-[var(--surface-card-muted)] shrink-0">
          <div className="text-xs text-muted-foreground">
            Showing <strong className="text-foreground">{filteredMembers.length}</strong> of{' '}
            <strong className="text-foreground">{members.length}</strong> project member(s)
          </div>
          <div className="flex items-center gap-2">
            {onOpenTransferOwnership && (
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onOpenTransferOwnership(project);
                }}
                className="px-3.5 py-1.5 rounded-xl text-xs font-semibold bg-amber-500/10 hover:bg-amber-500/20 text-amber-800 dark:text-amber-300 border border-amber-500/20 transition-colors"
              >
                Transfer Ownership
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-1.5 rounded-xl text-xs font-semibold bg-surface-raised hover:bg-surface-raised text-foreground transition-colors"
            >
              Close
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

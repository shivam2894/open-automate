import React, { useState, useEffect, useCallback } from 'react';
import {
  FolderKanban,
  Users,
  Search,
  RefreshCw,
  AlertCircle,
  CheckCircle2,
  ArrowRightLeft,
  ChevronLeft,
  ChevronRight,
  Shield,
} from 'lucide-react';
import { api, ApiClientError } from '../api/client';
import { AdminProjectSummary } from '../types';
import { AdminTransferOwnershipModal } from '../components/admin/AdminTransferOwnershipModal';
import { AdminProjectMembersModal } from '../components/admin/AdminProjectMembersModal';

export const AdminProjectsPage: React.FC = () => {
  const [projects, setProjects] = useState<AdminProjectSummary[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [pageSize] = useState(15);

  const [searchQuery, setSearchQuery] = useState('');
  const [ownerStatusFilter, setOwnerStatusFilter] = useState<'ALL' | 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED'>('ALL');

  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Transfer modal state
  const [selectedProjectForTransfer, setSelectedProjectForTransfer] = useState<AdminProjectSummary | null>(null);

  // Members modal state
  const [selectedProjectForMembers, setSelectedProjectForMembers] = useState<AdminProjectSummary | null>(null);

  const fetchProjects = useCallback(
    async (targetPage = 0) => {
      setIsLoading(true);
      setErrorMessage(null);
      try {
        const data = await api.adminListProjects(searchQuery, ownerStatusFilter, targetPage, pageSize);
        setProjects(data.content);
        setTotalElements(data.totalElements);
        setPage(data.pageNumber);
        setTotalPages(data.totalPages);
      } catch (err: unknown) {
        if (err instanceof ApiClientError) {
          setErrorMessage(err.message || 'Failed to fetch project governance registry');
        } else if (err instanceof Error) {
          setErrorMessage(err.message);
        } else {
          setErrorMessage('Failed to connect to backend server');
        }
      } finally {
        setIsLoading(false);
      }
    },
    [searchQuery, ownerStatusFilter, pageSize]
  );

  useEffect(() => {
    fetchProjects(0);
  }, [fetchProjects]);

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-slate-800">
        <div>
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full bg-brand-500/10 border border-brand-500/20 text-brand-400 text-xs font-semibold uppercase tracking-wider mb-2">
            <Shield className="w-3.5 h-3.5" />
            <span>Platform Administration</span>
            <span className="text-slate-600">/</span>
            <span className="text-slate-300">Project Governance</span>
          </div>
          <h1 className="text-2xl font-bold text-white tracking-tight flex items-center gap-2.5">
            <FolderKanban className="w-7 h-7 text-brand-400" />
            <span>Project Governance & Ownership</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Centralized tenant governance, primary project ownership, and administrative transfer.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => fetchProjects(page)}
            disabled={isLoading}
            className="p-2.5 rounded-xl bg-slate-800/80 hover:bg-slate-700 text-slate-300 hover:text-white border border-slate-700 transition-colors disabled:opacity-50"
            title="Refresh Projects"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
          </button>
        </div>
      </div>

      {/* Success Alert */}
      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-xs text-emerald-300 flex items-center justify-between gap-3 animate-fadeIn">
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

      {/* Error Alert */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/20 text-xs text-rose-300 flex items-center justify-between gap-3 animate-fadeIn">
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

      {/* Filter Toolbar */}
      <div className="flex flex-col sm:flex-row gap-3 items-stretch sm:items-center justify-between bg-slate-900/60 p-3 rounded-2xl border border-slate-800">
        <div className="relative flex-1 max-w-md">
          <Search className="w-4 h-4 absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-500" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search projects by name or owner email..."
            className="w-full pl-10 pr-4 py-2 bg-slate-950 border border-slate-800 rounded-xl text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-brand-500/50"
          />
        </div>

        <div className="flex items-center gap-2">
          <span className="text-xs text-slate-400 font-medium hidden sm:inline">Owner Status:</span>
          <select
            value={ownerStatusFilter}
            onChange={(e) => setOwnerStatusFilter(e.target.value as any)}
            className="px-3.5 py-1.5 bg-slate-950 border border-slate-800 rounded-xl text-xs text-slate-200 focus:outline-none focus:border-brand-500/50"
          >
            <option value="ALL">All Owner Statuses</option>
            <option value="ACTIVE">Owner Active</option>
            <option value="SUSPENDED">Owner Suspended</option>
            <option value="DEACTIVATED">Owner Deactivated</option>
          </select>
        </div>
      </div>

        {/* Projects Registry Table */}
        <div className="bg-slate-950 border border-slate-800 rounded-2xl overflow-hidden shadow-xl">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs text-slate-300">
              <thead className="bg-slate-900/80 border-b border-slate-800 text-[11px] font-bold text-slate-400 uppercase tracking-wider">
                <tr>
                  <th className="px-6 py-3.5">Project Name</th>
                  <th className="px-6 py-3.5">Type</th>
                  <th className="px-6 py-3.5">Project Owner</th>
                  <th className="px-6 py-3.5">Owner Status</th>
                  <th className="px-6 py-3.5 text-center">Members</th>
                  <th className="px-6 py-3.5">Created By</th>
                  <th className="px-6 py-3.5">Created Date</th>
                  <th className="px-6 py-3.5 text-center">Transfer Ownership</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/60">
                {isLoading ? (
                  <tr>
                    <td colSpan={8} className="px-6 py-12 text-center text-slate-500">
                      <RefreshCw className="w-5 h-5 animate-spin mx-auto mb-2 text-brand-400" />
                      <span>Loading governance registry...</span>
                    </td>
                  </tr>
                ) : projects.length === 0 ? (
                  <tr>
                    <td colSpan={8} className="px-6 py-12 text-center text-slate-500">
                      <FolderKanban className="w-8 h-8 mx-auto mb-2 text-slate-600 opacity-60" />
                      <span>No projects found matching the criteria.</span>
                    </td>
                  </tr>
                ) : (
                  projects.map((proj) => (
                    <tr key={proj.id} className="hover:bg-slate-900/40 transition-colors">
                      <td className="px-6 py-4">
                        <div className="font-semibold text-white">{proj.name}</div>
                        <div className="text-[10px] font-mono text-slate-500 truncate max-w-[200px]" title={proj.id}>
                          {proj.id}
                        </div>
                      </td>
                      <td className="px-6 py-4">
                        <span className="px-2 py-0.5 rounded bg-slate-800 text-[10px] font-mono text-slate-300 border border-slate-700">
                          {proj.projectType}
                        </span>
                      </td>
                      <td className="px-6 py-4">
                        <div className="font-medium text-slate-200">{proj.ownerFullName || 'Unknown Owner'}</div>
                        <div className="text-[11px] text-slate-400">{proj.ownerEmail}</div>
                      </td>
                      <td className="px-6 py-4">
                        <span
                          className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-bold border ${
                            proj.ownerStatus === 'ACTIVE'
                              ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20'
                              : proj.ownerStatus === 'SUSPENDED'
                              ? 'bg-amber-500/10 text-amber-400 border-amber-500/20'
                              : 'bg-red-500/10 text-red-400 border-red-500/20'
                          }`}
                        >
                          <span
                            className={`w-1.5 h-1.5 rounded-full ${
                              proj.ownerStatus === 'ACTIVE'
                                ? 'bg-emerald-400'
                                : proj.ownerStatus === 'SUSPENDED'
                                ? 'bg-amber-400'
                                : 'bg-red-400'
                            }`}
                          />
                          <span>{proj.ownerStatus}</span>
                        </span>
                      </td>
                      <td className="px-6 py-4 text-center">
                        <button
                          type="button"
                          onClick={() => setSelectedProjectForMembers(proj)}
                          className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-slate-800 hover:bg-slate-700 text-[11px] font-mono text-slate-300 hover:text-white border border-slate-700 hover:border-brand-500/40 transition-all cursor-pointer group shadow-sm hover:shadow"
                          title={`View ${proj.memberCount} member(s) of ${proj.name}`}
                        >
                          <Users className="w-3.5 h-3.5 text-brand-400 group-hover:scale-110 transition-transform" />
                          <span className="font-semibold underline decoration-dotted decoration-slate-600 group-hover:decoration-brand-400 underline-offset-2">
                            {proj.memberCount}
                          </span>
                        </button>
                      </td>
                      <td className="px-6 py-4">
                        <div className="font-medium text-slate-200">
                          {proj.createdByFullName || proj.createdByEmail || '—'}
                        </div>
                        <div className="text-[11px] text-slate-400">
                          {proj.createdByFullName && proj.createdByEmail
                            ? proj.createdByEmail
                            : (proj.createdById && !proj.createdByEmail ? proj.createdById : '')}
                        </div>
                      </td>
                      <td className="px-6 py-4 text-slate-400 text-[11px] whitespace-nowrap">
                        <div className="text-slate-200 font-medium">{new Date(proj.createdAt).toLocaleDateString()}</div>
                        <div className="text-[10px] text-slate-500 font-mono">
                          {new Date(proj.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
                        </div>
                      </td>
                      <td className="px-6 py-4 text-center">
                        <div className="flex items-center justify-center">
                          <button
                            type="button"
                            onClick={() => setSelectedProjectForTransfer(proj)}
                            className="p-2 rounded-lg bg-slate-800/80 hover:bg-slate-700 text-slate-300 hover:text-amber-300 border border-slate-700 hover:border-amber-500/30 transition-all cursor-pointer shadow-sm hover:shadow"
                            title={`Transfer ownership of ${proj.name}`}
                            aria-label={`Transfer ownership of ${proj.name}`}
                          >
                            <ArrowRightLeft className="w-3.5 h-3.5 text-amber-400" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>

          {/* Pagination Controls */}
          {totalPages > 1 && (
            <div className="px-6 py-4 border-t border-slate-800 flex items-center justify-between text-xs text-slate-400 bg-slate-900/30">
              <div>
                Showing page <strong className="text-white">{page + 1}</strong> of{' '}
                <strong className="text-white">{totalPages}</strong> ({totalElements} total projects)
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => fetchProjects(page - 1)}
                  disabled={page <= 0 || isLoading}
                  className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 disabled:opacity-40 disabled:pointer-events-none transition-colors border border-slate-700"
                >
                  <ChevronLeft className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={() => fetchProjects(page + 1)}
                  disabled={page >= totalPages - 1 || isLoading}
                  className="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 disabled:opacity-40 disabled:pointer-events-none transition-colors border border-slate-700"
                >
                  <ChevronRight className="w-4 h-4" />
                </button>
              </div>
            </div>
          )}
        </div>

      {/* Project Members Modal */}
      {selectedProjectForMembers && (
        <AdminProjectMembersModal
          isOpen={true}
          onClose={() => setSelectedProjectForMembers(null)}
          project={selectedProjectForMembers}
          onOpenTransferOwnership={(proj) => {
            setSelectedProjectForMembers(null);
            setSelectedProjectForTransfer(proj);
          }}
        />
      )}

      {/* Transfer Ownership Modal */}
      {selectedProjectForTransfer && (
        <AdminTransferOwnershipModal
          isOpen={true}
          onClose={() => setSelectedProjectForTransfer(null)}
          project={selectedProjectForTransfer}
          onSuccess={() => {
            setSuccessMessage(
              `Successfully reassigned ownership of project '${selectedProjectForTransfer.name}'.`
            );
            fetchProjects(page);
          }}
        />
      )}
    </div>
  );
};

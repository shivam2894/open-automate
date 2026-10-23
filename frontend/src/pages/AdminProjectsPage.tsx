import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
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
    <div className="flex-1 flex flex-col min-w-0 bg-slate-900 overflow-y-auto">
      {/* Top Banner & Tab Navigation */}
      <div className="border-b border-slate-800 bg-slate-900/50 backdrop-blur-sm px-8 py-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-2xl bg-brand-500/10 border border-brand-500/20 text-brand-400">
              <Shield className="w-6 h-6" />
            </div>
            <div>
              <h1 className="text-xl font-bold text-white tracking-tight">Platform Administration</h1>
              <p className="text-xs text-slate-400">Centralized tenant governance and platform management</p>
            </div>
          </div>

          {/* Admin Navigation Tabs */}
          <div className="flex items-center gap-1.5 p-1 rounded-xl bg-slate-950 border border-slate-800 self-start sm:self-auto">
            <Link
              to="/admin/users"
              className="flex items-center gap-2 px-3.5 py-1.5 rounded-lg text-xs font-semibold text-slate-400 hover:text-white transition-colors"
            >
              <Users className="w-4 h-4" />
              <span>User Directory</span>
            </Link>
            <div
              className="flex items-center gap-2 px-3.5 py-1.5 rounded-lg text-xs font-semibold bg-brand-500/20 text-brand-300 border border-brand-500/30"
            >
              <FolderKanban className="w-4 h-4 text-brand-400" />
              <span>Project Governance</span>
            </div>
          </div>
        </div>
      </div>

      <div className="p-8 space-y-6">
        {/* Success Alert */}
        {successMessage && (
          <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-xs text-emerald-300 flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
              <span>{successMessage}</span>
            </div>
            <button
              type="button"
              onClick={() => setSuccessMessage(null)}
              className="text-emerald-400 hover:text-white text-xs font-semibold"
            >
              Dismiss
            </button>
          </div>
        )}

        {/* Error Alert */}
        {errorMessage && (
          <div className="p-4 rounded-xl bg-red-500/10 border border-red-500/20 text-xs text-red-300 flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
              <span>{errorMessage}</span>
            </div>
            <button
              type="button"
              onClick={() => setErrorMessage(null)}
              className="text-red-400 hover:text-white text-xs font-semibold"
            >
              Dismiss
            </button>
          </div>
        )}

        {/* Filter Toolbar */}
        <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
          <div className="flex flex-1 items-center gap-3 max-w-xl">
            {/* Search Input */}
            <div className="relative flex-1">
              <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-3" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search projects by name or owner email..."
                className="w-full pl-9 pr-4 py-2.5 bg-slate-950 border border-slate-700/80 rounded-xl text-xs text-white placeholder-slate-500 focus:outline-none focus:border-brand-500"
              />
            </div>

            {/* Owner Status Filter */}
            <select
              value={ownerStatusFilter}
              onChange={(e) => setOwnerStatusFilter(e.target.value as any)}
              className="px-3.5 py-2.5 bg-slate-950 border border-slate-700/80 rounded-xl text-xs text-white focus:outline-none focus:border-brand-500"
            >
              <option value="ALL">All Owner Statuses</option>
              <option value="ACTIVE">Owner Active</option>
              <option value="SUSPENDED">Owner Suspended</option>
              <option value="DEACTIVATED">Owner Deactivated</option>
            </select>
          </div>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => fetchProjects(page)}
              disabled={isLoading}
              className="p-2.5 rounded-xl bg-slate-800/80 hover:bg-slate-800 border border-slate-700 text-slate-300 hover:text-white transition-colors"
              title="Refresh project list"
            >
              <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin' : ''}`} />
            </button>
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
                  <th className="px-6 py-3.5">Created Date</th>
                  <th className="px-6 py-3.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/60">
                {isLoading ? (
                  <tr>
                    <td colSpan={7} className="px-6 py-12 text-center text-slate-500">
                      <RefreshCw className="w-5 h-5 animate-spin mx-auto mb-2 text-brand-400" />
                      <span>Loading governance registry...</span>
                    </td>
                  </tr>
                ) : projects.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="px-6 py-12 text-center text-slate-500">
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
                        <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-lg bg-slate-800 text-[11px] font-mono text-slate-300 border border-slate-700">
                          <Users className="w-3 h-3 text-brand-400" />
                          <span>{proj.memberCount}</span>
                        </span>
                      </td>
                      <td className="px-6 py-4 text-slate-400 text-[11px]">
                        {new Date(proj.createdAt).toLocaleDateString()}
                      </td>
                      <td className="px-6 py-4 text-right">
                        <button
                          type="button"
                          onClick={() => setSelectedProjectForTransfer(proj)}
                          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 hover:text-white border border-slate-700 transition-colors text-xs font-semibold"
                          title="Override and reassign project ownership"
                        >
                          <ArrowRightLeft className="w-3.5 h-3.5 text-amber-400" />
                          <span>Transfer Ownership</span>
                        </button>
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
      </div>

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

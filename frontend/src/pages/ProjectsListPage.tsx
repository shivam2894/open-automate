import React, { useState, useEffect, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  FolderOpen,
  Plus,
  Search,
  Trash2,
  Calendar,
  HardDrive,
  RefreshCw,
  AlertCircle,
  ExternalLink,
  Layers,
  Download,
} from 'lucide-react';
import { api, ApiClientError } from '../api/client';
import { ProjectSummary } from '../types';
import { CreateProjectModal } from '../components/projects/CreateProjectModal';
import { ImportProjectModal } from '../components/projects/ImportProjectModal';
import { DeleteProjectModal } from '../components/projects/DeleteProjectModal';

export const ProjectsListPage: React.FC = () => {
  const navigate = useNavigate();

  const [projects, setProjects] = useState<ProjectSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');

  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [isImportModalOpen, setIsImportModalOpen] = useState(false);
  const [projectToDelete, setProjectToDelete] = useState<ProjectSummary | null>(null);
  const [hoveredProjectId, setHoveredProjectId] = useState<string | null>(null);

  const fetchProjects = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listProjects();
      setProjects(data);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to connect to OpenAutomate backend service');
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchProjects();
  }, []);

  const handleProjectCreated = (newProject: ProjectSummary) => {
    setProjects((prev) => [newProject, ...prev]);
    navigate(`/workspace/${newProject.id}`);
  };

  const handleProjectDeleted = (deletedId: string) => {
    setProjects((prev) => prev.filter((p) => p.id !== deletedId));
    setProjectToDelete(null);
  };

  const filteredProjects = useMemo(() => {
    if (!searchQuery.trim()) return projects;
    const q = searchQuery.toLowerCase();
    return projects.filter(
      (p) =>
        p.name.toLowerCase().includes(q) ||
        (p.description && p.description.toLowerCase().includes(q)) ||
        p.path.toLowerCase().includes(q)
    );
  }, [projects, searchQuery]);

  const formatDate = (isoString: string) => {
    try {
      return new Date(isoString).toLocaleDateString('en-US', {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
      });
    } catch {
      return isoString;
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-slate-800">
        <div>
          <h1 className="text-2xl font-bold text-white tracking-tight flex items-center gap-2.5">
            <Layers className="w-7 h-7 text-brand-400" />
            <span>Test Projects</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Manage your local test automation projects, workspace directories, and configurations.
          </p>
        </div>

        <div className="flex items-center gap-2.5 self-start sm:self-auto">
          <button
            onClick={() => setIsImportModalOpen(true)}
            className="inline-flex items-center gap-2 px-3.5 py-2.5 bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700 hover:border-slate-600 rounded-lg font-medium text-sm transition-colors shadow-sm"
          >
            <Download className="w-4 h-4 text-purple-400" />
            <span>Import Project</span>
          </button>
          <button
            onClick={() => setIsCreateModalOpen(true)}
            className="inline-flex items-center gap-2 px-4 py-2.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-medium text-sm transition-colors shadow-sm"
          >
            <Plus className="w-4 h-4" />
            <span>New Project</span>
          </button>
        </div>
      </div>

      {/* Error state */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-sm flex items-start justify-between gap-4">
          <div className="flex items-start gap-3">
            <AlertCircle className="w-5 h-5 flex-shrink-0 text-red-400 mt-0.5" />
            <div>
              <p className="font-semibold text-white">Connection Error</p>
              <p className="mt-0.5 text-xs text-red-300/90">{errorMessage}</p>
            </div>
          </div>
          <button
            onClick={fetchProjects}
            className="flex items-center gap-1.5 px-3 py-1.5 bg-red-500/20 hover:bg-red-500/30 text-red-200 rounded-lg text-xs font-medium transition-colors"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span>Retry</span>
          </button>
        </div>
      )}

      {/* Search & Stats toolbar */}
      <div className="flex flex-col sm:flex-row items-center justify-between gap-4">
        <div className="relative w-full sm:w-80">
          <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search projects..."
            className="w-full pl-9 pr-3.5 py-2 bg-slate-800/80 border border-slate-700/80 rounded-lg text-sm text-slate-200 placeholder-slate-500 focus:outline-none focus:border-brand-500 transition-colors"
          />
        </div>

        <div className="text-xs text-slate-400 self-end sm:self-auto flex items-center gap-2">
          <span>Total Projects:</span>
          <span className="px-2 py-0.5 rounded-full bg-slate-800 text-slate-300 font-semibold border border-slate-700">
            {projects.length}
          </span>
        </div>
      </div>

      {/* Loading state */}
      {isLoading && (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {[1, 2, 3].map((i) => (
            <div key={i} className="p-5 rounded-xl bg-slate-800/50 border border-slate-700/50 animate-pulse space-y-4">
              <div className="h-5 bg-slate-700/60 rounded w-2/3" />
              <div className="h-4 bg-slate-700/40 rounded w-full" />
              <div className="h-3 bg-slate-700/30 rounded w-1/2" />
            </div>
          ))}
        </div>
      )}

      {/* Empty state */}
      {!isLoading && !errorMessage && filteredProjects.length === 0 && (
        <div className="p-12 text-center rounded-2xl bg-slate-800/30 border border-slate-700/40">
          <div className="w-14 h-14 mx-auto mb-4 rounded-2xl bg-slate-800 border border-slate-700 flex items-center justify-center text-slate-400">
            <FolderOpen className="w-7 h-7" />
          </div>
          <h3 className="text-lg font-semibold text-white">
            {searchQuery ? 'No matching projects found' : 'No projects registered yet'}
          </h3>
          <p className="mt-1 text-sm text-slate-400 max-w-sm mx-auto">
            {searchQuery
              ? `No projects matched "${searchQuery}". Try a different keyword.`
              : 'Create your first OpenAutomate test project to initialize the project directory and test suite.'}
          </p>
          {!searchQuery && (
            <button
              onClick={() => setIsCreateModalOpen(true)}
              className="mt-6 inline-flex items-center gap-2 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-medium text-sm transition-colors shadow-sm"
            >
              <Plus className="w-4 h-4" />
              <span>Create Project</span>
            </button>
          )}
        </div>
      )}

      {/* Project Cards Grid */}
      {!isLoading && filteredProjects.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
          {filteredProjects.map((project) => (
            <div
              key={project.id}
              className="group relative flex flex-col justify-between p-5 rounded-xl bg-slate-800/80 border border-slate-700/80 hover:border-brand-500/50 hover:bg-slate-800 hover:z-20 transition-all duration-200 shadow-sm"
            >
              <div>
                <div className="flex items-start justify-between gap-3 mb-2">
                  <div
                    className="flex items-center gap-2.5 min-w-0 flex-1 relative"
                    onMouseEnter={() => setHoveredProjectId(project.id)}
                    onMouseLeave={() => setHoveredProjectId(null)}
                  >
                    <div className="p-2 rounded-lg bg-brand-500/10 text-brand-400 border border-brand-500/20 shrink-0">
                      <FolderOpen className="w-4 h-4" />
                    </div>
                    <h3 className="font-semibold text-white text-base group-hover:text-brand-300 transition-colors truncate cursor-pointer" title={project.name}>
                      {project.name}
                    </h3>

                    {/* Instant full-name tooltip on hover */}
                    {hoveredProjectId === project.id && (
                      <div
                        role="tooltip"
                        className="absolute left-0 bottom-full mb-2 flex flex-col items-start z-50 pointer-events-none drop-shadow-2xl animate-in fade-in zoom-in-95 duration-100"
                      >
                        <div className="px-3 py-1.5 text-xs font-mono font-medium text-slate-100 bg-slate-900/95 border border-slate-700/90 rounded-lg shadow-2xl whitespace-nowrap max-w-xs sm:max-w-md break-all backdrop-blur-sm">
                          {project.name}
                        </div>
                        <div className="w-2.5 h-2.5 -mt-1.5 ml-5 bg-slate-900 border-r border-b border-slate-700/90 transform rotate-45" />
                      </div>
                    )}
                  </div>

                  <span className="text-[10px] uppercase font-bold tracking-wider px-2 py-0.5 rounded bg-brand-500/10 text-brand-300 border border-brand-500/20 shrink-0 self-start mt-0.5">
                    {project.projectType}
                  </span>
                </div>

                <p className="text-xs text-slate-400 line-clamp-2 min-h-[32px] mb-2.5">
                  {project.description || 'No description provided.'}
                </p>

                <div className="flex items-center gap-1.5 mb-3 px-2 py-1 rounded bg-slate-900/60 border border-slate-700/50 text-[11px] font-mono text-slate-400" title={`Project ID: ${project.id}`}>
                  <span className="text-[10px] uppercase font-bold tracking-wider text-slate-500 font-sans shrink-0">ID:</span>
                  <span className="truncate select-all text-slate-300">{project.id}</span>
                </div>

                <div className="space-y-1.5 text-xs text-slate-400 pt-3 border-t border-slate-700/60">
                  <div className="flex items-center gap-2 truncate" title={project.path}>
                    <HardDrive className="w-3.5 h-3.5 text-slate-500 flex-shrink-0" />
                    <span className="truncate">{project.path}</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <Calendar className="w-3.5 h-3.5 text-slate-500 flex-shrink-0" />
                    <span>Created {formatDate(project.createdAt)}</span>
                  </div>
                </div>
              </div>

              {/* Action Buttons */}
              <div className="flex items-center gap-2 pt-4 mt-4 border-t border-slate-700/60">
                <button
                  onClick={() => navigate(`/workspace/${project.id}`)}
                  className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-brand-600/20 hover:bg-brand-600 text-brand-300 hover:text-white rounded-lg text-xs font-semibold transition-colors border border-brand-500/30"
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  <span>Open Workspace</span>
                </button>

                <button
                  onClick={() => setProjectToDelete(project)}
                  title="Delete project"
                  className="p-2 rounded-lg text-slate-400 hover:text-red-400 hover:bg-red-500/10 transition-colors border border-transparent hover:border-red-500/20"
                  aria-label={`Delete ${project.name}`}
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Create Project Modal */}
      <CreateProjectModal
        isOpen={isCreateModalOpen}
        onClose={() => setIsCreateModalOpen(false)}
        onProjectCreated={handleProjectCreated}
      />

      {/* Import Project Modal */}
      <ImportProjectModal
        isOpen={isImportModalOpen}
        onClose={() => setIsImportModalOpen(false)}
        onProjectImported={handleProjectCreated}
      />

      {/* Delete Project Modal */}
      <DeleteProjectModal
        isOpen={!!projectToDelete}
        project={projectToDelete}
        onClose={() => setProjectToDelete(null)}
        onDeleted={handleProjectDeleted}
      />
    </div>
  );
};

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
import { ds, TopCardHighlight } from '../styles/design-system';
import { AnimatedContent, CountUp, StarBorder, TiltedCard } from '../components/reactbits';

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
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-border/70">
        <div>
          <p className={ds.typography.categoryPreHeader}>Workspace Catalog</p>
          <h1 className="text-2xl sm:text-3xl font-bold text-foreground tracking-tight flex items-center gap-2.5 mt-1">
            <div className="p-2 rounded-xl bg-primary/10 text-primary border border-primary/20 shrink-0">
              <Layers className="w-6 h-6" />
            </div>
            <span>Test Projects</span>
          </h1>
          <p className="mt-1 text-xs sm:text-sm text-muted-foreground max-w-xl">
            Manage your local test automation projects, workspace directories, and configurations.
          </p>
        </div>

        <div className="flex items-center gap-2.5 self-start sm:self-auto">
          <button
            onClick={() => setIsImportModalOpen(true)}
            className={ds.button.secondary}
          >
            <Download className="w-4 h-4 text-cyan" />
            <span>Import Project</span>
          </button>
          <button
            onClick={() => setIsCreateModalOpen(true)}
            className={ds.button.primary}
          >
            <Plus className="w-4 h-4" />
            <span>New Project</span>
          </button>
        </div>
      </div>

      {/* Error state */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive text-sm flex items-start justify-between gap-4">
          <div className="flex items-start gap-3">
            <AlertCircle className="w-5 h-5 flex-shrink-0 text-destructive mt-0.5" />
            <div>
              <p className="font-semibold text-foreground">Connection Error</p>
              <p className="mt-0.5 text-xs text-destructive/90">{errorMessage}</p>
            </div>
          </div>
          <button
            onClick={fetchProjects}
            className="flex items-center gap-1.5 px-3 py-1.5 bg-destructive/20 hover:bg-destructive/30 text-destructive rounded-lg text-xs font-medium transition-colors"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span>Retry</span>
          </button>
        </div>
      )}

      {/* Search & Stats toolbar */}
      <div className="flex flex-col sm:flex-row items-center justify-between gap-4">
        <div className="relative w-full sm:w-80">
          <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search projects..."
            className={ds.input.search}
          />
        </div>

        <div className="text-xs text-muted-foreground self-end sm:self-auto flex items-center gap-2">
          <span className="font-mono text-muted-foreground">Total Projects:</span>
          <span className={ds.badge.tech}>
            <CountUp to={projects.length} />
          </span>
        </div>
      </div>

      {/* Loading state */}
      {isLoading && (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
          {[1, 2, 3].map((i) => (
            <div key={i} className="p-6 rounded-2xl border border-border/70 bg-card/40 backdrop-blur-sm animate-pulse space-y-4">
              <div className="h-5 bg-surface-raised rounded w-2/3" />
              <div className="h-4 bg-surface-raised/70 rounded w-full" />
              <div className="h-3 bg-surface-raised/50 rounded w-1/2" />
            </div>
          ))}
        </div>
      )}

      {/* Empty state */}
      {!isLoading && !errorMessage && filteredProjects.length === 0 && (
        <StarBorder rounded="rounded-2xl" color="#22d3ee">
          <div className="p-12 text-center rounded-2xl border border-border/80 bg-card/70 backdrop-blur-md shadow-sm relative overflow-hidden">
            <TopCardHighlight />
            <div className="w-14 h-14 mx-auto mb-4 rounded-2xl bg-surface border border-border flex items-center justify-center text-muted-foreground">
              <FolderOpen className="w-7 h-7 text-primary" />
            </div>
            <h3 className="text-lg font-semibold text-foreground">
              {searchQuery ? 'No matching projects found' : 'No projects registered yet'}
            </h3>
            <p className="mt-1 text-sm text-muted-foreground max-w-sm mx-auto">
              {searchQuery
                ? `No projects matched "${searchQuery}". Try a different keyword.`
                : 'Create your first OpenAutomate test project to initialize the project directory and test suite.'}
            </p>
            {!searchQuery && (
              <button
                onClick={() => setIsCreateModalOpen(true)}
                className={`mt-6 ${ds.button.primary}`}
              >
                <Plus className="w-4 h-4" />
                <span>Create Project</span>
              </button>
            )}
          </div>
        </StarBorder>
      )}

      {/* Project Cards Grid */}
      {!isLoading && filteredProjects.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
          {filteredProjects.map((project, idx) => (
            <AnimatedContent key={project.id} delay={Math.min(idx * 0.04, 0.24)} distance={10} className="h-full">
              <TiltedCard
                containerHeight="286px"
                containerWidth="100%"
                imageHeight="286px"
                imageWidth="100%"
                rotateAmplitude={10}
                scaleOnHover={1.03}
                glare={0.42}
                glareColor="#22d3ee"
                shadow={0.5}
                radius={16}
                flipOnClick={false}
                showTooltip={false}
                intro={false}
              >
                <div className="group relative h-full w-full flex flex-col justify-between p-6 rounded-2xl border border-border/80 bg-card/80 backdrop-blur-md">
              {/* Card glowing highlight on hover */}
              <div aria-hidden="true" className="pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/50 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-300" />

              <div>
                <div className="flex items-start justify-between gap-3 mb-2.5">
                  <div
                    className="flex items-center gap-2.5 min-w-0 flex-1 relative"
                    onMouseEnter={() => setHoveredProjectId(project.id)}
                    onMouseLeave={() => setHoveredProjectId(null)}
                  >
                    <div className="p-2 rounded-xl bg-primary/10 text-primary border border-primary/25 shrink-0">
                      <FolderOpen className="w-4 h-4" />
                    </div>
                    <h3 className="font-semibold text-foreground text-base group-hover:text-primary transition-colors truncate cursor-pointer" title={project.name}>
                      {project.name}
                    </h3>

                    {/* Instant full-name tooltip on hover */}
                    {hoveredProjectId === project.id && (
                      <div
                        role="tooltip"
                        className="absolute left-0 bottom-full mb-2 flex flex-col items-start z-50 pointer-events-none drop-shadow-2xl animate-in fade-in zoom-in-95 duration-100"
                      >
                        <div className="px-3 py-1.5 text-xs font-mono font-medium text-foreground bg-card/95 border border-border rounded-lg shadow-2xl whitespace-nowrap max-w-xs sm:max-w-md break-all backdrop-blur-md">
                          {project.name}
                        </div>
                        <div className="w-2.5 h-2.5 -mt-1.5 ml-5 bg-card border-r border-b border-border transform rotate-45" />
                      </div>
                    )}
                  </div>

                  <span className={ds.badge.primary}>
                    {project.projectType}
                  </span>
                </div>

                <p className="text-xs text-muted-foreground line-clamp-2 min-h-[32px] mb-3 leading-relaxed">
                  {project.description || 'No description provided.'}
                </p>

                <div className="flex items-center gap-1.5 mb-3 px-2.5 py-1 rounded-lg bg-background/80 border border-border/60 text-[11px] font-mono text-muted-foreground" title={`Project ID: ${project.id}`}>
                  <span className="text-[10px] uppercase font-bold tracking-wider text-muted-foreground/60 font-sans shrink-0">ID:</span>
                  <span className="truncate select-all text-foreground/80">{project.id}</span>
                </div>

                <div className="space-y-1.5 text-xs text-muted-foreground pt-3 border-t border-border/60">
                  <div className="flex items-center gap-2 truncate" title={project.path}>
                    <HardDrive className="w-3.5 h-3.5 text-muted-foreground/60 flex-shrink-0" />
                    <span className="truncate font-mono text-[11px]">{project.path}</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <Calendar className="w-3.5 h-3.5 text-muted-foreground/60 flex-shrink-0" />
                    <span className="font-mono text-[11px]">Created {formatDate(project.createdAt)}</span>
                  </div>
                </div>
              </div>

              {/* Action Buttons */}
              <div className="flex items-center gap-2 pt-4 mt-4 border-t border-border/60">
                <button
                  onClick={() => navigate(`/workspace/${project.id}`)}
                  className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-primary/10 hover:bg-primary text-primary hover:text-primary-foreground rounded-lg text-xs font-semibold transition-all border border-primary/25 shadow-sm active:scale-[0.99] cursor-pointer"
                >
                  <ExternalLink className="w-3.5 h-3.5" />
                  <span>Open Workspace</span>
                </button>

                <button
                  onClick={() => setProjectToDelete(project)}
                  title="Delete project"
                  className={ds.button.icon}
                  aria-label={`Delete ${project.name}`}
                >
                  <Trash2 className="w-4 h-4 text-muted-foreground hover:text-destructive" />
                </button>
              </div>
                </div>
              </TiltedCard>
            </AnimatedContent>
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

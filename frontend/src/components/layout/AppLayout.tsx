import React, { useState, useEffect, useRef } from 'react';
import { Outlet, Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import {
  FolderOpen,
  Plus,
  Terminal,
  Activity,
  Layers,
  PanelLeftClose,
  PanelLeftOpen,
  ChevronsUpDown,
  LayoutDashboard,
  Target,
  Compass,
  Radio,
  ListChecks,
  FolderKanban,
  History,
  GitBranch,
  Folder,
  Check,
  Search,
  LogOut,
  Users,
  Shield,
} from 'lucide-react';
import { api } from '../../api/client';
import { ProjectDetails, ProjectSummary } from '../../types';
import { CreateProjectModal } from '../projects/CreateProjectModal';
import { useAuth } from '../../context/AuthContext';

export const InAppLayoutContext = React.createContext<boolean>(false);

interface NavItem {
  id: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
}

const PROJECT_NAV_ITEMS: NavItem[] = [
  { id: 'overview', label: 'Project Overview', icon: LayoutDashboard },
  { id: 'objects', label: 'Object Repository', icon: Target },
  { id: 'spy', label: 'Web Spy', icon: Compass },
  { id: 'recorder', label: 'Web Recorder', icon: Radio },
  { id: 'tests', label: 'Test Cases', icon: ListChecks },
  { id: 'suites', label: 'Test Suites', icon: FolderKanban },
  { id: 'executions', label: 'Executions', icon: History },
  { id: 'git', label: 'Git Collaboration', icon: GitBranch },
  { id: 'structure', label: 'Project Files', icon: Folder },
  { id: 'members', label: 'Team Members', icon: Users },
];

export const AppLayout: React.FC = () => {
  const { user, logout } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const [isBackendOnline, setIsBackendOnline] = useState<boolean | null>(null);
  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [isCollapsed, setIsCollapsed] = useState<boolean>(() => {
    return localStorage.getItem('openautomate_sidebar_collapsed') === 'true';
  });

  // Active workspace state
  const workspaceMatch = location.pathname.match(/^\/workspace\/([^/?#]+)/);
  const activeProjectId = workspaceMatch ? workspaceMatch[1] : null;

  const [activeProject, setActiveProject] = useState<ProjectDetails | null>(null);
  const [allProjects, setAllProjects] = useState<ProjectSummary[]>([]);
  const [isProjectSwitcherOpen, setIsProjectSwitcherOpen] = useState(false);
  const [projectFilterQuery, setProjectFilterQuery] = useState('');
  const switcherRef = useRef<HTMLDivElement>(null);

  const currentTab = searchParams.get('tab') || 'objects';

  // Toggle sidebar collapse
  const handleToggleCollapse = () => {
    setIsCollapsed((prev) => {
      const next = !prev;
      localStorage.setItem('openautomate_sidebar_collapsed', String(next));
      return next;
    });
  };

  // Close project switcher when clicking outside
  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (switcherRef.current && !switcherRef.current.contains(event.target as Node)) {
        setIsProjectSwitcherOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  // Fetch projects and current project details when workspace changes
  useEffect(() => {
    if (!activeProjectId) {
      setActiveProject(null);
      return;
    }

    api.getProject(activeProjectId)
      .then((data: ProjectDetails) => setActiveProject(data))
      .catch(() => setActiveProject(null));

    api.listProjects()
      .then((data: ProjectSummary[]) => setAllProjects(data))
      .catch(() => setAllProjects([]));
  }, [activeProjectId]);

  // Health probe to backend default location endpoint
  useEffect(() => {
    api.getDefaultWorkspace()
      .then(() => setIsBackendOnline(true))
      .catch(() => setIsBackendOnline(false));

    const interval = setInterval(() => {
      api.getDefaultWorkspace()
        .then(() => setIsBackendOnline(true))
        .catch(() => setIsBackendOnline(false));
    }, 15000);

    return () => clearInterval(interval);
  }, []);

  const handleSelectNavSection = (sectionId: string) => {
    if (!activeProjectId) return;
    navigate(`/workspace/${activeProjectId}?tab=${sectionId}`);
  };

  const filteredProjects = allProjects.filter((p) =>
    p.name.toLowerCase().includes(projectFilterQuery.toLowerCase())
  );

  return (
    <InAppLayoutContext.Provider value={true}>
      <div className="flex h-screen w-screen overflow-hidden bg-slate-950 text-slate-100 font-sans">
        {/* Persistent Left Sidebar */}
        <aside
          className={`flex-shrink-0 flex flex-col justify-between border-r border-slate-800 bg-slate-900/95 backdrop-blur-md transition-all duration-200 z-30 ${
            isCollapsed ? 'w-16' : 'w-64'
          }`}
        >
          <div className="flex flex-col flex-1 min-h-0">
            {/* Brand Header */}
            <div className="h-16 flex items-center justify-between px-3.5 border-b border-slate-800 flex-shrink-0">
              <Link to="/" className="flex items-center gap-3 overflow-hidden">
                <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-brand-400 to-brand-600 flex items-center justify-center text-slate-950 font-black shadow-lg shadow-brand-500/20 flex-shrink-0">
                  <Terminal className="w-5 h-5" />
                </div>
                {!isCollapsed && (
                  <div className="min-w-0">
                    <span className="font-bold text-base text-white tracking-tight truncate block">
                      OpenAutomate
                    </span>
                    <span className="block text-[10px] uppercase font-semibold tracking-wider text-brand-400">
                      Test Platform
                    </span>
                  </div>
                )}
              </Link>

              <button
                type="button"
                onClick={handleToggleCollapse}
                className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors focus:outline-none focus:ring-1 focus:ring-brand-500"
                title={isCollapsed ? 'Expand sidebar' : 'Collapse sidebar (compact mode)'}
                aria-label={isCollapsed ? 'Expand sidebar' : 'Collapse sidebar'}
              >
                {isCollapsed ? <PanelLeftOpen className="w-4 h-4" /> : <PanelLeftClose className="w-4 h-4" />}
              </button>
            </div>

            {/* Quick Action Button: New Project */}
            <div className="p-3 flex-shrink-0">
              <button
                type="button"
                onClick={() => setIsCreateModalOpen(true)}
                className={`w-full flex items-center justify-center gap-2 rounded-xl bg-brand-600 hover:bg-brand-500 text-white font-medium transition-colors shadow-sm focus:outline-none focus:ring-2 focus:ring-brand-400 ${
                  isCollapsed ? 'p-2.5 text-xs' : 'px-3.5 py-2.5 text-xs'
                }`}
                title="New Project"
                aria-label="New Project"
              >
                <Plus className="w-4 h-4 shrink-0" />
                {!isCollapsed && <span>New Project</span>}
              </button>
            </div>

            {/* Scrollable Navigation Body */}
            <div className="flex-1 overflow-y-auto px-3 space-y-4 py-1">
              {/* Global Navigation */}
              <nav className="space-y-1">
                <Link
                  to="/"
                  className={`flex items-center gap-3 rounded-lg text-xs font-semibold transition-colors ${
                    isCollapsed ? 'justify-center p-2.5' : 'px-3 py-2.5'
                  } ${
                    location.pathname === '/' || location.pathname.startsWith('/projects')
                      ? 'bg-slate-800 text-brand-400 border border-slate-700/60'
                      : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/50'
                  }`}
                  title="Projects"
                  aria-label="Projects"
                >
                  <FolderOpen className="w-4 h-4 shrink-0" />
                  {!isCollapsed && <span>Projects</span>}
                </Link>
              </nav>

              {/* Active Workspace & Project Section */}
              {activeProjectId && (
                <div className="space-y-1 pt-2 border-t border-slate-800/80">
                  {/* Active Workspace Label / Header */}
                  {!isCollapsed ? (
                    <div className="px-2 pb-1.5 flex items-center justify-between text-[11px] font-bold text-slate-400 uppercase tracking-wider">
                      <span className="flex items-center gap-1.5">
                        <Layers className="w-3.5 h-3.5 text-brand-400" />
                        <span>Active Workspace</span>
                      </span>
                    </div>
                  ) : (
                    <div className="flex justify-center pb-1">
                      <span className="w-2 h-2 rounded-full bg-brand-400" title="Active Workspace" />
                    </div>
                  )}

                  {/* Project Switcher Card */}
                  <div className="relative" ref={switcherRef}>
                    {!isCollapsed ? (
                      <button
                        type="button"
                        onClick={() => setIsProjectSwitcherOpen((prev) => !prev)}
                        className="w-full flex items-center justify-between p-2.5 rounded-xl bg-slate-950/80 hover:bg-slate-950 border border-slate-800 hover:border-slate-700 text-left transition-colors group focus:outline-none focus:ring-1 focus:ring-brand-500"
                        title="Click to switch projects"
                      >
                        <div className="flex items-center gap-2.5 min-w-0">
                          <div className="p-1.5 rounded-lg bg-brand-500/10 text-brand-400 border border-brand-500/20 shrink-0">
                            <Folder className="w-3.5 h-3.5" />
                          </div>
                          <div className="min-w-0">
                            <div className="font-bold text-xs text-white truncate leading-tight">
                              {activeProject ? activeProject.name : 'Loading...'}
                            </div>
                            <div className="text-[10px] text-brand-300/80 font-mono flex items-center gap-1">
                              <span>{activeProject?.projectType || 'WEB'}</span>
                            </div>
                          </div>
                        </div>
                        <ChevronsUpDown className="w-3.5 h-3.5 text-slate-500 group-hover:text-slate-300 shrink-0" />
                      </button>
                    ) : (
                      <button
                        type="button"
                        onClick={() => setIsProjectSwitcherOpen((prev) => !prev)}
                        className="w-full flex justify-center p-2 rounded-lg bg-slate-950/80 hover:bg-slate-800 text-brand-400 border border-slate-800 transition-colors"
                        title={activeProject ? `Project: ${activeProject.name}` : 'Active Project'}
                      >
                        <Folder className="w-4 h-4" />
                      </button>
                    )}

                    {/* Project Switcher Dropdown */}
                    {isProjectSwitcherOpen && (
                      <div className="absolute left-0 top-full mt-1.5 w-60 z-50 bg-slate-900 border border-slate-700 rounded-xl shadow-2xl p-2 space-y-1.5 animate-fadeIn">
                        <div className="relative">
                          <Search className="w-3.5 h-3.5 text-slate-400 absolute left-2.5 top-2.5" />
                          <input
                            type="text"
                            value={projectFilterQuery}
                            onChange={(e) => setProjectFilterQuery(e.target.value)}
                            placeholder="Switch project..."
                            className="w-full pl-8 pr-2.5 py-1.5 bg-slate-950 border border-slate-700 rounded-lg text-xs text-white placeholder-slate-500 focus:outline-none focus:border-brand-500"
                            autoFocus
                          />
                        </div>

                        <div className="max-h-48 overflow-y-auto space-y-0.5 divide-y divide-slate-800/40">
                          {filteredProjects.map((p) => {
                            const isCurrent = p.id === activeProjectId;
                            return (
                              <button
                                key={p.id}
                                type="button"
                                onClick={() => {
                                  setIsProjectSwitcherOpen(false);
                                  navigate(`/workspace/${p.id}?tab=${currentTab}`);
                                }}
                                className={`w-full flex items-center justify-between px-2.5 py-2 rounded-lg text-xs text-left transition-colors ${
                                  isCurrent
                                    ? 'bg-brand-500/10 text-brand-400 font-bold'
                                    : 'text-slate-300 hover:bg-slate-800/60'
                                }`}
                              >
                                <span className="truncate">{p.name}</span>
                                {isCurrent && <Check className="w-3.5 h-3.5 text-brand-400 shrink-0" />}
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    )}
                  </div>

                  {/* Indented Project Navigation Items */}
                  <div className={`space-y-1 pt-1.5 ${!isCollapsed ? 'pl-1' : ''}`}>
                    {PROJECT_NAV_ITEMS.map((item) => {
                      const Icon = item.icon;
                      const isActive = currentTab === item.id;

                      return (
                        <button
                          key={item.id}
                          type="button"
                          onClick={() => handleSelectNavSection(item.id)}
                          className={`w-full flex items-center gap-2.5 rounded-lg text-xs font-medium transition-colors text-left focus:outline-none focus:ring-1 focus:ring-brand-500 ${
                            isCollapsed ? 'justify-center p-2.5' : 'px-3 py-2'
                          } ${
                            isActive
                              ? 'bg-brand-500/15 text-brand-300 font-semibold border-l-2 border-brand-400 shadow-sm'
                              : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/50'
                          }`}
                          title={item.label}
                          aria-label={item.label}
                        >
                          <Icon className={`w-4 h-4 shrink-0 ${isActive ? 'text-brand-400' : 'text-slate-400'}`} />
                          {!isCollapsed && <span className="truncate">{item.label}</span>}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          </div>

          {/* Backend Status footer */}
          <div className="p-3 border-t border-slate-800 text-xs flex-shrink-0">
            {!isCollapsed ? (
              <div className="flex items-center justify-between p-2 rounded-lg bg-slate-950 border border-slate-800/80">
                <div className="flex items-center gap-2">
                  <Activity className="w-3.5 h-3.5 text-slate-400" />
                  <span className="text-slate-400 text-[11px]">Backend API</span>
                </div>
                <div className="flex items-center gap-1.5">
                  <span
                    className={`w-2 h-2 rounded-full ${
                      isBackendOnline === true
                        ? 'bg-emerald-400 shadow-sm shadow-emerald-400/50 animate-pulse'
                        : isBackendOnline === false
                        ? 'bg-red-400'
                        : 'bg-amber-400'
                    }`}
                  />
                  <span
                    className={`text-[11px] font-medium ${
                      isBackendOnline === true
                        ? 'text-emerald-400'
                        : isBackendOnline === false
                        ? 'text-red-400'
                        : 'text-amber-400'
                    }`}
                  >
                    {isBackendOnline === true
                      ? 'Online'
                      : isBackendOnline === false
                      ? 'Offline'
                      : 'Probing...'}
                  </span>
                </div>
              </div>
            ) : (
              <div
                className="flex justify-center p-1"
                title={`Backend API: ${isBackendOnline ? 'Online' : 'Offline'} (Port 8080)`}
              >
                <span
                  className={`w-2.5 h-2.5 rounded-full ${
                    isBackendOnline === true ? 'bg-emerald-400 animate-pulse' : 'bg-red-400'
                  }`}
                />
              </div>
            )}
            {!isCollapsed && (
              <p className="mt-1.5 text-[10px] text-slate-500 text-center">
                Spring Boot (Port 8080)
              </p>
            )}
          </div>
        </aside>

        {/* Main Content Area */}
        <main className="flex-1 flex flex-col min-w-0 overflow-hidden bg-slate-900">
          {/* Top Breadcrumb & Status Header */}
          <header className="h-14 flex-shrink-0 flex items-center justify-between px-6 border-b border-slate-800 bg-slate-900/60 backdrop-blur-sm">
            <div className="flex items-center gap-2 text-xs text-slate-400 truncate">
              <Link to="/" className="hover:text-slate-200 transition-colors">
                Projects
              </Link>
              {location.pathname.startsWith('/admin') && (
                <>
                  <span>/</span>
                  <span className="text-brand-400 font-medium">Platform Administration</span>
                  <span>/</span>
                  <span className="text-slate-200 font-semibold">
                    {location.pathname.includes('/admin/projects') ? 'Project Governance' : 'User Directory'}
                  </span>
                </>
              )}
              {activeProject && (
                <>
                  <span>/</span>
                  <span className="text-slate-300 font-semibold truncate">{activeProject.name}</span>
                  <span>/</span>
                  <span className="text-brand-400 font-medium capitalize">
                    {PROJECT_NAV_ITEMS.find((n) => n.id === currentTab)?.label || 'Object Repository'}
                  </span>
                </>
              )}
            </div>

            <div className="text-xs text-slate-400 flex items-center gap-3 shrink-0">
              {user?.roles?.includes('ROLE_ADMIN') && (
                <Link
                  to="/admin/users"
                  className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-semibold transition-colors border ${
                    location.pathname.startsWith('/admin')
                      ? 'bg-brand-500/20 text-brand-300 border-brand-500/30'
                      : 'bg-slate-800/80 text-slate-300 hover:text-white hover:bg-slate-800 border-slate-700'
                  }`}
                  title="Platform User Administration"
                >
                  <Shield className="w-3.5 h-3.5 text-brand-400" />
                  <span>Admin Console</span>
                </Link>
              )}

              <span className="px-2 py-0.5 rounded bg-slate-800 text-[11px] font-mono text-slate-300 border border-slate-700">
                Playwright Core 1.48.0
              </span>

              {user && (
                <div className="flex items-center gap-2 pl-2 border-l border-slate-800">
                  <div className="w-6 h-6 rounded-lg bg-brand-500/10 border border-brand-500/20 text-brand-400 flex items-center justify-center text-xs font-bold uppercase">
                    {user.email.charAt(0)}
                  </div>
                  <div className="hidden sm:block text-left">
                    <div className="text-xs font-semibold text-slate-200 leading-none truncate max-w-[150px]">
                      {user.fullName || user.email}
                    </div>
                    <div className="text-[10px] text-slate-400 leading-tight">
                      {user.roles?.includes('ROLE_ADMIN') ? 'Admin' : 'User'}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={async () => {
                      await logout();
                      navigate('/login', { replace: true });
                    }}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
                    title="Sign Out"
                    aria-label="Sign Out"
                  >
                    <LogOut className="w-4 h-4" />
                  </button>
                </div>
              )}
            </div>
          </header>

          {/* Viewport Content */}
          <div className="flex-1 overflow-y-auto p-6 lg:p-8">
            <div className="w-full">
              <Outlet />
            </div>
          </div>
        </main>

        {/* Global Create Project Modal */}
        <CreateProjectModal
          isOpen={isCreateModalOpen}
          onClose={() => setIsCreateModalOpen(false)}
          onProjectCreated={(project) => {
            navigate(`/workspace/${project.id}?tab=overview`);
          }}
        />
      </div>
    </InAppLayoutContext.Provider>
  );
};

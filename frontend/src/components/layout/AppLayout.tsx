import React, { useState, useEffect, useRef } from 'react';
import { Outlet, Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import {
  FolderOpen,
  Plus,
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
  Key,
  ChevronDown,
  Database,
  BarChart3,
  HardDrive,
  Terminal,
  Puzzle,
  RefreshCw,
} from 'lucide-react';
import { api } from '../../api/client';
import { ProjectDetails, ProjectSummary } from '../../types';
import { CreateProjectModal } from '../projects/CreateProjectModal';
import { useAuth } from '../../context/AuthContext';
import { useExtensionBridge } from '../../hooks/useExtensionBridge';
import { ExtensionPairingModal } from '../extension/ExtensionPairingModal';
import appLogo from '../../assets/openautomate-logo.png';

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
  { id: 'data', label: 'Data Manager', icon: Database },
  { id: 'executions', label: 'Executions', icon: History },
  { id: 'analytics', label: 'Execution Analytics', icon: BarChart3 },
  { id: 'git', label: 'Git Collaboration', icon: GitBranch },
  { id: 'structure', label: 'Project Files', icon: Folder },
  { id: 'members', label: 'Team Members', icon: Users },
  { id: 'service-accounts', label: 'Service Accounts', icon: Key },
];

export const AppLayout: React.FC = () => {
  const { user, logout } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const [isBackendOnline, setIsBackendOnline] = useState<boolean | null>(null);
  const [lastHealthCheckTime, setLastHealthCheckTime] = useState<Date | null>(null);
  const [isCheckingHealth, setIsCheckingHealth] = useState(false);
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
  const userMenuRef = useRef<HTMLDivElement>(null);
  const [isUserMenuOpen, setIsUserMenuOpen] = useState(false);
  const [isExtensionModalOpen, setIsExtensionModalOpen] = useState(false);
  const currentTab = searchParams.get('tab') || 'objects';

  // Browser Extension Bridge (Phase E2 / E6)
  const {
    isExtensionDetected,
    pairingStatus,
    connectionState,
    pairedOrigin,
    pairedProjectId,
    extensionVersion,
    isPairingLoading,
    errorMessage: extensionError,
    requestPairing,
    unpair,
    cancelPairing,
    ping: pingExtension,
  } = useExtensionBridge(activeProjectId, activeProject?.name);

  const [isAdminExpanded, setIsAdminExpanded] = useState<boolean>(() =>
    location.pathname.startsWith('/admin')
  );

  useEffect(() => {
    if (location.pathname.startsWith('/admin')) {
      setIsAdminExpanded(true);
    }
  }, [location.pathname]);

  // Close menus when route changes
  useEffect(() => {
    setIsUserMenuOpen(false);
    setIsProjectSwitcherOpen(false);
  }, [location.pathname]);

  // Toggle sidebar collapse
  const handleToggleCollapse = () => {
    setIsCollapsed((prev) => {
      const next = !prev;
      localStorage.setItem('openautomate_sidebar_collapsed', String(next));
      return next;
    });
  };

  // Close dropdowns when clicking outside or pressing Escape
  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (switcherRef.current && !switcherRef.current.contains(event.target as Node)) {
        setIsProjectSwitcherOpen(false);
      }
      if (userMenuRef.current && !userMenuRef.current.contains(event.target as Node)) {
        setIsUserMenuOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setIsProjectSwitcherOpen(false);
        setIsUserMenuOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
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

  // Manual health probe to backend default location endpoint
  const checkBackendHealth = async () => {
    setIsCheckingHealth(true);
    try {
      await api.getDefaultWorkspace();
      setIsBackendOnline(true);
    } catch {
      setIsBackendOnline(false);
    } finally {
      setLastHealthCheckTime(new Date());
      setIsCheckingHealth(false);
    }
  };

  const handleSelectNavSection = (sectionId: string) => {
    if (!activeProjectId) return;
    navigate(`/workspace/${activeProjectId}?tab=${sectionId}`);
  };

  const isTraceViewerActive = Boolean(currentTab === 'traces' && location.pathname.includes('/workspace/'));

  const handleOpenTraceViewer = async () => {
    if (activeProjectId) {
      navigate(`/workspace/${activeProjectId}?tab=traces`);
      return;
    }
    if (allProjects.length > 0) {
      navigate(`/workspace/${allProjects[0].id}?tab=traces`);
      return;
    }
    try {
      const projects = await api.listProjects();
      if (projects.length > 0) {
        navigate(`/workspace/${projects[0].id}?tab=traces`);
      } else {
        setIsCreateModalOpen(true);
      }
    } catch {
      // fallback
    }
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
                <img
                  src={appLogo}
                  alt="OpenAutomate"
                  className="w-9 h-9 object-contain rounded-xl flex-shrink-0"
                />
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

            {/* Quick Actions Container: Admin Console & New Project */}
            <div className="p-3 flex-shrink-0">
              {user?.roles?.includes('ROLE_ADMIN') && (
                <div className="pb-2.5 mb-2.5 border-b border-slate-800/80">
                  <button
                    type="button"
                    onClick={() => {
                      if (isCollapsed) {
                        setIsCollapsed(false);
                        setIsAdminExpanded(true);
                      } else {
                        setIsAdminExpanded((prev) => !prev);
                      }
                    }}
                    className={`w-full flex items-center justify-between rounded-xl transition-all shadow-md group cursor-pointer ${
                      location.pathname.startsWith('/admin')
                        ? 'bg-gradient-to-r from-purple-700 via-purple-600 to-indigo-600 text-white border border-purple-400/80 shadow-purple-900/50 ring-2 ring-purple-400/30 font-semibold'
                        : 'bg-gradient-to-r from-purple-950/90 via-indigo-950/80 to-purple-900/90 hover:from-purple-900 hover:via-indigo-900 hover:to-purple-800 text-purple-100 hover:text-white border border-purple-500/50 hover:border-purple-400 shadow-purple-950/40 font-medium'
                    } ${
                      isCollapsed ? 'p-2.5 justify-center text-xs' : 'px-3.5 py-2.5 text-xs'
                    }`}
                    title="Admin Console"
                    aria-label="Admin Console"
                    aria-expanded={isAdminExpanded}
                  >
                    <div className="flex items-center gap-2">
                      <Shield
                        className={`w-4 h-4 shrink-0 transition-transform group-hover:scale-110 ${
                          location.pathname.startsWith('/admin') ? 'text-white' : 'text-purple-300'
                        }`}
                      />
                      {!isCollapsed && <span className="font-semibold tracking-wide">Admin Console</span>}
                    </div>
                    {!isCollapsed && (
                      <ChevronDown
                        className={`w-3.5 h-3.5 transition-transform duration-200 text-purple-300/80 group-hover:text-white ${
                          isAdminExpanded ? 'transform rotate-180' : ''
                        }`}
                      />
                    )}
                  </button>

                  {/* Sub-options under Admin Console */}
                  {isAdminExpanded && !isCollapsed && (
                    <div className="mt-1.5 space-y-1 pl-1">
                      <Link
                        to="/admin/users"
                        className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/users'
                            ? 'bg-purple-500/20 text-purple-200 border border-purple-500/40 font-semibold shadow-sm'
                            : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/60'
                        }`}
                        title="User Directory"
                      >
                        <Users
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/users' ? 'text-purple-400' : 'text-slate-400'
                          }`}
                        />
                        <span>User Directory</span>
                      </Link>

                      <Link
                        to="/admin/projects"
                        className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/projects'
                            ? 'bg-purple-500/20 text-purple-200 border border-purple-500/40 font-semibold shadow-sm'
                            : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/60'
                        }`}
                        title="Project Governance"
                      >
                        <FolderKanban
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/projects' ? 'text-purple-400' : 'text-slate-400'
                          }`}
                        />
                        <span>Project Governance</span>
                      </Link>

                      <Link
                        to="/admin/audit"
                        className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/audit'
                            ? 'bg-purple-500/20 text-purple-200 border border-purple-500/40 font-semibold shadow-sm'
                            : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/60'
                        }`}
                        title="Audit Log Explorer"
                      >
                        <History
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/audit' ? 'text-purple-400' : 'text-slate-400'
                          }`}
                        />
                        <span>Audit Log Explorer</span>
                      </Link>

                      <Link
                        to="/admin/logs"
                        className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/logs'
                            ? 'bg-purple-500/20 text-purple-200 border border-purple-500/40 font-semibold shadow-sm'
                            : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/60'
                        }`}
                        title="Application Log Explorer"
                      >
                        <Terminal
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/logs' ? 'text-purple-400' : 'text-slate-400'
                          }`}
                        />
                        <span>Application Log Explorer</span>
                      </Link>

                      <Link
                        to="/admin/maintenance"
                        className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/maintenance'
                            ? 'bg-purple-500/20 text-purple-200 border border-purple-500/40 font-semibold shadow-sm'
                            : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800/60'
                        }`}
                        title="Workspace Maintenance"
                      >
                        <HardDrive
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/maintenance' ? 'text-purple-400' : 'text-slate-400'
                          }`}
                        />
                        <span>Workspace Maintenance</span>
                      </Link>
                    </div>
                  )}
                </div>
              )}

              <button
                type="button"
                onClick={() => setIsCreateModalOpen(true)}
                className={`w-full flex items-center justify-center gap-2 rounded-xl bg-brand-600 hover:bg-brand-500 text-white font-medium transition-colors shadow-sm focus:outline-none focus:ring-2 focus:ring-brand-400 cursor-pointer ${
                  isCollapsed ? 'p-2.5 text-xs' : 'px-3.5 py-2.5 text-xs'
                }`}
                title="New Project"
                aria-label="New Project"
              >
                <Plus className="w-4 h-4 shrink-0" />
                {!isCollapsed && <span>New Project</span>}
              </button>

              {/* Trace Viewer Action Button (Global / Workspace) */}
              <button
                type="button"
                onClick={handleOpenTraceViewer}
                className={`group w-full flex items-center gap-2.5 rounded-xl transition-all duration-200 cursor-pointer mt-2.5 focus:outline-none focus:ring-2 focus:ring-indigo-400/60 ${
                  isCollapsed ? 'justify-center p-2.5 text-xs' : 'px-3 py-2 text-xs'
                } ${
                  isTraceViewerActive
                    ? 'bg-gradient-to-r from-indigo-600 to-indigo-700 text-white font-bold border border-indigo-400/80 shadow-md shadow-indigo-600/35 ring-1 ring-indigo-400/40'
                    : 'bg-gradient-to-r from-indigo-950/70 via-indigo-900/40 to-slate-900/90 hover:from-indigo-900/80 hover:via-indigo-850/60 hover:to-slate-850 text-indigo-200 hover:text-white border border-indigo-500/40 hover:border-indigo-400/80 shadow-sm shadow-indigo-950/60 hover:shadow-md hover:shadow-indigo-500/20'
                }`}
                title="Playwright Trace Viewer"
                aria-label="Playwright Trace Viewer"
              >
                <div
                  className={`p-1 rounded-lg transition-colors shrink-0 ${
                    isTraceViewerActive
                      ? 'bg-white/20 text-white'
                      : 'bg-indigo-500/15 text-indigo-400 group-hover:bg-indigo-500/25 group-hover:text-indigo-300'
                  }`}
                >
                  <Activity className="w-3.5 h-3.5" />
                </div>

                {!isCollapsed && (
                  <>
                    <span className="font-semibold tracking-tight">Trace Viewer</span>
                    <span
                      className={`ml-auto text-[9px] font-bold tracking-wider uppercase px-1.5 py-0.5 rounded border transition-colors ${
                        isTraceViewerActive
                          ? 'bg-indigo-950/60 text-indigo-200 border-indigo-400/40'
                          : 'bg-indigo-500/10 text-indigo-300/90 border-indigo-500/25 group-hover:bg-indigo-500/20 group-hover:border-indigo-500/40 group-hover:text-indigo-200'
                      }`}
                    >
                      Playwright
                    </span>
                  </>
                )}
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
              <div className="space-y-2 p-2.5 rounded-lg bg-slate-950 border border-slate-800/80">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <Activity className="w-3.5 h-3.5 text-slate-400" />
                    <span className="text-slate-300 text-[11px] font-medium">Backend API</span>
                  </div>
                  <div className="flex items-center gap-1.5">
                    <span
                      className={`w-2 h-2 rounded-full ${
                        isBackendOnline === true
                          ? 'bg-emerald-400 shadow-sm shadow-emerald-400/50'
                          : isBackendOnline === false
                          ? 'bg-red-400'
                          : 'bg-slate-500'
                      }`}
                    />
                    <span
                      className={`text-[11px] font-medium ${
                        isBackendOnline === true
                          ? 'text-emerald-400'
                          : isBackendOnline === false
                          ? 'text-red-400'
                          : 'text-slate-400'
                      }`}
                    >
                      {isBackendOnline === true
                        ? 'Online'
                        : isBackendOnline === false
                        ? 'Offline'
                        : 'Unchecked'}
                    </span>
                  </div>
                </div>

                <div className="text-[10px] text-slate-500 flex flex-col gap-1 border-t border-slate-800/60 pt-1.5">
                  <div className="flex items-center justify-between">
                    <span>Status:</span>
                    <span className={`font-mono ${isBackendOnline === true ? 'text-emerald-400' : isBackendOnline === false ? 'text-red-400' : 'text-slate-400'}`}>
                      {isBackendOnline === true ? 'Healthy (200 OK)' : isBackendOnline === false ? 'Unreachable' : 'Not Checked'}
                    </span>
                  </div>
                  <div className="flex items-center justify-between">
                    <span>Last Checked:</span>
                    <span className="font-mono text-slate-300">
                      {lastHealthCheckTime ? lastHealthCheckTime.toLocaleTimeString() : 'Never'}
                    </span>
                  </div>
                </div>

                <button
                  type="button"
                  onClick={checkBackendHealth}
                  disabled={isCheckingHealth}
                  className="w-full flex items-center justify-center gap-1.5 py-1.5 px-2 rounded bg-slate-900 hover:bg-slate-800 border border-slate-700/70 text-[11px] font-medium text-slate-200 hover:text-white transition-colors disabled:opacity-50"
                >
                  <RefreshCw className={`w-3 h-3 ${isCheckingHealth ? 'animate-spin text-sky-400' : 'text-slate-400'}`} />
                  <span>{isCheckingHealth ? 'Checking...' : 'Check Backend Health'}</span>
                </button>
              </div>
            ) : (
              <div className="flex justify-center p-1">
                <button
                  type="button"
                  onClick={checkBackendHealth}
                  disabled={isCheckingHealth}
                  className="p-1.5 rounded hover:bg-slate-800 text-slate-400 hover:text-white transition-colors flex flex-col items-center gap-1"
                  title={`Backend API: ${isBackendOnline === true ? 'Online' : isBackendOnline === false ? 'Offline' : 'Unchecked'}${lastHealthCheckTime ? ` (Checked: ${lastHealthCheckTime.toLocaleTimeString()})` : ''}. Click to check health.`}
                >
                  <span
                    className={`block w-2.5 h-2.5 rounded-full ${
                      isBackendOnline === true
                        ? 'bg-emerald-400'
                        : isBackendOnline === false
                        ? 'bg-red-400'
                        : 'bg-slate-500'
                    }`}
                  />
                  <RefreshCw className={`w-2.5 h-2.5 ${isCheckingHealth ? 'animate-spin text-sky-400' : 'text-slate-500'}`} />
                </button>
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
          <header className="relative z-40 h-14 flex-shrink-0 flex items-center justify-between px-6 border-b border-slate-800 bg-slate-900/60 backdrop-blur-sm">
            <div className="flex items-center gap-2 text-xs text-slate-400 truncate">
              {location.pathname.startsWith('/admin') ? (
                <>
                  <Link
                    to="/admin/projects"
                    className="text-slate-400 hover:text-slate-200 transition-colors font-medium"
                  >
                    Admin Console
                  </Link>
                  <span className="text-slate-600">/</span>
                    <span className="text-slate-200 font-semibold">
                      {location.pathname.includes('/admin/projects')
                        ? 'Project Governance'
                        : location.pathname.includes('/admin/audit')
                        ? 'Audit Log Explorer'
                        : location.pathname.includes('/admin/logs')
                        ? 'Application Log Explorer'
                        : location.pathname.includes('/admin/maintenance')
                        ? 'Workspace Maintenance'
                        : 'User Directory'}
                    </span>
                </>
              ) : (
                <>
                  <Link to="/" className="hover:text-slate-200 transition-colors">
                    Projects
                  </Link>
                  {activeProject && (
                    <>
                      <span className="text-slate-600">/</span>
                      <span className="text-slate-300 font-semibold truncate">{activeProject.name}</span>
                      <span className="text-slate-600">/</span>
                      <span className="text-brand-400 font-medium capitalize">
                        {currentTab === 'traces'
                          ? 'Trace Viewer'
                          : PROJECT_NAV_ITEMS.find((n) => n.id === currentTab)?.label || 'Object Repository'}
                      </span>
                    </>
                  )}
                </>
              )}
            </div>

            <div className="text-xs text-slate-400 flex items-center gap-3 shrink-0">
              {/* Browser Extension Pairing Status Pill (Stage E6) */}
              <button
                type="button"
                onClick={() => setIsExtensionModalOpen(true)}
                className={`group flex items-center gap-1.5 px-2.5 py-1.5 rounded-xl border transition-all text-xs select-none cursor-pointer focus:outline-none focus:ring-2 focus:ring-teal-500/40 ${
                  connectionState === 'PAIRED' || pairingStatus === 'PAIRED'
                    ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-300 hover:bg-emerald-500/20'
                    : connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING'
                    ? 'bg-amber-500/10 border-amber-500/30 text-amber-300 hover:bg-amber-500/20'
                    : connectionState === 'CONNECTION_LOST'
                    ? 'bg-rose-500/10 border-rose-500/30 text-rose-300 hover:bg-rose-500/20'
                    : isExtensionDetected || connectionState === 'DETECTED_UNPAIRED'
                    ? 'bg-teal-500/10 border-teal-500/30 text-teal-300 hover:bg-teal-500/20'
                    : 'bg-slate-900/80 hover:bg-slate-800/80 border-slate-800 hover:border-slate-700/80 text-slate-400'
                }`}
                title={
                  connectionState === 'PAIRED' || pairingStatus === 'PAIRED'
                    ? `Extension Paired to ${pairedProjectId || 'Workspace'}`
                    : connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING'
                    ? 'Extension Pairing Pending (Check Extension Popup)'
                    : connectionState === 'CONNECTION_LOST'
                    ? 'Extension Connection Lost (Click to Recheck)'
                    : isExtensionDetected || connectionState === 'DETECTED_UNPAIRED'
                    ? 'Extension Detected (Click to Pair)'
                    : 'Extension Not Detected (Click for Setup)'
                }
                aria-label="Browser Extension Pairing"
              >
                <Puzzle className="w-3.5 h-3.5 text-slate-400 group-hover:text-slate-200 transition-colors" />
                <span className="hidden sm:inline font-medium">
                  {connectionState === 'PAIRED' || pairingStatus === 'PAIRED'
                    ? 'Extension Paired'
                    : connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING'
                    ? 'Pairing...'
                    : connectionState === 'CONNECTION_LOST'
                    ? 'Disconnected'
                    : isExtensionDetected || connectionState === 'DETECTED_UNPAIRED'
                    ? 'Extension Ready'
                    : 'Extension'}
                </span>
                <span
                  className={`w-2 h-2 rounded-full ${
                    connectionState === 'PAIRED' || pairingStatus === 'PAIRED'
                      ? 'bg-emerald-400 shadow-sm shadow-emerald-400/50'
                      : connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING'
                      ? 'bg-amber-400 animate-pulse'
                      : connectionState === 'CONNECTION_LOST'
                      ? 'bg-rose-400 animate-pulse'
                      : isExtensionDetected || connectionState === 'DETECTED_UNPAIRED'
                      ? 'bg-teal-400'
                      : 'bg-slate-600'
                  }`}
                />
              </button>

              {user && (
                <div className="relative z-50" ref={userMenuRef}>
                  <button
                    type="button"
                    onClick={() => setIsUserMenuOpen((prev) => !prev)}
                    className={`group flex items-center gap-2.5 px-2.5 py-1.5 rounded-xl transition-all cursor-pointer select-none border focus:outline-none focus:ring-2 focus:ring-brand-500/40 ${
                      isUserMenuOpen
                        ? 'bg-slate-800 border-slate-700 shadow-md ring-1 ring-white/10'
                        : 'bg-slate-900/80 hover:bg-slate-800/80 border-slate-800 hover:border-slate-700/80 shadow-sm'
                    }`}
                    aria-expanded={isUserMenuOpen}
                    aria-haspopup="true"
                    aria-label="User profile menu"
                    title={user.fullName || user.email}
                  >
                    {/* User Avatar with status dot */}
                    <div className="relative shrink-0">
                      <div className="w-7 h-7 rounded-lg bg-gradient-to-br from-brand-500 to-teal-600 text-white font-bold text-xs flex items-center justify-center shadow-inner uppercase ring-1 ring-white/15">
                        {(user.fullName || user.email).charAt(0)}
                      </div>
                      <span
                        className="absolute -bottom-0.5 -right-0.5 w-2 h-2 rounded-full bg-emerald-400 ring-2 ring-slate-900"
                        title="Session Active"
                      />
                    </div>

                    {/* Name and Role */}
                    <div className="hidden sm:flex flex-col text-left">
                      <span className="text-xs font-semibold text-slate-200 group-hover:text-white transition-colors leading-tight truncate max-w-[140px]">
                        {user.fullName || user.email}
                      </span>
                      <div className="flex items-center gap-1 mt-0.5">
                        <span
                          className={`inline-flex items-center px-1.5 py-0.2 rounded text-[9px] font-mono font-medium border ${
                            user.roles?.includes('ROLE_ADMIN')
                              ? 'bg-purple-500/15 text-purple-300 border-purple-500/30'
                              : 'bg-slate-800 text-slate-400 border-slate-700/80'
                          }`}
                        >
                          {user.roles?.includes('ROLE_ADMIN') ? 'Admin' : 'Member'}
                        </span>
                      </div>
                    </div>

                    {/* Chevron Indicator */}
                    <ChevronDown
                      className={`w-3.5 h-3.5 text-slate-400 group-hover:text-slate-200 transition-transform duration-200 shrink-0 ${
                        isUserMenuOpen ? 'rotate-180 text-brand-400' : ''
                      }`}
                    />
                  </button>

                  {/* Enterprise Dropdown Menu */}
                  {isUserMenuOpen && (
                    <div className="absolute right-0 mt-2 w-72 rounded-2xl bg-slate-900/95 border border-slate-800 shadow-2xl backdrop-blur-md z-50 overflow-hidden animate-fadeIn text-left divide-y divide-slate-800/80">
                      {/* Header Profile Summary */}
                      <div className="p-4 bg-gradient-to-b from-slate-800/40 to-transparent">
                        <div className="flex items-start gap-3">
                          <div className="relative shrink-0">
                            <div className="w-10 h-10 rounded-xl bg-gradient-to-br from-brand-500 to-teal-600 text-white font-bold text-sm flex items-center justify-center shadow-md uppercase ring-2 ring-white/10">
                              {(user.fullName || user.email).charAt(0)}
                            </div>
                            <span
                              className="absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 rounded-full bg-emerald-400 ring-2 ring-slate-900"
                              title="Active Session"
                            />
                          </div>
                          <div className="min-w-0 flex-1">
                            <p className="text-sm font-semibold text-white truncate">
                              {user.fullName || 'User'}
                            </p>
                            <p className="text-xs text-slate-400 truncate mt-0.5">
                              {user.email}
                            </p>
                            <div className="flex items-center gap-1.5 mt-2 flex-wrap">
                              <span
                                className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[10px] font-mono font-medium border ${
                                  user.roles?.includes('ROLE_ADMIN')
                                    ? 'bg-purple-500/15 text-purple-300 border-purple-500/30'
                                    : 'bg-slate-800 text-slate-300 border-slate-700'
                                }`}
                              >
                                {user.roles?.includes('ROLE_ADMIN') ? (
                                  <>
                                    <Shield className="w-2.5 h-2.5 text-purple-400" />
                                    <span>Administrator</span>
                                  </>
                                ) : (
                                  <>
                                    <Users className="w-2.5 h-2.5 text-slate-400" />
                                    <span>Workspace Member</span>
                                  </>
                                )}
                              </span>
                              <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-medium bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                                <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
                                <span>Active</span>
                              </span>
                            </div>
                          </div>
                        </div>
                      </div>

                      {/* User Settings Links */}
                      <div className="p-1.5 space-y-0.5">
                        <div className="px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                          Developer Settings
                        </div>
                        <Link
                          to="/settings/tokens"
                          onClick={() => setIsUserMenuOpen(false)}
                          className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-slate-300 hover:text-white hover:bg-slate-800/70 transition-colors group"
                        >
                          <div className="flex items-center gap-2.5">
                            <Key className="w-4 h-4 text-slate-400 group-hover:text-brand-400 transition-colors" />
                            <span>Personal Access Tokens</span>
                          </div>
                          <span className="text-[10px] text-slate-500 group-hover:text-slate-400">API</span>
                        </Link>
                      </div>

                      {/* Navigation Quick Links (for Admins) */}
                      {user.roles?.includes('ROLE_ADMIN') && (
                        <div className="p-1.5 space-y-0.5">
                          <div className="px-2.5 py-1 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                            Admin Console
                          </div>
                          <Link
                            to="/admin/users"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-slate-300 hover:text-white hover:bg-slate-800/70 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <Users className="w-4 h-4 text-slate-400 group-hover:text-purple-400 transition-colors" />
                              <span>User Directory</span>
                            </div>
                            <span className="text-[10px] text-slate-500 group-hover:text-slate-400">Manage</span>
                          </Link>
                          <Link
                            to="/admin/projects"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-slate-300 hover:text-white hover:bg-slate-800/70 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <FolderKanban className="w-4 h-4 text-slate-400 group-hover:text-purple-400 transition-colors" />
                              <span>Project Governance</span>
                            </div>
                            <span className="text-[10px] text-slate-500 group-hover:text-slate-400">Ownership</span>
                          </Link>
                          <Link
                            to="/admin/audit"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-slate-300 hover:text-white hover:bg-slate-800/70 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <History className="w-4 h-4 text-slate-400 group-hover:text-purple-400 transition-colors" />
                              <span>Audit Log Explorer</span>
                            </div>
                            <span className="text-[10px] text-slate-500 group-hover:text-slate-400">Security</span>
                          </Link>
                          <Link
                            to="/admin/logs"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-slate-300 hover:text-white hover:bg-slate-800/70 transition-colors group"
                            title="Application Log Explorer"
                          >
                            <div className="flex items-center gap-2.5">
                              <Terminal className="w-4 h-4 text-slate-400 group-hover:text-purple-400 transition-colors" />
                              <span>Application Log Explorer</span>
                            </div>
                            <span className="text-[10px] text-slate-500 group-hover:text-slate-400">Observability</span>
                          </Link>
                          <Link
                            to="/admin/maintenance"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-slate-300 hover:text-white hover:bg-slate-800/70 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <HardDrive className="w-4 h-4 text-slate-400 group-hover:text-purple-400 transition-colors" />
                              <span>Workspace Maintenance</span>
                            </div>
                            <span className="text-[10px] text-slate-500 group-hover:text-slate-400">Storage</span>
                          </Link>
                        </div>
                      )}

                      {/* Sign Out Action */}
                      <div className="p-1.5">
                        <button
                          type="button"
                          onClick={async () => {
                            setIsUserMenuOpen(false);
                            await logout();
                            navigate('/login', { replace: true });
                          }}
                          className="w-full flex items-center justify-between px-2.5 py-2 rounded-xl text-xs font-medium text-slate-300 hover:text-red-400 hover:bg-red-500/10 border border-transparent hover:border-red-500/20 transition-all cursor-pointer group"
                          title="Sign Out"
                          aria-label="Sign Out"
                        >
                          <div className="flex items-center gap-2.5">
                            <LogOut className="w-4 h-4 text-slate-400 group-hover:text-red-400 transition-colors" />
                            <span className="font-semibold">Sign Out</span>
                          </div>
                          <span className="text-[10px] text-slate-500 group-hover:text-red-400/80 font-mono">
                            End Session
                          </span>
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>
          </header>

          {/* Viewport Content */}
          <div
            className={`flex-1 min-h-0 ${
              location.pathname.startsWith('/admin/logs')
                ? 'overflow-hidden p-0 flex flex-col h-full'
                : 'overflow-y-auto p-6 lg:p-8'
            }`}
          >
            <div
              className={`w-full ${
                location.pathname.startsWith('/admin/logs') ? 'flex-1 flex flex-col min-h-0 h-full' : ''
              }`}
            >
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

        {/* Browser Extension Pairing Modal (Phase E2 / E6) */}
        <ExtensionPairingModal
          isOpen={isExtensionModalOpen}
          onClose={() => setIsExtensionModalOpen(false)}
          isExtensionDetected={isExtensionDetected}
          pairingStatus={pairingStatus}
          connectionState={connectionState}
          pairedOrigin={pairedOrigin}
          pairedProjectId={pairedProjectId}
          extensionVersion={extensionVersion}
          activeProjectId={activeProjectId}
          activeProjectName={activeProject?.name}
          isPairingLoading={isPairingLoading}
          errorMessage={extensionError}
          onRequestPairing={requestPairing}
          onUnpair={unpair}
          onCancelPairing={cancelPairing}
          onPing={pingExtension}
        />
      </div>
    </InAppLayoutContext.Provider>
  );
};

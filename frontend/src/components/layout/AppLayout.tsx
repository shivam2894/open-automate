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
  Mail,
  Terminal,
  Puzzle,
  Cpu,
  ShieldAlert,
  Inbox,
  LineChart,
  Box,
  Menu,
  X,
  BookOpen,
  Laptop,
  Sun,
  Moon,
  Monitor,
} from 'lucide-react';
import { api } from '../../api/client';
import { ProjectDetails, ProjectSummary } from '../../types';
import { CreateProjectModal } from '../projects/CreateProjectModal';
import { useAuth } from '../../context/AuthContext';
import { useTheme } from '../../context/ThemeContext';
import { useExtensionBridge } from '../../hooks/useExtensionBridge';
import { ExtensionPairingModal } from '../extension/ExtensionPairingModal';
import appLogo from '../../assets/openautomate-logo.png';
import { AmbientCanvasBackdrop, TopCardHighlight, ds } from '../../styles/design-system';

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
  { id: 'components', label: 'Components', icon: Layers },
  { id: 'suites', label: 'Test Suites', icon: FolderKanban },
  { id: 'data', label: 'Data Manager', icon: Database },
  { id: 'resources', label: 'Test Resources', icon: HardDrive },
  { id: 'executions', label: 'Executions', icon: History },
  { id: 'analytics', label: 'Execution Analytics', icon: BarChart3 },
  { id: 'git', label: 'Git Collaboration', icon: GitBranch },
  { id: 'structure', label: 'Project Files', icon: Folder },
  { id: 'members', label: 'Team Members', icon: Users },
  { id: 'service-accounts', label: 'Service Accounts', icon: Key },
];

export const AppLayout: React.FC = () => {
  const { user, logout } = useAuth();
  const { theme, resolvedTheme, setTheme, toggleTheme } = useTheme();
  const location = useLocation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
  const [desktopCollapsed, setDesktopCollapsed] = useState<boolean>(() => {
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

  const ADMIN_ROUTES = [
    '/admin/users',
    '/admin/projects',
    '/admin/grid/workers',
    '/admin/grid/queue',
    '/admin/audit',
    '/admin/maintenance',
    '/admin/email-settings',
  ];

  const DEV_ADMIN_ROUTES = [
    '/admin/logs',
    '/admin/metrics',
    '/admin/incidents',
    '/admin/dlq',
    '/admin/grafana',
    '/admin/rabbitmq',
    '/admin/portainer',
    '/admin/architecture',
    '/admin/workers',
    '/admin/queues',
    '/admin/local-agent-reports',
  ];

  const isAdminPathActive = ADMIN_ROUTES.some(
    (route) => location.pathname === route || location.pathname.startsWith(route + '/')
  );
  const isDevAdminPathActive = DEV_ADMIN_ROUTES.some(
    (route) => location.pathname === route || location.pathname.startsWith(route + '/')
  );

  const [isAdminExpanded, setIsAdminExpanded] = useState<boolean>(() =>
    location.pathname.startsWith('/admin')
  );
  const [isDevAdminExpanded, setIsDevAdminExpanded] = useState<boolean>(() =>
    location.pathname.startsWith('/admin')
  );

  useEffect(() => {
    if (isAdminPathActive) {
      setIsAdminExpanded(true);
    }
    if (isDevAdminPathActive) {
      setIsDevAdminExpanded(true);
    }
  }, [location.pathname, isAdminPathActive, isDevAdminPathActive]);

  // Close menus when route changes
  useEffect(() => {
    setIsUserMenuOpen(false);
    setIsProjectSwitcherOpen(false);
    setIsMobileDrawerOpen(false);
  }, [location.pathname, location.search]);

  const [isMobileDrawerOpen, setIsMobileDrawerOpen] = useState(false);
  const mobileMenuTriggerRef = useRef<HTMLButtonElement>(null);
  const mobileDrawerRef = useRef<HTMLDivElement>(null);
  const mobileCloseBtnRef = useRef<HTMLButtonElement>(null);
  const wasMobileDrawerOpenRef = useRef(false);

  // Manage body scroll lock, focus trap, Escape, and focus restoration for mobile drawer
  useEffect(() => {
    if (!isMobileDrawerOpen) {
      if (wasMobileDrawerOpenRef.current) {
        wasMobileDrawerOpenRef.current = false;
        mobileMenuTriggerRef.current?.focus();
      }
      return;
    }

    wasMobileDrawerOpenRef.current = true;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    const focusTimer = window.requestAnimationFrame(() => {
      mobileCloseBtnRef.current?.focus();
    });

    const handleDrawerKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        setIsMobileDrawerOpen(false);
        return;
      }
      if (event.key === 'Tab' && mobileDrawerRef.current) {
        const focusable = Array.from(
          mobileDrawerRef.current.querySelectorAll<HTMLElement>(
            'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
          )
        );
        if (focusable.length === 0) return;
        const first = focusable[0];
        const last = focusable[focusable.length - 1];
        if (event.shiftKey && document.activeElement === first) {
          event.preventDefault();
          last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault();
          first.focus();
        }
      }
    };

    document.addEventListener('keydown', handleDrawerKeyDown);
    return () => {
      window.cancelAnimationFrame(focusTimer);
      document.removeEventListener('keydown', handleDrawerKeyDown);
      document.body.style.overflow = previousOverflow;
    };
  }, [isMobileDrawerOpen]);

  // Listen for open-extension-modal event from anywhere in the app
  useEffect(() => {
    const handleOpenExtensionModal = () => setIsExtensionModalOpen(true);
    window.addEventListener('open-extension-modal', handleOpenExtensionModal);
    return () => window.removeEventListener('open-extension-modal', handleOpenExtensionModal);
  }, []);

  // Toggle sidebar collapse
  const handleToggleCollapse = () => {
    setDesktopCollapsed((prev) => {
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

  const handleSelectNavSection = (sectionId: string) => {
    if (!activeProjectId) return;
    setIsMobileDrawerOpen(false);
    navigate(`/workspace/${activeProjectId}?tab=${sectionId}`);
  };

  const isTraceViewerActive = Boolean(currentTab === 'traces' && location.pathname.includes('/workspace/'));

  const handleOpenTraceViewer = async () => {
    setIsMobileDrawerOpen(false);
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

  const renderSidebarContent = (mobileMode: boolean) => {
    const isCollapsed = mobileMode ? false : desktopCollapsed;

    return (
      <div
        className="flex flex-col flex-1 min-h-0"
        onClick={(e) => {
          if (mobileMode && (e.target as HTMLElement).closest('a')) {
            setIsMobileDrawerOpen(false);
          }
        }}
      >
        {/* Brand Header */}
        <div className="h-16 flex items-center justify-between px-3.5 border-b border-border/70 bg-surface/40 flex-shrink-0">
          <Link to="/" className="flex items-center gap-3 overflow-hidden group">
            <img
              src={appLogo}
              alt="OpenAutomate"
              className="w-9 h-9 object-contain rounded-xl flex-shrink-0 drop-shadow-[0_2px_12px_rgba(34,211,238,0.25)] transition-transform duration-200 group-hover:scale-105"
            />
            {!isCollapsed && (
              <div className="min-w-0">
                <span className="font-black text-[15px] text-foreground tracking-tight truncate block leading-tight">
                  OpenAutomate
                </span>
                <span className="block text-[9.5px] uppercase font-mono font-bold tracking-[0.2em] text-cyan">
                  Test Platform
                </span>
              </div>
            )}
          </Link>

          {mobileMode ? (
            <button
              ref={mobileCloseBtnRef}
              type="button"
              onClick={() => setIsMobileDrawerOpen(false)}
              className="min-h-[44px] min-w-[44px] inline-flex items-center justify-center rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised border border-transparent hover:border-border/60 transition-all active:scale-[0.97] focus:outline-none focus:ring-2 focus:ring-primary/40 cursor-pointer"
              aria-label="Close navigation menu"
            >
              <X className="w-4 h-4" />
            </button>
          ) : (
            <button
              type="button"
              onClick={handleToggleCollapse}
              className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised border border-transparent hover:border-border/60 transition-all focus:outline-none focus:ring-1 focus:ring-primary/40 cursor-pointer"
              title={isCollapsed ? 'Expand sidebar' : 'Collapse sidebar (compact mode)'}
              aria-label={isCollapsed ? 'Expand sidebar' : 'Collapse sidebar'}
            >
              {isCollapsed ? <PanelLeftOpen className="w-4 h-4" /> : <PanelLeftClose className="w-4 h-4" />}
            </button>
          )}
        </div>

            {/* Quick Actions Container: Admin Console, Dev Admin Console, New Project, Trace Viewer */}
            <div className="p-3 flex-shrink-0 space-y-2">
              {(user?.roles?.includes('ROLE_ADMIN') || user?.roles?.includes('ROLE_DEV_ADMIN')) && (
                <div className="pb-2 border-b border-border/60">
                  <button
                    type="button"
                    onClick={() => {
                      if (isCollapsed) {
                        setDesktopCollapsed(false);
                        setIsAdminExpanded(true);
                      } else {
                        setIsAdminExpanded((prev) => !prev);
                      }
                    }}
                    className={`w-full flex items-center justify-between rounded-xl transition-all shadow-sm group cursor-pointer ${
                      isAdminPathActive
                        ? 'bg-purple-600 text-white border border-purple-700 shadow-sm font-semibold dark:bg-gradient-to-r dark:from-purple-900/60 dark:via-purple-800/40 dark:to-indigo-900/50 dark:text-white dark:border-purple-500/60 dark:shadow-[0_4px_16px_-4px_rgba(168,85,247,0.35)] dark:ring-1 dark:ring-purple-400/30'
                        : 'bg-purple-500/10 hover:bg-purple-500/15 text-purple-800 hover:text-purple-950 border border-purple-500/25 hover:border-purple-500/45 font-medium dark:bg-purple-950/25 dark:hover:bg-purple-900/35 dark:text-purple-200 dark:hover:text-white dark:border-purple-500/30 dark:hover:border-purple-500/60'
                    } ${
                      isCollapsed ? 'p-2.5 justify-center text-xs' : 'px-3 py-2 text-xs'
                    }`}
                    title="Admin Console"
                    aria-label="Admin Console"
                    aria-expanded={isAdminExpanded}
                  >
                    <div className="flex items-center gap-2">
                      <Shield
                        className={`w-4 h-4 shrink-0 transition-transform group-hover:scale-110 ${
                          isAdminPathActive ? 'text-white dark:text-purple-300' : 'text-purple-600 dark:text-purple-400'
                        }`}
                      />
                      {!isCollapsed && <span className="font-semibold tracking-wide">Admin Console</span>}
                    </div>
                    {!isCollapsed && (
                      <ChevronDown
                        className={`w-3.5 h-3.5 transition-transform duration-200 ${
                          isAdminPathActive ? 'text-white/90 dark:text-purple-300/80' : 'text-purple-600/80 dark:text-purple-300/80 group-hover:text-purple-950 dark:group-hover:text-white'
                        } ${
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
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/users'
                            ? 'bg-purple-500/15 text-purple-800 dark:bg-purple-500/20 dark:text-purple-200 border border-purple-500/35 dark:border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="User Directory"
                      >
                        <Users
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/users' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>User Directory</span>
                      </Link>

                      <Link
                        to="/admin/projects"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/projects'
                            ? 'bg-purple-500/15 text-purple-800 dark:bg-purple-500/20 dark:text-purple-200 border border-purple-500/35 dark:border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Project Governance"
                      >
                        <FolderKanban
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/projects' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Project Governance</span>
                      </Link>

                      <Link
                        to="/admin/grid/workers"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/grid/workers'
                            ? 'bg-purple-500/15 text-purple-800 dark:bg-purple-500/20 dark:text-purple-200 border border-purple-500/35 dark:border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Grid Workers"
                      >
                        <Cpu
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/grid/workers' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Grid Workers</span>
                      </Link>

                      <Link
                        to="/admin/grid/queue"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/grid/queue'
                            ? 'bg-purple-500/15 text-purple-800 dark:bg-purple-500/20 dark:text-purple-200 border border-purple-500/35 dark:border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Dispatch Queue"
                      >
                        <Layers
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/grid/queue' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Dispatch Queue</span>
                      </Link>

                      <Link
                        to="/admin/audit"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/audit'
                            ? 'bg-purple-500/15 text-purple-800 dark:bg-purple-500/20 dark:text-purple-200 border border-purple-500/35 dark:border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Audit Log Explorer"
                      >
                        <History
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/audit' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Audit Log Explorer</span>
                      </Link>

                      <Link
                        to="/admin/maintenance"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/maintenance'
                            ? 'bg-purple-500/15 text-purple-800 dark:bg-purple-500/20 dark:text-purple-200 border border-purple-500/35 dark:border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Workspace Maintenance"
                      >
                        <HardDrive
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/maintenance' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Workspace Maintenance</span>
                      </Link>

                      <Link
                        to="/admin/email-settings"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/email-settings'
                            ? 'bg-purple-500/20 text-purple-200 border border-purple-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Email & SMTP Settings"
                      >
                        <Mail
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/email-settings' ? 'text-purple-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Email Settings</span>
                      </Link>
                    </div>
                  )}
                </div>
              )}

              {/* Dev Admin Console - ONLY visible when user has role ROLE_DEV_ADMIN */}
              {user?.roles?.includes('ROLE_DEV_ADMIN') && (
                <div className="pb-2.5 mb-2.5 border-b border-border/60">
                  <button
                    type="button"
                    onClick={() => {
                      if (isCollapsed) {
                        setDesktopCollapsed(false);
                        setIsDevAdminExpanded(true);
                      } else {
                        setIsDevAdminExpanded((prev) => !prev);
                      }
                    }}
                    className={`w-full flex items-center justify-between rounded-xl transition-all shadow-sm group cursor-pointer ${
                      isDevAdminPathActive
                        ? 'bg-cyan-700 text-white border border-cyan-800 shadow-sm font-semibold dark:bg-gradient-to-r dark:from-cyan-900/60 dark:via-cyan-800/50 dark:to-teal-900/50 dark:text-white dark:border-cyan-400/70 dark:shadow-[0_4px_16px_-4px_rgba(6,182,212,0.4)] dark:ring-1 dark:ring-cyan-300/40'
                        : 'bg-cyan-500/10 hover:bg-cyan-500/15 text-cyan-900 hover:text-cyan-950 border border-cyan-500/25 hover:border-cyan-500/45 font-medium dark:bg-cyan-950/25 dark:hover:bg-cyan-900/35 dark:text-cyan-200 dark:hover:text-white dark:border-cyan-500/30 dark:hover:border-cyan-500/60'
                    } ${
                      isCollapsed ? 'p-2.5 justify-center text-xs' : 'px-3 py-2 text-xs'
                    }`}
                    title="Dev Admin Console"
                    aria-label="Dev Admin Console"
                    aria-expanded={isDevAdminExpanded}
                  >
                    <div className="flex items-center gap-2">
                      <Terminal
                        className={`w-4 h-4 shrink-0 transition-transform group-hover:scale-110 ${
                          isDevAdminPathActive ? 'text-white dark:text-cyan-300' : 'text-cyan-700 dark:text-cyan-400'
                        }`}
                      />
                      {!isCollapsed && <span className="font-semibold tracking-wide">Dev Admin Console</span>}
                    </div>
                    {!isCollapsed && (
                      <ChevronDown
                        className={`w-3.5 h-3.5 transition-transform duration-200 ${
                          isDevAdminPathActive ? 'text-white/90 dark:text-cyan-300/80' : 'text-cyan-700/80 dark:text-cyan-300/80 group-hover:text-cyan-950 dark:group-hover:text-white'
                        } ${
                          isDevAdminExpanded ? 'transform rotate-180' : ''
                        }`}
                      />
                    )}
                  </button>

                  {/* Sub-options under Dev Admin Console */}
                  {isDevAdminExpanded && !isCollapsed && (
                    <div className="mt-1.5 space-y-1 pl-1">
                      <Link
                        to="/admin/logs"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/logs'
                            ? 'bg-cyan-500/15 text-cyan-800 dark:bg-cyan-500/20 dark:text-cyan-200 border border-cyan-500/35 dark:border-cyan-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Application Log Explorer"
                      >
                        <Terminal
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/logs' ? 'text-cyan-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Application Log Explorer</span>
                      </Link>

                      <Link
                        to="/admin/metrics"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/metrics'
                            ? 'bg-teal-500/15 text-teal-800 dark:bg-teal-500/20 dark:text-teal-200 border border-teal-500/35 dark:border-teal-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="System Health & Metrics"
                      >
                        <Activity
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/metrics' ? 'text-teal-600 dark:text-teal-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>System Health & Metrics</span>
                      </Link>

                      <Link
                        to="/admin/incidents"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/incidents'
                            ? 'bg-amber-500/15 text-amber-800 dark:bg-amber-500/20 dark:text-amber-200 border border-amber-500/35 dark:border-amber-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Incident Center"
                      >
                        <ShieldAlert
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/incidents' ? 'text-amber-600 dark:text-amber-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Incident Center</span>
                      </Link>

                      <Link
                        to="/admin/local-agent-reports"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/local-agent-reports'
                            ? 'bg-rose-500/15 text-rose-800 dark:bg-rose-500/20 dark:text-rose-200 border border-rose-500/35 dark:border-rose-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Local Agent Error Reports"
                      >
                        <ShieldAlert
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/local-agent-reports' ? 'text-rose-600 dark:text-rose-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Local Agent Reports</span>
                      </Link>

                      <Link
                        to="/admin/dlq"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/dlq'
                            ? 'bg-rose-500/15 text-rose-800 dark:bg-rose-500/20 dark:text-rose-200 border border-rose-500/35 dark:border-rose-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="DLQ Replay Center"
                      >
                        <Inbox
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/dlq' ? 'text-rose-600 dark:text-rose-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>DLQ Replay Center</span>
                      </Link>

                      <Link
                        to="/admin/grafana"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/grafana'
                            ? 'bg-orange-500/15 text-orange-800 dark:bg-orange-500/20 dark:text-orange-200 border border-orange-500/35 dark:border-orange-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Grafana Operational Console"
                      >
                        <LineChart
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/grafana' ? 'text-orange-600 dark:text-orange-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Grafana Console</span>
                      </Link>

                      <Link
                        to="/admin/rabbitmq"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/rabbitmq'
                            ? 'bg-amber-500/15 text-amber-800 dark:bg-amber-500/20 dark:text-amber-200 border border-amber-500/35 dark:border-amber-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="RabbitMQ Management Console"
                      >
                        <Layers
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/rabbitmq' ? 'text-amber-600 dark:text-amber-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>RabbitMQ Console</span>
                      </Link>

                      <Link
                        to="/admin/portainer"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/portainer'
                            ? 'bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200 border border-sky-500/35 dark:border-sky-500/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Portainer Docker Fleet Management"
                      >
                        <Box
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/portainer' ? 'text-sky-600 dark:text-sky-400' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Docker Management</span>
                      </Link>

                      <Link
                        to="/admin/architecture"
                        className={`w-full flex items-center gap-2.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all ${
                          location.pathname === '/admin/architecture'
                            ? 'bg-primary/15 text-primary border border-primary/40 font-semibold shadow-sm'
                            : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                        }`}
                        title="Explore system design, components, execution flows, and engineering decisions."
                      >
                        <Compass
                          className={`w-3.5 h-3.5 shrink-0 ${
                            location.pathname === '/admin/architecture' ? 'text-primary' : 'text-muted-foreground'
                          }`}
                        />
                        <span>Architecture Guide</span>
                      </Link>
                    </div>
                  )}
                </div>
              )}

              {/* New Project Primary Button */}
              <button
                type="button"
                onClick={() => setIsCreateModalOpen(true)}
                className={`w-full flex items-center justify-center gap-2 rounded-lg bg-primary-strong text-primary-foreground font-semibold shadow-[0_8px_24px_-10px_var(--glow-primary-strong),inset_0_1px_0_var(--inner-hi)] hover:bg-primary active:scale-[0.99] transition-all cursor-pointer ${
                  isCollapsed ? 'p-2.5 text-xs' : 'px-3.5 py-2 text-xs'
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
                className={`group w-full flex items-center gap-2.5 rounded-xl transition-all duration-200 cursor-pointer mt-2.5 focus:outline-none focus:ring-1 focus:ring-cyan/40 ${
                  isCollapsed ? 'justify-center p-2 text-xs' : 'px-3 py-2 text-xs'
                } ${
                  isTraceViewerActive
                    ? 'bg-cyan/15 text-cyan border border-cyan/40 shadow-[0_0_16px_-4px_var(--cyan)] font-bold'
                    : 'border border-border/70 bg-card/50 hover:bg-surface-raised text-muted-foreground hover:text-foreground shadow-sm'
                }`}
                title="Playwright Trace Viewer"
                aria-label={isCollapsed ? 'Playwright Trace Viewer' : undefined}
              >
                <div
                  className={`p-1 rounded-lg transition-colors shrink-0 ${
                    isTraceViewerActive
                      ? 'bg-cyan/20 text-cyan'
                      : 'bg-surface-raised text-cyan group-hover:bg-cyan/15 group-hover:text-cyan'
                  }`}
                >
                  <Activity className="w-3.5 h-3.5" />
                </div>

                {!isCollapsed && (
                  <>
                    <span className="font-semibold tracking-tight">Trace Viewer</span>
                    <span
                      className={`ml-auto text-[9px] font-mono font-bold tracking-wider uppercase px-1.5 py-0.5 rounded border transition-colors ${
                        isTraceViewerActive
                          ? 'bg-cyan/20 text-cyan border-cyan/40'
                          : 'bg-surface-raised text-muted-foreground border-border/60 group-hover:text-foreground'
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
                    isCollapsed ? 'justify-center p-2.5' : 'px-3 py-2'
                  } ${
                    location.pathname === '/' || location.pathname.startsWith('/projects')
                      ? 'bg-primary/10 text-primary border border-primary/25 shadow-sm font-semibold'
                      : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                  }`}
                  title="Projects"
                  aria-label="Projects"
                >
                  <FolderOpen className="w-4 h-4 shrink-0" />
                  {!isCollapsed && <span>Projects</span>}
                </Link>
                <Link
                  to="/feature-explorer"
                  className={`flex items-center gap-3 rounded-lg text-xs font-semibold transition-colors ${
                    isCollapsed ? 'justify-center p-2.5' : 'px-3 py-2'
                  } ${
                    location.pathname.startsWith('/feature-explorer')
                      ? 'bg-primary/10 text-primary border border-primary/25 shadow-sm font-semibold'
                      : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                  }`}
                  title="Feature Explorer"
                  aria-label="Feature Explorer"
                >
                  <BookOpen className="w-4 h-4 shrink-0" />
                  {!isCollapsed && <span>Feature Explorer</span>}
                </Link>
              </nav>

              {/* Active Workspace & Project Section */}
              {activeProjectId && (
                <div className="space-y-1 pt-2 border-t border-border/70">
                  {/* Active Workspace Label / Header */}
                  {!isCollapsed ? (
                    <div className="px-2 pb-1.5 flex items-center justify-between text-[10.5px] font-mono uppercase font-bold text-muted-foreground tracking-[0.16em]">
                      <span className="flex items-center gap-1.5">
                        <Layers className="w-3.5 h-3.5 text-primary" />
                        <span>Active Workspace</span>
                      </span>
                    </div>
                  ) : (
                    <div className="flex justify-center pb-1">
                      <span className="w-2 h-2 rounded-full bg-primary" title="Active Workspace" />
                    </div>
                  )}

                  {/* Project Switcher Card */}
                  <div className="relative" ref={switcherRef}>
                    {!isCollapsed ? (
                      <button
                        type="button"
                        onClick={() => setIsProjectSwitcherOpen((prev) => !prev)}
                        className="w-full flex items-center justify-between p-2.5 rounded-xl bg-card/60 hover:bg-surface-raised border border-border/70 hover:border-input-strong text-left transition-all group focus:outline-none focus:ring-1 focus:ring-primary/40 shadow-sm cursor-pointer"
                        title="Click to switch projects"
                      >
                        <div className="flex items-center gap-2.5 min-w-0">
                          <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/25 shrink-0">
                            <Folder className="w-3.5 h-3.5" />
                          </div>
                          <div className="min-w-0">
                            <div className="font-bold text-xs text-foreground truncate leading-tight">
                              {activeProject ? activeProject.name : 'Loading...'}
                            </div>
                            <div className="text-[10px] text-muted-foreground font-mono flex items-center gap-1 mt-0.5">
                              <span>{activeProject?.projectType || 'WEB'}</span>
                            </div>
                          </div>
                        </div>
                        <ChevronsUpDown className="w-3.5 h-3.5 text-muted-foreground group-hover:text-foreground shrink-0" />
                      </button>
                    ) : (
                      <button
                        type="button"
                        onClick={() => setIsProjectSwitcherOpen((prev) => !prev)}
                        className="w-full flex justify-center p-2 rounded-lg bg-card/60 hover:bg-surface-raised text-primary border border-border/70 transition-colors cursor-pointer"
                        title={activeProject ? `Project: ${activeProject.name}` : 'Active Project'}
                      >
                        <Folder className="w-4 h-4" />
                      </button>
                    )}

                    {/* Project Switcher Dropdown */}
                    {isProjectSwitcherOpen && (
                      <div className="absolute left-0 top-full mt-1.5 w-60 z-50 bg-card/95 border border-border/80 rounded-xl shadow-2xl p-2 space-y-1.5 backdrop-blur-xl origin-top-left oa-popover-enter">
                        <div className="relative">
                          <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-2.5" />
                          <input
                            type="text"
                            value={projectFilterQuery}
                            onChange={(e) => setProjectFilterQuery(e.target.value)}
                            placeholder="Switch project..."
                            className="w-full pl-8 pr-2.5 py-1.5 bg-background/80 border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground/60 focus:outline-none focus:border-primary"
                            autoFocus
                          />
                        </div>

                        <div className="max-h-48 overflow-y-auto space-y-0.5 divide-y divide-border/40">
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
                                className={`w-full flex items-center justify-between px-2.5 py-2 rounded-lg text-xs text-left transition-colors cursor-pointer ${
                                  isCurrent
                                    ? 'bg-primary/10 text-primary font-bold'
                                    : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                                }`}
                              >
                                <span className="truncate">{p.name}</span>
                                {isCurrent && <Check className="w-3.5 h-3.5 text-primary shrink-0" />}
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    )}
                  </div>

                  {/* Indented Project Navigation Items */}
                  <div className={`space-y-0.5 pt-1.5 ${!isCollapsed ? 'pl-0.5' : ''}`}>
                    {PROJECT_NAV_ITEMS.map((item) => {
                      const Icon = item.icon;
                      const isActive = currentTab === item.id;

                      return (
                        <button
                          key={item.id}
                          type="button"
                          onClick={() => handleSelectNavSection(item.id)}
                          className={`w-full flex items-center gap-2.5 rounded-lg text-xs font-medium transition-colors text-left focus:outline-none focus:ring-1 focus:ring-primary/40 cursor-pointer ${
                            isCollapsed ? 'justify-center p-2.5' : 'px-3 py-1.5'
                          } ${
                            isActive
                              ? 'bg-brand-500/15 text-brand-700 dark:text-brand-300 font-semibold border-l-2 border-brand-500 dark:border-brand-400 shadow-[inset_0_1px_0_var(--inner-hi)]'
                              : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/50 border-l-2 border-transparent'
                          }`}
                          title={item.label}
                          aria-label={item.label}
                        >
                          <Icon className={`w-4 h-4 shrink-0 ${isActive ? 'text-brand-600 dark:text-brand-400' : 'text-muted-foreground'}`} />
                          {!isCollapsed && <span className="truncate">{item.label}</span>}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          </div>
        );
  };

  return (
    <InAppLayoutContext.Provider value={true}>
      <div className="flex h-screen w-screen overflow-hidden bg-background text-foreground font-sans relative isolate">
        {/* Global Ambient Backdrop with Grid & Soft Radial Glows */}
        <AmbientCanvasBackdrop />

        {/* Persistent Desktop Left Sidebar (Chrome — outside page transitions) */}
        <aside
          aria-hidden={isMobileDrawerOpen || undefined}
          className={`hidden md:flex flex-shrink-0 flex-col justify-between ${ds.chrome.sidebar} transition-[width] duration-200 ease-[var(--ease-drawer)] z-30 shadow-[4px_0_24px_-12px_var(--shadow-ink)] ${
            desktopCollapsed ? 'w-16' : 'w-64'
          }`}
        >
          {renderSidebarContent(false)}
        </aside>

        {/* Mobile Navigation Drawer (rendered only when open) */}
        {isMobileDrawerOpen && (
          <div className="fixed inset-0 z-50 flex md:hidden">
            <div
              className="fixed inset-0 bg-slate-950/75 backdrop-blur-sm oa-backdrop-enter"
              aria-hidden="true"
              onClick={() => setIsMobileDrawerOpen(false)}
            />
            <div
              id="mobile-navigation-drawer"
              ref={mobileDrawerRef}
              role="dialog"
              aria-modal="true"
              aria-label="Navigation menu"
              className={`relative z-10 flex flex-col justify-between h-full w-72 max-w-[85vw] ${ds.chrome.sidebar} shadow-2xl oa-drawer-enter`}
            >
              {renderSidebarContent(true)}
            </div>
          </div>
        )}

        {/* Main Content Area */}
        <main
          aria-hidden={isMobileDrawerOpen || undefined}
          className="flex-1 flex flex-col min-w-0 overflow-hidden bg-background/50"
        >
          {/* Top Breadcrumb & Status Header (Chrome — outside page transitions) */}
          <header className={`relative z-40 h-14 flex-shrink-0 flex items-center justify-between gap-2 px-3 md:px-6 ${ds.chrome.bar}`}>
            <div className="flex items-center gap-2 text-xs text-muted-foreground truncate font-mono min-w-0">
              <button
                ref={mobileMenuTriggerRef}
                type="button"
                onClick={() => setIsMobileDrawerOpen(true)}
                aria-label="Open navigation menu"
                aria-expanded={isMobileDrawerOpen}
                aria-controls="mobile-navigation-drawer"
                className="md:hidden min-h-[44px] min-w-[44px] -ml-1 inline-flex items-center justify-center rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised border border-transparent hover:border-border/60 transition-all active:scale-[0.97] focus:outline-none focus:ring-2 focus:ring-primary/40 cursor-pointer shrink-0"
              >
                <Menu className="w-5 h-5" />
              </button>
              {location.pathname.startsWith('/admin') ? (
                <>
                  <Link
                    to={isDevAdminPathActive ? '/admin/logs' : '/admin/projects'}
                    className="text-muted-foreground hover:text-foreground transition-colors font-medium"
                  >
                    {isDevAdminPathActive ? 'Dev Admin Console' : 'Admin Console'}
                  </Link>
                  <span className="text-border">/</span>
                  <span className="text-foreground font-semibold">
                    {location.pathname.includes('/admin/projects')
                      ? 'Project Governance'
                      : location.pathname.includes('/admin/grid/workers')
                      ? 'Grid Workers'
                      : location.pathname.includes('/admin/grid/queue')
                      ? 'Dispatch Queue'
                      : location.pathname.includes('/admin/audit')
                      ? 'Audit Log Explorer'
                      : location.pathname.includes('/admin/maintenance')
                      ? 'Workspace Maintenance'
                      : location.pathname.includes('/admin/email-settings')
                      ? 'Email Settings'
                      : location.pathname.includes('/admin/local-agent-reports')
                      ? 'Local Agent Error Reports'
                      : location.pathname.includes('/admin/logs')
                      ? 'Application Log Explorer'
                      : location.pathname.includes('/admin/metrics')
                      ? 'System Health & Metrics'
                      : location.pathname.includes('/admin/incidents')
                      ? 'Incident Center'
                      : location.pathname.includes('/admin/dlq')
                      ? 'DLQ Replay Center'
                      : location.pathname.includes('/admin/grafana')
                      ? 'Grafana Console'
                      : location.pathname.includes('/admin/rabbitmq')
                      ? 'RabbitMQ Console'
                      : location.pathname.includes('/admin/portainer')
                      ? 'Docker Management'
                      : location.pathname.includes('/admin/architecture')
                      ? 'Architecture Guide'
                      : 'User Directory'}
                  </span>
                </>
              ) : location.pathname.startsWith('/feature-explorer') ? (
                <span className="text-foreground font-semibold">Feature Explorer</span>
              ) : (
                <>
                  <Link to="/" className="hover:text-foreground transition-colors">
                    Projects
                  </Link>
                  {activeProject && (
                    <>
                      <span className="text-border">/</span>
                      <span className="text-foreground font-semibold truncate">{activeProject.name}</span>
                      <span className="text-border">/</span>
                      <span className="text-primary font-medium capitalize">
                        {currentTab === 'traces'
                          ? 'Trace Viewer'
                          : PROJECT_NAV_ITEMS.find((n) => n.id === currentTab)?.label || 'Object Repository'}
                      </span>
                    </>
                  )}
                </>
              )}
            </div>

            <div className="text-xs text-muted-foreground flex items-center gap-3 shrink-0">
              {/* Browser Extension Pairing Status Pill (Stage E6) */}
              <button
                type="button"
                onClick={() => setIsExtensionModalOpen(true)}
                className={`group flex items-center gap-2 px-3 py-1.5 rounded-full border transition-all text-xs font-mono select-none cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/40 ${
                  connectionState === 'PAIRED' || pairingStatus === 'PAIRED'
                    ? 'bg-primary/10 border-primary/30 text-primary hover:bg-primary/20 shadow-[0_0_12px_-2px_var(--glow-primary)]'
                    : connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING'
                    ? 'bg-amber-500/10 border-amber-500/30 text-amber-300 hover:bg-amber-500/20'
                    : connectionState === 'CONNECTION_LOST'
                    ? 'bg-rose-500/10 border-rose-500/30 text-rose-300 hover:bg-rose-500/20'
                    : isExtensionDetected || connectionState === 'DETECTED_UNPAIRED'
                    ? 'bg-cyan/10 border-cyan/30 text-cyan hover:bg-cyan/20'
                    : 'bg-card/70 hover:bg-surface-raised border-border/70 text-muted-foreground'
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
                <Puzzle className="w-3.5 h-3.5 transition-colors" />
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
                {connectionState === 'PAIRED' || pairingStatus === 'PAIRED' ? (
                  <span className="relative flex size-2">
                    <span className="absolute inline-flex size-full animate-ping rounded-full bg-primary/70" />
                    <span className="relative inline-flex size-2 rounded-full bg-primary" />
                  </span>
                ) : (
                  <span
                    className={`w-2 h-2 rounded-full ${
                      connectionState === 'PAIRING_PENDING' || pairingStatus === 'PAIRING_PENDING'
                        ? 'bg-amber-400 animate-pulse'
                        : connectionState === 'CONNECTION_LOST'
                        ? 'bg-rose-400 animate-pulse'
                        : isExtensionDetected || connectionState === 'DETECTED_UNPAIRED'
                        ? 'bg-cyan'
                        : 'bg-muted-foreground/40'
                    }`}
                  />
                )}
              </button>

              <button
                type="button"
                onClick={toggleTheme}
                aria-label={resolvedTheme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
                title={resolvedTheme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
                className="flex items-center justify-center w-8 h-8 rounded-xl border border-border/70 bg-card/70 hover:bg-surface-raised text-muted-foreground hover:text-foreground transition-[background-color,color,border-color,transform] duration-150 ease-[var(--ease-out)] active:scale-[0.96] cursor-pointer focus:outline-none focus:ring-2 focus:ring-primary/40"
              >
                {resolvedTheme === 'dark' ? (
                  <Sun className="w-4 h-4 text-amber-300" />
                ) : (
                  <Moon className="w-4 h-4 text-slate-700" />
                )}
              </button>

              {user && (
                <div className="relative z-50" ref={userMenuRef}>
                  <button
                    type="button"
                    onClick={() => setIsUserMenuOpen((prev) => !prev)}
                    className={`group flex items-center gap-2.5 px-2.5 py-1.5 rounded-xl transition-all cursor-pointer select-none border focus:outline-none focus:ring-2 focus:ring-primary/40 ${
                      isUserMenuOpen
                        ? 'bg-surface-raised border-input-strong shadow-md ring-1 ring-primary/20'
                        : 'bg-card/70 hover:bg-surface-raised border-border/70 hover:border-input-strong shadow-sm'
                    }`}
                    aria-expanded={isUserMenuOpen}
                    aria-haspopup="true"
                    title={user.fullName || user.email}
                  >
                    <span className="sr-only">User profile menu</span>
                    {/* User Avatar with status dot */}
                    <div className="relative shrink-0">
                      <div className="w-7 h-7 rounded-lg bg-gradient-to-br from-primary-strong to-cyan text-primary-foreground font-bold text-xs flex items-center justify-center shadow-inner uppercase ring-1 ring-white/20">
                        {(user.fullName || user.email).charAt(0)}
                      </div>
                      <span
                        className="absolute -bottom-0.5 -right-0.5 w-2 h-2 rounded-full bg-primary ring-2 ring-background"
                        title="Session Active"
                      />
                    </div>

                    {/* Name and Role */}
                    <div className="hidden sm:flex flex-col text-left">
                      <span className="text-xs font-semibold text-foreground transition-colors leading-tight truncate max-w-[140px]">
                        {user.fullName || user.email}
                      </span>
                      <div className="flex items-center gap-1 mt-0.5">
                        <span
                          className={`inline-flex items-center px-1.5 py-0.2 rounded text-[9px] font-mono font-medium border ${
                            user.roles?.includes('ROLE_DEV_ADMIN')
                              ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
                              : user.roles?.includes('ROLE_ADMIN')
                              ? 'bg-purple-500/15 text-purple-700 dark:text-purple-300 border-purple-500/30'
                              : 'bg-surface-raised text-muted-foreground border-border/80'
                          }`}
                        >
                          {user.roles?.includes('ROLE_DEV_ADMIN') ? 'Dev Admin' : user.roles?.includes('ROLE_ADMIN') ? 'Admin' : 'Member'}
                        </span>
                      </div>
                    </div>

                    {/* Chevron Indicator */}
                    <ChevronDown
                      className={`w-3.5 h-3.5 text-muted-foreground group-hover:text-foreground transition-transform duration-200 shrink-0 ${
                        isUserMenuOpen ? 'rotate-180 text-primary' : ''
                      }`}
                    />
                  </button>

                  {/* Enterprise Dropdown Menu */}
                  {isUserMenuOpen && (
                    <div className="absolute right-0 mt-2 w-72 rounded-2xl bg-card/95 border border-border/80 shadow-[0_24px_60px_-30px_var(--shadow-ink)] backdrop-blur-xl z-50 overflow-hidden origin-top-right oa-popover-enter text-left divide-y divide-border/60">
                      <TopCardHighlight />

                      {/* Header Profile Summary */}
                      <div className="p-4 bg-surface/40">
                        <div className="flex items-start gap-3">
                          <div className="relative shrink-0">
                            <div className="w-10 h-10 rounded-xl bg-gradient-to-br from-primary-strong to-cyan text-primary-foreground font-bold text-sm flex items-center justify-center shadow-md uppercase ring-2 ring-white/10">
                              {(user.fullName || user.email).charAt(0)}
                            </div>
                            <span
                              className="absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 rounded-full bg-primary ring-2 ring-background"
                              title="Active Session"
                            />
                          </div>
                          <div className="min-w-0 flex-1">
                            <p className="text-sm font-semibold text-foreground truncate">
                              {user.fullName || 'User'}
                            </p>
                            <p className="text-xs text-muted-foreground truncate mt-0.5 font-mono">
                              {user.email}
                            </p>
                            <div className="flex items-center gap-1.5 mt-2 flex-wrap">
                              <span
                                className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-[10px] font-mono font-medium border ${
                                  user.roles?.includes('ROLE_DEV_ADMIN')
                                    ? 'bg-amber-500/15 text-amber-800 dark:text-amber-300 border-amber-500/30'
                                    : user.roles?.includes('ROLE_ADMIN')
                                    ? 'bg-purple-500/15 text-purple-800 dark:text-purple-300 border-purple-500/30'
                                    : 'bg-surface-raised text-muted-foreground border-border'
                                }`}
                              >
                                {user.roles?.includes('ROLE_DEV_ADMIN') ? (
                                  <>
                                    <ShieldAlert className="w-2.5 h-2.5 text-amber-600 dark:text-amber-400" />
                                    <span>Developer Administrator</span>
                                  </>
                                ) : user.roles?.includes('ROLE_ADMIN') ? (
                                  <>
                                    <Shield className="w-2.5 h-2.5 text-purple-600 dark:text-purple-400" />
                                    <span>Administrator</span>
                                  </>
                                ) : (
                                  <>
                                    <Users className="w-2.5 h-2.5 text-muted-foreground" />
                                    <span>Workspace Member</span>
                                  </>
                                )}
                              </span>
                              <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-md text-[10px] font-medium bg-primary/10 text-primary border border-primary/20">
                                <span className="w-1.5 h-1.5 rounded-full bg-primary animate-pulse" />
                                <span>Active</span>
                              </span>
                            </div>
                          </div>
                        </div>
                      </div>

                      {/* User Settings Links */}
                      <div className="p-1.5 space-y-0.5">
                        <div className="px-2.5 py-1 text-[10px] font-mono font-semibold uppercase tracking-wider text-muted-foreground">
                          Developer Settings
                        </div>
                        <Link
                          to="/settings/tokens"
                          onClick={() => setIsUserMenuOpen(false)}
                          className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                        >
                          <div className="flex items-center gap-2.5">
                            <Key className="w-4 h-4 text-muted-foreground group-hover:text-primary transition-colors" />
                            <span>Personal Access Tokens</span>
                          </div>
                          <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">API</span>
                        </Link>
                        <Link
                          to="/settings/local-agents"
                          onClick={() => setIsUserMenuOpen(false)}
                          className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                        >
                          <div className="flex items-center gap-2.5">
                            <Laptop className="w-4 h-4 text-muted-foreground group-hover:text-primary transition-colors" />
                            <span>Local Agents</span>
                          </div>
                          <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">PC</span>
                        </Link>
                      </div>

                      {/* Appearance Theme Selector */}
                      <div className="p-2.5 space-y-1.5">
                        <div className="px-1 text-[10px] font-mono font-semibold uppercase tracking-wider text-muted-foreground">
                          Appearance
                        </div>
                        <div className="grid grid-cols-3 gap-1 p-1 rounded-xl bg-surface/80 border border-border/70" role="group" aria-label="Theme mode">
                          {(
                            [
                              { id: 'light', label: 'Light', Icon: Sun },
                              { id: 'dark', label: 'Dark', Icon: Moon },
                              { id: 'system', label: 'System', Icon: Monitor },
                            ] as const
                          ).map(({ id, label, Icon }) => {
                            const active = theme === id;
                            return (
                              <button
                                key={id}
                                type="button"
                                aria-pressed={active}
                                onClick={() => setTheme(id)}
                                className={`flex items-center justify-center gap-1 py-1.5 px-2 rounded-lg text-[11px] font-medium transition-[background-color,color,transform] duration-150 ease-[var(--ease-out)] active:scale-[0.97] cursor-pointer ${
                                  active
                                    ? 'bg-primary text-primary-foreground shadow-sm font-semibold'
                                    : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/70'
                                }`}
                              >
                                <Icon className="w-3 h-3" />
                                <span>{label}</span>
                              </button>
                            );
                          })}
                        </div>
                      </div>

                      {/* Navigation Quick Links (for Admins) */}
                      {user.roles?.includes('ROLE_ADMIN') && (
                        <div className="p-1.5 space-y-0.5">
                          <div className="px-2.5 py-1 text-[10px] font-mono font-semibold uppercase tracking-wider text-muted-foreground">
                            Admin Console
                          </div>
                          <Link
                            to="/admin/users"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <Users className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                              <span>User Directory</span>
                            </div>
                            <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Manage</span>
                          </Link>
                          <Link
                            to="/admin/projects"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <FolderKanban className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                              <span>Project Governance</span>
                            </div>
                            <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Ownership</span>
                          </Link>
                          <Link
                            to="/admin/audit"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <History className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                              <span>Audit Log Explorer</span>
                            </div>
                            <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Security</span>
                          </Link>
                          <Link
                            to="/admin/maintenance"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <HardDrive className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                              <span>Workspace Maintenance</span>
                            </div>
                            <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Storage</span>
                          </Link>
                          <Link
                            to="/admin/email-settings"
                            onClick={() => setIsUserMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                          >
                            <div className="flex items-center gap-2.5">
                              <Mail className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                              <span>Email Settings</span>
                            </div>
                            <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">SMTP</span>
                          </Link>
                          {user.roles?.includes('ROLE_DEV_ADMIN') && (
                            <>
                              <div className="pt-2 px-2.5 py-1 text-[10px] font-mono font-semibold uppercase tracking-wider text-muted-foreground border-t border-border/40 mt-1">
                                Dev Admin Console
                              </div>
                              <Link
                                to="/admin/logs"
                                onClick={() => setIsUserMenuOpen(false)}
                                className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                                title="Application Log Explorer"
                              >
                                <div className="flex items-center gap-2.5">
                                  <Terminal className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                                  <span>Application Log Explorer</span>
                                </div>
                                <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Observability</span>
                              </Link>
                              <Link
                                to="/admin/metrics"
                                onClick={() => setIsUserMenuOpen(false)}
                                className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                                title="System Health & Metrics"
                              >
                                <div className="flex items-center gap-2.5">
                                  <Activity className="w-4 h-4 text-muted-foreground group-hover:text-purple-400 transition-colors" />
                                  <span>System Health & Metrics</span>
                                </div>
                                <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Actuator</span>
                              </Link>
                              <Link
                                to="/admin/portainer"
                                onClick={() => setIsUserMenuOpen(false)}
                                className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                                title="Portainer Docker Fleet Management"
                              >
                                <div className="flex items-center gap-2.5">
                                  <Box className="w-4 h-4 text-muted-foreground group-hover:text-sky-400 transition-colors" />
                                  <span>Docker Management</span>
                                </div>
                                <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Fleet</span>
                              </Link>
                              <Link
                                to="/admin/architecture"
                                onClick={() => setIsUserMenuOpen(false)}
                                className="flex items-center justify-between px-2.5 py-2 rounded-xl text-xs text-muted-foreground hover:text-foreground hover:bg-surface-raised/80 transition-colors group"
                                title="Explore system design, components, execution flows, and engineering decisions."
                              >
                                <div className="flex items-center gap-2.5">
                                  <Compass className="w-4 h-4 text-muted-foreground group-hover:text-primary transition-colors" />
                                  <span>Architecture Guide</span>
                                </div>
                                <span className="text-[10px] font-mono text-muted-foreground/60 group-hover:text-muted-foreground">Engineering</span>
                              </Link>
                            </>
                          )}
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
                          className="w-full flex items-center justify-between px-2.5 py-2 rounded-xl text-xs font-medium text-muted-foreground hover:text-destructive hover:bg-destructive/10 border border-transparent hover:border-destructive/20 transition-all cursor-pointer group"
                          title="Sign Out"
                          aria-label="Sign Out"
                        >
                          <div className="flex items-center gap-2.5">
                            <LogOut className="w-4 h-4 text-muted-foreground group-hover:text-destructive transition-colors" />
                            <span className="font-semibold">Sign Out</span>
                          </div>
                          <span className="text-[10px] text-muted-foreground group-hover:text-destructive/80 font-mono">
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

import React, { useState, useEffect, useContext } from 'react';
import { useParams, useNavigate, Link, useSearchParams } from 'react-router-dom';
import {
  ArrowLeft,
  FolderOpen,
  Calendar,
  HardDrive,
  FileCode,
  Folder,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  Info,
  Target,
  Layers,
  ListChecks,
  History,
  Compass,
  Radio,
  FolderKanban,
  GitBranch as GitBranchIcon,
  Users,
  Key,
  Database,
  Activity,
  Sparkles,
} from 'lucide-react';
import { api } from '../api/client';
import { getUserFriendlyError } from '../utils/errorHandler';
import { ProjectDetails } from '../types';
import { ObjectRepositorySection } from '../components/objects/ObjectRepositorySection';
import { TestCaseListSection } from '../components/tests/TestCaseListSection';
import { ComponentLibrarySection } from '../components/tests/ComponentLibrarySection';
import { ExecutionHistorySection } from '../components/execution/ExecutionHistorySection';
import { WebSpySection } from '../components/spy/WebSpySection';
import { WebRecorderSection } from '../components/recorder/WebRecorderSection';
import { TestSuiteListSection } from '../components/suites/TestSuiteListSection';
import { GitCollaborationSection } from '../components/git/GitCollaborationSection';
import { ProjectMembersSection } from '../components/projects/ProjectMembersSection';
import { ServiceAccountsSection } from '../components/projects/ServiceAccountsSection';
import { DatasetManagementSection } from '../components/data/DatasetManagementSection';
import { ProjectResourcesSection } from '../components/resources/ProjectResourcesSection';
import { TraceViewerSection } from '../components/trace/TraceViewerSection';
import { ExecutionAnalyticsSection } from '../components/analytics/ExecutionAnalyticsSection';
import { SelfHealingSection } from '../components/healing/SelfHealingSection';
import { fetchHealingSummary } from '../api/healing';
import { InAppLayoutContext } from '../components/layout/AppLayout';
import { ds, TopCardHighlight } from '../styles/design-system';

type TabType = 'overview' | 'objects' | 'healing' | 'spy' | 'recorder' | 'tests' | 'components' | 'suites' | 'data' | 'resources' | 'executions' | 'analytics' | 'traces' | 'git' | 'structure' | 'members' | 'service-accounts';

export const ProjectWorkspacePage: React.FC = () => {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const inAppLayout = useContext(InAppLayoutContext);

  const [project, setProject] = useState<ProjectDetails | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const urlTab = searchParams.get('tab') as TabType | null;
  const [activeTab, setActiveTabState] = useState<TabType>(urlTab || 'objects');
  const [pendingHealingCount, setPendingHealingCount] = useState<number>(0);
  const [healingObjectId, setHealingObjectId] = useState<string | null>(searchParams.get('objectId'));
  const [healingProposalId, setHealingProposalId] = useState<string | null>(searchParams.get('proposalId'));

  useEffect(() => {
    if (urlTab) {
      setActiveTabState(urlTab);
    }
  }, [urlTab]);

  const setActiveTab = (tab: TabType) => {
    setActiveTabState(tab);
    setSearchParams({ tab });
  };

  const fetchProjectDetails = async () => {
    if (!id) return;
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.getProject(id);
      setProject(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(
          err,
          'Unable to load project details. Please refresh or return to Projects.',
          'ProjectWorkspacePage.loadProject',
        ),
      );
    } finally {
      setIsLoading(false);
    }
  };

  const refreshHealingSummaryCount = async (projectId: string) => {
    try {
      const sum = await fetchHealingSummary(projectId);
      setPendingHealingCount((sum.pendingApproval ?? 0) + (sum.gitApplied ?? 0));
    } catch {
      // Non-blocking badge refresh
    }
  };

  useEffect(() => {
    fetchProjectDetails();
    if (id) {
      refreshHealingSummaryCount(id);
    }
  }, [id]);

  if (isLoading) {
    return (
      <div className="space-y-6 animate-pulse">
        <div className="h-6 bg-card/60 border border-border/60 rounded-md w-48" />
        <div className="h-36 bg-card/60 border border-border/60 rounded-xl" />
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="h-52 bg-card/60 border border-border/60 rounded-xl" />
          <div className="h-52 bg-card/60 border border-border/60 rounded-xl" />
        </div>
      </div>
    );
  }

  if (errorMessage || !project) {
    return (
      <div className="relative p-8 max-w-xl mx-auto rounded-2xl bg-card/85 backdrop-blur-xl border border-border text-center shadow-2xl">
        <TopCardHighlight />
        <AlertCircle className="w-12 h-12 text-destructive mx-auto mb-4" />
        <h2 className="text-xl font-bold text-foreground mb-2">Project Unavailable</h2>
        <p className="text-sm text-muted-foreground mb-6">
          {errorMessage || 'The requested project could not be found or has been unregistered.'}
        </p>
        <div className="flex items-center justify-center gap-3">
          <button
            onClick={() => navigate('/')}
            className={ds.button.secondary}
          >
            Back to Projects
          </button>
          <button
            onClick={fetchProjectDetails}
            className={ds.button.primary}
          >
            <RefreshCw className="w-4 h-4" />
            <span>Retry</span>
          </button>
        </div>
      </div>
    );
  }

  const standardExpectedFolders = [
    { name: 'objects', desc: 'Object Repository (Element Locators & Strategies)' },
    { name: 'tests', desc: 'Test Cases & Automated Sequences' },
    { name: 'suites', desc: 'Test Execution Suites & Schedules' },
    { name: 'data', desc: 'Data-driven Input Profiles (CSV / JSON)' },
    { name: 'keywords', desc: 'Custom Keywords & Action Extensions' },
    { name: 'reports', desc: 'Execution Traces & Generated Reports' },
    { name: '.automate', desc: 'OpenAutomate Local Project Cache & Memory' },
  ];

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Fallback Header and Tabs when rendered outside AppLayout (e.g. isolated unit tests) */}
      {!inAppLayout && (
        <>
          <div className="flex items-center gap-2 text-xs font-mono text-muted-foreground">
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 hover:text-foreground transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>PROJECTS</span>
            </Link>
            <span className="text-border">/</span>
            <span className="text-foreground font-semibold">{project.name}</span>
          </div>

          <div className={`p-6 ${ds.card.base}`}>
            <TopCardHighlight />
            <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4 pb-4 border-b border-border/70">
              <div className="flex items-start gap-3.5">
                <div className="p-3 rounded-xl bg-primary/10 text-primary border border-primary/20 shadow-[0_0_15px_-3px_var(--glow-primary)]">
                  <FolderOpen className="w-7 h-7" />
                </div>
                <div>
                  <div className="flex flex-wrap items-center gap-2.5">
                    <h1 className="text-2xl font-bold text-foreground tracking-tight">{project.name}</h1>
                    <span className="font-mono text-xs uppercase font-semibold px-2 py-0.5 rounded-md bg-primary/10 text-primary border border-primary/25">
                      {project.projectType}
                    </span>
                    {project.valid ? (
                      <span className="inline-flex items-center gap-1 font-mono text-xs px-2 py-0.5 rounded-md bg-emerald-500/10 text-emerald-400 border border-emerald-500/25">
                        <CheckCircle2 className="w-3 h-3" />
                        <span>Valid</span>
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 font-mono text-xs px-2 py-0.5 rounded-md bg-amber-500/10 text-amber-400 border border-amber-500/25">
                        <AlertCircle className="w-3 h-3" />
                        <span>Incomplete</span>
                      </span>
                    )}
                  </div>
                  <p className="mt-2 text-sm text-muted-foreground leading-relaxed max-w-2xl">
                    {project.description || 'No description provided.'}
                  </p>
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-4 text-xs text-muted-foreground">
              <div className="flex items-center gap-2">
                <HardDrive className="w-4 h-4 text-muted-foreground/70 flex-shrink-0" />
                <span>Filesystem Location:</span>
                <code className="px-2 py-1 bg-background/80 rounded-md border border-border text-foreground font-mono truncate">
                  {project.path}
                </code>
              </div>
              <div className="flex items-center gap-2">
                <Calendar className="w-4 h-4 text-muted-foreground/70 flex-shrink-0" />
                <span>Created:</span>
                <span className="text-foreground">{new Date(project.createdAt).toLocaleString()}</span>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-1 overflow-x-auto border-b border-border/80 pb-px">
            <button
              onClick={() => setActiveTab('objects')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'objects'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Target className="w-3.5 h-3.5" />
              <span>Object Repository</span>
            </button>
            <button
              onClick={() => {
                setHealingObjectId(null);
                setHealingProposalId(null);
                setActiveTab('healing');
              }}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'healing'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Sparkles className="w-3.5 h-3.5" />
              <span>Self-Healing</span>
              {pendingHealingCount > 0 && (
                <span className="px-1.5 py-0.2 rounded-full bg-amber-500/20 text-amber-700 dark:text-amber-300 text-[10px] font-mono font-semibold">
                  {pendingHealingCount}
                </span>
              )}
            </button>
            <button
              onClick={() => setActiveTab('spy')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'spy'
                  ? 'text-cyan border-cyan bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Compass className="w-3.5 h-3.5" />
              <span>Web Spy</span>
            </button>
            <button
              onClick={() => setActiveTab('recorder')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'recorder'
                  ? 'text-rose-400 border-rose-500 bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Radio className="w-3.5 h-3.5" />
              <span>Web Recorder</span>
            </button>
            <button
              onClick={() => setActiveTab('tests')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'tests'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <ListChecks className="w-3.5 h-3.5" />
              <span>Test Cases</span>
            </button>
            <button
              onClick={() => setActiveTab('components')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'components'
                  ? 'text-sky-400 border-sky-500 bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Components</span>
            </button>
            <button
              onClick={() => setActiveTab('suites')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'suites'
                  ? 'text-purple-400 border-purple-500 bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <FolderKanban className="w-3.5 h-3.5" />
              <span>Test Suites</span>
            </button>
            <button
              onClick={() => setActiveTab('data')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'data'
                  ? 'text-cyan border-cyan bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Database className="w-3.5 h-3.5" />
              <span>Data Manager</span>
            </button>
            <button
              onClick={() => setActiveTab('resources')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'resources'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Test Resources</span>
            </button>
            <button
              onClick={() => setActiveTab('executions')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'executions'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <History className="w-3.5 h-3.5" />
              <span>Executions</span>
            </button>
            <button
              onClick={() => setActiveTab('traces')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'traces'
                  ? 'text-cyan border-cyan bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Activity className="w-3.5 h-3.5" />
              <span>Trace Viewer</span>
            </button>
            <button
              onClick={() => setActiveTab('git')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'git'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <GitBranchIcon className="w-3.5 h-3.5" />
              <span>Git Collaboration</span>
            </button>
            <button
              onClick={() => setActiveTab('structure')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'structure'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Project Overview & Files</span>
            </button>
            <button
              onClick={() => setActiveTab('members')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'members'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Users className="w-3.5 h-3.5" />
              <span>Team Members</span>
            </button>
            <button
              onClick={() => setActiveTab('service-accounts')}
              className={`flex items-center gap-2 px-3.5 py-2 text-xs font-mono font-medium rounded-t-lg transition-all border-b-2 -mb-px ${
                activeTab === 'service-accounts'
                  ? 'text-primary border-primary bg-card/80 shadow-sm'
                  : 'text-muted-foreground border-transparent hover:text-foreground hover:bg-card/40'
              }`}
            >
              <Key className="w-3.5 h-3.5" />
              <span>Service Accounts</span>
            </button>
          </div>
        </>
      )}

      {/* Tab Contents */}
      {activeTab === 'overview' && (
        <div className="space-y-6 animate-fadeIn">
          {/* Main Project Overview Card */}
          <div className={`p-6 ${ds.card.base}`}>
            <TopCardHighlight />
            <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4 pb-4 border-b border-border/70">
              <div className="flex items-start gap-3.5">
                <div className="p-3 rounded-xl bg-primary/10 text-primary border border-primary/20 shadow-[0_0_15px_-3px_var(--glow-primary)]">
                  <FolderOpen className="w-7 h-7" />
                </div>
                <div>
                  <div className="flex flex-wrap items-center gap-2.5">
                    <h1 className="text-2xl font-bold text-foreground tracking-tight">{project.name}</h1>
                    <span className="font-mono text-xs uppercase font-semibold px-2 py-0.5 rounded-md bg-primary/10 text-primary border border-primary/25">
                      {project.projectType}
                    </span>
                    {project.valid ? (
                      <span className="inline-flex items-center gap-1 font-mono text-xs px-2 py-0.5 rounded-md bg-emerald-500/10 text-emerald-400 border border-emerald-500/25">
                        <CheckCircle2 className="w-3 h-3" />
                        <span>Valid Structure</span>
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 font-mono text-xs px-2 py-0.5 rounded-md bg-amber-500/10 text-amber-400 border border-amber-500/25">
                        <AlertCircle className="w-3 h-3" />
                        <span>Incomplete</span>
                      </span>
                    )}
                  </div>
                  <p className="mt-2 text-sm text-muted-foreground leading-relaxed max-w-2xl">
                    {project.description || 'No description provided.'}
                  </p>
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-4 text-xs text-muted-foreground">
              <div className="flex items-center gap-2">
                <HardDrive className="w-4 h-4 text-muted-foreground/70 flex-shrink-0" />
                <span>Filesystem Location:</span>
                <code className="px-2 py-1 bg-background/80 rounded-md border border-border text-foreground font-mono truncate">
                  {project.path}
                </code>
              </div>
              <div className="flex items-center gap-2">
                <Calendar className="w-4 h-4 text-muted-foreground/70 flex-shrink-0" />
                <span>Created:</span>
                <span className="text-foreground">{new Date(project.createdAt).toLocaleString()}</span>
              </div>
            </div>
          </div>

          {/* Quick Stats / Folders Checklist */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <div className={`p-6 ${ds.card.base}`}>
              <TopCardHighlight />
              <h2 className="text-sm font-mono uppercase tracking-wider text-foreground mb-4 flex items-center gap-2">
                <Folder className="w-4 h-4 text-primary" />
                <span>Standard Project Folders</span>
              </h2>
              <div className="space-y-2.5">
                {standardExpectedFolders.map((folder) => {
                  const exists = project.folders.includes(folder.name);
                  return (
                    <div
                      key={folder.name}
                      className="flex items-center justify-between p-3 rounded-lg bg-background/60 border border-border/70 hover:border-border transition-colors"
                    >
                      <div className="flex items-center gap-3">
                        <Folder className={`w-4 h-4 ${exists ? 'text-primary' : 'text-muted-foreground/50'}`} />
                        <div>
                          <span className="font-mono text-xs font-semibold text-foreground">{folder.name}/</span>
                          <p className="text-[11px] text-muted-foreground">{folder.desc}</p>
                        </div>
                      </div>
                      {exists ? (
                        <span className="flex items-center gap-1 font-mono text-[10.5px] font-semibold text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded-md border border-emerald-500/25">
                          <CheckCircle2 className="w-3 h-3" />
                          <span>Found</span>
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 font-mono text-[10.5px] font-semibold text-amber-400 bg-amber-500/10 px-2 py-0.5 rounded-md border border-amber-500/25">
                          <AlertCircle className="w-3 h-3" />
                          <span>Missing</span>
                        </span>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>

            <div className={`p-6 ${ds.card.base}`}>
              <TopCardHighlight />
              <h2 className="text-sm font-mono uppercase tracking-wider text-foreground mb-4 flex items-center gap-2">
                <FileCode className="w-4 h-4 text-primary" />
                <span>automate.yaml Descriptor</span>
              </h2>

              {project.descriptor ? (
                <div className="p-4 rounded-xl bg-background/80 font-mono text-xs text-foreground border border-border space-y-1 overflow-x-auto shadow-inner">
                  <div className="text-muted-foreground/60"># OpenAutomate Project Descriptor</div>
                  <div><span className="text-primary font-semibold">schemaVersion</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.schemaVersion}"</span></div>
                  <div><span className="text-primary font-semibold">name</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.name}"</span></div>
                  {project.descriptor.description && (
                    <div><span className="text-primary font-semibold">description</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.description}"</span></div>
                  )}
                  <div><span className="text-primary font-semibold">projectType</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.projectType}"</span></div>
                  <div><span className="text-primary font-semibold">createdAt</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.createdAt}"</span></div>
                </div>
              ) : (
                <div className="p-6 text-center rounded-xl bg-background/80 border border-border text-muted-foreground text-sm">
                  <AlertCircle className="w-6 h-6 text-amber-400 mx-auto mb-2" />
                  <p>automate.yaml was not found or could not be parsed.</p>
                </div>
              )}

              <div className="mt-4 p-3 rounded-lg bg-background/50 border border-border/70 text-xs text-muted-foreground">
                <span className="font-semibold text-foreground font-mono">Descriptor Location: </span>
                <code className="text-primary font-mono">{project.path}/automate.yaml</code>
              </div>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'objects' && (
        <ObjectRepositorySection
          projectId={project.id}
          onOpenWebSpy={() => setActiveTab('spy')}
          onOpenHealingForObject={(objectId) => {
            setHealingProposalId(null);
            setHealingObjectId(objectId);
            setActiveTab('healing');
          }}
        />
      )}

      {activeTab === 'healing' && (
        <SelfHealingSection
          projectId={project.id}
          canWrite={(project as unknown as { myRole?: string }).myRole !== 'VIEWER'}
          initialObjectId={healingObjectId}
          initialProposalId={healingProposalId}
          onObjectUpdated={() => refreshHealingSummaryCount(project.id)}
          onNavigateToObject={() => setActiveTab('objects')}
        />
      )}

      {activeTab === 'spy' && (
        <WebSpySection
          projectId={project.id}
          onObjectSaved={() => {
            // Automatically refresh or notify
          }}
        />
      )}

      {activeTab === 'recorder' && (
        <WebRecorderSection
          projectId={project.id}
          onTestCaseSaved={(_tc) => {
            setActiveTab('tests');
          }}
        />
      )}

      {activeTab === 'tests' && (
        <TestCaseListSection
          projectId={project.id}
          onOpenWebRecorder={() => setActiveTab('recorder')}
        />
      )}

      {activeTab === 'components' && (
        <ComponentLibrarySection projectId={project.id} />
      )}

      {activeTab === 'suites' && (
        <TestSuiteListSection projectId={project.id} />
      )}

      {activeTab === 'executions' && (
        <ExecutionHistorySection projectId={project.id} />
      )}

      {activeTab === 'analytics' && (
        <div className="animate-fadeIn">
          <ExecutionAnalyticsSection
            projectId={project.id}
            onNavigateToTab={(tab) => setActiveTab(tab as TabType)}
          />
        </div>
      )}

      {activeTab === 'traces' && (
        <TraceViewerSection projectId={project.id} />
      )}

      {activeTab === 'git' && (
        <GitCollaborationSection projectId={project.id} />
      )}

      {activeTab === 'structure' && (
        <div className="space-y-6 animate-fadeIn">
          {/* Stage 1 Notice */}
          <div className="p-4 rounded-xl bg-primary/10 border border-primary/20 text-foreground text-xs flex items-start gap-3 shadow-[0_0_20px_-5px_var(--glow-primary)]">
            <Info className="w-5 h-5 flex-shrink-0 text-primary mt-0.5" />
            <div>
              <p className="font-mono text-xs font-semibold text-primary uppercase tracking-wider">Stage 1: Project Management Active</p>
              <p className="mt-1 text-muted-foreground leading-relaxed">
                The project structure and descriptor have been verified on disk. In upcoming stages, this workspace will house the Visual Test Case Editor and Playwright Test Runner.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Project Filesystem Structure Checklist */}
            <div className={`p-6 ${ds.card.base}`}>
              <TopCardHighlight />
              <h2 className="text-sm font-mono uppercase tracking-wider text-foreground mb-4 flex items-center gap-2">
                <Folder className="w-4 h-4 text-primary" />
                <span>Standard Project Folders</span>
              </h2>
              <div className="space-y-2.5">
                {standardExpectedFolders.map((folder) => {
                  const exists = project.folders.includes(folder.name);
                  return (
                    <div
                      key={folder.name}
                      className="flex items-center justify-between p-3 rounded-lg bg-background/60 border border-border/70 hover:border-border transition-colors"
                    >
                      <div className="flex items-center gap-3">
                        <Folder className={`w-4 h-4 ${exists ? 'text-primary' : 'text-muted-foreground/50'}`} />
                        <div>
                          <span className="font-mono text-xs font-semibold text-foreground">{folder.name}/</span>
                          <p className="text-[11px] text-muted-foreground">{folder.desc}</p>
                        </div>
                      </div>
                      {exists ? (
                        <span className="flex items-center gap-1 font-mono text-[10.5px] font-semibold text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded-md border border-emerald-500/25">
                          <CheckCircle2 className="w-3 h-3" />
                          <span>Found</span>
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 font-mono text-[10.5px] font-semibold text-amber-400 bg-amber-500/10 px-2 py-0.5 rounded-md border border-amber-500/25">
                          <AlertCircle className="w-3 h-3" />
                          <span>Missing</span>
                        </span>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>

            {/* automate.yaml Descriptor View */}
            <div className={`p-6 ${ds.card.base}`}>
              <TopCardHighlight />
              <h2 className="text-sm font-mono uppercase tracking-wider text-foreground mb-4 flex items-center gap-2">
                <FileCode className="w-4 h-4 text-primary" />
                <span>automate.yaml Descriptor</span>
              </h2>

              {project.descriptor ? (
                <div className="p-4 rounded-xl bg-background/80 font-mono text-xs text-foreground border border-border space-y-1 overflow-x-auto shadow-inner">
                  <div className="text-muted-foreground/60"># OpenAutomate Project Descriptor</div>
                  <div><span className="text-primary font-semibold">schemaVersion</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.schemaVersion}"</span></div>
                  <div><span className="text-primary font-semibold">name</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.name}"</span></div>
                  {project.descriptor.description && (
                    <div><span className="text-primary font-semibold">description</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.description}"</span></div>
                  )}
                  <div><span className="text-primary font-semibold">projectType</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.projectType}"</span></div>
                  <div><span className="text-primary font-semibold">createdAt</span>: <span className="text-amber-700 dark:text-amber-300">"{project.descriptor.createdAt}"</span></div>
                </div>
              ) : (
                <div className="p-6 text-center rounded-xl bg-background/80 border border-border text-muted-foreground text-sm">
                  <AlertCircle className="w-6 h-6 text-amber-400 mx-auto mb-2" />
                  <p>automate.yaml was not found or could not be parsed.</p>
                </div>
              )}

              <div className="mt-4 p-3 rounded-lg bg-background/50 border border-border/70 text-xs text-muted-foreground">
                <span className="font-semibold text-foreground font-mono">Descriptor Location: </span>
                <code className="text-primary font-mono">{project.path}/automate.yaml</code>
              </div>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'data' && (
        <div className="animate-fadeIn h-full">
          <DatasetManagementSection projectId={project.id} />
        </div>
      )}

      {activeTab === 'resources' && (
        <div className="animate-fadeIn">
          <ProjectResourcesSection projectId={project.id} />
        </div>
      )}

      {activeTab === 'members' && (
        <div className="animate-fadeIn">
          <ProjectMembersSection projectId={project.id} />
        </div>
      )}

      {activeTab === 'service-accounts' && (
        <div className="animate-fadeIn">
          <ServiceAccountsSection projectId={project.id} />
        </div>
      )}
    </div>
  );
};

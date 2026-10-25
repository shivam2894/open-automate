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
} from 'lucide-react';
import { api, ApiClientError } from '../api/client';
import { ProjectDetails } from '../types';
import { ObjectRepositorySection } from '../components/objects/ObjectRepositorySection';
import { TestCaseListSection } from '../components/tests/TestCaseListSection';
import { ExecutionHistorySection } from '../components/execution/ExecutionHistorySection';
import { WebSpySection } from '../components/spy/WebSpySection';
import { WebRecorderSection } from '../components/recorder/WebRecorderSection';
import { TestSuiteListSection } from '../components/suites/TestSuiteListSection';
import { GitCollaborationSection } from '../components/git/GitCollaborationSection';
import { ProjectMembersSection } from '../components/projects/ProjectMembersSection';
import { ServiceAccountsSection } from '../components/projects/ServiceAccountsSection';
import { DatasetManagementSection } from '../components/data/DatasetManagementSection';
import { TraceViewerSection } from '../components/trace/TraceViewerSection';
import { ExecutionAnalyticsSection } from '../components/analytics/ExecutionAnalyticsSection';
import { InAppLayoutContext } from '../components/layout/AppLayout';

type TabType = 'overview' | 'objects' | 'spy' | 'recorder' | 'tests' | 'suites' | 'data' | 'executions' | 'analytics' | 'traces' | 'git' | 'structure' | 'members' | 'service-accounts';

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
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to load project details');
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchProjectDetails();
  }, [id]);

  if (isLoading) {
    return (
      <div className="space-y-6 animate-pulse">
        <div className="h-6 bg-slate-800 rounded w-48" />
        <div className="h-32 bg-slate-800 rounded-xl" />
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="h-48 bg-slate-800 rounded-xl" />
          <div className="h-48 bg-slate-800 rounded-xl" />
        </div>
      </div>
    );
  }

  if (errorMessage || !project) {
    return (
      <div className="p-8 max-w-xl mx-auto rounded-2xl bg-slate-800/80 border border-slate-700 text-center">
        <AlertCircle className="w-12 h-12 text-red-400 mx-auto mb-4" />
        <h2 className="text-xl font-bold text-white mb-2">Project Unavailable</h2>
        <p className="text-sm text-slate-300 mb-6">
          {errorMessage || 'The requested project could not be found or has been unregistered.'}
        </p>
        <div className="flex items-center justify-center gap-3">
          <button
            onClick={() => navigate('/')}
            className="px-4 py-2 bg-slate-700 hover:bg-slate-600 text-slate-200 text-sm font-medium rounded-lg transition-colors"
          >
            Back to Projects
          </button>
          <button
            onClick={fetchProjectDetails}
            className="flex items-center gap-2 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white text-sm font-medium rounded-lg transition-colors"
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
          <div className="flex items-center gap-3 text-xs text-slate-400">
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 hover:text-white transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Projects</span>
            </Link>
            <span>/</span>
            <span className="text-slate-200 font-medium">{project.name}</span>
          </div>

          <div className="p-6 rounded-2xl bg-slate-800/90 border border-slate-700/80 shadow-lg">
            <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4 pb-4 border-b border-slate-700/60">
              <div className="flex items-start gap-3.5">
                <div className="p-3 rounded-xl bg-brand-500/10 text-brand-400 border border-brand-500/20">
                  <FolderOpen className="w-7 h-7" />
                </div>
                <div>
                  <div className="flex items-center gap-3">
                    <h1 className="text-2xl font-bold text-white tracking-tight">{project.name}</h1>
                    <span className="text-xs uppercase font-bold tracking-wider px-2 py-0.5 rounded bg-brand-500/10 text-brand-300 border border-brand-500/20">
                      {project.projectType}
                    </span>
                    {project.valid ? (
                      <span className="inline-flex items-center gap-1 text-xs px-2 py-0.5 rounded bg-emerald-500/10 text-emerald-300 border border-emerald-500/20">
                        <CheckCircle2 className="w-3 h-3" />
                        <span>Valid</span>
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-xs px-2 py-0.5 rounded bg-amber-500/10 text-amber-300 border border-amber-500/20">
                        <AlertCircle className="w-3 h-3" />
                        <span>Incomplete</span>
                      </span>
                    )}
                  </div>
                  <p className="mt-1.5 text-sm text-slate-300 leading-relaxed max-w-2xl">
                    {project.description || 'No description provided.'}
                  </p>
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-4 text-xs text-slate-300">
              <div className="flex items-center gap-2">
                <HardDrive className="w-4 h-4 text-slate-500 flex-shrink-0" />
                <span className="text-slate-400">Filesystem Location:</span>
                <code className="px-2 py-1 bg-slate-900 rounded border border-slate-700/60 text-slate-200 truncate">
                  {project.path}
                </code>
              </div>
              <div className="flex items-center gap-2">
                <Calendar className="w-4 h-4 text-slate-500 flex-shrink-0" />
                <span className="text-slate-400">Created:</span>
                <span>{new Date(project.createdAt).toLocaleString()}</span>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 border-b border-slate-700/80 pb-px">
            <button
              onClick={() => setActiveTab('objects')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'objects'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Target className="w-4 h-4" />
              <span>Object Repository</span>
            </button>
            <button
              onClick={() => setActiveTab('spy')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'spy'
                  ? 'text-teal-400 border-teal-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Compass className="w-4 h-4" />
              <span>Web Spy</span>
            </button>
            <button
              onClick={() => setActiveTab('recorder')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'recorder'
                  ? 'text-rose-400 border-rose-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Radio className="w-4 h-4" />
              <span>Web Recorder</span>
            </button>
            <button
              onClick={() => setActiveTab('tests')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'tests'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <ListChecks className="w-4 h-4" />
              <span>Test Cases</span>
            </button>
            <button
              onClick={() => setActiveTab('suites')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'suites'
                  ? 'text-purple-400 border-purple-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <FolderKanban className="w-4 h-4" />
              <span>Test Suites</span>
            </button>
            <button
              onClick={() => setActiveTab('data')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'data'
                  ? 'text-indigo-400 border-indigo-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Database className="w-4 h-4" />
              <span>Data Manager</span>
            </button>
            <button
              onClick={() => setActiveTab('executions')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'executions'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <History className="w-4 h-4" />
              <span>Executions</span>
            </button>
            <button
              onClick={() => setActiveTab('traces')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'traces'
                  ? 'text-indigo-400 border-indigo-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Activity className="w-4 h-4" />
              <span>Trace Viewer</span>
            </button>
            <button
              onClick={() => setActiveTab('git')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'git'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <GitBranchIcon className="w-4 h-4" />
              <span>Git Collaboration</span>
            </button>
            <button
              onClick={() => setActiveTab('structure')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'structure'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Layers className="w-4 h-4" />
              <span>Project Overview & Files</span>
            </button>
            <button
              onClick={() => setActiveTab('members')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'members'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Users className="w-4 h-4" />
              <span>Team Members</span>
            </button>
            <button
              onClick={() => setActiveTab('service-accounts')}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold rounded-t-xl transition-colors border-b-2 -mb-px ${
                activeTab === 'service-accounts'
                  ? 'text-brand-400 border-brand-500 bg-slate-800/80'
                  : 'text-slate-400 border-transparent hover:text-slate-200 hover:bg-slate-800/40'
              }`}
            >
              <Key className="w-4 h-4" />
              <span>Service Accounts</span>
            </button>
          </div>
        </>
      )}

      {/* Tab Contents */}
      {activeTab === 'overview' && (
        <div className="space-y-6 animate-fadeIn">
          {/* Main Project Overview Card */}
          <div className="p-6 rounded-2xl bg-slate-800/90 border border-slate-700/80 shadow-lg">
            <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4 pb-4 border-b border-slate-700/60">
              <div className="flex items-start gap-3.5">
                <div className="p-3 rounded-xl bg-brand-500/10 text-brand-400 border border-brand-500/20">
                  <FolderOpen className="w-7 h-7" />
                </div>
                <div>
                  <div className="flex items-center gap-3">
                    <h1 className="text-2xl font-bold text-white tracking-tight">{project.name}</h1>
                    <span className="text-xs uppercase font-bold tracking-wider px-2 py-0.5 rounded bg-brand-500/10 text-brand-300 border border-brand-500/20">
                      {project.projectType}
                    </span>
                    {project.valid ? (
                      <span className="inline-flex items-center gap-1 text-xs px-2 py-0.5 rounded bg-emerald-500/10 text-emerald-300 border border-emerald-500/20">
                        <CheckCircle2 className="w-3 h-3" />
                        <span>Valid Structure</span>
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-xs px-2 py-0.5 rounded bg-amber-500/10 text-amber-300 border border-amber-500/20">
                        <AlertCircle className="w-3 h-3" />
                        <span>Incomplete</span>
                      </span>
                    )}
                  </div>
                  <p className="mt-1.5 text-sm text-slate-300 leading-relaxed max-w-2xl">
                    {project.description || 'No description provided.'}
                  </p>
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-4 text-xs text-slate-300">
              <div className="flex items-center gap-2">
                <HardDrive className="w-4 h-4 text-slate-500 flex-shrink-0" />
                <span className="text-slate-400">Filesystem Location:</span>
                <code className="px-2 py-1 bg-slate-900 rounded border border-slate-700/60 text-slate-200 truncate">
                  {project.path}
                </code>
              </div>
              <div className="flex items-center gap-2">
                <Calendar className="w-4 h-4 text-slate-500 flex-shrink-0" />
                <span className="text-slate-400">Created:</span>
                <span>{new Date(project.createdAt).toLocaleString()}</span>
              </div>
            </div>
          </div>

          {/* Quick Stats / Folders Checklist */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <div className="p-6 rounded-2xl bg-slate-800/60 border border-slate-700/70">
              <h2 className="text-base font-semibold text-white mb-4 flex items-center gap-2">
                <Folder className="w-5 h-5 text-brand-400" />
                <span>Standard Project Folders</span>
              </h2>
              <div className="space-y-3">
                {standardExpectedFolders.map((folder) => {
                  const exists = project.folders.includes(folder.name);
                  return (
                    <div
                      key={folder.name}
                      className="flex items-center justify-between p-3 rounded-lg bg-slate-900/60 border border-slate-700/50"
                    >
                      <div className="flex items-center gap-3">
                        <Folder className={`w-4 h-4 ${exists ? 'text-brand-400' : 'text-slate-600'}`} />
                        <div>
                          <span className="font-mono text-sm font-medium text-slate-200">{folder.name}/</span>
                          <p className="text-xs text-slate-400">{folder.desc}</p>
                        </div>
                      </div>
                      {exists ? (
                        <span className="flex items-center gap-1 text-[11px] font-medium text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded border border-emerald-500/20">
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Found</span>
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 text-[11px] font-medium text-amber-400 bg-amber-500/10 px-2 py-0.5 rounded border border-amber-500/20">
                          <AlertCircle className="w-3.5 h-3.5" />
                          <span>Missing</span>
                        </span>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>

            <div className="p-6 rounded-2xl bg-slate-800/60 border border-slate-700/70">
              <h2 className="text-base font-semibold text-white mb-4 flex items-center gap-2">
                <FileCode className="w-5 h-5 text-brand-400" />
                <span>automate.yaml Descriptor</span>
              </h2>

              {project.descriptor ? (
                <div className="p-4 rounded-xl bg-slate-950 font-mono text-xs text-slate-300 border border-slate-800 space-y-1 overflow-x-auto">
                  <div className="text-slate-500"># OpenAutomate Project Descriptor</div>
                  <div><span className="text-brand-400">schemaVersion</span>: <span className="text-amber-300">"{project.descriptor.schemaVersion}"</span></div>
                  <div><span className="text-brand-400">name</span>: <span className="text-amber-300">"{project.descriptor.name}"</span></div>
                  {project.descriptor.description && (
                    <div><span className="text-brand-400">description</span>: <span className="text-amber-300">"{project.descriptor.description}"</span></div>
                  )}
                  <div><span className="text-brand-400">projectType</span>: <span className="text-amber-300">"{project.descriptor.projectType}"</span></div>
                  <div><span className="text-brand-400">createdAt</span>: <span className="text-amber-300">"{project.descriptor.createdAt}"</span></div>
                </div>
              ) : (
                <div className="p-6 text-center rounded-xl bg-slate-900 border border-slate-800 text-slate-400 text-sm">
                  <AlertCircle className="w-6 h-6 text-amber-400 mx-auto mb-2" />
                  <p>automate.yaml was not found or could not be parsed.</p>
                </div>
              )}

              <div className="mt-4 p-3 rounded-lg bg-slate-900/40 border border-slate-700/40 text-xs text-slate-400">
                <span className="font-semibold text-slate-300">Descriptor Location: </span>
                <code className="text-slate-300">{project.path}/automate.yaml</code>
              </div>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'objects' && (
        <ObjectRepositorySection
          projectId={project.id}
          onOpenWebSpy={() => setActiveTab('spy')}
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
          <div className="p-4 rounded-xl bg-brand-950/40 border border-brand-800/40 text-brand-200 text-xs flex items-start gap-3">
            <Info className="w-5 h-5 flex-shrink-0 text-brand-400 mt-0.5" />
            <div>
              <p className="font-semibold text-white">Stage 1: Project Management Active</p>
              <p className="mt-0.5 text-brand-300/80 leading-relaxed">
                The project structure and descriptor have been verified on disk. In upcoming stages, this workspace will house the Visual Test Case Editor and Playwright Test Runner.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Project Filesystem Structure Checklist */}
            <div className="p-6 rounded-2xl bg-slate-800/60 border border-slate-700/70">
              <h2 className="text-base font-semibold text-white mb-4 flex items-center gap-2">
                <Folder className="w-5 h-5 text-brand-400" />
                <span>Standard Project Folders</span>
              </h2>
              <div className="space-y-3">
                {standardExpectedFolders.map((folder) => {
                  const exists = project.folders.includes(folder.name);
                  return (
                    <div
                      key={folder.name}
                      className="flex items-center justify-between p-3 rounded-lg bg-slate-900/60 border border-slate-700/50"
                    >
                      <div className="flex items-center gap-3">
                        <Folder className={`w-4 h-4 ${exists ? 'text-brand-400' : 'text-slate-600'}`} />
                        <div>
                          <span className="font-mono text-sm font-medium text-slate-200">{folder.name}/</span>
                          <p className="text-xs text-slate-400">{folder.desc}</p>
                        </div>
                      </div>
                      {exists ? (
                        <span className="flex items-center gap-1 text-[11px] font-medium text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded border border-emerald-500/20">
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Found</span>
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 text-[11px] font-medium text-amber-400 bg-amber-500/10 px-2 py-0.5 rounded border border-amber-500/20">
                          <AlertCircle className="w-3.5 h-3.5" />
                          <span>Missing</span>
                        </span>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>

            {/* automate.yaml Descriptor View */}
            <div className="p-6 rounded-2xl bg-slate-800/60 border border-slate-700/70">
              <h2 className="text-base font-semibold text-white mb-4 flex items-center gap-2">
                <FileCode className="w-5 h-5 text-brand-400" />
                <span>automate.yaml Descriptor</span>
              </h2>

              {project.descriptor ? (
                <div className="p-4 rounded-xl bg-slate-950 font-mono text-xs text-slate-300 border border-slate-800 space-y-1 overflow-x-auto">
                  <div className="text-slate-500"># OpenAutomate Project Descriptor</div>
                  <div><span className="text-brand-400">schemaVersion</span>: <span className="text-amber-300">"{project.descriptor.schemaVersion}"</span></div>
                  <div><span className="text-brand-400">name</span>: <span className="text-amber-300">"{project.descriptor.name}"</span></div>
                  {project.descriptor.description && (
                    <div><span className="text-brand-400">description</span>: <span className="text-amber-300">"{project.descriptor.description}"</span></div>
                  )}
                  <div><span className="text-brand-400">projectType</span>: <span className="text-amber-300">"{project.descriptor.projectType}"</span></div>
                  <div><span className="text-brand-400">createdAt</span>: <span className="text-amber-300">"{project.descriptor.createdAt}"</span></div>
                </div>
              ) : (
                <div className="p-6 text-center rounded-xl bg-slate-900 border border-slate-800 text-slate-400 text-sm">
                  <AlertCircle className="w-6 h-6 text-amber-400 mx-auto mb-2" />
                  <p>automate.yaml was not found or could not be parsed.</p>
                </div>
              )}

              <div className="mt-4 p-3 rounded-lg bg-slate-900/40 border border-slate-700/40 text-xs text-slate-400">
                <span className="font-semibold text-slate-300">Descriptor Location: </span>
                <code className="text-slate-300">{project.path}/automate.yaml</code>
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

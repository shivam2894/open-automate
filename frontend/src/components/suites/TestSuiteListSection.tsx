import React, { useState, useEffect, useMemo } from 'react';
import {
  FolderKanban,
  Plus,
  Search,
  Filter,
  Trash2,
  Edit2,
  Copy,
  Tag,
  AlertCircle,
  CheckCircle2,
  RefreshCw,
  Play,
  ShieldCheck,
  ShieldAlert,
  History,
  Globe,
  Layers,
  Settings,
  Users,
  Clock,
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import { TestSuite, SuiteExecutionResult } from '../../types';
import { TestSuiteEditorModal } from './TestSuiteEditorModal';
import { SuiteExecutionModal } from './SuiteExecutionModal';
import { ScheduleManagementModal } from './ScheduleManagementModal';
import { ConfirmModal } from '../common/ConfirmModal';
import { ExecutionSettingsModal } from '../execution/ExecutionSettingsModal';
import {
  ExecutionSettings,
  loadExecutionSettings,
  saveExecutionSettings,
  toSuiteExecutionPayload,
} from '../../utils/executionSettings';

interface TestSuiteListSectionProps {
  projectId: string;
}

export const TestSuiteListSection: React.FC<TestSuiteListSectionProps> = ({ projectId }) => {
  const [suites, setSuites] = useState<TestSuite[]>([]);
  const [executions, setExecutions] = useState<SuiteExecutionResult[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState('');
  const [selectedTag, setSelectedTag] = useState<string>('ALL');

  // Modal states
  const [isEditorOpen, setIsEditorOpen] = useState(false);
  const [editingSuiteId, setEditingSuiteId] = useState<string | null>(null);

  // Deletion modal state
  const [suiteToDelete, setSuiteToDelete] = useState<TestSuite | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);

  // Execution modal state
  const [activeSuiteId, setActiveSuiteId] = useState<string | null>(null);
  const [activeExecutionId, setActiveExecutionId] = useState<string | null>(null);
  const [isExecutingId, setIsExecutingId] = useState<string | null>(null);

  // Show history drawer
  const [showHistory, setShowHistory] = useState(false);

  // Stage 9E: Schedules modal state
  const [isScheduleModalOpen, setIsScheduleModalOpen] = useState(false);
  const [selectedScheduleSuiteId, setSelectedScheduleSuiteId] = useState<string | null>(null);

  const handleOpenSchedules = (suiteId?: string) => {
    setSelectedScheduleSuiteId(suiteId || null);
    setIsScheduleModalOpen(true);
  };

  // Execution & Evidence Settings (Stage 8.1)
  const [executionSettings, setExecutionSettings] = useState<ExecutionSettings>(() => loadExecutionSettings());
  const [isSettingsOpen, setIsSettingsOpen] = useState(false);

  const handleSettingsChange = (newSettings: ExecutionSettings) => {
    setExecutionSettings(newSettings);
    saveExecutionSettings(newSettings);
  };

  const fetchData = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const [suitesData, execsData] = await Promise.all([
        api.listTestSuites(projectId),
        api.listAllProjectSuiteExecutions(projectId).catch(() => []),
      ]);
      setSuites(suitesData);
      setExecutions(execsData);
    } catch (err: any) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage(err.message || 'Failed to load test suites');
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
  }, [projectId]);

  // Extract all distinct tags across suites
  const availableTags = useMemo(() => {
    const tagSet = new Set<string>();
    suites.forEach((s) => s.tags?.forEach((t) => tagSet.add(t)));
    return Array.from(tagSet).sort();
  }, [suites]);

  // Filtered suites
  const filteredSuites = useMemo(() => {
    return suites.filter((s) => {
      const matchesSearch =
        searchQuery === '' ||
        s.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        (s.description && s.description.toLowerCase().includes(searchQuery.toLowerCase())) ||
        s.id.toLowerCase().includes(searchQuery.toLowerCase());

      const matchesTag =
        selectedTag === 'ALL' || (s.tags && s.tags.includes(selectedTag));

      return matchesSearch && matchesTag;
    });
  }, [suites, searchQuery, selectedTag]);

  // Find latest execution for each suite
  const latestExecutionBySuite = useMemo(() => {
    const map = new Map<string, SuiteExecutionResult>();
    executions.forEach((e) => {
      if (!map.has(e.suiteId)) {
        map.set(e.suiteId, e);
      }
    });
    return map;
  }, [executions]);

  const handleOpenCreate = () => {
    setEditingSuiteId(null);
    setIsEditorOpen(true);
  };

  const handleOpenEdit = (suite: TestSuite) => {
    setEditingSuiteId(suite.id);
    setIsEditorOpen(true);
  };

  const handleDuplicate = async (suite: TestSuite) => {
    try {
      const duplicated = await api.duplicateTestSuite(projectId, suite.id);
      setSuites((prev) => [duplicated, ...prev]);
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to duplicate test suite');
    }
  };

  const handleDeleteConfirm = async () => {
    if (!suiteToDelete) return;
    setIsDeleting(true);
    try {
      await api.deleteTestSuite(projectId, suiteToDelete.id);
      setSuites((prev) => prev.filter((s) => s.id !== suiteToDelete.id));
      setSuiteToDelete(null);
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to delete test suite');
    } finally {
      setIsDeleting(false);
    }
  };

  const handleExecuteSuite = async (suite: TestSuite, customSettings?: ExecutionSettings) => {
    setIsExecutingId(suite.id);
    setErrorMessage(null);
    try {
      const active = customSettings || executionSettings;
      const payload = toSuiteExecutionPayload(active, { headless: true });
      const result = await api.startSuiteExecution(projectId, suite.id, payload);
      setActiveSuiteId(suite.id);
      setActiveExecutionId(result.suiteExecutionId);
      // Refresh execution history
      api.listAllProjectSuiteExecutions(projectId).then(setExecutions).catch(() => {});
    } catch (err: any) {
      setErrorMessage(err.message || `Failed to execute suite ${suite.name}`);
    } finally {
      setIsExecutingId(null);
    }
  };

  return (
    <div className="space-y-6">
      {/* Top Header & Actions */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-2 border-b border-slate-800">
        <div>
          <h2 className="text-xl font-bold text-white flex items-center gap-2">
            <FolderKanban className="w-6 h-6 text-brand-400" />
            <span>Test Suites</span>
          </h2>
          <p className="text-xs text-slate-400 mt-1">
            Group existing test cases into reusable suites and execute them sequentially with configurable failure policies.
          </p>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          <button
            onClick={() => setIsSettingsOpen(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-xl border bg-slate-900 hover:bg-slate-800 text-slate-300 border-slate-800 transition-colors shadow-sm"
            title="Configure Execution & Evidence Settings"
            aria-label="Execution Settings"
          >
            <Settings className="w-4 h-4 text-slate-400" />
            <span>Execution Settings</span>
            <span className="text-[10px] font-mono px-1.5 py-0.2 rounded bg-indigo-950 text-indigo-300 border border-indigo-700/60 ml-0.5">
              {executionSettings.traceRecordingMode}
            </span>
          </button>

          <button
            onClick={() => setShowHistory(!showHistory)}
            className={`flex items-center gap-2 px-3.5 py-2 text-xs font-semibold rounded-xl border transition-colors ${
              showHistory
                ? 'bg-brand-950/60 text-brand-300 border-brand-700'
                : 'bg-slate-900 hover:bg-slate-800 text-slate-300 border-slate-800'
            }`}
          >
            <History className="w-4 h-4" />
            <span>{showHistory ? 'Hide History' : 'Suite History'}</span>
          </button>

          <button
            onClick={() => handleOpenSchedules()}
            className="flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-xl border bg-slate-900 hover:bg-slate-800 text-slate-300 border-slate-800 transition-colors shadow-sm"
            title="Manage Suite Schedules"
          >
            <Clock className="w-4 h-4 text-purple-400" />
            <span>Schedules</span>
          </button>

          <button
            onClick={handleOpenCreate}
            className="flex items-center gap-2 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white text-xs font-semibold rounded-xl transition-all shadow-lg shadow-brand-500/20"
          >
            <Plus className="w-4 h-4" />
            <span>New Test Suite</span>
          </button>
        </div>
      </div>

      {errorMessage && (
        <div className="flex items-start gap-3 p-3.5 bg-red-950/40 border border-red-800/60 rounded-xl text-red-200 text-sm">
          <AlertCircle className="w-5 h-5 text-red-400 shrink-0 mt-0.5" />
          <div className="flex-1 font-medium">{errorMessage}</div>
          <button
            onClick={() => setErrorMessage(null)}
            className="text-red-400 hover:text-red-300"
          >
            &times;
          </button>
        </div>
      )}

      {/* Search and Filters */}
      <div className="flex flex-col sm:flex-row items-center gap-3">
        <div className="relative flex-1 w-full">
          <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search test suites by name, description, ID..."
            className="w-full pl-10 pr-4 py-2 bg-slate-950 border border-slate-800 rounded-xl text-sm text-slate-200 placeholder-slate-500 focus:outline-none focus:ring-2 focus:ring-brand-500 transition-all"
          />
        </div>

        {availableTags.length > 0 && (
          <div className="flex items-center gap-1.5 overflow-x-auto w-full sm:w-auto pb-1 sm:pb-0">
            <span className="text-xs text-slate-500 flex items-center gap-1">
              <Filter className="w-3.5 h-3.5" />
            </span>
            <button
              onClick={() => setSelectedTag('ALL')}
              className={`px-3 py-1.5 text-xs font-semibold rounded-lg transition-colors ${
                selectedTag === 'ALL'
                  ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                  : 'bg-slate-900 text-slate-400 hover:bg-slate-800 border border-slate-800'
              }`}
            >
              All
            </button>
            {availableTags.map((tag) => (
              <button
                key={tag}
                onClick={() => setSelectedTag(tag)}
                className={`px-3 py-1.5 text-xs font-semibold rounded-lg transition-colors ${
                  selectedTag === tag
                    ? 'bg-brand-500/20 text-brand-300 border border-brand-500/30'
                    : 'bg-slate-900 text-slate-400 hover:bg-slate-800 border border-slate-800'
                }`}
              >
                {tag}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* History Drawer if toggled */}
      {showHistory && (
        <div className="p-4 bg-slate-950/70 border border-slate-800 rounded-2xl space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-white flex items-center gap-2">
              <History className="w-4 h-4 text-brand-400" />
              <span>Project Suite Executions History ({executions.length})</span>
            </h3>
            <button
              onClick={fetchData}
              className="text-xs text-slate-400 hover:text-slate-200 flex items-center gap-1"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              <span>Refresh</span>
            </button>
          </div>

          {executions.length === 0 ? (
            <div className="p-4 text-center text-xs text-slate-500">
              No previous suite executions recorded yet.
            </div>
          ) : (
            <div className="space-y-2 max-h-56 overflow-y-auto pr-1">
              {executions.map((exec) => (
                <div
                  key={exec.suiteExecutionId}
                  className="flex items-center justify-between p-3 bg-slate-900/80 border border-slate-800/80 rounded-xl text-xs"
                >
                  <div className="flex items-center gap-3">
                    <span
                      className={`px-2 py-0.5 rounded-full font-semibold ${
                        exec.status === 'PASSED'
                          ? 'bg-emerald-950 text-emerald-300 border border-emerald-800'
                          : exec.status === 'FAILED'
                          ? 'bg-rose-950 text-rose-300 border border-rose-800'
                          : 'bg-brand-950 text-brand-300 border border-brand-800'
                      }`}
                    >
                      {exec.status}
                    </span>
                    <div>
                      <span className="font-semibold text-slate-200">{exec.suiteName}</span>
                      <span className="text-slate-500 font-mono ml-2">{exec.suiteExecutionId}</span>
                      <span className="text-[10px] uppercase font-mono px-1.5 py-0.5 bg-slate-800 text-slate-400 rounded border border-slate-700 ml-2">
                        {exec.browserMode === 'SHARED_SESSION' ? 'Shared' : 'Isolated'}
                      </span>
                      {exec.parallelWorkers && exec.parallelWorkers > 1 ? (
                        <span className="text-[10px] font-mono px-1.5 py-0.5 bg-purple-950/60 text-purple-300 rounded border border-purple-800 ml-2">
                          {exec.parallelWorkers} Workers
                        </span>
                      ) : (
                        <span className="text-[10px] font-mono px-1.5 py-0.5 bg-slate-800 text-slate-400 rounded border border-slate-700 ml-2">
                          1 Worker
                        </span>
                      )}
                    </div>
                  </div>

                  <div className="flex items-center gap-3">
                    <span className="text-slate-400">
                      {exec.passedCount}/{exec.totalTestCases} passed
                    </span>
                    {exec.durationMs > 0 && (
                      <span className="text-slate-400 font-mono">
                        {(exec.durationMs / 1000).toFixed(1)}s
                      </span>
                    )}
                    <button
                      onClick={() => {
                        setActiveSuiteId(exec.suiteId);
                        setActiveExecutionId(exec.suiteExecutionId);
                      }}
                      className="px-2.5 py-1 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg border border-slate-700 transition-colors"
                    >
                      View Run
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Main Suite List */}
      {isLoading ? (
        <div className="space-y-3">
          {[1, 2, 3].map((n) => (
            <div key={n} className="h-20 bg-slate-900/60 border border-slate-800 rounded-2xl animate-pulse" />
          ))}
        </div>
      ) : filteredSuites.length === 0 ? (
        <div className="p-12 text-center rounded-2xl border border-dashed border-slate-800 bg-slate-950/40">
          <FolderKanban className="w-12 h-12 text-slate-600 mx-auto mb-3" />
          <h3 className="text-base font-bold text-white mb-1">
            {searchQuery || selectedTag !== 'ALL'
              ? 'No matching test suites'
              : 'No Test Suites Created Yet'}
          </h3>
          <p className="text-xs text-slate-400 max-w-md mx-auto mb-5">
            {searchQuery || selectedTag !== 'ALL'
              ? 'Try modifying your search query or tag filter.'
              : 'Create test suites to organize multiple test cases into structured sequential execution plans with automated failure handling.'}
          </p>
          {!(searchQuery || selectedTag !== 'ALL') && (
            <button
              onClick={handleOpenCreate}
              className="inline-flex items-center gap-2 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white text-xs font-semibold rounded-xl transition-colors shadow-lg shadow-brand-500/20"
            >
              <Plus className="w-4 h-4" />
              <span>Create First Test Suite</span>
            </button>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-3">
          {filteredSuites.map((suite) => {
            const lastExec = latestExecutionBySuite.get(suite.id);
            const isExecutingThis = isExecutingId === suite.id;

            return (
              <div
                key={suite.id}
                className="group p-5 bg-slate-900/80 hover:bg-slate-900 border border-slate-800 hover:border-slate-700 rounded-2xl transition-all shadow-sm"
              >
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                  {/* Left Info */}
                  <div className="space-y-1.5 flex-1">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <h3 className="text-base font-bold text-white group-hover:text-brand-300 transition-colors">
                        {suite.name}
                      </h3>

                      {/* Failure Policy Badge */}
                      {suite.failurePolicy === 'STOP_ON_FAILURE' ? (
                        <span className="flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-rose-950/60 text-rose-300 border border-rose-800">
                          <ShieldAlert className="w-3 h-3 text-rose-400" />
                          Stop on Failure
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-emerald-950/60 text-emerald-300 border border-emerald-800">
                          <ShieldCheck className="w-3 h-3 text-emerald-400" />
                          Continue on Failure
                        </span>
                      )}

                      {/* Browser Mode Badge */}
                      {suite.browserMode === 'SHARED_SESSION' ? (
                        <span className="flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-cyan-950/60 text-cyan-300 border border-cyan-800">
                          <Globe className="w-3 h-3 text-cyan-400" />
                          Shared Session
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-slate-800/80 text-slate-300 border border-slate-700">
                          <Layers className="w-3 h-3 text-slate-400" />
                          Isolated
                        </span>
                      )}

                      {/* Parallel Workers Badge */}
                      {suite.parallelWorkers && suite.parallelWorkers > 1 ? (
                        <span className="flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-purple-950/60 text-purple-300 border border-purple-800">
                          <Users className="w-3 h-3 text-purple-400" />
                          {suite.parallelWorkers} Workers
                        </span>
                      ) : (
                        <span className="flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-slate-800/80 text-slate-400 border border-slate-700">
                          Sequential
                        </span>
                      )}

                      {/* Test Cases Count */}
                      <span className="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-slate-800 text-slate-300 border border-slate-700">
                        {suite.testCasesCount || suite.testCases?.length || 0} Test Cases
                      </span>

                      {/* Last Execution Status Badge if available */}
                      {lastExec && (
                        <button
                          onClick={() => {
                            setActiveSuiteId(suite.id);
                            setActiveExecutionId(lastExec.suiteExecutionId);
                          }}
                          className={`flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold border transition-all ${
                            lastExec.status === 'PASSED'
                              ? 'bg-emerald-950/60 text-emerald-300 border-emerald-800 hover:bg-emerald-900/60'
                              : lastExec.status === 'FAILED'
                              ? 'bg-rose-950/60 text-rose-300 border-rose-800 hover:bg-rose-900/60'
                              : 'bg-brand-950/60 text-brand-300 border-brand-800'
                          }`}
                          title="View last run result"
                        >
                          {lastExec.status === 'PASSED' ? (
                            <CheckCircle2 className="w-3 h-3 text-emerald-400" />
                          ) : (
                            <AlertCircle className="w-3 h-3 text-rose-400" />
                          )}
                          <span>Last Run: {lastExec.status}</span>
                        </button>
                      )}
                    </div>

                    {suite.description && (
                      <p className="text-xs text-slate-400 line-clamp-2">{suite.description}</p>
                    )}

                    <div className="flex flex-wrap items-center gap-2 pt-1">
                      <span className="text-[11px] font-mono text-slate-500">{suite.id}</span>
                      {suite.tags &&
                        suite.tags.map((tag) => (
                          <span
                            key={tag}
                            className="flex items-center gap-1 text-[11px] text-slate-400 px-2 py-0.5 bg-slate-950 rounded border border-slate-800"
                          >
                            <Tag className="w-2.5 h-2.5 text-slate-500" />
                            {tag}
                          </span>
                        ))}
                    </div>
                  </div>

                  {/* Actions */}
                  <div className="flex items-center gap-2 shrink-0">
                    <button
                      onClick={() => handleExecuteSuite(suite)}
                      disabled={isExecutingThis || (suite.testCasesCount || suite.testCases?.length) === 0}
                      className="flex items-center gap-1.5 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white text-xs font-semibold rounded-xl transition-all shadow-md shadow-emerald-600/20 disabled:opacity-50"
                      title="Run all test cases in this suite sequentially"
                    >
                      <Play className="w-3.5 h-3.5 fill-white" />
                      <span>{isExecutingThis ? 'Starting...' : 'Run Suite'}</span>
                    </button>

                    <button
                      onClick={() => handleOpenSchedules(suite.id)}
                      className="p-2 text-slate-400 hover:text-purple-400 hover:bg-slate-800 rounded-xl border border-slate-800 transition-colors"
                      title="Manage Schedules for this Suite"
                    >
                      <Clock className="w-4 h-4" />
                    </button>

                    <button
                      onClick={() => handleOpenEdit(suite)}
                      className="p-2 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-xl border border-slate-800 transition-colors"
                      title="Edit Suite"
                    >
                      <Edit2 className="w-4 h-4" />
                    </button>

                    <button
                      onClick={() => handleDuplicate(suite)}
                      className="p-2 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-xl border border-slate-800 transition-colors"
                      title="Duplicate Suite"
                    >
                      <Copy className="w-4 h-4" />
                    </button>

                    <button
                      onClick={() => setSuiteToDelete(suite)}
                      className="p-2 text-slate-400 hover:text-red-400 hover:bg-slate-800 rounded-xl border border-slate-800 transition-colors"
                      title="Delete Suite"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Test Suite Editor Modal */}
      {isEditorOpen && (
        <TestSuiteEditorModal
          isOpen={isEditorOpen}
          projectId={projectId}
          suiteId={editingSuiteId}
          onClose={() => setIsEditorOpen(false)}
          onSaved={() => {
            fetchData();
          }}
        />
      )}

      {/* Sequential Suite Execution Modal */}
      {activeExecutionId && activeSuiteId && (
        <SuiteExecutionModal
          isOpen={true}
          projectId={projectId}
          suiteId={activeSuiteId}
          executionId={activeExecutionId}
          onClose={() => {
            setActiveExecutionId(null);
            setActiveSuiteId(null);
            fetchData();
          }}
          onReRun={(prevExec) => {
            const currentSuite = suites.find((s) => s.id === activeSuiteId);
            if (currentSuite) {
              let rerunSettings = executionSettings;
              if (prevExec && (prevExec.traceMode || prevExec.screenshotOnFailure !== undefined)) {
                rerunSettings = {
                  captureScreenshotsOnFailure: prevExec.screenshotOnFailure !== false,
                  captureScreenshotsBeforeStep: Boolean(prevExec.screenshotBeforeStep),
                  captureScreenshotsAfterStep: Boolean(prevExec.screenshotAfterStep),
                  captureFullPageScreenshots: Boolean(prevExec.fullPageScreenshot),
                  traceRecordingMode: prevExec.traceMode || 'ON_FAILURE',
                  browserEngine: prevExec.browser || executionSettings.browserEngine || 'CHROMIUM',
                };
              }
              handleExecuteSuite(currentSuite, rerunSettings);
            }
          }}
        />
      )}

      {/* Delete Confirmation Modal */}
      {suiteToDelete && (
        <ConfirmModal
          isOpen={true}
          title="Delete Test Suite"
          message={`Are you sure you want to delete test suite "${suiteToDelete.name}"? Referenced test cases and Object Repository entries will not be deleted.`}
          confirmLabel={isDeleting ? 'Deleting...' : 'Delete Suite'}
          isDanger={true}
          isLoading={isDeleting}
          onConfirm={handleDeleteConfirm}
          onCancel={() => setSuiteToDelete(null)}
        />
      )}

      {/* Execution Settings Modal */}
      <ExecutionSettingsModal
        isOpen={isSettingsOpen}
        onClose={() => setIsSettingsOpen(false)}
        settings={executionSettings}
        onSettingsChange={handleSettingsChange}
      />

      {/* Stage 9E: Schedule Management Modal */}
      <ScheduleManagementModal
        isOpen={isScheduleModalOpen}
        onClose={() => setIsScheduleModalOpen(false)}
        projectId={projectId}
        initialSuiteId={selectedScheduleSuiteId}
        suites={suites}
      />
    </div>
  );
};

import React, { useState, useEffect, useMemo } from 'react';
import {
  FolderKanban,
  Plus,
  Search,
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
  Mail,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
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
import { ds, TopCardHighlight } from '../../styles/design-system';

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
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load test suites. Please try again.', 'TestSuiteListSection.loadSuites'),
      );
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
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to duplicate test suite. Please try again.', 'TestSuiteListSection.duplicateSuite'),
      );
    }
  };

  const handleDeleteConfirm = async () => {
    if (!suiteToDelete) return;
    setIsDeleting(true);
    try {
      await api.deleteTestSuite(projectId, suiteToDelete.id);
      setSuites((prev) => prev.filter((s) => s.id !== suiteToDelete.id));
      setSuiteToDelete(null);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to delete test suite. Please try again.', 'TestSuiteListSection.deleteSuite'),
      );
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
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, `Unable to execute suite ${suite.name}. Please try again.`, 'TestSuiteListSection.executeSuite'),
      );
    } finally {
      setIsExecutingId(null);
    }
  };

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Top Header & Actions */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border/70">
        <div>
          <p className={ds.typography.categoryPreHeader}>Orchestration & Parallel Execution</p>
          <h2 className="text-xl md:text-2xl font-bold text-foreground tracking-tight flex items-center gap-2 mt-0.5">
            <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/25 shrink-0">
              <FolderKanban className="w-5 h-5" />
            </div>
            <span>Test Suites</span>
          </h2>
          <p className="text-xs text-muted-foreground mt-0.5">
            Group existing test cases into reusable suites and execute them sequentially or across parallel workers.
          </p>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          <button
            onClick={() => setIsSettingsOpen(true)}
            className={ds.button.secondary}
            title="Configure Execution & Evidence Settings"
            aria-label="Execution Settings"
          >
            <Settings className="w-3.5 h-3.5 text-muted-foreground" />
            <span>Execution Settings</span>
            <span className="text-[10px] font-mono px-1.5 py-0.2 rounded bg-surface-raised text-cyan border border-border/80 ml-0.5">
              {executionSettings.traceRecordingMode}
            </span>
          </button>

          <button
            onClick={() => setShowHistory(!showHistory)}
            className={showHistory ? ds.button.secondary : ds.button.outline}
          >
            <History className="w-4 h-4 text-primary" />
            <span>{showHistory ? 'Hide History' : 'Suite History'}</span>
          </button>

          <button
            onClick={() => handleOpenSchedules()}
            className={ds.button.secondary}
            title="Manage Suite Schedules"
          >
            <Clock className="w-4 h-4 text-purple-400" />
            <span>Schedules</span>
          </button>

          <button
            onClick={handleOpenCreate}
            className={ds.button.primary}
          >
            <Plus className="w-4 h-4" />
            <span>New Test Suite</span>
          </button>
        </div>
      </div>

      {errorMessage && (
        <div className="flex items-start gap-3 p-3.5 bg-destructive/10 border border-destructive/20 rounded-xl text-destructive text-sm">
          <AlertCircle className="w-5 h-5 text-destructive shrink-0 mt-0.5" />
          <div className="flex-1 font-medium">{errorMessage}</div>
          <button
            onClick={() => setErrorMessage(null)}
            className="text-destructive hover:text-foreground"
          >
            &times;
          </button>
        </div>
      )}

      {/* Filter and Search Bar */}
      <div className="flex flex-col sm:flex-row items-center justify-between gap-4">
        <div className="relative w-full sm:w-80">
          <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search suites by name, id..."
            className={ds.input.search}
          />
        </div>

        {availableTags.length > 0 && (
          <div className="flex items-center gap-1.5 overflow-x-auto w-full sm:w-auto pb-1 sm:pb-0">
            <button
              onClick={() => setSelectedTag('ALL')}
              className={`px-3 py-1 rounded-full text-xs font-mono transition-colors ${
                selectedTag === 'ALL'
                  ? 'bg-primary/20 text-primary border border-primary/30 font-semibold'
                  : 'bg-surface-raised text-muted-foreground hover:text-foreground border border-border'
              }`}
            >
              All Tags ({suites.length})
            </button>
            {availableTags.map((tag) => (
              <button
                key={tag}
                onClick={() => setSelectedTag(tag)}
                className={`px-3 py-1 rounded-full text-xs font-mono transition-colors ${
                  selectedTag === tag
                    ? 'bg-primary/20 text-primary border border-primary/30 font-semibold'
                    : 'bg-surface-raised text-muted-foreground hover:text-foreground border border-border'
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
        <div className="p-5 bg-card/70 border border-border/80 rounded-2xl space-y-3 backdrop-blur-md shadow-md relative overflow-hidden">
          <TopCardHighlight />
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
              <History className="w-4 h-4 text-primary" />
              <span>Project Suite Executions History ({executions.length})</span>
            </h3>
            <button
              onClick={fetchData}
              className="text-xs text-muted-foreground hover:text-foreground flex items-center gap-1 cursor-pointer"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              <span>Refresh</span>
            </button>
          </div>

          {executions.length === 0 ? (
            <div className="p-4 text-center text-xs text-muted-foreground font-mono">
              No previous suite executions recorded yet.
            </div>
          ) : (
            <div className="space-y-2 max-h-56 overflow-y-auto pr-1">
              {executions.map((exec) => (
                <div
                  key={exec.suiteExecutionId}
                  className="flex items-center justify-between p-3 bg-surface/80 border border-border/80 rounded-xl text-xs"
                >
                  <div className="flex items-center gap-3">
                    <span
                      className={`px-2.5 py-0.5 rounded-full font-mono text-[11px] font-semibold ${
                        exec.status === 'PASSED'
                          ? 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                          : exec.status === 'FAILED'
                          ? 'bg-rose-500/15 text-rose-300 border border-rose-500/30'
                          : 'bg-primary/15 text-primary border border-primary/30'
                      }`}
                    >
                      {exec.status}
                    </span>
                    <div>
                      <span className="font-semibold text-foreground">{exec.suiteName}</span>
                      <span className="text-muted-foreground/60 font-mono ml-2">{exec.suiteExecutionId}</span>
                      <span className="text-[10px] uppercase font-mono px-1.5 py-0.5 bg-surface-raised text-muted-foreground rounded border border-border ml-2">
                        {exec.browserMode === 'SHARED_SESSION' ? 'Shared' : 'Isolated'}
                      </span>
                      {exec.parallelWorkers && exec.parallelWorkers > 1 ? (
                        <span className="text-[10px] font-mono px-1.5 py-0.5 bg-purple-500/15 text-purple-300 rounded border border-purple-500/30 ml-2">
                          {exec.parallelWorkers} Workers
                        </span>
                      ) : (
                        <span className="text-[10px] font-mono px-1.5 py-0.5 bg-surface-raised text-muted-foreground rounded border border-border ml-2">
                          1 Worker
                        </span>
                      )}
                    </div>
                  </div>

                  <div className="flex items-center gap-3">
                    <span className="text-muted-foreground font-mono">
                      {exec.passedCount}/{exec.totalTestCases} passed
                    </span>
                    {exec.durationMs > 0 && (
                      <span className="text-muted-foreground font-mono">
                        {(exec.durationMs / 1000).toFixed(1)}s
                      </span>
                    )}
                    <button
                      onClick={() => {
                        setActiveSuiteId(exec.suiteId);
                        setActiveExecutionId(exec.suiteExecutionId);
                      }}
                      className={ds.button.secondary}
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
            <div key={n} className="h-24 bg-card/40 border border-border/70 rounded-2xl animate-pulse" />
          ))}
        </div>
      ) : filteredSuites.length === 0 ? (
        <div className="p-12 text-center rounded-2xl border border-border/80 bg-card/50 backdrop-blur-md shadow-sm relative overflow-hidden">
          <TopCardHighlight />
          <FolderKanban className="w-12 h-12 text-muted-foreground/60 mx-auto mb-3" />
          <h3 className="text-base font-bold text-foreground mb-1">
            {searchQuery || selectedTag !== 'ALL'
              ? 'No matching test suites'
              : 'No Test Suites Created Yet'}
          </h3>
          <p className="text-xs text-muted-foreground max-w-md mx-auto mb-5">
            {searchQuery || selectedTag !== 'ALL'
              ? 'Try modifying your search query or tag filter.'
              : 'Create test suites to organize multiple test cases into structured sequential execution plans with automated failure handling.'}
          </p>
          {!(searchQuery || selectedTag !== 'ALL') && (
            <button
              onClick={handleOpenCreate}
              className={ds.button.primary}
            >
              <Plus className="w-4 h-4" />
              <span>Create First Test Suite</span>
            </button>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-3.5">
          {filteredSuites.map((suite) => {
            const lastExec = latestExecutionBySuite.get(suite.id);
            const isExecutingThis = isExecutingId === suite.id;

            return (
              <div
                key={suite.id}
                className="group p-5 bg-card/60 hover:bg-card/90 border border-border/80 hover:border-input-strong rounded-2xl backdrop-blur-md shadow-[0_12px_36px_-16px_var(--shadow-ink)] hover:shadow-[0_20px_50px_-20px_var(--shadow-ink)] transition-all duration-300 relative overflow-hidden"
              >
                <div aria-hidden="true" className="pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/50 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-300" />

                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                  {/* Left Info */}
                  <div className="space-y-1.5 flex-1">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <h3 className="text-base font-bold text-foreground group-hover:text-primary transition-colors">
                        {suite.name}
                      </h3>

                      {/* Failure Policy Badge */}
                      {suite.failurePolicy === 'STOP_ON_FAILURE' ? (
                        <span className={ds.badge.error}>
                          <ShieldAlert className="w-3 h-3 text-rose-400" />
                          Stop on Failure
                        </span>
                      ) : (
                        <span className={ds.badge.success}>
                          <ShieldCheck className="w-3 h-3 text-emerald-400" />
                          Continue on Failure
                        </span>
                      )}

                      {/* Browser Mode Badge */}
                      {suite.browserMode === 'SHARED_SESSION' ? (
                        <span className={ds.badge.cyan}>
                          <Globe className="w-3 h-3 text-cyan" />
                          Shared Session
                        </span>
                      ) : (
                        <span className={ds.badge.tech}>
                          <Layers className="w-3 h-3 text-muted-foreground" />
                          Isolated
                        </span>
                      )}

                      {/* Parallel Workers Badge */}
                      {suite.parallelWorkers && suite.parallelWorkers > 1 ? (
                        <span className={ds.badge.purple}>
                          <Users className="w-3 h-3 text-purple-400" />
                          {suite.parallelWorkers} Workers
                        </span>
                      ) : (
                        <span className={ds.badge.tech}>
                          Sequential
                        </span>
                      )}

                      {/* Test Cases Count */}
                      <span className={ds.badge.tech}>
                        {suite.testCasesCount || suite.testCases?.length || 0} Test Cases
                      </span>

                      {/* Email Notification Badge */}
                      {suite.notifications?.emailEnabled && (suite.notifications.recipientEmails?.length || 0) > 0 && (
                        <span
                          className={ds.badge.cyan}
                          title={`Email notifications (${suite.notifications.notifyOn}): ${suite.notifications.recipientEmails.join(', ')}`}
                        >
                          <Mail className="w-3 h-3 text-cyan" />
                          {suite.notifications.recipientEmails.length} Email{suite.notifications.recipientEmails.length > 1 ? 's' : ''}
                        </span>
                      )}

                      {/* Last Execution Status Badge if available */}
                      {lastExec && (
                        <button
                          onClick={() => {
                            setActiveSuiteId(suite.id);
                            setActiveExecutionId(lastExec.suiteExecutionId);
                          }}
                          className={`flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[11px] font-mono font-semibold border transition-all cursor-pointer ${
                            lastExec.status === 'PASSED'
                              ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30 hover:bg-emerald-500/25'
                              : lastExec.status === 'FAILED'
                              ? 'bg-rose-500/15 text-rose-300 border-rose-500/30 hover:bg-rose-500/25'
                              : 'bg-primary/15 text-primary border-primary/30'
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
                      <p className="text-xs text-muted-foreground line-clamp-2 leading-relaxed">{suite.description}</p>
                    )}

                    <div className="flex flex-wrap items-center gap-2 pt-1">
                      <span className="text-[11px] font-mono text-muted-foreground/60">{suite.id}</span>
                      {suite.tags &&
                        suite.tags.map((tag) => (
                          <span
                            key={tag}
                            className="flex items-center gap-1 text-[11px] font-mono text-muted-foreground px-2 py-0.5 bg-background/80 rounded-md border border-border/60"
                          >
                            <Tag className="w-2.5 h-2.5 text-muted-foreground/60" />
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
                      className={ds.button.primary}
                      title="Run all test cases in this suite sequentially"
                    >
                      <Play className="w-3.5 h-3.5 fill-current" />
                      <span>{isExecutingThis ? 'Starting...' : 'Run Suite'}</span>
                    </button>

                    <button
                      onClick={() => handleOpenSchedules(suite.id)}
                      className={ds.button.icon}
                      title="Manage Schedules for this Suite"
                    >
                      <Clock className="w-4 h-4 text-purple-400" />
                    </button>

                    <button
                      onClick={() => handleOpenEdit(suite)}
                      className={ds.button.icon}
                      title="Edit Suite"
                    >
                      <Edit2 className="w-4 h-4 text-muted-foreground hover:text-primary" />
                    </button>

                    <button
                      onClick={() => handleDuplicate(suite)}
                      className={ds.button.icon}
                      title="Duplicate Suite"
                    >
                      <Copy className="w-4 h-4 text-muted-foreground hover:text-foreground" />
                    </button>

                    <button
                      onClick={() => setSuiteToDelete(suite)}
                      className={ds.button.icon}
                      title="Delete Suite"
                    >
                      <Trash2 className="w-4 h-4 text-muted-foreground hover:text-destructive" />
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
              if (prevExec && (prevExec.traceMode || prevExec.screenshotOnFailure !== undefined || prevExec.recordVideo !== undefined)) {
                rerunSettings = {
                  captureScreenshotsOnFailure: prevExec.screenshotOnFailure !== false,
                  captureScreenshotsBeforeStep: Boolean(prevExec.screenshotBeforeStep),
                  captureScreenshotsAfterStep: Boolean(prevExec.screenshotAfterStep),
                  captureFullPageScreenshots: Boolean(prevExec.fullPageScreenshot),
                  traceRecordingMode: prevExec.traceMode || 'ON_FAILURE',
                  browserEngine: prevExec.browser || executionSettings.browserEngine || 'CHROMIUM',
                  recordVideo: prevExec.recordVideo !== undefined ? Boolean(prevExec.recordVideo) : Boolean(executionSettings.recordVideo),
                  captureConsoleLogs: prevExec.captureConsoleLogs !== undefined ? Boolean(prevExec.captureConsoleLogs) : Boolean(executionSettings.captureConsoleLogs),
                  distributed: executionSettings.distributed,
                  gitRevision: prevExec.gitCommitSha || executionSettings.gitRevision,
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

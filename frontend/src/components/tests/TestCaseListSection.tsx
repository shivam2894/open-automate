import React, { useState, useEffect, useMemo } from 'react';
import {
  FileText,
  Plus,
  Search,
  Filter,
  Trash2,
  Edit2,
  Copy,
  Tag,
  Layers,
  AlertCircle,
  CheckCircle2,
  RefreshCw,
  Play,
  Radio,
  Settings,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import { TestCaseSummary, TestCase } from '../../types';
import { TestCaseEditor } from './TestCaseEditor';
import { ConfirmModal } from '../common/ConfirmModal';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { ExecutionSettingsModal } from '../execution/ExecutionSettingsModal';
import {
  ExecutionSettings,
  loadExecutionSettings,
  saveExecutionSettings,
  toExecutionRequestPayload,
} from '../../utils/executionSettings';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface TestCaseListSectionProps {
  projectId: string;
  onOpenWebRecorder?: () => void;
}

export const TestCaseListSection: React.FC<TestCaseListSectionProps> = ({ projectId, onOpenWebRecorder }) => {
  const [testCases, setTestCases] = useState<TestCaseSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState('');
  const [selectedTag, setSelectedTag] = useState<string>('ALL');

  // Active view: null = list view; string = editor for that testCaseId; 'NEW' = editor for new test case
  const [editingTestCaseId, setEditingTestCaseId] = useState<string | null>(null);

  // Deletion state
  const [testCaseToDelete, setTestCaseToDelete] = useState<TestCaseSummary | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);

  // Duplication state
  const [isDuplicating, setIsDuplicating] = useState(false);

  // Execution state (Stage 4 & Stage 8.1)
  const [isExecutingId, setIsExecutingId] = useState<string | null>(null);
  const [activeExecutionId, setActiveExecutionId] = useState<string | null>(null);
  const [executionErrorMessage, setExecutionErrorMessage] = useState<string | null>(null);
  const [executionSettings, setExecutionSettings] = useState<ExecutionSettings>(() => loadExecutionSettings());
  const [isSettingsOpen, setIsSettingsOpen] = useState(false);

  const handleSettingsChange = (newSettings: ExecutionSettings) => {
    setExecutionSettings(newSettings);
    saveExecutionSettings(newSettings);
  };

  const handleExecute = async (tc: TestCaseSummary, customSettings?: ExecutionSettings) => {
    setIsExecutingId(tc.id);
    setExecutionErrorMessage(null);
    try {
      const active = customSettings || executionSettings;
      const payload = toExecutionRequestPayload(active, { headless: true });
      const res = await api.startExecution(projectId, tc.id, payload);
      setActiveExecutionId(res.executionId);
    } catch (err: unknown) {
      setExecutionErrorMessage(
        getUserFriendlyError(err, `Unable to execute test case "${tc.name}". Please try again.`, 'TestCaseListSection.executeTestCase'),
      );
    } finally {
      setIsExecutingId(null);
    }
  };

  const fetchTestCases = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listTestCases(projectId);
      setTestCases(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load test cases. Please try again.', 'TestCaseListSection.loadTestCases'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchTestCases();
  }, [projectId]);

  // Collect unique tags
  const allTags = useMemo(() => {
    const set = new Set<string>();
    testCases.forEach((tc) => {
      if (tc.tags) {
        tc.tags.forEach((t) => set.add(t));
      }
    });
    return Array.from(set).sort();
  }, [testCases]);

  // Filter test cases
  const filteredCases = useMemo(() => {
    return testCases.filter((tc) => {
      const matchesSearch =
        searchQuery === '' ||
        tc.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        (tc.description && tc.description.toLowerCase().includes(searchQuery.toLowerCase())) ||
        (tc.tags && tc.tags.some((t) => t.toLowerCase().includes(searchQuery.toLowerCase())));

      const matchesTag =
        selectedTag === 'ALL' || (tc.tags && tc.tags.includes(selectedTag));

      return matchesSearch && matchesTag;
    });
  }, [testCases, searchQuery, selectedTag]);

  const handleDeleteConfirm = async () => {
    if (!testCaseToDelete) return;
    setIsDeleting(true);
    try {
      await api.deleteTestCase(projectId, testCaseToDelete.id);
      setTestCases((prev) => prev.filter((tc) => tc.id !== testCaseToDelete.id));
      setTestCaseToDelete(null);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to delete test case. Please try again.', 'TestCaseListSection.deleteTestCase'),
      );
    } finally {
      setIsDeleting(false);
    }
  };

  const handleDuplicate = async (tc: TestCaseSummary) => {
    setIsDuplicating(true);
    try {
      const duplicated = await api.duplicateTestCase(projectId, tc.id);
      await fetchTestCases();
      setEditingTestCaseId(duplicated.id);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to duplicate test case. Please try again.', 'TestCaseListSection.duplicateTestCase'),
      );
    } finally {
      setIsDuplicating(false);
    }
  };

  // If in Editor view
  if (editingTestCaseId !== null) {
    return (
      <TestCaseEditor
        projectId={projectId}
        testCaseId={editingTestCaseId === 'NEW' ? null : editingTestCaseId}
        onBack={() => {
          setEditingTestCaseId(null);
          fetchTestCases();
        }}
        onSaved={(_saved: TestCase) => {
          fetchTestCases();
        }}
      />
    );
  }

  return (
    <div className="space-y-5 animate-fadeIn">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border/70">
        <div>
          <p className={ds.typography.categoryPreHeader}>Test Case Authoring & Execution</p>
          <h2 className="text-xl md:text-2xl font-bold text-foreground tracking-tight flex items-center gap-2 mt-0.5">
            <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/25 shrink-0">
              <FileText className="w-5 h-5" />
            </div>
            <span>Test Cases</span>
          </h2>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Author, organize, and edit automated test cases and action sequences.
          </p>
        </div>

        <div className="flex items-center gap-2 self-start sm:self-auto flex-wrap">
          <button
            onClick={() => setIsSettingsOpen(true)}
            className={ds.button.secondary}
            title="Configure Execution & Evidence Settings"
          >
            <Settings className="w-3.5 h-3.5 text-muted-foreground" />
            <span>Execution Settings</span>
            <span className="text-[10px] font-mono px-1.5 py-0.2 rounded bg-surface-raised text-cyan border border-border/80 ml-0.5">
              {executionSettings.traceRecordingMode}
            </span>
          </button>
          {onOpenWebRecorder && (
            <button
              onClick={onOpenWebRecorder}
              className="inline-flex items-center gap-2 px-3.5 py-2 bg-rose-500/15 hover:bg-rose-500 text-rose-300 hover:text-white rounded-lg font-semibold text-xs transition-all border border-rose-500/30 shadow-sm cursor-pointer"
              title="Launch Web Recorder session"
            >
              <Radio className="w-3.5 h-3.5" />
              <span>Record Web</span>
            </button>
          )}
          <button
            onClick={() => setEditingTestCaseId('NEW')}
            className={ds.button.primary}
          >
            <Plus className="w-4 h-4" />
            <span>New Test Case</span>
          </button>
        </div>
      </div>

      {/* Error state banner */}
      {errorMessage && (
        <div className="p-3.5 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive text-xs flex items-start justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <AlertCircle className="w-4 h-4 flex-shrink-0 text-destructive mt-0.5" />
            <div>
              <p className="font-semibold text-foreground">Test Case Notice</p>
              <p className="text-destructive/90">{errorMessage}</p>
            </div>
          </div>
          <button
            onClick={fetchTestCases}
            className="flex items-center gap-1 px-2.5 py-1 bg-destructive/20 hover:bg-destructive/30 text-destructive rounded text-xs font-medium transition-colors"
          >
            <RefreshCw className="w-3 h-3" />
            <span>Retry</span>
          </button>
        </div>
      )}

      {/* Search and Filters */}
      <div className="flex flex-col sm:flex-row items-center justify-between gap-3">
        <div className="flex items-center gap-2 w-full sm:w-auto flex-1">
          <div className="relative flex-1 sm:max-w-xs">
            <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search by test case name, tag, description..."
              className={ds.input.search}
            />
          </div>

          {allTags.length > 0 && (
            <div className="flex items-center gap-1.5 bg-background/80 border border-border/80 rounded-lg px-2.5 py-1 shadow-[inset_0_1px_0_var(--inner-hi)]">
              <Filter className="w-3.5 h-3.5 text-muted-foreground" aria-hidden="true" />
              <label htmlFor="test-case-tag-filter" className="text-[11px] font-medium text-muted-foreground whitespace-nowrap">
                Tag
              </label>
              <select
                id="test-case-tag-filter"
                value={selectedTag}
                onChange={(e) => setSelectedTag(e.target.value)}
                className="bg-transparent text-xs text-foreground focus:outline-none font-medium cursor-pointer"
              >
                <option value="ALL" className="bg-card text-foreground">
                  All Tags ({testCases.length})
                </option>
                {allTags.map((tag) => (
                  <option key={tag} value={tag} className="bg-card text-foreground">
                    {tag}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        <div className="text-xs text-muted-foreground flex items-center gap-2 self-end sm:self-auto">
          <span className="font-mono">Test Cases:</span>
          <span className={ds.badge.tech}>
            {filteredCases.length}
          </span>
        </div>
      </div>

      {/* Execution Error Banner */}
      {executionErrorMessage && (
        <div className="p-3.5 rounded-xl bg-destructive/15 border border-destructive/30 text-destructive text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-destructive shrink-0" />
            <span>{executionErrorMessage}</span>
          </div>
          <button
            onClick={() => setExecutionErrorMessage(null)}
            className="text-destructive hover:text-foreground p-1 rounded transition-colors"
          >
            &times;
          </button>
        </div>
      )}

      {/* Loading Skeleton */}
      {isLoading && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 animate-pulse">
          <div className="h-36 rounded-2xl bg-card/40 border border-border/70" />
          <div className="h-36 rounded-2xl bg-card/40 border border-border/70" />
        </div>
      )}

      {/* Empty State */}
      {!isLoading && filteredCases.length === 0 && (
        <div className="p-12 text-center rounded-2xl border border-border/80 bg-card/50 backdrop-blur-md shadow-sm relative overflow-hidden">
          <TopCardHighlight />
          <div className="w-12 h-12 mx-auto mb-3 rounded-2xl bg-surface border border-border flex items-center justify-center text-muted-foreground">
            <FileText className="w-6 h-6 text-primary" />
          </div>
          <h3 className="text-sm font-semibold text-foreground">
            {searchQuery || selectedTag !== 'ALL'
              ? 'No matching test cases found'
              : 'Test Cases repository is empty'}
          </h3>
          <p className="mt-1 text-xs text-muted-foreground max-w-sm mx-auto">
            {searchQuery || selectedTag !== 'ALL'
              ? 'No test cases matched your active search or tag filter.'
              : 'Create your first automated test case sequence with declarative steps and assertions.'}
          </p>
          {!searchQuery && selectedTag === 'ALL' && (
            <button
              onClick={() => setEditingTestCaseId('NEW')}
              className={`mt-4 ${ds.button.primary}`}
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Create Test Case</span>
            </button>
          )}
        </div>
      )}

      {/* Test Cases Grid */}
      {!isLoading && filteredCases.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {filteredCases.map((tc) => (
            <div
              key={tc.id}
              className="group p-5 rounded-2xl border border-border/80 bg-card/60 hover:bg-card/90 hover:border-input-strong backdrop-blur-md shadow-[0_12px_36px_-16px_var(--shadow-ink)] hover:shadow-[0_20px_50px_-20px_var(--shadow-ink)] transition-all duration-300 flex flex-col justify-between relative overflow-hidden"
            >
              <div aria-hidden="true" className="pointer-events-none absolute inset-x-8 -top-px h-px bg-gradient-to-r from-transparent via-primary/50 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-300" />

              <div>
                <div className="flex items-start justify-between gap-3 mb-2.5">
                  <div className="flex items-center gap-2.5">
                    <div className="p-1.5 rounded-lg bg-primary/10 text-primary border border-primary/25 shrink-0">
                      <FileText className="w-3.5 h-3.5" />
                    </div>
                    <h4 className="font-semibold text-foreground text-sm group-hover:text-primary transition-colors line-clamp-1">
                      {tc.name}
                    </h4>
                  </div>
                  {tc.valid === true && (
                    <span className={ds.badge.success}>
                      <CheckCircle2 className="w-3 h-3 text-emerald-400" />
                      <span>Valid</span>
                    </span>
                  )}
                  {tc.valid === false && (
                    <span
                      className={ds.badge.warning}
                      title="Contains validation issues or missing object references"
                    >
                      <AlertCircle className="w-3 h-3 text-amber-400" />
                      <span>Draft / Incomplete</span>
                    </span>
                  )}
                </div>

                <p className="text-xs text-muted-foreground line-clamp-2 min-h-[32px] mb-3 leading-relaxed">
                  {tc.description || 'No description provided.'}
                </p>

                {/* Tags */}
                {tc.tags && tc.tags.length > 0 && (
                  <div className="flex items-center gap-1.5 flex-wrap mb-3">
                    {tc.tags.map((t) => (
                      <span
                        key={t}
                        className="text-[10px] font-mono font-medium px-2 py-0.5 rounded-md bg-surface-raised text-muted-foreground border border-border flex items-center gap-1"
                      >
                        <Tag className="w-2.5 h-2.5 text-muted-foreground/60" />
                        <span>{t}</span>
                      </span>
                    ))}
                  </div>
                )}
              </div>

              {/* Footer info & card actions */}
              <div className="pt-3 border-t border-border/60 flex items-center justify-between text-xs">
                <span className="text-[11px] font-mono text-muted-foreground flex items-center gap-1.5">
                  <Layers className="w-3.5 h-3.5 text-muted-foreground/60" />
                  <span>
                    {(tc.nodeCount ?? tc.stepCount)} {(tc.nodeCount ?? tc.stepCount) === 1 ? 'step' : 'steps'}
                  </span>
                </span>

                <div className="flex items-center gap-1">
                  <button
                    onClick={() => handleExecute(tc)}
                    disabled={isExecutingId === tc.id}
                    className="p-1.5 rounded-lg text-primary hover:text-primary-foreground hover:bg-primary transition-colors disabled:opacity-50 cursor-pointer"
                    title="Execute in Playwright Chromium"
                    aria-label={`Execute ${tc.name}`}
                  >
                    <Play className={`w-3.5 h-3.5 ${isExecutingId === tc.id ? 'animate-spin' : ''}`} />
                  </button>
                  <button
                    onClick={() => setEditingTestCaseId(tc.id)}
                    className="p-1.5 rounded-lg text-muted-foreground hover:text-primary hover:bg-surface-raised border border-transparent hover:border-border/60 transition-colors cursor-pointer"
                    title="Open in Test Editor"
                    aria-label={`Edit ${tc.name}`}
                  >
                    <Edit2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => handleDuplicate(tc)}
                    disabled={isDuplicating}
                    className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised border border-transparent hover:border-border/60 transition-colors disabled:opacity-50 cursor-pointer"
                    title="Duplicate test case"
                    aria-label={`Duplicate ${tc.name}`}
                  >
                    <Copy className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => setTestCaseToDelete(tc)}
                    className="p-1.5 rounded-lg text-muted-foreground hover:text-destructive hover:bg-destructive/10 border border-transparent hover:border-destructive/20 transition-colors cursor-pointer"
                    title="Delete test case"
                    aria-label={`Delete ${tc.name}`}
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Delete Confirmation Modal */}
      <ConfirmModal
        isOpen={!!testCaseToDelete}
        title="Delete Test Case"
        message={`Are you sure you want to delete test case "${testCaseToDelete?.name}"?`}
        warningNote="This will permanently delete this test case definition and its YAML file from the tests/ directory."
        confirmLabel="Delete Test Case"
        cancelLabel="Cancel"
        isDanger={true}
        isLoading={isDeleting}
        onConfirm={handleDeleteConfirm}
        onCancel={() => setTestCaseToDelete(null)}
      />

      {/* Execution Results Modal */}
      {activeExecutionId && (
        <ExecutionResultsModal
          isOpen={!!activeExecutionId}
          projectId={projectId}
          executionId={activeExecutionId}
          onClose={() => setActiveExecutionId(null)}
          onReRun={(_tcId, prevExec) => {
            const found = testCases.find((tc) => tc.id === editingTestCaseId || tc.id === _tcId);
            if (found) {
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
                  distributed: prevExec.distributed !== undefined ? Boolean(prevExec.distributed) : Boolean(executionSettings.distributed),
                  gitRevision: prevExec.gitCommitSha || executionSettings.gitRevision,
                };
              }
              handleExecute(found, rerunSettings);
            }
          }}
        />
      )}

      {/* Execution Settings Modal */}
      <ExecutionSettingsModal
        isOpen={isSettingsOpen}
        onClose={() => setIsSettingsOpen(false)}
        settings={executionSettings}
        onSettingsChange={handleSettingsChange}
      />
    </div>
  );
};

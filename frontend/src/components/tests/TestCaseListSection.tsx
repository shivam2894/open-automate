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
import { api, ApiClientError } from '../../api/client';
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
    } catch (err: any) {
      setExecutionErrorMessage(err.message || `Failed to execute ${tc.name}`);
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
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to load test cases');
      }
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
      const msg = err instanceof Error ? err.message : 'Failed to delete test case';
      setErrorMessage(msg);
    } finally {
      setIsDeleting(false);
    }
  };

  const handleDuplicate = async (tc: TestCaseSummary) => {
    setIsDuplicating(true);
    try {
      const duplicated = await api.duplicateTestCase(projectId, tc.id);
      await fetchTestCases();
      // Optional: switch to editor for the new duplicate
      setEditingTestCaseId(duplicated.id);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to duplicate test case';
      setErrorMessage(msg);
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
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-slate-700/80">
        <div>
          <h2 className="text-xl font-bold text-white tracking-tight flex items-center gap-2">
            <FileText className="w-5 h-5 text-brand-400" />
            <span>Test Cases</span>
          </h2>
          <p className="mt-0.5 text-xs text-slate-400">
            Author, organize, and edit automated test cases and action sequences.
          </p>
        </div>

        <div className="flex items-center gap-2 self-start sm:self-auto flex-wrap">
          <button
            onClick={() => setIsSettingsOpen(true)}
            className="inline-flex items-center gap-1.5 px-3 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg font-semibold text-xs transition-colors border border-slate-700 shadow-sm"
            title="Configure Execution & Evidence Settings"
            aria-label="Execution Settings"
          >
            <Settings className="w-3.5 h-3.5 text-slate-400" />
            <span>Execution Settings</span>
            <span className="text-[10px] font-mono px-1.5 py-0.2 rounded bg-indigo-950/80 text-indigo-300 border border-indigo-700/60 ml-0.5">
              {executionSettings.traceRecordingMode}
            </span>
          </button>
          {onOpenWebRecorder && (
            <button
              onClick={onOpenWebRecorder}
              className="inline-flex items-center gap-2 px-3.5 py-2 bg-rose-600/90 hover:bg-rose-500 text-white rounded-lg font-semibold text-xs transition-colors shadow-sm"
              title="Launch Web Recorder session"
            >
              <Radio className="w-3.5 h-3.5" />
              <span>Record Web</span>
            </button>
          )}
          <button
            onClick={() => setEditingTestCaseId('NEW')}
            className="inline-flex items-center gap-2 px-3.5 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-semibold text-xs transition-colors shadow-sm"
          >
            <Plus className="w-4 h-4" />
            <span>New Test Case</span>
          </button>
        </div>
      </div>

      {/* Error state banner */}
      {errorMessage && (
        <div className="p-3.5 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-xs flex items-start justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <AlertCircle className="w-4 h-4 flex-shrink-0 text-red-400 mt-0.5" />
            <div>
              <p className="font-semibold text-white">Test Case Notice</p>
              <p className="text-red-300/90">{errorMessage}</p>
            </div>
          </div>
          <button
            onClick={fetchTestCases}
            className="flex items-center gap-1 px-2.5 py-1 bg-red-500/20 hover:bg-red-500/30 text-red-200 rounded text-xs font-medium transition-colors"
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
            <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search by test case name, tag, description..."
              className="w-full pl-9 pr-3.5 py-1.5 bg-slate-900 border border-slate-700/80 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-brand-500 transition-colors"
            />
          </div>

          {allTags.length > 0 && (
            <div className="flex items-center gap-1.5 bg-slate-900 border border-slate-700/80 rounded-lg px-2.5 py-1">
              <Filter className="w-3.5 h-3.5 text-slate-400" />
              <select
                value={selectedTag}
                onChange={(e) => setSelectedTag(e.target.value)}
                className="bg-transparent text-xs text-slate-200 focus:outline-none font-medium cursor-pointer"
              >
                <option value="ALL" className="bg-slate-900 text-white">
                  All Tags ({testCases.length})
                </option>
                {allTags.map((tag) => (
                  <option key={tag} value={tag} className="bg-slate-900 text-white">
                    {tag}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        <div className="text-xs text-slate-400 flex items-center gap-2 self-end sm:self-auto">
          <span>Test Cases:</span>
          <span className="px-2 py-0.5 rounded-full bg-slate-800 text-slate-300 font-semibold border border-slate-700">
            {filteredCases.length}
          </span>
        </div>
      </div>

      {/* Execution Error Banner */}
      {executionErrorMessage && (
        <div className="p-3.5 rounded-xl bg-red-950/40 border border-red-800/50 text-red-200 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
            <span>{executionErrorMessage}</span>
          </div>
          <button
            onClick={() => setExecutionErrorMessage(null)}
            className="text-red-400 hover:text-white p-1 rounded transition-colors"
          >
            &times;
          </button>
        </div>
      )}

      {/* Loading Skeleton */}
      {isLoading && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 animate-pulse">
          <div className="h-32 bg-slate-800/80 rounded-xl" />
          <div className="h-32 bg-slate-800/80 rounded-xl" />
        </div>
      )}

      {/* Empty State */}
      {!isLoading && filteredCases.length === 0 && (
        <div className="p-12 text-center rounded-2xl bg-slate-800/40 border border-slate-700/60 border-dashed">
          <FileText className="w-10 h-10 text-slate-600 mx-auto mb-3" />
          <h3 className="text-sm font-semibold text-white">
            {searchQuery || selectedTag !== 'ALL'
              ? 'No matching test cases found'
              : 'Test Cases repository is empty'}
          </h3>
          <p className="mt-1 text-xs text-slate-400 max-w-sm mx-auto">
            {searchQuery || selectedTag !== 'ALL'
              ? 'No test cases matched your active search or tag filter.'
              : 'Create your first automated test case sequence with declarative steps and assertions.'}
          </p>
          {!searchQuery && selectedTag === 'ALL' && (
            <button
              onClick={() => setEditingTestCaseId('NEW')}
              className="mt-4 inline-flex items-center gap-1.5 px-3.5 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg font-semibold text-xs transition-colors shadow-sm"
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
              className="group p-4 rounded-xl bg-slate-800/80 border border-slate-700/80 hover:border-brand-500/50 hover:bg-slate-800 transition-all duration-200 flex flex-col justify-between shadow-sm"
            >
              <div>
                <div className="flex items-start justify-between gap-3 mb-2">
                  <div className="flex items-center gap-2">
                    <div className="p-1.5 rounded-lg bg-brand-500/10 text-brand-400 border border-brand-500/20">
                      <FileText className="w-4 h-4" />
                    </div>
                    <h4 className="font-semibold text-white text-sm group-hover:text-brand-300 transition-colors line-clamp-1">
                      {tc.name}
                    </h4>
                  </div>
                  {tc.valid === true && (
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-medium bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 shrink-0">
                      <CheckCircle2 className="w-3 h-3 text-emerald-400" />
                      <span>Valid</span>
                    </span>
                  )}
                  {tc.valid === false && (
                    <span
                      className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-medium bg-amber-500/10 text-amber-400 border border-amber-500/20 shrink-0"
                      title="Contains validation issues or missing object references"
                    >
                      <AlertCircle className="w-3 h-3 text-amber-400" />
                      <span>Draft / Incomplete</span>
                    </span>
                  )}
                </div>

                <p className="text-xs text-slate-400 line-clamp-2 min-h-[32px] mb-3">
                  {tc.description || 'No description provided.'}
                </p>

                {/* Tags */}
                {tc.tags && tc.tags.length > 0 && (
                  <div className="flex items-center gap-1.5 flex-wrap mb-3">
                    {tc.tags.map((t) => (
                      <span
                        key={t}
                        className="text-[10px] font-medium px-2 py-0.5 rounded-md bg-slate-900 text-slate-300 border border-slate-700 flex items-center gap-1"
                      >
                        <Tag className="w-2.5 h-2.5 text-slate-500" />
                        <span>{t}</span>
                      </span>
                    ))}
                  </div>
                )}
              </div>

              {/* Footer info & card actions */}
              <div className="pt-3 border-t border-slate-700/60 flex items-center justify-between text-xs">
                <span className="text-[11px] text-slate-400 flex items-center gap-1.5">
                  <Layers className="w-3.5 h-3.5 text-slate-500" />
                  <span>
                    {tc.stepCount} {tc.stepCount === 1 ? 'step' : 'steps'}
                  </span>
                </span>

                <div className="flex items-center gap-1">
                  <button
                    onClick={() => handleExecute(tc)}
                    disabled={isExecutingId === tc.id}
                    className="p-1.5 rounded-lg text-emerald-400 hover:text-emerald-300 hover:bg-emerald-500/10 transition-colors disabled:opacity-50"
                    title="Execute in Playwright Chromium"
                    aria-label={`Execute ${tc.name}`}
                  >
                    <Play className={`w-3.5 h-3.5 ${isExecutingId === tc.id ? 'animate-spin' : ''}`} />
                  </button>
                  <button
                    onClick={() => setEditingTestCaseId(tc.id)}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-brand-300 hover:bg-slate-700/60 transition-colors"
                    title="Open in Test Editor"
                    aria-label={`Edit ${tc.name}`}
                  >
                    <Edit2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => handleDuplicate(tc)}
                    disabled={isDuplicating}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-700/60 disabled:opacity-50 transition-colors"
                    title="Duplicate test case"
                    aria-label={`Duplicate ${tc.name}`}
                  >
                    <Copy className="w-3.5 h-3.5" />
                  </button>
                  <button
                    onClick={() => setTestCaseToDelete(tc)}
                    className="p-1.5 rounded-lg text-slate-400 hover:text-red-400 hover:bg-red-500/10 transition-colors"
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
        message={`Are you sure you want to delete test case "${testCaseToDelete?.name}"? Its YAML definition inside tests/ will be permanently removed.`}
        confirmLabel="Delete Test Case"
        isDanger={true}
        isLoading={isDeleting}
        onConfirm={handleDeleteConfirm}
        onCancel={() => setTestCaseToDelete(null)}
      />

      {/* Execution Results Modal */}
      <ExecutionResultsModal
        isOpen={!!activeExecutionId}
        projectId={projectId}
        executionId={activeExecutionId}
        onClose={() => {
          setActiveExecutionId(null);
          fetchTestCases();
        }}
        onReRun={(tcId, prevExec) => {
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
          const target = testCases.find((t) => t.id === tcId) || ({ id: tcId, name: tcId } as TestCaseSummary);
          handleExecute(target, rerunSettings);
        }}
      />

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

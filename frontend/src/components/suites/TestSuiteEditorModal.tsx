import React, { useState, useEffect } from 'react';
import {
  X,
  Plus,
  Trash2,
  ArrowUp,
  ArrowDown,
  CheckCircle2,
  AlertCircle,
  AlertTriangle,
  FolderKanban,
  ShieldAlert,
  ShieldCheck,
  Save,
  RefreshCw,
  Globe,
  Layers,
  Users,
  Database,
  ChevronDown,
  ChevronRight,
  FileSpreadsheet,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  TestSuite,
  TestSuiteTestCaseLink,
  FailurePolicy,
  SuiteBrowserMode,
  BrowserEngine,
  TestCaseSummary,
  SuiteValidationResult,
  DatasetMetadata,
  DatasetVariableMapping,
} from '../../types';

interface TestSuiteEditorModalProps {
  isOpen: boolean;
  projectId: string;
  suiteId: string | null;
  onClose: () => void;
  onSaved: (suite: TestSuite) => void;
}

export const TestSuiteEditorModal: React.FC<TestSuiteEditorModalProps> = ({
  isOpen,
  projectId,
  suiteId,
  onClose,
  onSaved,
}) => {
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [tagsInput, setTagsInput] = useState('');
  const [failurePolicy, setFailurePolicy] = useState<FailurePolicy>('CONTINUE_ON_FAILURE');
  const [browserMode, setBrowserMode] = useState<SuiteBrowserMode>('ISOLATED');
  const [browser, setBrowser] = useState<BrowserEngine>('CHROMIUM');
  const [parallelWorkers, setParallelWorkers] = useState<number>(1);
  const [testCases, setTestCases] = useState<TestSuiteTestCaseLink[]>([]);

  const [availableTestCases, setAvailableTestCases] = useState<TestCaseSummary[]>([]);
  const [selectedTcId, setSelectedTcId] = useState<string>('');

  const [isLoading, setIsLoading] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const [isValidating, setIsValidating] = useState(false);
  const [validationResult, setValidationResult] = useState<SuiteValidationResult | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Centralized Data Manager State
  const [expandedDpLinkId, setExpandedDpLinkId] = useState<string | null>(null);
  const [availableDatasets, setAvailableDatasets] = useState<DatasetMetadata[]>([]);
  const [datasetMappingsMap, setDatasetMappingsMap] = useState<Record<string, DatasetVariableMapping[]>>({});

  // Load available project test cases, datasets & suite if editing
  useEffect(() => {
    if (!isOpen) return;

    const loadData = async () => {
      setIsLoading(true);
      setErrorMessage(null);
      setValidationResult(null);

      try {
        const [tcList, dsList] = await Promise.all([
          api.listTestCases(projectId),
          api.listDatasets(projectId).catch(() => [] as DatasetMetadata[]),
        ]);
        setAvailableTestCases(tcList);
        setAvailableDatasets(dsList);
        if (tcList.length > 0) {
          setSelectedTcId(tcList[0].id);
        }

        if (suiteId) {
          const suite = await api.getTestSuite(projectId, suiteId);
          setName(suite.name);
          setDescription(suite.description || '');
          setTagsInput((suite.tags || []).join(', '));
          setFailurePolicy(suite.failurePolicy || 'CONTINUE_ON_FAILURE');
          setBrowserMode(suite.browserMode || 'ISOLATED');
          setBrowser(suite.browser || 'CHROMIUM');
          setParallelWorkers(suite.parallelWorkers && suite.parallelWorkers >= 1 ? suite.parallelWorkers : 1);
          setTestCases(suite.testCases || []);

          // Preload mappings for any test case with a datasetId
          for (const tc of suite.testCases || []) {
            if (tc.dataProvider?.datasetId) {
              const dsId = tc.dataProvider.datasetId;
              api.listDatasetMappings(projectId, dsId).then((mappings) => {
                setDatasetMappingsMap((prev) => ({ ...prev, [dsId]: mappings }));
              }).catch(() => {});
            }
          }
        } else {
          setName('');
          setDescription('');
          setTagsInput('');
          setFailurePolicy('CONTINUE_ON_FAILURE');
          setBrowserMode('ISOLATED');
          setBrowser('CHROMIUM');
          setParallelWorkers(1);
          setTestCases([]);
        }
      } catch (err: unknown) {
        setErrorMessage(
          getUserFriendlyError(err, 'Unable to load test suite data. Please try again.', 'TestSuiteEditorModal.loadData'),
        );
      } finally {
        setIsLoading(false);
      }
    };

    loadData();
  }, [isOpen, projectId, suiteId]);

  if (!isOpen) return null;

  const handleAddTestCase = () => {
    if (!selectedTcId) return;

    // Check if already in suite
    if (testCases.some((tc) => tc.testCaseId === selectedTcId)) {
      setErrorMessage('This test case is already added to the suite. Each test case can only be included once.');
      return;
    }

    const tcMeta = availableTestCases.find((tc) => tc.id === selectedTcId);
    const newLink: TestSuiteTestCaseLink = {
      id: `link-${Date.now()}-${Math.random().toString(36).substring(2, 7)}`,
      testCaseId: selectedTcId,
      testCaseName: tcMeta ? tcMeta.name : selectedTcId,
      order: testCases.length + 1,
      exists: true,
    };

    setTestCases([...testCases, newLink]);
    setErrorMessage(null);
    setValidationResult(null);
  };

  const handleRemoveTestCase = (indexToRemove: number) => {
    const updated = testCases
      .filter((_, idx) => idx !== indexToRemove)
      .map((item, idx) => ({ ...item, order: idx + 1 }));
    setTestCases(updated);
    setValidationResult(null);
  };

  const handleMoveUp = (index: number) => {
    if (index <= 0) return;
    const reordered = [...testCases];
    const temp = reordered[index - 1];
    reordered[index - 1] = reordered[index];
    reordered[index] = temp;
    setTestCases(reordered.map((item, idx) => ({ ...item, order: idx + 1 })));
    setValidationResult(null);
  };

  const handleMoveDown = (index: number) => {
    if (index >= testCases.length - 1) return;
    const reordered = [...testCases];
    const temp = reordered[index + 1];
    reordered[index + 1] = reordered[index];
    reordered[index] = temp;
    setTestCases(reordered.map((item, idx) => ({ ...item, order: idx + 1 })));
    setValidationResult(null);
  };

  // Centralized Data Manager Handlers
  const loadMappingsForDataset = async (datasetId: string) => {
    if (!datasetId || datasetMappingsMap[datasetId]) return;
    try {
      const list = await api.listDatasetMappings(projectId, datasetId);
      setDatasetMappingsMap((prev) => ({ ...prev, [datasetId]: list }));
    } catch (ignored) {}
  };

  const handleToggleDataProvider = (index: number) => {
    const updated = [...testCases];
    const item = updated[index];
    if (item.dataProvider) {
      updated[index] = { ...item, dataProvider: undefined };
      if (expandedDpLinkId === item.id) {
        setExpandedDpLinkId(null);
      }
    } else {
      updated[index] = {
        ...item,
        dataProvider: {
          datasetId: '',
          mappingId: undefined,
          mappingOverrides: {},
        },
      };
      setExpandedDpLinkId(item.id);
    }
    setTestCases(updated);
    setValidationResult(null);
  };

  const handleSelectDataset = (index: number, datasetId: string) => {
    const updated = [...testCases];
    const item = updated[index];
    updated[index] = {
      ...item,
      dataProvider: {
        ...item.dataProvider,
        datasetId: datasetId || undefined,
        mappingId: undefined,
      },
    };
    if (datasetId) {
      loadMappingsForDataset(datasetId);
    }
    setTestCases(updated);
    setValidationResult(null);
  };

  const handleSelectMapping = (index: number, mappingId: string) => {
    const updated = [...testCases];
    const item = updated[index];
    updated[index] = {
      ...item,
      dataProvider: {
        ...item.dataProvider,
        mappingId: mappingId || undefined,
      },
    };
    setTestCases(updated);
    setValidationResult(null);
  };

  const handleAddOverride = (linkIndex: number) => {
    const link = testCases[linkIndex];
    if (!link.dataProvider) return;
    const current = link.dataProvider.mappingOverrides || {};
    const newVar = `var_${Object.keys(current).length + 1}`;
    const updated = [...testCases];
    updated[linkIndex] = {
      ...link,
      dataProvider: {
        ...link.dataProvider,
        mappingOverrides: { ...current, [newVar]: '' },
      },
    };
    setTestCases(updated);
  };

  const handleUpdateOverride = (linkIndex: number, oldVar: string, newVar: string, colVal: string) => {
    const link = testCases[linkIndex];
    if (!link.dataProvider) return;
    const current = { ...(link.dataProvider.mappingOverrides || {}) };
    if (oldVar !== newVar) {
      delete current[oldVar];
    }
    current[newVar] = colVal;
    const updated = [...testCases];
    updated[linkIndex] = {
      ...link,
      dataProvider: {
        ...link.dataProvider,
        mappingOverrides: current,
      },
    };
    setTestCases(updated);
  };

  const handleRemoveOverride = (linkIndex: number, varName: string) => {
    const link = testCases[linkIndex];
    if (!link.dataProvider) return;
    const current = { ...(link.dataProvider.mappingOverrides || {}) };
    delete current[varName];
    const updated = [...testCases];
    updated[linkIndex] = {
      ...link,
      dataProvider: {
        ...link.dataProvider,
        mappingOverrides: current,
      },
    };
    setTestCases(updated);
  };

  const handleValidate = async () => {
    setIsValidating(true);
    setErrorMessage(null);
    try {
      if (suiteId) {
        const res = await api.validateTestSuite(projectId, suiteId);
        setValidationResult(res);
      } else {
        // Local client check if not yet created on backend
        const issues: { field: string; message: string; severity: 'ERROR' | 'WARNING' }[] = [];
        if (!name.trim()) issues.push({ field: 'name', message: 'Suite name cannot be empty', severity: 'ERROR' });
        if (testCases.length === 0) issues.push({ field: 'testCases', message: 'Suite must contain at least one test case', severity: 'ERROR' });
        setValidationResult({
          valid: issues.length === 0,
          errorCount: issues.length,
          warningCount: 0,
          issues,
        });
      }
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to validate test suite. Please try again.', 'TestSuiteEditorModal.validateSuite'),
      );
    } finally {
      setIsValidating(false);
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) {
      setErrorMessage('Suite name cannot be empty');
      return;
    }
    if (testCases.length === 0) {
      setErrorMessage('Test suite must contain at least one test case');
      return;
    }

    setIsSaving(true);
    setErrorMessage(null);

    const tags = tagsInput
      .split(',')
      .map((t) => t.trim())
      .filter((t) => t.length > 0);

    try {
      let savedSuite: TestSuite;
      if (suiteId) {
        savedSuite = await api.updateTestSuite(projectId, suiteId, {
          name: name.trim(),
          description: description.trim() || undefined,
          tags,
          failurePolicy,
          browserMode,
          browser,
          parallelWorkers: browserMode === 'SHARED_SESSION' ? 1 : parallelWorkers,
          testCases: testCases.map((tc, idx) => ({
            id: tc.id,
            testCaseId: tc.testCaseId,
            order: idx + 1,
            dataProvider: tc.dataProvider?.datasetId ? tc.dataProvider : undefined,
          })),
        });
      } else {
        savedSuite = await api.createTestSuite(projectId, {
          name: name.trim(),
          description: description.trim() || undefined,
          tags,
          failurePolicy,
          browserMode,
          browser,
          parallelWorkers: browserMode === 'SHARED_SESSION' ? 1 : parallelWorkers,
          testCaseIds: testCases.map((tc) => tc.testCaseId),
        });
        if (testCases.some((tc) => tc.dataProvider?.datasetId)) {
          savedSuite = await api.updateTestSuite(projectId, savedSuite.id, {
            name: savedSuite.name,
            description: savedSuite.description || undefined,
            tags: savedSuite.tags,
            failurePolicy: savedSuite.failurePolicy,
            browserMode: savedSuite.browserMode,
            browser: savedSuite.browser || browser,
            parallelWorkers: savedSuite.parallelWorkers,
            testCases: testCases.map((tc, idx) => ({
              id: savedSuite.testCases[idx]?.id || tc.id,
              testCaseId: tc.testCaseId,
              order: idx + 1,
              dataProvider: tc.dataProvider?.datasetId ? tc.dataProvider : undefined,
            })),
          });
        }
      }

      onSaved(savedSuite);
      onClose();
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to save test suite. Please check your inputs and try again.', 'TestSuiteEditorModal.saveSuite'),
      );
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm overflow-y-auto">
      <div className="relative w-full max-w-3xl bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[90vh]">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-[var(--surface-card-muted)]">
          <div className="flex items-center gap-3">
            <div className="p-2 bg-brand-500/10 text-brand-400 rounded-lg">
              <FolderKanban className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-foreground">
                {suiteId ? 'Edit Test Suite' : 'Create New Test Suite'}
              </h2>
              <p className="text-xs text-muted-foreground">
                Configure sequential test case execution order and failure policies
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Form Body */}
        {isLoading ? (
          <div className="flex-1 flex items-center justify-center p-12 text-muted-foreground">
            <RefreshCw className="w-6 h-6 animate-spin mr-2 text-brand-400" />
            <span className="text-sm">Loading test suite data...</span>
          </div>
        ) : (
          <form onSubmit={handleSave} className="flex-1 overflow-y-auto p-6 space-y-6">
            {errorMessage && (
              <div className="flex items-start gap-3 p-3.5 bg-red-500/10 dark:bg-red-950/40 border border-red-800/60 rounded-xl text-red-800 dark:text-red-200 text-sm">
              <AlertCircle className="w-5 h-5 text-red-400 shrink-0 mt-0.5" />
              <div className="flex-1 font-medium">{errorMessage}</div>
            </div>
          )}

          {validationResult && (
            <div
              className={`flex items-start gap-3 p-3.5 rounded-xl text-sm border ${
                validationResult.valid
                  ? 'bg-emerald-500/10 dark:bg-emerald-950/40 border-emerald-800/60 text-emerald-800 dark:text-emerald-200'
                  : 'bg-amber-500/10 dark:bg-amber-950/40 border-amber-800/60 text-amber-900 dark:text-amber-200'
              }`}
            >
              {validationResult.valid ? (
                <CheckCircle2 className="w-5 h-5 text-emerald-400 shrink-0 mt-0.5" />
              ) : (
                <AlertTriangle className="w-5 h-5 text-amber-400 shrink-0 mt-0.5" />
              )}
              <div className="flex-1">
                <div className="font-semibold">
                  {validationResult.valid
                    ? 'Test Suite is Structurally Valid & Ready to Run'
                    : `Validation Failed (${validationResult.errorCount} error${validationResult.errorCount === 1 ? '' : 's'})`}
                </div>
                {validationResult.issues && validationResult.issues.length > 0 && (
                  <ul className="mt-2 space-y-1 text-xs">
                    {validationResult.issues.map((issue, idx) => (
                      <li key={idx} className="flex items-center gap-1.5">
                        <span className="w-1.5 h-1.5 rounded-full bg-amber-400" />
                        <span className="font-mono text-amber-800 dark:text-amber-300">{issue.field}:</span> {issue.message}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          )}

          {/* Suite Metadata */}
          <div className="grid grid-cols-1 gap-4">
            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-foreground mb-1.5">
                Suite Name <span className="text-red-400">*</span>
              </label>
              <input
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="e.g. Smoke_Regression_Suite"
                required
                className="w-full px-3.5 py-2.5 bg-surface border border-border rounded-xl text-foreground placeholder:text-muted-foreground text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 focus:border-transparent transition-all"
              />
            </div>

            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-foreground mb-1.5">
                Description
              </label>
              <textarea
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Brief summary of test cases grouped in this suite..."
                rows={2}
                className="w-full px-3.5 py-2 bg-surface border border-border rounded-xl text-foreground placeholder:text-muted-foreground text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 focus:border-transparent transition-all"
              />
            </div>

            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-foreground mb-1.5">
                Tags (comma separated)
              </label>
              <input
                type="text"
                value={tagsInput}
                onChange={(e) => setTagsInput(e.target.value)}
                placeholder="e.g. smoke, critical, regression"
                className="w-full px-3.5 py-2 bg-surface border border-border rounded-xl text-foreground placeholder:text-muted-foreground text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 focus:border-transparent transition-all"
              />
            </div>
          </div>

          {/* Failure Policy Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold uppercase tracking-wider text-foreground">
              Failure Policy <span className="text-red-400">*</span>
            </label>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  failurePolicy === 'CONTINUE_ON_FAILURE'
                    ? 'bg-brand-950/40 border-brand-500/80 text-brand-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="failurePolicy"
                  value="CONTINUE_ON_FAILURE"
                  checked={failurePolicy === 'CONTINUE_ON_FAILURE'}
                  onChange={() => setFailurePolicy('CONTINUE_ON_FAILURE')}
                  className="mt-1 text-brand-500 focus:ring-brand-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-1">
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-foreground">
                    <ShieldCheck className="w-4 h-4 text-emerald-400" />
                    <span>Continue on Failure</span>
                  </div>
                  <p className="text-xs text-muted-foreground leading-relaxed">
                    Executes all remaining test cases even if an earlier test case fails. Suite outcome reflects any failures.
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  failurePolicy === 'STOP_ON_FAILURE'
                    ? 'bg-rose-500/10 dark:bg-rose-950/40 border-rose-500/80 text-rose-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="failurePolicy"
                  value="STOP_ON_FAILURE"
                  checked={failurePolicy === 'STOP_ON_FAILURE'}
                  onChange={() => setFailurePolicy('STOP_ON_FAILURE')}
                  className="mt-1 text-rose-500 focus:ring-rose-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-1">
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-foreground">
                    <ShieldAlert className="w-4 h-4 text-rose-400" />
                    <span>Stop on Failure</span>
                  </div>
                  <p className="text-xs text-muted-foreground leading-relaxed">
                    Immediately aborts subsequent test cases if any test case fails, marking remaining cases as NOT_RUN.
                  </p>
                </div>
              </label>
            </div>
          </div>

          {/* Browser Execution Mode Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold uppercase tracking-wider text-foreground">
              Browser Execution Mode <span className="text-red-400">*</span>
            </label>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  browserMode === 'ISOLATED'
                    ? 'bg-brand-950/40 border-brand-500/80 text-brand-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="browserMode"
                  value="ISOLATED"
                  checked={browserMode === 'ISOLATED'}
                  onChange={() => setBrowserMode('ISOLATED')}
                  className="mt-1 text-brand-500 focus:ring-brand-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-1">
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-foreground">
                    <Layers className="w-4 h-4 text-cyan-400" />
                    <span>Isolated Session</span>
                  </div>
                  <p className="text-xs text-muted-foreground leading-relaxed">
                    Each test case runs in its own clean browser session. Default for complete test independence.
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  browserMode === 'SHARED_SESSION'
                    ? 'bg-brand-950/40 border-brand-500/80 text-brand-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="browserMode"
                  value="SHARED_SESSION"
                  checked={browserMode === 'SHARED_SESSION'}
                  onChange={() => setBrowserMode('SHARED_SESSION')}
                  className="mt-1 text-brand-500 focus:ring-brand-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-1">
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-foreground">
                    <Globe className="w-4 h-4 text-emerald-400" />
                    <span>Shared Session</span>
                  </div>
                  <p className="text-xs text-muted-foreground leading-relaxed">
                    Test cases share a single browser session, preserving login state, cookies, storage, and current page.
                  </p>
                </div>
              </label>
            </div>
          </div>

          {/* Default Browser Engine Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold uppercase tracking-wider text-foreground">
              Default Browser Engine <span className="text-red-400">*</span>
            </label>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <label
                className={`relative flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                  browser === 'CHROMIUM'
                    ? 'bg-sky-500/10 dark:bg-sky-950/40 border-sky-500/80 text-sky-800 dark:text-sky-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="suiteBrowserEngine"
                  value="CHROMIUM"
                  checked={browser === 'CHROMIUM'}
                  onChange={() => setBrowser('CHROMIUM')}
                  className="mt-1 text-sky-500 focus:ring-sky-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-0.5">
                  <div className="font-semibold text-sm text-foreground">Chromium</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Chrome &amp; Chromium engine (Default)
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                  browser === 'FIREFOX'
                    ? 'bg-sky-500/10 dark:bg-sky-950/40 border-sky-500/80 text-sky-800 dark:text-sky-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="suiteBrowserEngine"
                  value="FIREFOX"
                  checked={browser === 'FIREFOX'}
                  onChange={() => setBrowser('FIREFOX')}
                  className="mt-1 text-sky-500 focus:ring-sky-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-0.5">
                  <div className="font-semibold text-sm text-foreground">Firefox</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Mozilla Firefox Gecko engine
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                  browser === 'WEBKIT'
                    ? 'bg-sky-500/10 dark:bg-sky-950/40 border-sky-500/80 text-sky-800 dark:text-sky-200'
                    : 'bg-[var(--surface-card-muted)] border-border text-muted-foreground hover:border-border'
                }`}
              >
                <input
                  type="radio"
                  name="suiteBrowserEngine"
                  value="WEBKIT"
                  checked={browser === 'WEBKIT'}
                  onChange={() => setBrowser('WEBKIT')}
                  className="mt-1 text-sky-500 focus:ring-sky-500 focus:ring-offset-slate-900"
                />
                <div className="space-y-0.5">
                  <div className="font-semibold text-sm text-foreground">WebKit</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Apple Safari WebKit engine
                  </p>
                </div>
              </label>
            </div>
          </div>

          {/* Parallel Execution Workers Selection */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <label className="block text-xs font-semibold uppercase tracking-wider text-foreground">
                Parallel Execution Workers
              </label>
              <span className={`text-xs font-mono font-semibold px-2 py-0.5 rounded-full border ${
                parallelWorkers > 1
                  ? 'bg-purple-500/10 dark:bg-purple-950/70 text-purple-700 dark:text-purple-300 border-purple-800'
                  : 'bg-surface-raised text-foreground border-border'
              }`}>
                {parallelWorkers > 1 ? `Parallel (${parallelWorkers} workers)` : 'Sequential (1 worker)'}
              </span>
            </div>

            {browserMode === 'SHARED_SESSION' ? (
              <div className="flex items-start gap-2.5 p-3 rounded-xl bg-amber-500/10 dark:bg-amber-950/30 border border-amber-800/60 text-amber-800 dark:text-amber-300 text-xs">
                <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-amber-400" />
                <div>
                  <span className="font-semibold">Shared Session Incompatibility:</span> Parallel execution is only supported in Isolated Session mode. Shared session requires sequential execution (1 worker) to prevent cross-test browser race conditions.
                </div>
              </div>
            ) : (
              <div className="p-3.5 bg-[var(--surface-card-muted)] border border-border rounded-xl space-y-3">
                <div className="flex items-start gap-3">
                  <Users className="w-4 h-4 text-purple-400 shrink-0 mt-0.5" />
                  <div className="flex-1 space-y-1.5">
                    <input
                      type="range"
                      min="1"
                      max="8"
                      step="1"
                      value={parallelWorkers}
                      onChange={(e) => setParallelWorkers(parseInt(e.target.value, 10))}
                      className="w-full accent-purple-500 cursor-pointer h-2 bg-surface-raised rounded-lg block"
                    />
                    <div className="flex justify-between text-[11px] font-mono select-none">
                      {[1, 2, 3, 4, 5, 6, 7, 8].map((num) => (
                        <button
                          key={num}
                          type="button"
                          onClick={() => setParallelWorkers(num)}
                          className={`w-4 text-center transition-colors cursor-pointer hover:text-purple-700 dark:text-purple-300 ${
                            parallelWorkers === num
                              ? 'text-purple-400 font-bold'
                              : 'text-muted-foreground'
                          }`}
                          title={`${num} worker${num > 1 ? 's' : ''}${num === 1 ? ' (Sequential)' : num === 8 ? ' (Max Project)' : ''}`}
                        >
                          {num}
                        </button>
                      ))}
                    </div>
                    <div className="flex justify-between text-[10px] text-muted-foreground font-mono select-none">
                      <span>Sequential</span>
                      <span>Max Project</span>
                    </div>
                  </div>
                  <span className="text-sm font-bold text-foreground font-mono w-6 text-center shrink-0">
                    {parallelWorkers}
                  </span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">
                  {parallelWorkers === 1
                    ? 'Test cases execute one-by-one in sequential order.'
                    : `Executes up to ${parallelWorkers} test cases concurrently with thread-confined isolated browser sessions (global cap: 16, project cap: 8).`}
                </p>
              </div>
            )}
          </div>

          {/* Test Case Membership & Ordering */}
          <div className="space-y-3 pt-2 border-t border-border">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-sm font-bold text-foreground">
                  Sequential Test Cases ({testCases.length})
                </h3>
                <p className="text-xs text-muted-foreground">
                  Test cases run sequentially from top to bottom. Use arrows to reorder.
                </p>
              </div>
            </div>

            {/* Add Test Case Picker */}
            <div className="flex items-center gap-2">
              <select
                value={selectedTcId}
                onChange={(e) => setSelectedTcId(e.target.value)}
                disabled={availableTestCases.length === 0}
                className="flex-1 px-3.5 py-2 bg-surface border border-border rounded-xl text-foreground text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 transition-all disabled:opacity-50"
              >
                {availableTestCases.length === 0 ? (
                  <option value="">No test cases available in project</option>
                ) : (
                  availableTestCases.map((tc) => (
                    <option key={tc.id} value={tc.id}>
                      {tc.name} ({tc.id})
                    </option>
                  ))
                )}
              </select>
              <button
                type="button"
                onClick={handleAddTestCase}
                disabled={!selectedTcId || availableTestCases.length === 0}
                className="flex items-center gap-1.5 px-4 py-2 bg-surface-raised hover:bg-surface-raised text-foreground text-sm font-semibold rounded-xl border border-border transition-colors disabled:opacity-50"
              >
                <Plus className="w-4 h-4" />
                <span>Add Test Case</span>
              </button>
            </div>

            {/* Test Case Reorder List */}
            {testCases.length === 0 ? (
              <div className="p-8 text-center rounded-xl border border-dashed border-border bg-[var(--surface-card-muted)] text-muted-foreground text-xs">
                No test cases added yet. Select a test case above and click "Add Test Case".
              </div>
            ) : (
              <div className="space-y-2.5 max-h-[380px] overflow-y-auto pr-1">
                {testCases.map((link, idx) => {
                  const isExpanded = expandedDpLinkId === link.id;
                  const hasDp = !!link.dataProvider;

                  return (
                    <div
                      key={link.id || idx}
                      className={`p-3 bg-surface border rounded-xl transition-all ${
                        hasDp ? 'border-purple-900/60 shadow-sm' : 'border-border hover:border-border'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <div className="flex items-center gap-3 min-w-0">
                          <div className="w-6 h-6 rounded-md bg-brand-500/10 text-brand-400 text-xs font-bold flex items-center justify-center shrink-0">
                            {idx + 1}
                          </div>
                          <div className="min-w-0">
                            <div className="flex items-center gap-2 flex-wrap">
                              <span className="text-sm font-medium text-foreground truncate">
                                {link.testCaseName || link.testCaseId}
                              </span>
                              {link.exists === false && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-semibold bg-red-500/10 dark:bg-red-950 text-red-400 border border-red-800">
                                  Missing in Repo
                                </span>
                              )}
                              {hasDp && link.dataProvider?.datasetId && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-semibold bg-purple-500/10 dark:bg-purple-950 text-purple-700 dark:text-purple-300 border border-purple-800 flex items-center gap-1">
                                  <Database className="w-3 h-3 text-purple-400" />
                                  <span>Dataset: {availableDatasets.find((d) => d.id === link.dataProvider?.datasetId)?.name || link.dataProvider.datasetId}</span>
                                </span>
                              )}
                            </div>
                            <span className="text-[11px] text-muted-foreground font-mono">
                              {link.testCaseId}
                            </span>
                          </div>
                        </div>

                        <div className="flex items-center gap-1 shrink-0 ml-2">
                          <button
                            type="button"
                            onClick={() => {
                              if (!hasDp) {
                                handleToggleDataProvider(idx);
                              } else {
                                setExpandedDpLinkId(isExpanded ? null : link.id);
                              }
                            }}
                            title="Configure Data Provider (Centralized Dataset)"
                            className={`flex items-center gap-1 px-2.5 py-1 text-xs font-semibold rounded-lg border transition-colors ${
                              hasDp
                                ? 'bg-purple-500/10 dark:bg-purple-950/70 text-purple-700 dark:text-purple-300 border-purple-800 hover:bg-purple-500/10 dark:bg-purple-900/80'
                                : 'bg-[var(--surface-card)] text-muted-foreground border-border hover:bg-surface-raised hover:text-foreground'
                            }`}
                          >
                            <Database className="w-3.5 h-3.5 text-purple-400" />
                            <span>Data Provider</span>
                            {hasDp && (
                              isExpanded ? <ChevronDown className="w-3.5 h-3.5 ml-0.5" /> : <ChevronRight className="w-3.5 h-3.5 ml-0.5" />
                            )}
                          </button>

                          <button
                            type="button"
                            onClick={() => handleMoveUp(idx)}
                            disabled={idx === 0}
                            title="Move Up"
                            className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg disabled:opacity-30 disabled:hover:bg-transparent transition-colors"
                          >
                            <ArrowUp className="w-4 h-4" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleMoveDown(idx)}
                            disabled={idx === testCases.length - 1}
                            title="Move Down"
                            className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-lg disabled:opacity-30 disabled:hover:bg-transparent transition-colors"
                          >
                            <ArrowDown className="w-4 h-4" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleRemoveTestCase(idx)}
                            title="Remove from suite"
                            className="p-1.5 text-muted-foreground hover:text-red-400 hover:bg-surface-raised rounded-lg transition-colors ml-1"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </div>
                      </div>

                      {/* Data Provider Configuration Panel */}
                      {hasDp && isExpanded && (
                        <div className="mt-3 pt-3 border-t border-purple-950/80 space-y-3.5 bg-[var(--surface-card-muted)] p-4 rounded-xl border border-border">
                          <div className="flex items-center justify-between">
                            <div className="flex items-center gap-2">
                              <Database className="w-4 h-4 text-purple-400" />
                              <span className="text-xs font-bold text-purple-200 uppercase tracking-wider">
                                Data-Driven Test Configuration
                              </span>
                            </div>
                            <button
                              type="button"
                              onClick={() => handleToggleDataProvider(idx)}
                              className="text-xs text-rose-400 hover:text-rose-700 dark:text-rose-300 transition-colors"
                            >
                              Disable Data Provider
                            </button>
                          </div>

                          {availableDatasets.length === 0 ? (
                            <div className="p-3 bg-amber-500/10 border border-amber-500/30 rounded-lg text-amber-900 dark:text-amber-200 text-xs flex items-start gap-2.5">
                              <AlertCircle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
                              <div>
                                <p className="font-semibold text-foreground">No Datasets Found in Project</p>
                                <p className="text-foreground mt-0.5">
                                  Use the <strong>Data Manager</strong> section in the project sidebar to import or create datasets first.
                                </p>
                              </div>
                            </div>
                          ) : (
                            <div className="space-y-3">
                              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                                <div>
                                  <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                                    Select Dataset *
                                  </label>
                                  <select
                                    value={link.dataProvider?.datasetId || ''}
                                    onChange={(e) => handleSelectDataset(idx, e.target.value)}
                                    className="w-full px-3 py-1.5 bg-surface border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-purple-500"
                                  >
                                    <option value="">-- Choose a Dataset --</option>
                                    {availableDatasets.map((ds) => (
                                      <option key={ds.id} value={ds.id}>
                                        {ds.name} ({ds.format}, {ds.rowCount} rows, v{ds.version})
                                      </option>
                                    ))}
                                  </select>
                                </div>

                                <div>
                                  <label className="block text-[11px] font-semibold text-foreground uppercase tracking-wider mb-1">
                                    Variable Mapping Profile (Optional)
                                  </label>
                                  <select
                                    value={link.dataProvider?.mappingId || ''}
                                    onChange={(e) => handleSelectMapping(idx, e.target.value)}
                                    disabled={!link.dataProvider?.datasetId}
                                    className="w-full px-3 py-1.5 bg-surface border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-purple-500 disabled:opacity-50"
                                  >
                                    <option value="">Direct Column Match (Default)</option>
                                    {(datasetMappingsMap[link.dataProvider?.datasetId || ''] || []).map((m) => (
                                      <option key={m.id} value={m.id}>
                                        {m.name} {m.isDefault ? '(Default Profile)' : ''}
                                      </option>
                                    ))}
                                  </select>
                                </div>
                              </div>

                              {/* Selected Dataset Summary Card */}
                              {(() => {
                                const selDs = availableDatasets.find((d) => d.id === link.dataProvider?.datasetId);
                                if (!selDs) return null;
                                return (
                                  <div className="p-2.5 bg-purple-500/10 dark:bg-purple-950/20 border border-purple-800/40 rounded-lg text-xs text-foreground flex items-center justify-between flex-wrap gap-2">
                                    <div className="flex items-center gap-2">
                                      <FileSpreadsheet className="w-4 h-4 text-purple-400" />
                                      <span className="font-semibold text-foreground">{selDs.name}</span>
                                      <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-purple-500/20 text-purple-700 dark:text-purple-300 border border-purple-500/30">
                                        {selDs.format}
                                      </span>
                                      <span className="text-muted-foreground">
                                        {selDs.rowCount} rows &bull; {selDs.columns?.length || 0} columns
                                      </span>
                                    </div>
                                    <div className="text-[11px] text-muted-foreground font-mono truncate max-w-xs">
                                      Columns: {selDs.columns.join(', ')}
                                    </div>
                                  </div>
                                );
                              })()}

                              {/* Variable Overrides / Custom Mapping Rules */}
                              <div className="space-y-2 pt-2 border-t border-border">
                                <div className="flex items-center justify-between">
                                  <span className="text-[11px] font-semibold text-foreground">
                                    Variable Overrides / Custom Mapping (Optional)
                                  </span>
                                  <button
                                    type="button"
                                    onClick={() => handleAddOverride(idx)}
                                    disabled={!link.dataProvider?.datasetId}
                                    className="text-[11px] text-purple-400 hover:text-purple-700 dark:text-purple-300 flex items-center gap-1 disabled:opacity-50"
                                  >
                                    <Plus className="w-3 h-3" />
                                    <span>Add Variable Override</span>
                                  </button>
                                </div>

                                {Object.entries(link.dataProvider?.mappingOverrides || {}).map(([vKey, cVal], oIdx) => {
                                  const selDs = availableDatasets.find((d) => d.id === link.dataProvider?.datasetId);
                                  return (
                                    <div key={oIdx} className="flex items-center gap-2">
                                      <input
                                        type="text"
                                        value={vKey}
                                        onChange={(e) => handleUpdateOverride(idx, vKey, e.target.value, cVal)}
                                        placeholder="Variable (e.g. username)"
                                        className="flex-1 px-2.5 py-1 bg-surface border border-border rounded text-xs font-mono text-foreground focus:outline-none focus:border-purple-500"
                                      />
                                      <span className="text-muted-foreground text-xs">→</span>
                                      {selDs && selDs.columns.length > 0 ? (
                                        <select
                                          value={cVal}
                                          onChange={(e) => handleUpdateOverride(idx, vKey, vKey, e.target.value)}
                                          className="flex-1 px-2.5 py-1 bg-surface border border-border rounded text-xs font-mono text-foreground focus:outline-none focus:border-purple-500"
                                        >
                                          <option value="">-- Choose Column --</option>
                                          {selDs.columns.map((col) => (
                                            <option key={col} value={col}>
                                              {col}
                                            </option>
                                          ))}
                                        </select>
                                      ) : (
                                        <input
                                          type="text"
                                          value={cVal}
                                          onChange={(e) => handleUpdateOverride(idx, vKey, vKey, e.target.value)}
                                          placeholder="Dataset Column (e.g. user_email)"
                                          className="flex-1 px-2.5 py-1 bg-surface border border-border rounded text-xs font-mono text-foreground focus:outline-none focus:border-purple-500"
                                        />
                                      )}
                                      <button
                                        type="button"
                                        onClick={() => handleRemoveOverride(idx, vKey)}
                                        className="p-1 text-muted-foreground hover:text-red-400 transition-colors"
                                        title="Remove override"
                                      >
                                        <Trash2 className="w-3.5 h-3.5" />
                                      </button>
                                    </div>
                                  );
                                })}
                              </div>
                            </div>
                          )}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* Footer Actions */}
          <div className="flex items-center justify-between pt-4 border-t border-border">
            <button
              type="button"
              onClick={handleValidate}
              disabled={isValidating || testCases.length === 0}
              className="flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold text-foreground bg-[var(--surface-card)] hover:bg-surface-raised border border-border rounded-xl transition-colors disabled:opacity-50"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isValidating ? 'animate-spin' : ''}`} />
              <span>Validate Suite</span>
            </button>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 text-sm font-medium text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-xl transition-colors"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={isSaving || !name.trim() || testCases.length === 0}
                className="flex items-center gap-2 px-5 py-2 bg-brand-600 hover:bg-brand-500 text-white text-sm font-semibold rounded-xl transition-colors disabled:opacity-50 shadow-lg shadow-brand-500/20"
              >
                <Save className="w-4 h-4" />
                <span>{isSaving ? 'Saving...' : suiteId ? 'Save Changes' : 'Create Suite'}</span>
              </button>
            </div>
          </div>
        </form>
        )}
      </div>
    </div>
  );
};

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
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import {
  TestSuite,
  TestSuiteTestCaseLink,
  FailurePolicy,
  SuiteBrowserMode,
  BrowserEngine,
  TestCaseSummary,
  SuiteValidationResult,
  DataProviderConfig,
  DataProviderType,
  DatasetPreviewResponse,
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

  // Stage 9D: Data Provider State
  const [expandedDpLinkId, setExpandedDpLinkId] = useState<string | null>(null);
  const [dpValidatingLinkId, setDpValidatingLinkId] = useState<string | null>(null);
  const [dpPreviewMap, setDpPreviewMap] = useState<Record<string, DatasetPreviewResponse>>({});
  const [dpErrorMap, setDpErrorMap] = useState<Record<string, string>>({});

  // Load available project test cases & suite if editing
  useEffect(() => {
    if (!isOpen) return;

    const loadData = async () => {
      setIsLoading(true);
      setErrorMessage(null);
      setValidationResult(null);

      try {
        const tcList = await api.listTestCases(projectId);
        setAvailableTestCases(tcList);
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
      } catch (err: any) {
        setErrorMessage(err.message || 'Failed to load test suite data');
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

  // Stage 9D: Data Provider Handlers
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
          type: 'CSV',
          file: '',
          mapping: {},
        },
      };
      setExpandedDpLinkId(item.id);
    }
    setTestCases(updated);
    setValidationResult(null);
  };

  const handleUpdateDataProvider = (index: number, dp: DataProviderConfig) => {
    const updated = [...testCases];
    updated[index] = { ...updated[index], dataProvider: dp };
    setTestCases(updated);
    setValidationResult(null);
  };

  const handleValidateDataset = async (link: TestSuiteTestCaseLink) => {
    if (!link.dataProvider?.file?.trim()) {
      setDpErrorMap((prev) => ({ ...prev, [link.id]: 'Please enter a dataset file path' }));
      return;
    }

    setDpValidatingLinkId(link.id);
    setDpErrorMap((prev) => {
      const next = { ...prev };
      delete next[link.id];
      return next;
    });

    try {
      const res = await api.validateDataset(projectId, {
        file: link.dataProvider.file.trim(),
        type: link.dataProvider.type,
      });
      setDpPreviewMap((prev) => ({ ...prev, [link.id]: res }));
      if (!res.valid && res.errorMessage) {
        setDpErrorMap((prev) => ({ ...prev, [link.id]: res.errorMessage! }));
      }
    } catch (err: any) {
      const msg = err.apiError?.message || err.message || 'Dataset validation failed';
      setDpErrorMap((prev) => ({ ...prev, [link.id]: msg }));
    } finally {
      setDpValidatingLinkId(null);
    }
  };

  const handleAddMapping = (linkIndex: number) => {
    const link = testCases[linkIndex];
    if (!link.dataProvider) return;
    const currentMapping = link.dataProvider.mapping || {};
    const newKey = `var_${Object.keys(currentMapping).length + 1}`;
    handleUpdateDataProvider(linkIndex, {
      ...link.dataProvider,
      mapping: { ...currentMapping, [newKey]: '' },
    });
  };

  const handleUpdateMapping = (linkIndex: number, oldKey: string, newKey: string, columnVal: string) => {
    const link = testCases[linkIndex];
    if (!link.dataProvider) return;
    const currentMapping = { ...(link.dataProvider.mapping || {}) };
    if (oldKey !== newKey) {
      delete currentMapping[oldKey];
    }
    currentMapping[newKey] = columnVal;
    handleUpdateDataProvider(linkIndex, {
      ...link.dataProvider,
      mapping: currentMapping,
    });
  };

  const handleRemoveMapping = (linkIndex: number, keyToRemove: string) => {
    const link = testCases[linkIndex];
    if (!link.dataProvider) return;
    const currentMapping = { ...(link.dataProvider.mapping || {}) };
    delete currentMapping[keyToRemove];
    handleUpdateDataProvider(linkIndex, {
      ...link.dataProvider,
      mapping: currentMapping,
    });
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
    } catch (err: any) {
      setErrorMessage(err.message || 'Validation request failed');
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
            dataProvider: tc.dataProvider?.file?.trim() ? tc.dataProvider : undefined,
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
        if (testCases.some((tc) => tc.dataProvider?.file?.trim())) {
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
              dataProvider: tc.dataProvider?.file?.trim() ? tc.dataProvider : undefined,
            })),
          });
        }
      }

      onSaved(savedSuite);
      onClose();
    } catch (err: any) {
      if (err instanceof ApiClientError && err.apiError?.message) {
        setErrorMessage(err.apiError.message);
      } else {
        setErrorMessage(err.message || 'Failed to save test suite');
      }
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm overflow-y-auto">
      <div className="relative w-full max-w-3xl bg-slate-900 border border-slate-800 rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[90vh]">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800 bg-slate-900/60">
          <div className="flex items-center gap-3">
            <div className="p-2 bg-brand-500/10 text-brand-400 rounded-lg">
              <FolderKanban className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-white">
                {suiteId ? 'Edit Test Suite' : 'Create New Test Suite'}
              </h2>
              <p className="text-xs text-slate-400">
                Configure sequential test case execution order and failure policies
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-lg transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Form Body */}
        {isLoading ? (
          <div className="flex-1 flex items-center justify-center p-12 text-slate-400">
            <RefreshCw className="w-6 h-6 animate-spin mr-2 text-brand-400" />
            <span className="text-sm">Loading test suite data...</span>
          </div>
        ) : (
          <form onSubmit={handleSave} className="flex-1 overflow-y-auto p-6 space-y-6">
            {errorMessage && (
              <div className="flex items-start gap-3 p-3.5 bg-red-950/40 border border-red-800/60 rounded-xl text-red-200 text-sm">
              <AlertCircle className="w-5 h-5 text-red-400 shrink-0 mt-0.5" />
              <div className="flex-1 font-medium">{errorMessage}</div>
            </div>
          )}

          {validationResult && (
            <div
              className={`flex items-start gap-3 p-3.5 rounded-xl text-sm border ${
                validationResult.valid
                  ? 'bg-emerald-950/40 border-emerald-800/60 text-emerald-200'
                  : 'bg-amber-950/40 border-amber-800/60 text-amber-200'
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
                        <span className="font-mono text-amber-300">{issue.field}:</span> {issue.message}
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
              <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300 mb-1.5">
                Suite Name <span className="text-red-400">*</span>
              </label>
              <input
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="e.g. Smoke_Regression_Suite"
                required
                className="w-full px-3.5 py-2.5 bg-slate-950 border border-slate-700/80 rounded-xl text-slate-100 placeholder-slate-500 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 focus:border-transparent transition-all"
              />
            </div>

            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300 mb-1.5">
                Description
              </label>
              <textarea
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Brief summary of test cases grouped in this suite..."
                rows={2}
                className="w-full px-3.5 py-2 bg-slate-950 border border-slate-700/80 rounded-xl text-slate-100 placeholder-slate-500 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 focus:border-transparent transition-all"
              />
            </div>

            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300 mb-1.5">
                Tags (comma separated)
              </label>
              <input
                type="text"
                value={tagsInput}
                onChange={(e) => setTagsInput(e.target.value)}
                placeholder="e.g. smoke, critical, regression"
                className="w-full px-3.5 py-2 bg-slate-950 border border-slate-700/80 rounded-xl text-slate-100 placeholder-slate-500 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 focus:border-transparent transition-all"
              />
            </div>
          </div>

          {/* Failure Policy Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
              Failure Policy <span className="text-red-400">*</span>
            </label>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  failurePolicy === 'CONTINUE_ON_FAILURE'
                    ? 'bg-brand-950/40 border-brand-500/80 text-brand-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-slate-200">
                    <ShieldCheck className="w-4 h-4 text-emerald-400" />
                    <span>Continue on Failure</span>
                  </div>
                  <p className="text-xs text-slate-400 leading-relaxed">
                    Executes all remaining test cases even if an earlier test case fails. Suite outcome reflects any failures.
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  failurePolicy === 'STOP_ON_FAILURE'
                    ? 'bg-rose-950/40 border-rose-500/80 text-rose-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-slate-200">
                    <ShieldAlert className="w-4 h-4 text-rose-400" />
                    <span>Stop on Failure</span>
                  </div>
                  <p className="text-xs text-slate-400 leading-relaxed">
                    Immediately aborts subsequent test cases if any test case fails, marking remaining cases as NOT_RUN.
                  </p>
                </div>
              </label>
            </div>
          </div>

          {/* Browser Execution Mode Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
              Browser Execution Mode <span className="text-red-400">*</span>
            </label>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  browserMode === 'ISOLATED'
                    ? 'bg-brand-950/40 border-brand-500/80 text-brand-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-slate-200">
                    <Layers className="w-4 h-4 text-cyan-400" />
                    <span>Isolated Session</span>
                  </div>
                  <p className="text-xs text-slate-400 leading-relaxed">
                    Each test case runs in its own clean browser session. Default for complete test independence.
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3.5 rounded-xl border cursor-pointer transition-all ${
                  browserMode === 'SHARED_SESSION'
                    ? 'bg-brand-950/40 border-brand-500/80 text-brand-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="flex items-center gap-1.5 font-semibold text-sm text-slate-200">
                    <Globe className="w-4 h-4 text-emerald-400" />
                    <span>Shared Session</span>
                  </div>
                  <p className="text-xs text-slate-400 leading-relaxed">
                    Test cases share a single browser session, preserving login state, cookies, storage, and current page.
                  </p>
                </div>
              </label>
            </div>
          </div>

          {/* Default Browser Engine Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
              Default Browser Engine <span className="text-red-400">*</span>
            </label>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <label
                className={`relative flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                  browser === 'CHROMIUM'
                    ? 'bg-sky-950/40 border-sky-500/80 text-sky-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="font-semibold text-sm text-slate-200">Chromium</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Chrome &amp; Chromium engine (Default)
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                  browser === 'FIREFOX'
                    ? 'bg-sky-950/40 border-sky-500/80 text-sky-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="font-semibold text-sm text-slate-200">Firefox</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Mozilla Firefox Gecko engine
                  </p>
                </div>
              </label>

              <label
                className={`relative flex items-start gap-3 p-3 rounded-xl border cursor-pointer transition-all ${
                  browser === 'WEBKIT'
                    ? 'bg-sky-950/40 border-sky-500/80 text-sky-200'
                    : 'bg-slate-950/60 border-slate-800 text-slate-400 hover:border-slate-700'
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
                  <div className="font-semibold text-sm text-slate-200">WebKit</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Apple Safari WebKit engine
                  </p>
                </div>
              </label>
            </div>
          </div>

          {/* Parallel Execution Workers Selection */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <label className="block text-xs font-semibold uppercase tracking-wider text-slate-300">
                Parallel Execution Workers
              </label>
              <span className={`text-xs font-mono font-semibold px-2 py-0.5 rounded-full border ${
                parallelWorkers > 1
                  ? 'bg-purple-950/70 text-purple-300 border-purple-800'
                  : 'bg-slate-800 text-slate-300 border-slate-700'
              }`}>
                {parallelWorkers > 1 ? `Parallel (${parallelWorkers} workers)` : 'Sequential (1 worker)'}
              </span>
            </div>

            {browserMode === 'SHARED_SESSION' ? (
              <div className="flex items-start gap-2.5 p-3 rounded-xl bg-amber-950/30 border border-amber-800/60 text-amber-300 text-xs">
                <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-amber-400" />
                <div>
                  <span className="font-semibold">Shared Session Incompatibility:</span> Parallel execution is only supported in Isolated Session mode. Shared session requires sequential execution (1 worker) to prevent cross-test browser race conditions.
                </div>
              </div>
            ) : (
              <div className="p-3.5 bg-slate-950/60 border border-slate-800 rounded-xl space-y-3">
                <div className="flex items-center gap-3">
                  <Users className="w-4 h-4 text-purple-400 shrink-0" />
                  <input
                    type="range"
                    min="1"
                    max="8"
                    step="1"
                    value={parallelWorkers}
                    onChange={(e) => setParallelWorkers(parseInt(e.target.value, 10))}
                    className="w-full accent-purple-500 cursor-pointer h-2 bg-slate-800 rounded-lg"
                  />
                  <span className="text-sm font-bold text-white font-mono w-6 text-center">
                    {parallelWorkers}
                  </span>
                </div>
                <div className="flex justify-between text-[11px] text-slate-500 font-mono">
                  <span>1 (Sequential)</span>
                  <span>2</span>
                  <span>4</span>
                  <span>6</span>
                  <span>8 (Max Project)</span>
                </div>
                <p className="text-xs text-slate-400 leading-relaxed">
                  {parallelWorkers === 1
                    ? 'Test cases execute one-by-one in sequential order.'
                    : `Executes up to ${parallelWorkers} test cases concurrently with thread-confined isolated browser sessions (global cap: 16, project cap: 8).`}
                </p>
              </div>
            )}
          </div>

          {/* Test Case Membership & Ordering */}
          <div className="space-y-3 pt-2 border-t border-slate-800">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-sm font-bold text-slate-200">
                  Sequential Test Cases ({testCases.length})
                </h3>
                <p className="text-xs text-slate-400">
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
                className="flex-1 px-3.5 py-2 bg-slate-950 border border-slate-700/80 rounded-xl text-slate-100 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 transition-all disabled:opacity-50"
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
                className="flex items-center gap-1.5 px-4 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 text-sm font-semibold rounded-xl border border-slate-700 transition-colors disabled:opacity-50"
              >
                <Plus className="w-4 h-4" />
                <span>Add Test Case</span>
              </button>
            </div>

            {/* Test Case Reorder List */}
            {testCases.length === 0 ? (
              <div className="p-8 text-center rounded-xl border border-dashed border-slate-800 bg-slate-950/40 text-slate-500 text-xs">
                No test cases added yet. Select a test case above and click "Add Test Case".
              </div>
            ) : (
              <div className="space-y-2.5 max-h-[380px] overflow-y-auto pr-1">
                {testCases.map((link, idx) => {
                  const isExpanded = expandedDpLinkId === link.id;
                  const hasDp = !!link.dataProvider;
                  const preview = dpPreviewMap[link.id];
                  const dpError = dpErrorMap[link.id];
                  const isValidatingThis = dpValidatingLinkId === link.id;

                  return (
                    <div
                      key={link.id || idx}
                      className={`p-3 bg-slate-950 border rounded-xl transition-all ${
                        hasDp ? 'border-purple-900/60 shadow-sm' : 'border-slate-800 hover:border-slate-700'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <div className="flex items-center gap-3 min-w-0">
                          <div className="w-6 h-6 rounded-md bg-brand-500/10 text-brand-400 text-xs font-bold flex items-center justify-center shrink-0">
                            {idx + 1}
                          </div>
                          <div className="min-w-0">
                            <div className="flex items-center gap-2 flex-wrap">
                              <span className="text-sm font-medium text-slate-200 truncate">
                                {link.testCaseName || link.testCaseId}
                              </span>
                              {link.exists === false && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-semibold bg-red-950 text-red-400 border border-red-800">
                                  Missing in Repo
                                </span>
                              )}
                              {hasDp && link.dataProvider?.file && (
                                <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-semibold bg-purple-950 text-purple-300 border border-purple-800 flex items-center gap-1">
                                  <Database className="w-3 h-3 text-purple-400" />
                                  <span>{link.dataProvider.type}: {link.dataProvider.file}</span>
                                </span>
                              )}
                            </div>
                            <span className="text-[11px] text-slate-500 font-mono">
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
                            title="Configure Data Provider (CSV/JSON)"
                            className={`flex items-center gap-1 px-2.5 py-1 text-xs font-semibold rounded-lg border transition-colors ${
                              hasDp
                                ? 'bg-purple-950/70 text-purple-300 border-purple-800 hover:bg-purple-900/80'
                                : 'bg-slate-900 text-slate-400 border-slate-700 hover:bg-slate-800 hover:text-slate-200'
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
                            className="p-1.5 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-lg disabled:opacity-30 disabled:hover:bg-transparent transition-colors"
                          >
                            <ArrowUp className="w-4 h-4" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleMoveDown(idx)}
                            disabled={idx === testCases.length - 1}
                            title="Move Down"
                            className="p-1.5 text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-lg disabled:opacity-30 disabled:hover:bg-transparent transition-colors"
                          >
                            <ArrowDown className="w-4 h-4" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleRemoveTestCase(idx)}
                            title="Remove from suite"
                            className="p-1.5 text-slate-400 hover:text-red-400 hover:bg-slate-800 rounded-lg transition-colors ml-1"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </div>
                      </div>

                      {/* Data Provider Configuration Panel */}
                      {hasDp && isExpanded && (
                        <div className="mt-3 pt-3 border-t border-purple-950/80 space-y-3 bg-slate-900/60 p-3 rounded-xl border border-slate-800/80">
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
                              className="text-xs text-rose-400 hover:text-rose-300 transition-colors"
                            >
                              Disable Data Provider
                            </button>
                          </div>

                          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                            <div>
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Dataset Format
                              </label>
                              <select
                                value={link.dataProvider?.type || 'CSV'}
                                onChange={(e) =>
                                  handleUpdateDataProvider(idx, {
                                    ...link.dataProvider!,
                                    type: e.target.value as DataProviderType,
                                  })
                                }
                                className="w-full px-3 py-1.5 bg-slate-950 border border-slate-700 rounded-lg text-xs text-white focus:outline-none focus:border-purple-500"
                              >
                                <option value="CSV">CSV (.csv)</option>
                                <option value="JSON">JSON (.json)</option>
                              </select>
                            </div>

                            <div className="sm:col-span-2">
                              <label className="block text-[11px] font-semibold text-slate-400 uppercase tracking-wider mb-1">
                                Dataset File Path (Relative to Workspace)
                              </label>
                              <div className="flex items-center gap-2">
                                <input
                                  type="text"
                                  value={link.dataProvider?.file || ''}
                                  onChange={(e) =>
                                    handleUpdateDataProvider(idx, {
                                      ...link.dataProvider!,
                                      file: e.target.value,
                                    })
                                  }
                                  placeholder="e.g. data/users.csv or data/test-cases.json"
                                  className="flex-1 px-3 py-1.5 bg-slate-950 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-600 focus:outline-none focus:border-purple-500"
                                />
                                <button
                                  type="button"
                                  onClick={() => handleValidateDataset(link)}
                                  disabled={isValidatingThis || !link.dataProvider?.file?.trim()}
                                  className="flex items-center gap-1.5 px-3 py-1.5 bg-purple-950/80 hover:bg-purple-900 border border-purple-800 text-purple-200 text-xs font-semibold rounded-lg transition-colors disabled:opacity-50 shrink-0"
                                >
                                  <RefreshCw className={`w-3.5 h-3.5 ${isValidatingThis ? 'animate-spin' : ''}`} />
                                  <span>Validate & Preview</span>
                                </button>
                              </div>
                            </div>
                          </div>

                          {/* Variable Mapping Section */}
                          <div className="space-y-1.5 pt-1">
                            <div className="flex items-center justify-between">
                              <span className="text-[11px] font-semibold text-slate-300">
                                Variable Overrides / Mapping (Optional)
                              </span>
                              <button
                                type="button"
                                onClick={() => handleAddMapping(idx)}
                                className="text-[11px] text-purple-400 hover:text-purple-300 flex items-center gap-1"
                              >
                                <Plus className="w-3 h-3" />
                                <span>Add Column Mapping</span>
                              </button>
                            </div>
                            <p className="text-[10px] text-slate-500">
                              By default, parameter {'${col}'} maps directly to dataset column <code className="text-purple-300">col</code>. Add mappings to alias different variable names.
                            </p>

                            {Object.entries(link.dataProvider?.mapping || {}).map(([vKey, cVal], mIdx) => (
                              <div key={mIdx} className="flex items-center gap-2">
                                <input
                                  type="text"
                                  value={vKey}
                                  onChange={(e) => handleUpdateMapping(idx, vKey, e.target.value, cVal)}
                                  placeholder="Variable (e.g. username)"
                                  className="flex-1 px-2.5 py-1 bg-slate-950 border border-slate-700 rounded text-xs font-mono text-white focus:outline-none focus:border-purple-500"
                                />
                                <span className="text-slate-500 text-xs">→</span>
                                <input
                                  type="text"
                                  value={cVal}
                                  onChange={(e) => handleUpdateMapping(idx, vKey, vKey, e.target.value)}
                                  placeholder="Dataset Column (e.g. user_email)"
                                  className="flex-1 px-2.5 py-1 bg-slate-950 border border-slate-700 rounded text-xs font-mono text-white focus:outline-none focus:border-purple-500"
                                />
                                <button
                                  type="button"
                                  onClick={() => handleRemoveMapping(idx, vKey)}
                                  className="p-1 text-slate-500 hover:text-red-400 transition-colors"
                                  title="Remove mapping"
                                >
                                  <Trash2 className="w-3.5 h-3.5" />
                                </button>
                              </div>
                            ))}
                          </div>

                          {/* Validation Error Banner */}
                          {dpError && (
                            <div className="p-2.5 rounded-lg bg-red-950/60 border border-red-800 text-red-200 text-xs flex items-center gap-2">
                              <AlertCircle className="w-4 h-4 text-red-400 shrink-0" />
                              <span>{dpError}</span>
                            </div>
                          )}

                          {/* Preview Result */}
                          {preview && preview.valid && (
                            <div className="space-y-2 p-2.5 rounded-lg bg-purple-950/20 border border-purple-800/40">
                              <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                                <div className="flex items-center gap-2 text-emerald-400 font-semibold">
                                  <CheckCircle2 className="w-4 h-4" />
                                  <span>Valid Dataset: {preview.rowCount} rows, {preview.columns?.length || 0} columns</span>
                                </div>
                                {preview.sha256 && (
                                  <span className="text-[10px] font-mono text-slate-500">
                                    SHA-256: {preview.sha256.substring(0, 16)}...
                                  </span>
                                )}
                              </div>

                              {preview.columns && preview.columns.length > 0 && (
                                <div className="text-[11px] text-slate-400 flex items-center gap-1.5 flex-wrap">
                                  <span className="font-semibold text-slate-300">Columns:</span>
                                  {preview.columns.map((c, cIdx) => (
                                    <span key={cIdx} className="px-1.5 py-0.5 rounded bg-slate-800 text-purple-300 font-mono text-[10px] border border-slate-700">
                                      {c}
                                    </span>
                                  ))}
                                </div>
                              )}

                              {preview.previewRows && preview.previewRows.length > 0 && (
                                <div className="overflow-x-auto max-h-36 rounded border border-slate-800">
                                  <table className="w-full text-[11px] text-left border-collapse">
                                    <thead className="bg-slate-900 text-slate-300 font-mono uppercase text-[10px]">
                                      <tr>
                                        <th className="px-2 py-1 border-b border-slate-800">#</th>
                                        {preview.columns.map((col) => (
                                          <th key={col} className="px-2 py-1 border-b border-slate-800 whitespace-nowrap">
                                            {col}
                                          </th>
                                        ))}
                                      </tr>
                                    </thead>
                                    <tbody className="divide-y divide-slate-800/50 bg-slate-950/60 font-mono text-slate-300">
                                      {preview.previewRows.map((row, rIdx) => (
                                        <tr key={rIdx} className="hover:bg-slate-900/40">
                                          <td className="px-2 py-1 text-slate-500">{rIdx + 1}</td>
                                          {preview.columns.map((col) => (
                                            <td key={col} className="px-2 py-1 whitespace-nowrap text-slate-300">
                                              {row[col] ?? ''}
                                            </td>
                                          ))}
                                        </tr>
                                      ))}
                                    </tbody>
                                  </table>
                                </div>
                              )}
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
          <div className="flex items-center justify-between pt-4 border-t border-slate-800">
            <button
              type="button"
              onClick={handleValidate}
              disabled={isValidating || testCases.length === 0}
              className="flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold text-slate-300 bg-slate-800/80 hover:bg-slate-800 border border-slate-700 rounded-xl transition-colors disabled:opacity-50"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isValidating ? 'animate-spin' : ''}`} />
              <span>Validate Suite</span>
            </button>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 text-sm font-medium text-slate-400 hover:text-slate-200 hover:bg-slate-800 rounded-xl transition-colors"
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

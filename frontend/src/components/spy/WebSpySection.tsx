import React, { useState, useEffect, useRef } from 'react';
import {
  Compass,
  Globe,
  Play,
  Pause,
  Square,
  RefreshCw,
  Crosshair,
  CheckCircle2,
  AlertCircle,
  Layers,
  Sparkles,
  Shield,
  Check,
  Search,
  Bookmark,
  Trash2,
  Chrome,
  Loader2,
  Save,
  Edit2,
  X,
} from 'lucide-react';
import { api, ApiClientError } from '../../api/client';
import {
  WebSpySessionResponse,
  LocatorCandidate,
  LocatorStrategy,
  TestObjectLocator,
} from '../../types';
import { useExtensionBridge } from '../../hooks/useExtensionBridge';

interface WebSpySectionProps {
  projectId: string;
  onObjectSaved?: () => void;
}

export const WebSpySection: React.FC<WebSpySectionProps> = ({ projectId, onObjectSaved }) => {
  // Extension Bridge Hook
  const extensionBridge = useExtensionBridge(projectId);

  // Mode Selection: 'EXTENSION' or 'SERVER'
  const [spyMode, setSpyMode] = useState<'EXTENSION' | 'SERVER'>('SERVER');

  // Server Playwright Session State
  const [session, setSession] = useState<WebSpySessionResponse | null>(null);
  const [targetUrl, setTargetUrl] = useState('https://example.com');
  const [headless, setHeadless] = useState(false);
  const [isStarting, setIsStarting] = useState(false);
  const [isNavigating, setIsNavigating] = useState(false);
  const [isTogglingInspect, setIsTogglingInspect] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Programmatic element selection input (Server mode)
  const [manualSelector, setManualSelector] = useState('');
  const [isSelectingElement, setIsSelectingElement] = useState(false);

  // Editable candidate locators
  const [candidates, setCandidates] = useState<LocatorCandidate[]>([]);

  // Live validator tool state
  const [testStrategy, setTestStrategy] = useState<LocatorStrategy>('CSS');
  const [testValue, setTestValue] = useState('');
  const [testResult, setTestResult] = useState<{ matchCount: number; unique: boolean; valid: boolean; error?: string } | null>(null);
  const [isValidating, setIsValidating] = useState(false);

  // Save / Stage Form State
  const [objectName, setObjectName] = useState('');
  const [objectCategory, setObjectCategory] = useState('');
  const [objectDescription, setObjectDescription] = useState('');
  const [isSaving, setIsSaving] = useState(false);

  // Phase E5A: Staged Object Persistence & Inline Edit State
  const [editingStagedId, setEditingStagedId] = useState<string | null>(null);
  const [editStagedName, setEditStagedName] = useState<string>('');
  const [editStagedCategory, setEditStagedCategory] = useState<string>('');
  const [isBatchSaving, setIsBatchSaving] = useState<boolean>(false);

  // Polling ref to monitor active server session state
  const pollIntervalRef = useRef<NodeJS.Timeout | null>(null);

  // Auto-switch to Extension mode if paired extension is detected
  useEffect(() => {
    if (extensionBridge.isExtensionDetected && extensionBridge.pairingStatus === 'PAIRED') {
      setSpyMode('EXTENSION');
    }
  }, [extensionBridge.isExtensionDetected, extensionBridge.pairingStatus]);

  // Synchronize candidate locators and suggested object name when extension captures an element
  useEffect(() => {
    if (extensionBridge.inspectedElement && extensionBridge.locatorCandidates.length > 0) {
      setCandidates(extensionBridge.locatorCandidates);
      if (extensionBridge.suggestedObjectName) {
        setObjectName(extensionBridge.suggestedObjectName);
      }
      setObjectDescription(
        `Inspected <${extensionBridge.inspectedElement.tagName}> element from ${extensionBridge.activeSpyUrl || 'browser'}`
      );
    }
  }, [extensionBridge.inspectedElement, extensionBridge.locatorCandidates, extensionBridge.suggestedObjectName, extensionBridge.activeSpyUrl]);

  // Server-side Playwright Session Handlers
  const startSession = async () => {
    if (!targetUrl.trim()) {
      setErrorMessage('Please enter a target URL');
      return;
    }
    setIsStarting(true);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      const res = await api.startSpySession(projectId, {
        url: targetUrl.trim(),
        headless: headless,
      });
      setSession(res);
      setCandidates(res.locatorCandidates || []);
      if (res.selectedElement) {
        suggestObjectName(res.selectedElement);
      }
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to start Web Spy browser session');
      }
    } finally {
      setIsStarting(false);
    }
  };

  const endSession = async () => {
    if (!session) return;
    try {
      await api.closeSpySession(projectId, session.sessionId);
    } catch (err) {
      console.warn('Error closing session:', err);
    } finally {
      setSession(null);
      setCandidates([]);
      setObjectName('');
      setSuccessMessage(null);
      setErrorMessage(null);
    }
  };

  const handleNavigate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session || !targetUrl.trim()) return;
    setIsNavigating(true);
    setErrorMessage(null);
    try {
      const res = await api.navigateSpySession(projectId, session.sessionId, { url: targetUrl.trim() });
      setSession(res);
      setCandidates(res.locatorCandidates || []);
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      }
    } finally {
      setIsNavigating(false);
    }
  };

  const toggleInspectMode = async () => {
    if (!session) return;
    setIsTogglingInspect(true);
    try {
      const res = await api.toggleInspectMode(projectId, session.sessionId, {
        enabled: !session.inspectModeActive,
      });
      setSession(res);
    } catch (err) {
      console.warn('Error toggling inspect mode:', err);
    } finally {
      setIsTogglingInspect(false);
    }
  };

  const handleSelectBySelector = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session || !manualSelector.trim()) return;
    setIsSelectingElement(true);
    setErrorMessage(null);
    try {
      const res = await api.selectSpyElement(projectId, session.sessionId, {
        selector: manualSelector.trim(),
      });
      setSession(res);
      setCandidates(res.locatorCandidates || []);
      if (res.selectedElement) {
        suggestObjectName(res.selectedElement);
      }
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      }
    } finally {
      setIsSelectingElement(false);
    }
  };

  // Phase E4: Extension Session Handlers
  const handleStartExtensionSpy = async () => {
    const trimmedUrl = targetUrl.trim();
    if (!trimmedUrl) {
      setErrorMessage('Please enter a target URL to inspect.');
      return;
    }
    try {
      const parsed = new URL(trimmedUrl);
      if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
        setErrorMessage('Only http:// and https:// URLs can be inspected.');
        return;
      }
    } catch {
      setErrorMessage('Please enter a valid URL (e.g. https://www.saucedemo.com/)');
      return;
    }

    setErrorMessage(null);
    setSuccessMessage(null);
    setIsStarting(true);
    try {
      const res = await extensionBridge.startSpy(trimmedUrl);
      if (!res.success) {
        setErrorMessage(res.error || 'Failed to start browser extension Object Spy');
      }
    } catch (err: any) {
      setErrorMessage(err.message || 'Extension communication error');
    } finally {
      setIsStarting(false);
    }
  };

  const handleStopExtensionSpy = async () => {
    try {
      await extensionBridge.stopSpy();
      setCandidates([]);
      setObjectName('');
    } catch (err: any) {
      console.warn('Error stopping extension spy:', err);
    }
  };

  const handleToggleExtensionPause = async () => {
    if (extensionBridge.spyStatus === 'PAUSED') {
      await extensionBridge.resumeSpy();
    } else {
      await extensionBridge.pauseSpy();
    }
  };

  const handleClearExtensionSelection = async () => {
    await extensionBridge.clearSpySelection();
    setCandidates([]);
    setObjectName('');
  };

  // Live Locator Tester (Works for both Server and Extension Mode)
  const handleTestLocator = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!testValue.trim()) return;
    setIsValidating(true);
    setTestResult(null);

    if (spyMode === 'EXTENSION' && extensionBridge.spyStatus !== 'IDLE') {
      try {
        const res = await extensionBridge.validateSpyLocator(testStrategy, testValue.trim());
        setTestResult({
          matchCount: res.matchCount,
          unique: res.isUnique,
          valid: res.isValid,
          error: res.errorMessage,
        });
      } catch (err: any) {
        setTestResult({
          matchCount: 0,
          unique: false,
          valid: false,
          error: err.message || 'Validation failed',
        });
      } finally {
        setIsValidating(false);
      }
      return;
    }

    if (!session) {
      setIsValidating(false);
      return;
    }

    try {
      const res = await api.validateSpyLocator(projectId, session.sessionId, {
        strategy: testStrategy,
        value: testValue.trim(),
      });
      setTestResult({
        matchCount: res.matchCount,
        unique: res.unique,
        valid: res.valid,
        error: res.errorMessage,
      });
    } catch (err) {
      console.warn('Locator validation error:', err);
    } finally {
      setIsValidating(false);
    }
  };

  const suggestObjectName = (element: NonNullable<WebSpySessionResponse['selectedElement']>) => {
    let base = '';
    const tag = element.tagName.toLowerCase();
    const prefix = tag === 'button' ? 'btn' : tag === 'input' ? 'input' : tag === 'a' ? 'link' : tag;

    if (element.testId) {
      base = `${prefix}_${element.testId.replace(/[^a-zA-Z0-9_]/g, '_')}`;
    } else if (element.id) {
      base = `${prefix}_${element.id.replace(/[^a-zA-Z0-9_]/g, '_')}`;
    } else if (element.name) {
      base = `${prefix}_${element.name.replace(/[^a-zA-Z0-9_]/g, '_')}`;
    } else if (element.innerText && element.innerText.length < 30) {
      base = `${prefix}_${element.innerText.trim().toLowerCase().replace(/[^a-zA-Z0-9_]/g, '_')}`;
    } else {
      base = `${prefix}_element`;
    }
    setObjectName(base.replace(/_+/g, '_'));
    setObjectDescription(`Inspected <${element.tagName}> element from ${session?.pageTitle || 'page'}`);
  };

  // Phase E4: Local Staging Handler (Strictly in-memory, ZERO backend calls)
  const handleStageObjectLocally = (e: React.FormEvent) => {
    e.preventDefault();
    if (!objectName.trim()) {
      setErrorMessage('Object Name is required to stage an object.');
      return;
    }

    const enabledLocators = candidates.filter((c) => c.enabled);
    if (enabledLocators.length === 0) {
      setErrorMessage('Please enable at least one locator candidate to stage this object.');
      return;
    }

    const staged = extensionBridge.stageObject({
      name: objectName.trim(),
      description: objectDescription.trim() || undefined,
      category: objectCategory.trim() || undefined,
      preferredLocator: enabledLocators[0],
      locators: enabledLocators,
      metadata: extensionBridge.inspectedElement,
    });

    setSuccessMessage(`Test Object "${staged.name}" staged in local session memory!`);
    setErrorMessage(null);
  };

  // Phase E5A: Save a single staged object to Object Repository
  const handleSaveStagedObject = async (stagedId: string) => {
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      const saved = await extensionBridge.persistStagedObject(stagedId, projectId);
      setSuccessMessage(`Test Object "${saved.name}" successfully saved to Object Repository!`);
      if (onObjectSaved) {
        onObjectSaved();
      }
    } catch (err: unknown) {
      if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to save staged object to Object Repository.');
      }
    }
  };

  // Phase E5A: Save all staged objects sequentially
  const handleSaveAllStagedObjects = async () => {
    setErrorMessage(null);
    setSuccessMessage(null);
    setIsBatchSaving(true);
    try {
      const result = await extensionBridge.persistAllStagedObjects(projectId);
      if (result.succeeded.length > 0 && onObjectSaved) {
        onObjectSaved();
      }
      if (result.failed.length === 0) {
        setSuccessMessage(`Successfully saved ${result.succeeded.length} test object(s) to Object Repository!`);
      } else if (result.succeeded.length === 0) {
        setErrorMessage(`Failed to save all ${result.failed.length} object(s). Please review errors.`);
      } else {
        setSuccessMessage(`Saved ${result.succeeded.length} object(s). ${result.failed.length} failed: ${result.failed.map((f) => f.name).join(', ')}`);
      }
    } catch (err: unknown) {
      if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to batch save staged objects.');
      }
    } finally {
      setIsBatchSaving(false);
    }
  };

  const handleStartEditStaged = (stagedId: string, currentName: string, currentCategory?: string) => {
    setEditingStagedId(stagedId);
    setEditStagedName(currentName);
    setEditStagedCategory(currentCategory || '');
  };

  const handleSaveEditStaged = (stagedId: string) => {
    extensionBridge.updateStagedObject(stagedId, {
      name: editStagedName.trim(),
      category: editStagedCategory.trim() || undefined,
      errorMessage: undefined,
    });
    setEditingStagedId(null);
  };

  const handleCancelEditStaged = () => {
    setEditingStagedId(null);
  };

  // Stage 5: Save to Object Repository (Server Mode)
  const handleSaveObject = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session || !objectName.trim()) return;
    setIsSaving(true);
    setErrorMessage(null);
    setSuccessMessage(null);

    const enabledLocators: TestObjectLocator[] = candidates
      .filter((c) => c.enabled)
      .map((c, idx) => ({
        strategy: c.strategy,
        value: c.value,
        exact: c.exact,
        priority: idx + 1,
        enabled: true,
      }));

    if (enabledLocators.length === 0) {
      setErrorMessage('Please enable at least one locator candidate to save this object.');
      setIsSaving(false);
      return;
    }

    try {
      const saved = await api.saveInspectedObject(projectId, session.sessionId, {
        name: objectName.trim(),
        description: objectDescription.trim() || undefined,
        category: objectCategory.trim() || undefined,
        locators: enabledLocators,
      });

      setSuccessMessage(`Test Object "${saved.name}" successfully saved to Object Repository!`);
      if (onObjectSaved) {
        onObjectSaved();
      }
    } catch (err: unknown) {
      if (err instanceof ApiClientError) {
        setErrorMessage(err.message);
      } else if (err instanceof Error) {
        setErrorMessage(err.message);
      } else {
        setErrorMessage('Failed to save test object');
      }
    } finally {
      setIsSaving(false);
    }
  };

  // Poll for element selection events when server session is active
  useEffect(() => {
    if (session && session.status !== 'CLOSED') {
      pollIntervalRef.current = setInterval(async () => {
        try {
          const fresh = await api.getSpySession(projectId, session.sessionId);
          if (fresh.status === 'CLOSED') {
            setSession(fresh);
            return;
          }
          if (
            fresh.selectedElement &&
            (!session.selectedElement || session.selectedElement.xpath !== fresh.selectedElement.xpath ||
              session.selectedElement.innerText !== fresh.selectedElement.innerText)
          ) {
            setSession(fresh);
            setCandidates(fresh.locatorCandidates || []);
            suggestObjectName(fresh.selectedElement);
          } else if (fresh.currentUrl !== session.currentUrl) {
            setSession(fresh);
            setCandidates(fresh.locatorCandidates || []);
          }
        } catch (ignored) { }
      }, 1500);
    }

    return () => {
      if (pollIntervalRef.current) {
        clearInterval(pollIntervalRef.current);
      }
    };
  }, [session, projectId]);

  // Clean up server session on unmount
  useEffect(() => {
    return () => {
      if (session) {
        api.closeSpySession(projectId, session.sessionId).catch(() => { });
      }
    };
  }, []);

  const isExtensionActive = extensionBridge.spyStatus !== 'IDLE' && extensionBridge.spyStatus !== 'STOPPED';

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-5 rounded-2xl bg-gradient-to-r from-slate-900 via-slate-800 to-slate-900 border border-slate-700/80 shadow-md">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-teal-500/10 text-teal-400 border border-teal-500/20">
              <Compass className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-white flex items-center gap-2">
                <span>Web Spy / Object Spy</span>
                <span className="text-[10px] uppercase font-bold tracking-wider px-2 py-0.5 rounded bg-teal-500/10 text-teal-300 border border-teal-500/20">
                  {spyMode === 'EXTENSION' ? 'Chrome/Edge Extension Mode' : 'Live Chromium Inspector'}
                </span>
              </h2>
              <p className="text-xs text-slate-400 mt-0.5">
                Inspect real web pages, automatically generate prioritized semantic locators, and stage or save objects directly to your repository.
              </p>
            </div>
          </div>
        </div>

        {/* Extension Active Session Controls */}
        {isExtensionActive && (
          <div className="flex items-center gap-3 self-end sm:self-auto">
            <button
              onClick={handleToggleExtensionPause}
              className={`inline-flex items-center gap-2 px-3.5 py-1.5 rounded-lg text-xs font-semibold transition-all border ${extensionBridge.spyStatus === 'PAUSED'
                  ? 'bg-amber-500/20 border-amber-500/40 text-amber-300 hover:bg-amber-500/30'
                  : 'bg-teal-500/20 border-teal-500/40 text-teal-300 hover:bg-teal-500/30'
                }`}
            >
              {extensionBridge.spyStatus === 'PAUSED' ? (
                <>
                  <Play className="w-3.5 h-3.5 fill-current" />
                  <span>Resume Inspection</span>
                </>
              ) : (
                <>
                  <Pause className="w-3.5 h-3.5 fill-current" />
                  <span>Pause Inspection</span>
                </>
              )}
            </button>

            {extensionBridge.inspectedElement && (
              <button
                onClick={handleClearExtensionSelection}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700 transition-colors"
              >
                <Crosshair className="w-3.5 h-3.5" />
                <span>Re-Inspect</span>
              </button>
            )}

            <button
              onClick={handleStopExtensionSpy}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 transition-colors"
            >
              <Square className="w-3.5 h-3.5 fill-current" />
              <span>Close Spy</span>
            </button>
          </div>
        )}

        {/* Server Session Controls */}
        {session && (
          <div className="flex items-center gap-3 self-end sm:self-auto">
            <button
              onClick={toggleInspectMode}
              disabled={isTogglingInspect}
              className={`inline-flex items-center gap-2 px-3.5 py-1.5 rounded-lg text-xs font-semibold transition-all border ${session.inspectModeActive
                  ? 'bg-teal-500/20 border-teal-500/40 text-teal-300 hover:bg-teal-500/30'
                  : 'bg-slate-800 border-slate-700 text-slate-400 hover:text-slate-200'
                }`}
            >
              <Crosshair className={`w-3.5 h-3.5 ${session.inspectModeActive ? 'animate-pulse text-teal-400' : ''}`} />
              <span>Inspect Mode: {session.inspectModeActive ? 'ON' : 'OFF'}</span>
            </button>

            <button
              onClick={endSession}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-red-500/10 hover:bg-red-500/20 text-red-400 border border-red-500/20 transition-colors"
            >
              <Square className="w-3.5 h-3.5 fill-current" />
              <span>End Session</span>
            </button>
          </div>
        )}
      </div>

      {/* Messages */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 flex items-start gap-3 text-sm">
          <AlertCircle className="w-5 h-5 shrink-0 mt-0.5 text-red-400" />
          <div className="flex-1">
            <span className="font-semibold">Inspection Error:</span> {errorMessage}
          </div>
        </div>
      )}

      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-300 flex items-start gap-3 text-sm">
          <CheckCircle2 className="w-5 h-5 shrink-0 mt-0.5 text-emerald-400" />
          <div className="flex-1">{successMessage}</div>
        </div>
      )}

      {/* Mode Switcher Tabs (When neither session is active) */}
      {!session && !isExtensionActive && (
        <div className="flex items-center justify-between border-b border-slate-800 pb-2">
          <div className="flex items-center gap-2">
            <button
              onClick={() => setSpyMode('EXTENSION')}
              className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${spyMode === 'EXTENSION'
                  ? 'bg-teal-600 text-white shadow-sm'
                  : 'bg-slate-800 text-slate-400 hover:text-slate-200'
                }`}
            >
              <Chrome className="w-3.5 h-3.5" />
              <span>Browser Extension</span>
              {extensionBridge.isExtensionDetected && (
                <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse" />
              )}
            </button>

            <button
              onClick={() => setSpyMode('SERVER')}
              className={`px-3.5 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition-colors ${spyMode === 'SERVER'
                  ? 'bg-teal-600 text-white shadow-sm'
                  : 'bg-slate-800 text-slate-400 hover:text-slate-200'
                }`}
            >
              <Globe className="w-3.5 h-3.5" />
              <span>Server Playwright (Stage 5)</span>
            </button>
          </div>

          <div className="text-xs text-slate-400 flex items-center gap-2">
            {extensionBridge.isExtensionDetected ? (
              <span className="text-emerald-400 font-mono flex items-center gap-1">
                <Check className="w-3 h-3" /> Extension Connected (v{extensionBridge.extensionVersion || '1.0'})
              </span>
            ) : (
              <span className="text-slate-500">Extension not detected</span>
            )}
          </div>
        </div>
      )}

      {/* Launcher Bar (Extension Mode) */}
      {!session && !isExtensionActive && spyMode === 'EXTENSION' && (
        <div className="p-6 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4">
          <h3 className="text-sm font-semibold text-white flex items-center gap-2">
            <Chrome className="w-4 h-4 text-teal-400" />
            <span>Launch Object Spy via Browser Extension</span>
          </h3>

          <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
            <div className="relative flex-1">
              <Globe className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-500" />
              <input
                type="url"
                value={targetUrl}
                onChange={(e) => setTargetUrl(e.target.value)}
                placeholder="https://example.com"
                className="w-full pl-10 pr-4 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500 transition-colors"
              />
            </div>

            <button
              onClick={handleStartExtensionSpy}
              disabled={isStarting}
              className="inline-flex items-center justify-center gap-2 px-5 py-2.5 bg-teal-600 hover:bg-teal-500 disabled:opacity-50 text-white rounded-xl text-sm font-semibold transition-all shadow-md shrink-0"
            >
              {isStarting ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Play className="w-4 h-4 fill-current" />}
              <span>{isStarting ? 'Connecting...' : 'Start Object Spy'}</span>
            </button>
          </div>

          <div className="p-3.5 rounded-xl bg-slate-900/60 border border-slate-800 text-xs text-slate-400 flex items-start gap-2.5">
            <Shield className="w-4 h-4 text-teal-400 shrink-0 mt-0.5" />
            <div>
              <span className="font-semibold text-slate-300">Native Extension Inspection:</span> Runs in your active Chrome/Edge browser. Injects an outline highlighter and floating Spy HUD. Click any element to capture attributes, generate 8 canonical locator strategies with live in-page match counts, and stage objects locally without server overhead!
            </div>
          </div>
        </div>
      )}

      {/* Launcher Bar (Server Mode - Fallback) */}
      {!session && !isExtensionActive && spyMode === 'SERVER' && (
        <div className="p-6 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4">
          <h3 className="text-sm font-semibold text-white flex items-center gap-2">
            <Globe className="w-4 h-4 text-teal-400" />
            <span>Launch New Browser Inspection Session</span>
          </h3>

          <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
            <div className="relative flex-1">
              <Globe className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-500" />
              <input
                type="url"
                value={targetUrl}
                onChange={(e) => setTargetUrl(e.target.value)}
                placeholder="https://example.com"
                className="w-full pl-10 pr-4 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500 transition-colors"
              />
            </div>

            <label className="flex items-center gap-2 text-xs text-slate-400 cursor-pointer select-none px-2">
              <input
                type="checkbox"
                checked={headless}
                onChange={(e) => setHeadless(e.target.checked)}
                className="rounded border-slate-700 bg-slate-900 text-teal-500 focus:ring-teal-500 focus:ring-offset-slate-900"
              />
              <span>Headless mode (CI / background)</span>
            </label>

            <button
              onClick={startSession}
              disabled={isStarting}
              className="inline-flex items-center justify-center gap-2 px-5 py-2.5 bg-teal-600 hover:bg-teal-500 disabled:opacity-50 text-white rounded-xl text-sm font-semibold transition-all shadow-md shrink-0"
            >
              {isStarting ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Play className="w-4 h-4 fill-current" />}
              <span>{isStarting ? 'Launching Browser...' : 'Launch Web Spy'}</span>
            </button>
          </div>

          <div className="p-3.5 rounded-xl bg-slate-900/60 border border-slate-800 text-xs text-slate-400 flex items-start gap-2.5">
            <Shield className="w-4 h-4 text-teal-400 shrink-0 mt-0.5" />
            <div>
              <span className="font-semibold text-slate-300">How it works:</span> Launches an isolated Chromium browser window. When you hover over any button, input, or link on the live website, an emerald highlight overlay appears. Click any element to capture its DOM properties, generate test-ready locators, and save them straight to your project!
            </div>
          </div>
        </div>
      )}

      {/* Active Session Console (Extension Mode or Server Mode) */}
      {(session || isExtensionActive) && (
        <div className="space-y-6">
          {/* Live Session Status Bar */}
          <div className="p-4 rounded-xl bg-slate-800/90 border border-slate-700 flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-3">
              <span className="relative flex h-2.5 w-2.5">
                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75"></span>
                <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-emerald-500"></span>
              </span>
              <div>
                <span className="font-semibold text-white">
                  {isExtensionActive ? 'Live Chrome/Edge Browser' : session?.pageTitle || 'Live Page'}
                </span>
                <span className="text-slate-400 ml-2 font-mono text-[11px] truncate max-w-xs sm:max-w-md inline-block align-bottom">
                  {isExtensionActive ? extensionBridge.activeSpyUrl || targetUrl : session?.currentUrl}
                </span>
              </div>
            </div>

            {/* In-session Status Badge */}
            <div className="flex items-center gap-2">
              {isExtensionActive && (
                <span
                  className={`px-2.5 py-1 rounded-full text-[11px] font-bold tracking-wide uppercase border ${extensionBridge.spyStatus === 'ELEMENT_SELECTED'
                      ? 'bg-teal-500/20 border-teal-500/40 text-teal-300'
                      : extensionBridge.spyStatus === 'PAUSED'
                        ? 'bg-amber-500/20 border-amber-500/40 text-amber-300'
                        : 'bg-emerald-500/20 border-emerald-500/40 text-emerald-300'
                    }`}
                >
                  {extensionBridge.spyStatus}
                </span>
              )}

              {/* Quick in-session navigation for server mode */}
              {session && (
                <form onSubmit={handleNavigate} className="flex items-center gap-2">
                  <input
                    type="url"
                    value={targetUrl}
                    onChange={(e) => setTargetUrl(e.target.value)}
                    placeholder="Navigate URL..."
                    className="px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-teal-500 w-48 sm:w-64"
                  />
                  <button
                    type="submit"
                    disabled={isNavigating}
                    className="px-3 py-1.5 bg-slate-700 hover:bg-slate-600 text-slate-200 rounded-lg text-xs font-medium transition-colors"
                  >
                    {isNavigating ? <RefreshCw className="w-3 h-3 animate-spin" /> : 'Go'}
                  </button>
                </form>
              )}
            </div>
          </div>

          {/* Main Inspection Grid */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Left Column: Element Properties & Direct Selector Inspector */}
            <div className="lg:col-span-5 space-y-4">
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-white flex items-center gap-2">
                    <Crosshair className="w-4 h-4 text-teal-400" />
                    <span>Inspected Element</span>
                  </h3>
                  {(isExtensionActive
                    ? extensionBridge.inspectedElement
                    : session?.selectedElement) && (
                      <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-teal-500/10 text-teal-300 border border-teal-500/20">
                        {`<${isExtensionActive
                            ? extensionBridge.inspectedElement?.tagName
                            : session?.selectedElement?.tagName
                          }>`}
                      </span>
                    )}
                </div>

                {/* Inspected Element Card */}
                {isExtensionActive && extensionBridge.inspectedElement ? (
                  <div className="space-y-3">
                    <div className="grid grid-cols-2 gap-2 text-xs">
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Test ID</span>
                        <code className="text-teal-300 font-mono break-all">{extensionBridge.inspectedElement.testId || '—'}</code>
                      </div>
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Element ID</span>
                        <code className="text-slate-200 font-mono break-all">{extensionBridge.inspectedElement.id || '—'}</code>
                      </div>
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">ARIA Role</span>
                        <span className="text-slate-200 font-medium">{extensionBridge.inspectedElement.role || '—'}</span>
                      </div>
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Name / Type</span>
                        <span className="text-slate-200">{extensionBridge.inspectedElement.name || extensionBridge.inspectedElement.type || '—'}</span>
                      </div>
                    </div>

                    {extensionBridge.inspectedElement.textPreview && (
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60 text-xs">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Visible Text</span>
                        <p className="text-slate-200 line-clamp-2 italic">{`"${extensionBridge.inspectedElement.textPreview}"`}</p>
                      </div>
                    )}

                    {extensionBridge.inspectedElement.placeholder && (
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60 text-xs">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Placeholder</span>
                        <span className="text-slate-300">{extensionBridge.inspectedElement.placeholder}</span>
                      </div>
                    )}

                    {extensionBridge.inspectedElement.labelText && (
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60 text-xs">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Associated Label</span>
                        <span className="text-slate-300">{extensionBridge.inspectedElement.labelText}</span>
                      </div>
                    )}

                    <div className="flex items-center gap-2 pt-1 text-xs">
                      <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${extensionBridge.inspectedElement.visible ? 'bg-emerald-500/10 text-emerald-300 border border-emerald-500/20' : 'bg-slate-800 text-slate-400'
                        }`}>
                        {extensionBridge.inspectedElement.visible ? 'Visible' : 'Hidden'}
                      </span>
                      <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${extensionBridge.inspectedElement.enabled ? 'bg-emerald-500/10 text-emerald-300 border border-emerald-500/20' : 'bg-red-500/10 text-red-300 border border-red-500/20'
                        }`}>
                        {extensionBridge.inspectedElement.enabled ? 'Enabled' : 'Disabled'}
                      </span>
                      {extensionBridge.inspectedElement.isSensitive && (
                        <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-amber-500/10 text-amber-300 border border-amber-500/20">
                          Sensitive Masked
                        </span>
                      )}
                    </div>
                  </div>
                ) : session?.selectedElement ? (
                  <div className="space-y-3">
                    <div className="grid grid-cols-2 gap-2 text-xs">
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Test ID</span>
                        <code className="text-teal-300 font-mono break-all">{session.selectedElement.testId || '—'}</code>
                      </div>
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Element ID</span>
                        <code className="text-slate-200 font-mono break-all">{session.selectedElement.id || '—'}</code>
                      </div>
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">ARIA Role</span>
                        <span className="text-slate-200 font-medium">{session.selectedElement.role || '—'}</span>
                      </div>
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Name / Type</span>
                        <span className="text-slate-200">{session.selectedElement.name || session.selectedElement.type || '—'}</span>
                      </div>
                    </div>

                    {session.selectedElement.innerText && (
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60 text-xs">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Visible Text</span>
                        <p className="text-slate-200 line-clamp-2 italic">{`"${session.selectedElement.innerText}"`}</p>
                      </div>
                    )}

                    {session.selectedElement.placeholder && (
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60 text-xs">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Placeholder</span>
                        <span className="text-slate-300">{session.selectedElement.placeholder}</span>
                      </div>
                    )}

                    {session.selectedElement.labelText && (
                      <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700/60 text-xs">
                        <span className="text-[10px] uppercase font-bold text-slate-400 block mb-0.5">Associated Label</span>
                        <span className="text-slate-300">{session.selectedElement.labelText}</span>
                      </div>
                    )}

                    <div className="flex items-center gap-2 pt-1 text-xs">
                      <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${session.selectedElement.visible ? 'bg-emerald-500/10 text-emerald-300 border border-emerald-500/20' : 'bg-slate-800 text-slate-400'
                        }`}>
                        {session.selectedElement.visible ? 'Visible' : 'Hidden'}
                      </span>
                      <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${session.selectedElement.enabled ? 'bg-emerald-500/10 text-emerald-300 border border-emerald-500/20' : 'bg-red-500/10 text-red-300 border border-red-500/20'
                        }`}>
                        {session.selectedElement.enabled ? 'Enabled' : 'Disabled'}
                      </span>
                    </div>
                  </div>
                ) : (
                  <div className="p-8 text-center rounded-xl bg-slate-900/40 border border-slate-700/40 space-y-2">
                    <Crosshair className="w-8 h-8 text-slate-500 mx-auto animate-pulse" />
                    <p className="text-xs text-slate-300 font-medium">Ready to Inspect</p>
                    <p className="text-[11px] text-slate-400 max-w-xs mx-auto leading-relaxed">
                      {isExtensionActive
                        ? 'Hover over any element in your browser and click to inspect. Element details and locators will appear here instantly!'
                        : 'In the open Chromium window, hover over any element and click it. Its attributes and generated locators will appear here instantly!'}
                    </p>
                  </div>
                )}

                {/* Direct Selector / Coordinate Inspector Tool (Server Mode) */}
                {session && (
                  <div className="pt-3 border-t border-slate-700/60">
                    <span className="text-xs font-semibold text-slate-300 block mb-2">Inspect by Selector / Coordinates</span>
                    <form onSubmit={handleSelectBySelector} className="flex gap-2">
                      <input
                        type="text"
                        value={manualSelector}
                        onChange={(e) => setManualSelector(e.target.value)}
                        placeholder="e.g. button#submit or //input[@name='q']"
                        className="flex-1 px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                      <button
                        type="submit"
                        disabled={isSelectingElement}
                        className="px-3 py-1.5 bg-teal-600 hover:bg-teal-500 disabled:opacity-50 text-white rounded-lg text-xs font-medium transition-colors shrink-0"
                      >
                        {isSelectingElement ? <RefreshCw className="w-3 h-3 animate-spin" /> : 'Inspect'}
                      </button>
                    </form>
                  </div>
                )}
              </div>

              {/* Live Locator Tester Tool */}
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-3 shadow-sm">
                <h4 className="text-xs font-bold text-white flex items-center gap-1.5">
                  <Search className="w-3.5 h-3.5 text-teal-400" />
                  <span>Test Custom Locator Expression</span>
                </h4>
                <form onSubmit={handleTestLocator} className="space-y-2">
                  <div className="flex gap-2">
                    <select
                      value={testStrategy}
                      onChange={(e) => setTestStrategy(e.target.value as LocatorStrategy)}
                      className="px-2.5 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-slate-200 focus:outline-none focus:border-teal-500"
                    >
                      <option value="TEST_ID">TEST_ID</option>
                      <option value="ROLE">ROLE</option>
                      <option value="LABEL">LABEL</option>
                      <option value="PLACEHOLDER">PLACEHOLDER</option>
                      <option value="TEXT">TEXT</option>
                      <option value="ALT_TEXT">ALT_TEXT</option>
                      <option value="CSS">CSS</option>
                      <option value="XPATH">XPATH</option>
                    </select>
                    <input
                      type="text"
                      value={testValue}
                      onChange={(e) => setTestValue(e.target.value)}
                      placeholder="Locator expression..."
                      className="flex-1 px-3 py-1.5 bg-slate-900 border border-slate-700 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                    />
                    <button
                      type="submit"
                      disabled={isValidating}
                      className="px-3 py-1.5 bg-slate-700 hover:bg-slate-600 text-slate-200 rounded-lg text-xs font-medium transition-colors shrink-0"
                    >
                      {isValidating ? <RefreshCw className="w-3 h-3 animate-spin" /> : 'Test'}
                    </button>
                  </div>
                </form>

                {testResult && (
                  <div className="p-2.5 rounded-lg bg-slate-900/60 border border-slate-700 text-xs flex items-center justify-between">
                    <span className="text-slate-400">Match Result:</span>
                    {testResult.unique ? (
                      <span className="text-emerald-400 font-semibold flex items-center gap-1">
                        <Check className="w-3 h-3" /> Exactly 1 Unique Element
                      </span>
                    ) : testResult.matchCount > 1 ? (
                      <span className="text-amber-400 font-semibold">
                        {testResult.matchCount} matching elements (Ambiguous)
                      </span>
                    ) : (
                      <span className="text-red-400 font-semibold">
                        {testResult.error ? `Error: ${testResult.error}` : '0 elements found'}
                      </span>
                    )}
                  </div>
                )}
              </div>
            </div>

            {/* Right Column: Candidate Locators & Persistence/Staging */}
            <div className="lg:col-span-7 space-y-6">
              {/* Candidates Table */}
              <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <div>
                    <h3 className="text-sm font-bold text-white flex items-center gap-2">
                      <Sparkles className="w-4 h-4 text-teal-400" />
                      <span>Generated Locator Candidates</span>
                    </h3>
                    <p className="text-xs text-slate-400 mt-0.5">
                      Prioritized fallback cascade tested against the live page. Unique locators are pre-selected.
                    </p>
                  </div>
                </div>

                {candidates.length > 0 ? (
                  <div className="space-y-2 max-h-[360px] overflow-y-auto pr-1">
                    {candidates.map((cand, idx) => (
                      <div
                        key={idx}
                        className={`p-3 rounded-xl border transition-all text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3 ${cand.enabled
                            ? 'bg-slate-900/90 border-slate-700 shadow-sm'
                            : 'bg-slate-900/40 border-slate-800 opacity-60'
                          }`}
                      >
                        <div className="flex items-center gap-2.5 flex-1 min-w-0">
                          <input
                            type="checkbox"
                            checked={cand.enabled}
                            onChange={(e) => {
                              const updated = [...candidates];
                              updated[idx].enabled = e.target.checked;
                              setCandidates(updated);
                            }}
                            className="rounded border-slate-700 bg-slate-800 text-teal-500 focus:ring-teal-500 focus:ring-offset-slate-900 cursor-pointer"
                          />

                          <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold tracking-wider uppercase shrink-0 bg-teal-500/10 text-teal-300 border border-teal-500/20">
                            {cand.strategy}
                          </span>

                          <input
                            type="text"
                            value={cand.value}
                            onChange={(e) => {
                              const updated = [...candidates];
                              updated[idx].value = e.target.value;
                              setCandidates(updated);
                            }}
                            className="flex-1 px-2.5 py-1 bg-slate-800 border border-slate-700 rounded text-xs text-slate-200 font-mono truncate focus:outline-none focus:border-teal-500"
                          />
                        </div>

                        <div className="flex items-center gap-3 shrink-0 self-end sm:self-auto">
                            {(cand.matchCount === 1 || (cand.matchCount === undefined && (cand.unique ?? (cand as any).isUnique))) ? (
                              <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded border border-emerald-500/20">
                                <Check className="w-3 h-3" /> Unique (1 match)
                              </span>
                            ) : cand.matchCount > 1 ? (
                              <span className="text-[11px] font-semibold text-amber-400 bg-amber-500/10 px-2 py-0.5 rounded border border-amber-500/20">
                                {cand.matchCount} matches
                              </span>
                            ) : (
                              <span className="text-[11px] font-semibold text-red-400 bg-red-500/10 px-2 py-0.5 rounded border border-red-500/20">
                                0 matches
                              </span>
                            )}

                          <div className="flex items-center gap-1 text-[11px] text-slate-400 font-mono">
                            <span>Priority:</span>
                            <input
                              type="number"
                              min={1}
                              max={99}
                              value={cand.priority}
                              onChange={(e) => {
                                const val = parseInt(e.target.value, 10) || 1;
                                const updated = [...candidates];
                                updated[idx].priority = val;
                                setCandidates(updated);
                              }}
                              className="w-11 px-1.5 py-0.5 bg-slate-800 border border-slate-700 rounded text-center text-slate-200 font-semibold focus:outline-none focus:border-teal-500"
                            />
                          </div>
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="p-8 text-center rounded-xl bg-slate-900/40 border border-slate-800 text-xs text-slate-400">
                    No locator candidates generated yet. Select or inspect an element in the browser to view candidate locators.
                  </div>
                )}
              </div>

              {/* Local Object Staging Panel (Phase E4 Extension Mode) */}
              {isExtensionActive && extensionBridge.inspectedElement && (
                <form
                  onSubmit={handleStageObjectLocally}
                  className="p-5 rounded-2xl bg-slate-800/80 border border-teal-500/30 space-y-4 shadow-sm"
                >
                  <div className="flex items-center justify-between">
                    <h3 className="text-sm font-bold text-white flex items-center gap-2">
                      <Bookmark className="w-4 h-4 text-teal-400" />
                      <span>Stage Object Locally (Phase E4)</span>
                    </h3>
                    <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-teal-500/10 text-teal-300 border border-teal-500/20">
                      Local Session Memory Only
                    </span>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">
                        Object Name <span className="text-red-400">*</span>
                      </label>
                      <input
                        type="text"
                        value={objectName}
                        onChange={(e) => setObjectName(e.target.value)}
                        required
                        placeholder="e.g. btn_login"
                        className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                    </div>

                    <div>
                      <label className="block text-slate-300 font-medium mb-1">
                        Page / Category
                      </label>
                      <input
                        type="text"
                        value={objectCategory}
                        onChange={(e) => setObjectCategory(e.target.value)}
                        placeholder="e.g. Auth, Checkout, Navigation"
                        className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                    </div>

                    <div className="sm:col-span-2">
                      <label className="block text-slate-300 font-medium mb-1">
                        Description
                      </label>
                      <input
                        type="text"
                        value={objectDescription}
                        onChange={(e) => setObjectDescription(e.target.value)}
                        placeholder="Optional description of this UI element..."
                        className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                    </div>
                  </div>

                  <div className="flex items-center justify-between pt-2 border-t border-slate-700/60">
                    <span className="text-xs text-slate-400">
                      {candidates.filter((c) => c.enabled).length} locator(s) will be staged in memory.
                    </span>

                    <button
                      type="submit"
                      data-testid="stage-object-btn"
                      disabled={!objectName.trim()}
                      className="inline-flex items-center gap-2 px-5 py-2.5 bg-teal-600 hover:bg-teal-500 disabled:opacity-50 text-white rounded-xl text-xs font-semibold transition-all shadow-md"
                    >
                      <Bookmark className="w-4 h-4" />
                      <span>Stage Object Locally</span>
                    </button>
                  </div>
                </form>
              )}

              {/* Save to Object Repository Form (Server Mode) */}
              {session?.selectedElement && (
                <form onSubmit={handleSaveObject} className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                  <h3 className="text-sm font-bold text-white flex items-center gap-2">
                    <Layers className="w-4 h-4 text-teal-400" />
                    <span>Save to Object Repository</span>
                  </h3>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">
                        Object Name <span className="text-red-400">*</span>
                      </label>
                      <input
                        type="text"
                        value={objectName}
                        onChange={(e) => setObjectName(e.target.value)}
                        required
                        placeholder="e.g. btn_submit_order"
                        className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                    </div>

                    <div>
                      <label className="block text-slate-300 font-medium mb-1">
                        Page / Category
                      </label>
                      <input
                        type="text"
                        value={objectCategory}
                        onChange={(e) => setObjectCategory(e.target.value)}
                        placeholder="e.g. Checkout, Auth, Common"
                        className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                    </div>

                    <div className="sm:col-span-2">
                      <label className="block text-slate-300 font-medium mb-1">
                        Description
                      </label>
                      <input
                        type="text"
                        value={objectDescription}
                        onChange={(e) => setObjectDescription(e.target.value)}
                        placeholder="Optional description of this UI element..."
                        className="w-full px-3 py-2 bg-slate-900 border border-slate-700 rounded-lg text-slate-100 placeholder-slate-500 focus:outline-none focus:border-teal-500"
                      />
                    </div>
                  </div>

                  <div className="flex items-center justify-between pt-2 border-t border-slate-700/60">
                    <span className="text-xs text-slate-400">
                      {candidates.filter((c) => c.enabled).length} locator(s) will be saved in priority order.
                    </span>

                    <button
                      type="submit"
                      disabled={isSaving || !objectName.trim()}
                      className="inline-flex items-center gap-2 px-5 py-2.5 bg-teal-600 hover:bg-teal-500 disabled:opacity-50 text-white rounded-xl text-xs font-semibold transition-all shadow-md"
                    >
                      {isSaving ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Check className="w-4 h-4" />}
                      <span>{isSaving ? 'Saving Object...' : 'Save to Object Repository'}</span>
                    </button>
                  </div>
                </form>
              )}

              {/* Locally Staged Objects Review List (Phase E4 / Phase E5A) */}
              {extensionBridge.stagedObjects.length > 0 && (
                <div className="p-5 rounded-2xl bg-slate-800/80 border border-slate-700/80 space-y-4 shadow-sm">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div>
                      <h3 className="text-sm font-bold text-white flex items-center gap-2">
                        <Bookmark className="w-4 h-4 text-teal-400" />
                        <span>Locally Staged Objects</span>
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-teal-500/20 text-teal-300 border border-teal-500/30">
                          {extensionBridge.stagedObjects.length}
                        </span>
                      </h3>
                      <p className="text-xs text-slate-400 mt-0.5">
                        Objects staged in local session memory. Save objects directly to your project Object Repository (<code className="text-teal-300">&lt;id&gt;.yaml</code>).
                      </p>
                    </div>

                    <div className="flex items-center gap-2 self-start sm:self-auto">
                      <button
                        type="button"
                        onClick={handleSaveAllStagedObjects}
                        disabled={isBatchSaving || extensionBridge.savingObjectIds.length > 0}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-lg bg-teal-500 hover:bg-teal-400 text-slate-950 transition-colors disabled:opacity-50 disabled:cursor-not-allowed shadow-sm"
                        title="Save all staged objects to Object Repository"
                      >
                        {isBatchSaving ? (
                          <>
                            <Loader2 className="w-3.5 h-3.5 animate-spin" />
                            <span>Saving All...</span>
                          </>
                        ) : (
                          <>
                            <CheckCircle2 className="w-3.5 h-3.5" />
                            <span>Save All Staged</span>
                          </>
                        )}
                      </button>

                      <button
                        type="button"
                        onClick={extensionBridge.clearStagedObjects}
                        disabled={isBatchSaving || extensionBridge.savingObjectIds.length > 0}
                        className="px-2.5 py-1.5 text-xs font-medium text-slate-400 hover:text-red-400 transition-colors disabled:opacity-50"
                        title="Clear all staged objects"
                      >
                        Clear All
                      </button>
                    </div>
                  </div>

                  <div className="space-y-2 max-h-[360px] overflow-y-auto pr-1">
                    {extensionBridge.stagedObjects.map((obj) => {
                      const isSavingThis = extensionBridge.savingObjectIds.includes(obj.id);
                      const isEditingThis = editingStagedId === obj.id;

                      return (
                        <div
                          key={obj.id}
                          className={`p-3 rounded-xl bg-slate-900/80 border text-xs transition-all ${obj.errorMessage
                              ? 'border-red-500/40 bg-red-950/10'
                              : isSavingThis
                                ? 'border-teal-500/50 bg-teal-950/10'
                                : 'border-slate-700/70'
                            }`}
                        >
                          {isEditingThis ? (
                            /* Inline Edit Mode */
                            <div className="space-y-2">
                              <div className="flex items-center gap-2">
                                <span className="text-[11px] font-semibold text-teal-400">Edit Staged Object:</span>
                              </div>
                              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                                <div>
                                  <label className="text-[10px] text-slate-400 block mb-0.5">Object Name *</label>
                                  <input
                                    type="text"
                                    value={editStagedName}
                                    onChange={(e) => setEditStagedName(e.target.value)}
                                    placeholder="Object Name"
                                    className="w-full px-2 py-1 bg-slate-800 border border-slate-700 rounded text-xs text-white font-mono focus:border-teal-500 outline-none"
                                  />
                                </div>
                                <div>
                                  <label className="text-[10px] text-slate-400 block mb-0.5">Category</label>
                                  <input
                                    type="text"
                                    value={editStagedCategory}
                                    onChange={(e) => setEditStagedCategory(e.target.value)}
                                    placeholder="Category (e.g. Navigation)"
                                    className="w-full px-2 py-1 bg-slate-800 border border-slate-700 rounded text-xs text-white focus:border-teal-500 outline-none"
                                  />
                                </div>
                              </div>
                              <div className="flex items-center justify-end gap-2 pt-1">
                                <button
                                  type="button"
                                  onClick={handleCancelEditStaged}
                                  className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] text-slate-400 hover:text-white transition-colors"
                                >
                                  <X className="w-3 h-3" />
                                  <span>Cancel</span>
                                </button>
                                <button
                                  type="button"
                                  onClick={() => handleSaveEditStaged(obj.id)}
                                  disabled={!editStagedName.trim()}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-teal-600 hover:bg-teal-500 disabled:opacity-50 text-slate-950 font-semibold text-[11px] transition-colors"
                                >
                                  <Check className="w-3 h-3" />
                                  <span>Apply</span>
                                </button>
                              </div>
                            </div>
                          ) : (
                            /* Normal View Mode */
                            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                              <div className="space-y-0.5 min-w-0 flex-1">
                                <div className="flex items-center gap-2 flex-wrap">
                                  <span className="font-semibold text-slate-100">{obj.name}</span>
                                  <span
                                    className={`px-1.5 py-0.5 rounded text-[9px] font-bold uppercase tracking-wider border ${isSavingThis
                                        ? 'bg-amber-500/20 text-amber-300 border-amber-500/30 animate-pulse'
                                        : 'bg-teal-500/10 text-teal-300 border border-teal-500/20'
                                      }`}
                                  >
                                    {isSavingThis ? 'PERSISTING' : obj.status}
                                  </span>
                                  {obj.category && (
                                    <span className="px-1.5 py-0.5 rounded text-[9px] text-slate-400 bg-slate-800 border border-slate-700">
                                      {obj.category}
                                    </span>
                                  )}
                                </div>

                                {obj.preferredLocator && (
                                  <div className="font-mono text-[11px] text-slate-400 truncate">
                                    <span className="text-teal-400 font-semibold">
                                      {obj.preferredLocator.strategy}:{' '}
                                    </span>
                                    {obj.preferredLocator.value}
                                  </div>
                                )}

                                {obj.errorMessage && (
                                  <div className="mt-1.5 flex items-start gap-1.5 text-[11px] text-red-300 bg-red-950/40 p-2 rounded-lg border border-red-500/30">
                                    <AlertCircle className="w-3.5 h-3.5 text-red-400 shrink-0 mt-0.5" />
                                    <div className="flex-1 min-w-0">
                                      <span>{obj.errorMessage}</span>
                                    </div>
                                  </div>
                                )}
                              </div>

                              <div className="flex items-center gap-2 shrink-0 self-end sm:self-auto">
                                <span className="text-[11px] text-slate-500 font-mono hidden md:inline">
                                  {obj.locators.length} locator(s)
                                </span>

                                {/* Save Button */}
                                <button
                                  type="button"
                                  onClick={() => handleSaveStagedObject(obj.id)}
                                  disabled={isSavingThis || isBatchSaving}
                                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-teal-600 hover:bg-teal-500 text-slate-950 font-semibold text-[11px] transition-colors disabled:opacity-50 disabled:cursor-not-allowed shadow-sm"
                                  title="Save to Project Object Repository"
                                >
                                  {isSavingThis ? (
                                    <>
                                      <Loader2 className="w-3 h-3 animate-spin" />
                                      <span>Saving...</span>
                                    </>
                                  ) : (
                                    <>
                                      <Save className="w-3 h-3" />
                                      <span>Save</span>
                                    </>
                                  )}
                                </button>

                                {/* Inline Edit Button */}
                                <button
                                  type="button"
                                  onClick={() => handleStartEditStaged(obj.id, obj.name, obj.category)}
                                  disabled={isSavingThis || isBatchSaving}
                                  className="p-1.5 rounded-lg text-slate-400 hover:text-teal-300 hover:bg-slate-800 transition-colors disabled:opacity-50"
                                  title="Edit object name and category"
                                >
                                  <Edit2 className="w-3.5 h-3.5" />
                                </button>

                                {/* Delete Button */}
                                <button
                                  type="button"
                                  onClick={() => extensionBridge.removeStagedObject(obj.id)}
                                  disabled={isSavingThis || isBatchSaving}
                                  className="p-1.5 rounded-lg text-slate-400 hover:text-red-400 hover:bg-red-500/10 transition-colors disabled:opacity-50"
                                  title="Remove staged object"
                                >
                                  <Trash2 className="w-3.5 h-3.5" />
                                </button>
                              </div>
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

import React, { useState, useEffect } from 'react';
import { getUserFriendlyError } from '../../utils/errorHandler';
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
  Puzzle,
  ArrowRight,
} from 'lucide-react';
import {
  LocatorCandidate,
  LocatorStrategy,
} from '../../types';
import { useExtensionBridge } from '../../hooks/useExtensionBridge';
import { ds, TopCardHighlight } from '../../styles/design-system';

interface WebSpySectionProps {
  projectId: string;
  onObjectSaved?: () => void;
}

export const WebSpySection: React.FC<WebSpySectionProps> = ({ projectId, onObjectSaved }) => {
  // Extension Bridge Hook
  const extensionBridge = useExtensionBridge(projectId);

  const [targetUrl, setTargetUrl] = useState('https://example.com');
  const [isStarting, setIsStarting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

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

  // Phase E5A: Staged Object Persistence & Inline Edit State
  const [editingStagedId, setEditingStagedId] = useState<string | null>(null);
  const [editStagedName, setEditStagedName] = useState<string>('');
  const [editStagedCategory, setEditStagedCategory] = useState<string>('');
  const [isBatchSaving, setIsBatchSaving] = useState<boolean>(false);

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
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to communicate with the browser extension. Please check that it is paired.', 'WebSpySection.startSpy'),
      );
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

  // Live Locator Tester (Works via Extension Bridge)
  const handleTestLocator = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!testValue.trim()) return;
    setIsValidating(true);
    setTestResult(null);

    if (extensionBridge.spyStatus !== 'IDLE') {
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
          error: getUserFriendlyError(err, 'Locator validation failed. Please check the locator syntax.', 'WebSpySection.validateLocator'),
        });
      } finally {
        setIsValidating(false);
      }
      return;
    }
    setIsValidating(false);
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
      setErrorMessage(
        getUserFriendlyError(err, 'Failed to save staged object to Object Repository.', 'WebSpySection.saveStagedObject'),
      );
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
      setErrorMessage(
        getUserFriendlyError(err, 'Failed to batch save staged objects.', 'WebSpySection.batchSaveStaged'),
      );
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

  const isExtensionActive = extensionBridge.spyStatus !== 'IDLE' && extensionBridge.spyStatus !== 'STOPPED';

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-5 rounded-2xl bg-card/70 border border-border/80 shadow-md backdrop-blur-md relative overflow-hidden">
        <TopCardHighlight />
        <div>
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-primary/10 text-primary border border-primary/25">
              <Compass className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-foreground flex items-center gap-2">
                <span>Web Spy / Object Spy</span>
                <span className="text-[10px] uppercase font-mono font-bold tracking-wider px-2 py-0.5 rounded bg-primary/10 text-primary border border-primary/20">
                  Chrome/Edge Extension Mode
                </span>
              </h2>
              <p className="text-xs text-muted-foreground mt-0.5">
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
                  ? 'bg-amber-500/20 border-amber-500/40 text-amber-800 dark:text-amber-300 hover:bg-amber-500/30'
                  : 'bg-primary/20 border-primary/40 text-primary hover:bg-primary/30'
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
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-surface-raised hover:bg-surface border border-border text-foreground transition-colors"
              >
                <Crosshair className="w-3.5 h-3.5" />
                <span>Re-Inspect</span>
              </button>
            )}

            <button
              onClick={handleStopExtensionSpy}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-destructive/10 hover:bg-destructive/20 text-destructive border border-destructive/20 transition-colors"
            >
              <Square className="w-3.5 h-3.5 fill-current" />
              <span>Close Spy</span>
            </button>
          </div>
        )}
      </div>

      {/* Messages */}
      {errorMessage && (
        <div className="p-4 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive flex items-start gap-3 text-sm">
          <AlertCircle className="w-5 h-5 shrink-0 mt-0.5 text-destructive" />
          <div className="flex-1">
            <span className="font-semibold">Inspection Error:</span> {errorMessage}
          </div>
        </div>
      )}

      {successMessage && (
        <div className="p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-700 dark:text-emerald-300 flex items-start gap-3 text-sm">
          <CheckCircle2 className="w-5 h-5 shrink-0 mt-0.5 text-emerald-400" />
          <div className="flex-1">{successMessage}</div>
        </div>
      )}

      {/* Extension Required State (When extension is not paired or not detected) */}
      {!isExtensionActive && (!extensionBridge.isExtensionDetected || extensionBridge.pairingStatus !== 'PAIRED') && (
        <div className="p-8 rounded-2xl bg-card/60 border border-border/80 backdrop-blur-md shadow-sm relative overflow-hidden space-y-6">
          <TopCardHighlight />

          <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <div className="p-3 rounded-2xl bg-amber-500/10 text-amber-400 border border-amber-500/20">
                <Puzzle className="w-6 h-6" />
              </div>
              <div>
                <h3 className="text-base font-bold text-foreground flex items-center gap-2">
                  <span>OpenAutomate Browser Extension Required</span>
                  <span className={`text-[10px] uppercase font-mono font-bold tracking-wider px-2 py-0.5 rounded ${
                    extensionBridge.isExtensionDetected
                      ? 'bg-cyan/10 text-cyan border border-cyan/20'
                      : 'bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20'
                  }`}>
                    {extensionBridge.isExtensionDetected ? `Detected (v${extensionBridge.extensionVersion || '1.0.0'}) • Pairing Required` : 'Not Detected'}
                  </span>
                </h3>
                <p className="text-xs text-muted-foreground mt-0.5">
                  To inspect web elements and generate semantic locators using Web Spy, you must install and pair the OpenAutomate Browser Extension.
                </p>
              </div>
            </div>

            {extensionBridge.isExtensionDetected && (
              <button
                type="button"
                onClick={() => extensionBridge.requestPairing(projectId)}
                disabled={extensionBridge.isPairingLoading}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-primary hover:bg-primary/90 text-primary-foreground font-semibold text-xs transition-all shadow-md shrink-0"
              >
                {extensionBridge.isPairingLoading ? (
                  <>
                    <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                    <span>Pairing...</span>
                  </>
                ) : (
                  <>
                    <Shield className="w-3.5 h-3.5" />
                    <span>Pair Extension Now</span>
                  </>
                )}
              </button>
            )}
          </div>

          <div className="p-4 rounded-xl bg-surface-raised/70 border border-border/70 space-y-3">
            <h4 className="text-xs font-bold text-foreground flex items-center gap-2">
              <Chrome className="w-4 h-4 text-primary" />
              <span>How to setup and pair the extension:</span>
            </h4>
            <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs text-muted-foreground">
              <div className="p-3 rounded-lg bg-card/60 border border-border/50">
                <span className="font-bold text-foreground block mb-1">1. Click Extension Button</span>
                Click the <strong className="text-primary font-mono font-semibold">Extension</strong> button located in the top-right header of your screen to open the setup guide.
              </div>
              <div className="p-3 rounded-lg bg-card/60 border border-border/50">
                <span className="font-bold text-foreground block mb-1">2. Download & Install</span>
                Download the extension ZIP package from the modal, unzip it, and load it unpacked in <code className="text-xs font-mono text-cyan">chrome://extensions</code> (or Edge extensions).
              </div>
              <div className="p-3 rounded-lg bg-card/60 border border-border/50">
                <span className="font-bold text-foreground block mb-1">3. Pair Workspace</span>
                Click <strong className="text-primary font-semibold">Request Pairing</strong> to link this workspace with the extension for instant in-browser inspection.
              </div>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row items-center justify-between gap-3 pt-2">
            <p className="text-xs text-muted-foreground flex items-center gap-1.5">
              <span>Need help? Click the</span>
              <button
                type="button"
                onClick={() => window.dispatchEvent(new CustomEvent('open-extension-modal'))}
                className="text-primary underline hover:text-primary/80 font-medium inline-flex items-center gap-0.5"
              >
                Extension button in the top-right header
              </button>
              <span>to open the setup guide anytime.</span>
            </p>

            <button
              type="button"
              onClick={() => window.dispatchEvent(new CustomEvent('open-extension-modal'))}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg bg-surface border border-border hover:bg-surface-raised text-xs text-foreground font-medium transition-colors"
            >
              <Puzzle className="w-3.5 h-3.5 text-primary" />
              <span>Open Extension Setup Guide</span>
              <ArrowRight className="w-3 h-3 ml-0.5" />
            </button>
          </div>
        </div>
      )}

      {/* Launcher Bar (Extension Mode - Default & Only View when Paired) */}
      {!isExtensionActive && extensionBridge.isExtensionDetected && extensionBridge.pairingStatus === 'PAIRED' && (
        <div className="p-6 rounded-2xl bg-card/60 border border-border/80 backdrop-blur-md space-y-4 shadow-sm relative overflow-hidden">
          <TopCardHighlight />
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
              <Chrome className="w-4 h-4 text-cyan" />
              <span>Launch Object Spy via Browser Extension</span>
            </h3>
            <span className="text-xs text-primary font-mono flex items-center gap-1">
              <Check className="w-3 h-3" /> Extension Connected (v{extensionBridge.extensionVersion || '1.0'})
            </span>
          </div>

          <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
            <div className="relative flex-1">
              <Globe className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-muted-foreground" />
              <input
                type="url"
                value={targetUrl}
                onChange={(e) => setTargetUrl(e.target.value)}
                placeholder="https://example.com"
                className={`w-full pl-10 pr-4 py-2.5 ${ds.input.base}`}
              />
            </div>

            <button
              onClick={handleStartExtensionSpy}
              disabled={isStarting}
              className={ds.button.primary}
            >
              {isStarting ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Play className="w-4 h-4 fill-current" />}
              <span>{isStarting ? 'Connecting...' : 'Start Object Spy'}</span>
            </button>
          </div>

          <div className="p-3.5 rounded-xl bg-background/80 border border-border/60 text-xs text-muted-foreground flex items-start gap-2.5">
            <Shield className="w-4 h-4 text-primary shrink-0 mt-0.5" />
            <div>
              <span className="font-semibold text-foreground">Native Extension Inspection:</span> Runs in your active Chrome/Edge browser. Injects an outline highlighter and floating Spy HUD. Click any element to capture attributes, generate 8 canonical locator strategies with live in-page match counts, and stage objects locally without server overhead!
            </div>
          </div>
        </div>
      )}

      {/* Active Session Console (Extension Mode) */}
      {isExtensionActive && (
        <div className="space-y-6">
          {/* Live Session Status Bar */}
          <div className="p-4 rounded-xl bg-[var(--surface-card)] border border-border flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-3">
              <span className="relative flex h-2.5 w-2.5">
                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75"></span>
                <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-emerald-500"></span>
              </span>
              <div>
                <span className="font-semibold text-foreground">Live Chrome/Edge Browser</span>
                <span className="text-muted-foreground ml-2 font-mono text-[11px] truncate max-w-xs sm:max-w-md inline-block align-bottom">
                  {extensionBridge.activeSpyUrl || targetUrl}
                </span>
              </div>
            </div>

            {/* In-session Status Badge */}
            <div className="flex items-center gap-2">
              <span
                className={`px-2.5 py-1 rounded-full text-[11px] font-bold tracking-wide uppercase border ${extensionBridge.spyStatus === 'ELEMENT_SELECTED'
                    ? 'bg-teal-500/20 border-teal-500/40 text-teal-300'
                    : extensionBridge.spyStatus === 'PAUSED'
                      ? 'bg-amber-500/20 border-amber-500/40 text-amber-800 dark:text-amber-300'
                      : 'bg-emerald-500/20 border-emerald-500/40 text-emerald-700 dark:text-emerald-300'
                  }`}
              >
                {extensionBridge.spyStatus}
              </span>
            </div>
          </div>

          {/* Main Inspection Grid */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Left Column: Element Properties & Direct Selector Inspector */}
            <div className="lg:col-span-5 space-y-4">
              <div className="p-5 rounded-2xl bg-[var(--surface-card)] border border-border space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                    <Crosshair className="w-4 h-4 text-teal-400" />
                    <span>Inspected Element</span>
                  </h3>
                  {extensionBridge.inspectedElement && (
                    <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-teal-500/10 text-teal-300 border border-teal-500/20">
                      {`<${extensionBridge.inspectedElement.tagName}>`}
                    </span>
                  )}
                </div>

                {/* Inspected Element Card */}
                {isExtensionActive && extensionBridge.inspectedElement ? (
                  <div className="space-y-3">
                    <div className="grid grid-cols-2 gap-2 text-xs">
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">Test ID</span>
                        <code className="text-teal-300 font-mono break-all">{extensionBridge.inspectedElement.testId || '—'}</code>
                      </div>
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">Element ID</span>
                        <code className="text-foreground font-mono break-all">{extensionBridge.inspectedElement.id || '—'}</code>
                      </div>
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">ARIA Role</span>
                        <span className="text-foreground font-medium">{extensionBridge.inspectedElement.role || '—'}</span>
                      </div>
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">Name / Type</span>
                        <span className="text-foreground">{extensionBridge.inspectedElement.name || extensionBridge.inspectedElement.type || '—'}</span>
                      </div>
                    </div>

                    {extensionBridge.inspectedElement.textPreview && (
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border text-xs">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">Visible Text</span>
                        <p className="text-foreground line-clamp-2 italic">{`"${extensionBridge.inspectedElement.textPreview}"`}</p>
                      </div>
                    )}

                    {extensionBridge.inspectedElement.placeholder && (
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border text-xs">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">Placeholder</span>
                        <span className="text-foreground">{extensionBridge.inspectedElement.placeholder}</span>
                      </div>
                    )}

                    {extensionBridge.inspectedElement.labelText && (
                      <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border text-xs">
                        <span className="text-[10px] uppercase font-bold text-muted-foreground block mb-0.5">Associated Label</span>
                        <span className="text-foreground">{extensionBridge.inspectedElement.labelText}</span>
                      </div>
                    )}

                    <div className="flex items-center gap-2 pt-1 text-xs">
                      <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${extensionBridge.inspectedElement.visible ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/20' : 'bg-surface-raised text-muted-foreground'
                        }`}>
                        {extensionBridge.inspectedElement.visible ? 'Visible' : 'Hidden'}
                      </span>
                      <span className={`px-2 py-0.5 rounded text-[10px] font-semibold ${extensionBridge.inspectedElement.enabled ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border border-emerald-500/20' : 'bg-red-500/10 text-red-700 dark:text-red-300 border border-red-500/20'
                        }`}>
                        {extensionBridge.inspectedElement.enabled ? 'Enabled' : 'Disabled'}
                      </span>
                      {extensionBridge.inspectedElement.isSensitive && (
                        <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-amber-500/10 text-amber-800 dark:text-amber-300 border border-amber-500/20">
                          Sensitive Masked
                        </span>
                      )}
                    </div>
                  </div>
                ) : (
                  <div className="p-8 text-center rounded-xl bg-[var(--surface-card-muted)] border border-border space-y-2">
                    <Crosshair className="w-8 h-8 text-muted-foreground mx-auto animate-pulse" />
                    <p className="text-xs text-foreground font-medium">Ready to Inspect</p>
                    <p className="text-[11px] text-muted-foreground max-w-xs mx-auto leading-relaxed">
                      Hover over any element in your browser and click to inspect. Element details and locators will appear here instantly!
                    </p>
                  </div>
                )}
              </div>

              {/* Live Locator Tester Tool */}
              <div className="p-5 rounded-2xl bg-[var(--surface-card)] border border-border space-y-3 shadow-sm">
                <h4 className="text-xs font-bold text-foreground flex items-center gap-1.5">
                  <Search className="w-3.5 h-3.5 text-teal-400" />
                  <span>Test Custom Locator Expression</span>
                </h4>
                <form onSubmit={handleTestLocator} className="space-y-2">
                  <div className="flex gap-2">
                    <select
                      value={testStrategy}
                      onChange={(e) => setTestStrategy(e.target.value as LocatorStrategy)}
                      className="px-2.5 py-1.5 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-teal-500"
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
                      className="flex-1 px-3 py-1.5 bg-[var(--surface-card)] border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-500"
                    />
                    <button
                      type="submit"
                      disabled={isValidating}
                      className="px-3 py-1.5 bg-surface-raised hover:bg-surface-raised/80 text-foreground rounded-lg text-xs font-medium transition-colors shrink-0"
                    >
                      {isValidating ? <RefreshCw className="w-3 h-3 animate-spin" /> : 'Test'}
                    </button>
                  </div>
                </form>

                {testResult && (
                  <div className="p-2.5 rounded-lg bg-[var(--surface-card-muted)] border border-border text-xs flex items-center justify-between">
                    <span className="text-muted-foreground">Match Result:</span>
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
              <div className="p-5 rounded-2xl bg-[var(--surface-card)] border border-border space-y-4 shadow-sm">
                <div className="flex items-center justify-between">
                  <div>
                    <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                      <Sparkles className="w-4 h-4 text-teal-400" />
                      <span>Generated Locator Candidates</span>
                    </h3>
                    <p className="text-xs text-muted-foreground mt-0.5">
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
                            ? 'bg-[var(--surface-card)] border-border shadow-sm'
                            : 'bg-[var(--surface-card-muted)] border-border opacity-60'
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
                            className="rounded border-border bg-surface-raised text-teal-500 focus:ring-teal-500 focus:ring-offset-slate-900 cursor-pointer"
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
                            className="flex-1 px-2.5 py-1 bg-surface-raised border border-border rounded text-xs text-foreground font-mono truncate focus:outline-none focus:border-teal-500"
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

                          <div className="flex items-center gap-1 text-[11px] text-muted-foreground font-mono">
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
                              className="w-11 px-1.5 py-0.5 bg-surface-raised border border-border rounded text-center text-foreground font-semibold focus:outline-none focus:border-teal-500"
                            />
                          </div>
                        </div>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="p-8 text-center rounded-xl bg-[var(--surface-card-muted)] border border-border text-xs text-muted-foreground">
                    No locator candidates generated yet. Select or inspect an element in the browser to view candidate locators.
                  </div>
                )}
              </div>

              {/* Local Object Staging Panel (Phase E4 Extension Mode) */}
              {isExtensionActive && extensionBridge.inspectedElement && (
                <form
                  onSubmit={handleStageObjectLocally}
                  className="p-5 rounded-2xl bg-[var(--surface-card)] border border-teal-500/30 space-y-4 shadow-sm"
                >
                  <div className="flex items-center justify-between">
                    <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                      <Bookmark className="w-4 h-4 text-teal-400" />
                      <span>Stage Object Locally (Phase E4)</span>
                    </h3>
                    <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-teal-500/10 text-teal-300 border border-teal-500/20">
                      Local Session Memory Only
                    </span>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
                    <div>
                      <label className="block text-foreground font-medium mb-1">
                        Object Name <span className="text-red-400">*</span>
                      </label>
                      <input
                        type="text"
                        value={objectName}
                        onChange={(e) => setObjectName(e.target.value)}
                        required
                        placeholder="e.g. btn_login"
                        className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-lg text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-500"
                      />
                    </div>

                    <div>
                      <label className="block text-foreground font-medium mb-1">
                        Page / Category
                      </label>
                      <input
                        type="text"
                        value={objectCategory}
                        onChange={(e) => setObjectCategory(e.target.value)}
                        placeholder="e.g. Auth, Checkout, Navigation"
                        className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-lg text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-500"
                      />
                    </div>

                    <div className="sm:col-span-2">
                      <label className="block text-foreground font-medium mb-1">
                        Description
                      </label>
                      <input
                        type="text"
                        value={objectDescription}
                        onChange={(e) => setObjectDescription(e.target.value)}
                        placeholder="Optional description of this UI element..."
                        className="w-full px-3 py-2 bg-[var(--surface-card)] border border-border rounded-lg text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-teal-500"
                      />
                    </div>
                  </div>

                  <div className="flex items-center justify-between pt-2 border-t border-border">
                    <span className="text-xs text-muted-foreground">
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

              {/* Locally Staged Objects Review List (Phase E4 / Phase E5A) */}
              {extensionBridge.stagedObjects.length > 0 && (
                <div className="p-5 rounded-2xl bg-[var(--surface-card)] border border-border space-y-4 shadow-sm">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div>
                      <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                        <Bookmark className="w-4 h-4 text-teal-400" />
                        <span>Locally Staged Objects</span>
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-teal-500/20 text-teal-300 border border-teal-500/30">
                          {extensionBridge.stagedObjects.length}
                        </span>
                      </h3>
                      <p className="text-xs text-muted-foreground mt-0.5">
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
                        className="px-2.5 py-1.5 text-xs font-medium text-muted-foreground hover:text-red-400 transition-colors disabled:opacity-50"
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
                          className={`p-3 rounded-xl bg-[var(--surface-card)] border text-xs transition-all ${obj.errorMessage
                              ? 'border-red-500/40 bg-red-500/10 dark:bg-red-950/10'
                              : isSavingThis
                                ? 'border-teal-500/50 bg-teal-500/10 dark:bg-teal-950/10'
                                : 'border-border'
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
                                  <label className="text-[10px] text-muted-foreground block mb-0.5">Object Name *</label>
                                  <input
                                    type="text"
                                    value={editStagedName}
                                    onChange={(e) => setEditStagedName(e.target.value)}
                                    placeholder="Object Name"
                                    className="w-full px-2 py-1 bg-surface-raised border border-border rounded text-xs text-foreground font-mono focus:border-teal-500 outline-none"
                                  />
                                </div>
                                <div>
                                  <label className="text-[10px] text-muted-foreground block mb-0.5">Category</label>
                                  <input
                                    type="text"
                                    value={editStagedCategory}
                                    onChange={(e) => setEditStagedCategory(e.target.value)}
                                    placeholder="Category (e.g. Navigation)"
                                    className="w-full px-2 py-1 bg-surface-raised border border-border rounded text-xs text-foreground focus:border-teal-500 outline-none"
                                  />
                                </div>
                              </div>
                              <div className="flex items-center justify-end gap-2 pt-1">
                                <button
                                  type="button"
                                  onClick={handleCancelEditStaged}
                                  className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] text-muted-foreground hover:text-foreground transition-colors"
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
                                  <span className="font-semibold text-foreground">{obj.name}</span>
                                  <span
                                    className={`px-1.5 py-0.5 rounded text-[9px] font-bold uppercase tracking-wider border ${isSavingThis
                                        ? 'bg-amber-500/20 text-amber-800 dark:text-amber-300 border-amber-500/30 animate-pulse'
                                        : 'bg-teal-500/10 text-teal-300 border border-teal-500/20'
                                      }`}
                                  >
                                    {isSavingThis ? 'PERSISTING' : obj.status}
                                  </span>
                                  {obj.category && (
                                    <span className="px-1.5 py-0.5 rounded text-[9px] text-muted-foreground bg-surface-raised border border-border">
                                      {obj.category}
                                    </span>
                                  )}
                                </div>

                                {obj.preferredLocator && (
                                  <div className="font-mono text-[11px] text-muted-foreground truncate">
                                    <span className="text-teal-400 font-semibold">
                                      {obj.preferredLocator.strategy}:{' '}
                                    </span>
                                    {obj.preferredLocator.value}
                                  </div>
                                )}

                                {obj.errorMessage && (
                                  <div className="mt-1.5 flex items-start gap-1.5 text-[11px] text-red-700 dark:text-red-300 bg-red-500/10 dark:bg-red-950/40 p-2 rounded-lg border border-red-500/30">
                                    <AlertCircle className="w-3.5 h-3.5 text-red-400 shrink-0 mt-0.5" />
                                    <div className="flex-1 min-w-0">
                                      <span>{obj.errorMessage}</span>
                                    </div>
                                  </div>
                                )}
                              </div>

                              <div className="flex items-center gap-2 shrink-0 self-end sm:self-auto">
                                <span className="text-[11px] text-muted-foreground font-mono hidden md:inline">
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
                                  className="p-1.5 rounded-lg text-muted-foreground hover:text-teal-300 hover:bg-surface-raised transition-colors disabled:opacity-50"
                                  title="Edit object name and category"
                                >
                                  <Edit2 className="w-3.5 h-3.5" />
                                </button>

                                {/* Delete Button */}
                                <button
                                  type="button"
                                  onClick={() => extensionBridge.removeStagedObject(obj.id)}
                                  disabled={isSavingThis || isBatchSaving}
                                  className="p-1.5 rounded-lg text-muted-foreground hover:text-red-400 hover:bg-red-500/10 transition-colors disabled:opacity-50"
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

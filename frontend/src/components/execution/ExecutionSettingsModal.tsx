import React from 'react';
import {
  Settings,
  X,
  Camera,
  Film,
  RotateCcw,
  Check,
  Info,
  Globe,
  Video,
} from 'lucide-react';
import { BrowserEngine } from '../../types';
import {
  ExecutionSettings,
  DEFAULT_EXECUTION_SETTINGS,
  resolveEffectiveExecutionTarget,
} from '../../utils/executionSettings';
import { ExecutionTargetSelector } from './ExecutionTargetSelector';

interface ExecutionSettingsModalProps {
  isOpen: boolean;
  onClose: () => void;
  settings: ExecutionSettings;
  onSettingsChange: (newSettings: ExecutionSettings) => void;
}

export const ExecutionSettingsModal: React.FC<ExecutionSettingsModalProps> = ({
  isOpen,
  onClose,
  settings,
  onSettingsChange,
}) => {
  if (!isOpen) return null;

  const handleToggle = (key: keyof Omit<ExecutionSettings, 'traceRecordingMode' | 'browserEngine'>) => {
    onSettingsChange({
      ...settings,
      [key]: !settings[key],
    });
  };

  const handleTraceModeChange = (mode: ExecutionSettings['traceRecordingMode']) => {
    onSettingsChange({
      ...settings,
      traceRecordingMode: mode,
    });
  };

  const handleBrowserEngineChange = (engine: BrowserEngine) => {
    onSettingsChange({
      ...settings,
      browserEngine: engine,
    });
  };

  const handleResetDefaults = () => {
    onSettingsChange({ ...DEFAULT_EXECUTION_SETTINGS });
  };

  return (
    <div
      className="fixed inset-0 !mt-0 z-[60] flex items-center justify-center p-4 bg-black/70 backdrop-blur-sm animate-fadeIn"
      role="dialog"
      aria-modal="true"
      aria-labelledby="execution-settings-title"
    >
      <div className="relative w-full max-w-lg bg-card border border-border rounded-2xl shadow-2xl overflow-hidden text-card-foreground oa-modal-enter">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-surface/80">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-600 dark:text-brand-400">
              <Settings className="w-5 h-5" />
            </div>
            <div>
              <h2 id="execution-settings-title" className="text-base font-bold text-foreground leading-tight">
                Execution &amp; Evidence Settings
              </h2>
              <p className="text-xs text-muted-foreground">
                Configure screenshot capture and Playwright trace recording
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            aria-label="Close Execution Settings"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Content Body */}
        <div className="p-6 space-y-6 max-h-[75vh] overflow-y-auto">
          {/* Section 1: Browser Engine */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <label className="text-xs font-bold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
                <Globe className="w-4 h-4 text-sky-600 dark:text-sky-400" />
                <span>Browser Engine</span>
              </label>
              <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-sky-500/15 text-sky-700 dark:text-sky-300 border border-sky-500/30">
                {settings.browserEngine || 'CHROMIUM'}
              </span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
              {/* CHROMIUM */}
              <button
                type="button"
                onClick={() => handleBrowserEngineChange('CHROMIUM')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  (settings.browserEngine || 'CHROMIUM') === 'CHROMIUM'
                    ? 'bg-sky-500/10 border-sky-500 text-foreground shadow-sm ring-1 ring-sky-500'
                    : 'bg-surface border-border text-foreground/80 hover:bg-surface-raised'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">Chromium</span>
                  {(settings.browserEngine || 'CHROMIUM') === 'CHROMIUM' && (
                    <Check className="w-3.5 h-3.5 text-sky-600 dark:text-sky-400" />
                  )}
                </div>
                <span className="text-[11px] text-muted-foreground leading-tight">
                  Google Chrome &amp; Chromium engine (Default)
                </span>
              </button>

              {/* FIREFOX */}
              <button
                type="button"
                onClick={() => handleBrowserEngineChange('FIREFOX')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.browserEngine === 'FIREFOX'
                    ? 'bg-sky-500/10 border-sky-500 text-foreground shadow-sm ring-1 ring-sky-500'
                    : 'bg-surface border-border text-foreground/80 hover:bg-surface-raised'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">Firefox</span>
                  {settings.browserEngine === 'FIREFOX' && (
                    <Check className="w-3.5 h-3.5 text-sky-600 dark:text-sky-400" />
                  )}
                </div>
                <span className="text-[11px] text-muted-foreground leading-tight">
                  Mozilla Firefox Gecko engine
                </span>
              </button>

              {/* WEBKIT */}
              <button
                type="button"
                onClick={() => handleBrowserEngineChange('WEBKIT')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.browserEngine === 'WEBKIT'
                    ? 'bg-sky-500/10 border-sky-500 text-foreground shadow-sm ring-1 ring-sky-500'
                    : 'bg-surface border-border text-foreground/80 hover:bg-surface-raised'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">WebKit</span>
                  {settings.browserEngine === 'WEBKIT' && (
                    <Check className="w-3.5 h-3.5 text-sky-600 dark:text-sky-400" />
                  )}
                </div>
                <span className="text-[11px] text-muted-foreground leading-tight">
                  Apple Safari WebKit engine
                </span>
              </button>
            </div>
          </div>

          {/* Section 2: Playwright Tracing */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <label className="text-xs font-bold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
                <Film className="w-4 h-4 text-indigo-600 dark:text-indigo-400" />
                <span>Playwright Tracing Mode</span>
              </label>
              <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30">
                {settings.traceRecordingMode}
              </span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
              {/* ON_FAILURE */}
              <button
                type="button"
                onClick={() => handleTraceModeChange('ON_FAILURE')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.traceRecordingMode === 'ON_FAILURE'
                    ? 'bg-indigo-500/10 border-indigo-500 text-foreground shadow-sm ring-1 ring-indigo-500'
                    : 'bg-surface border-border text-foreground/80 hover:bg-surface-raised'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">ON_FAILURE</span>
                  {settings.traceRecordingMode === 'ON_FAILURE' && (
                    <Check className="w-3.5 h-3.5 text-indigo-600 dark:text-indigo-400" />
                  )}
                </div>
                <span className="text-[11px] text-muted-foreground leading-tight">
                  Retains traces on failure; discards on pass (Recommended)
                </span>
              </button>

              {/* ALL */}
              <button
                type="button"
                onClick={() => handleTraceModeChange('ALL')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.traceRecordingMode === 'ALL'
                    ? 'bg-indigo-500/10 border-indigo-500 text-foreground shadow-sm ring-1 ring-indigo-500'
                    : 'bg-surface border-border text-foreground/80 hover:bg-surface-raised'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">ALL</span>
                  {settings.traceRecordingMode === 'ALL' && (
                    <Check className="w-3.5 h-3.5 text-indigo-600 dark:text-indigo-400" />
                  )}
                </div>
                <span className="text-[11px] text-muted-foreground leading-tight">
                  Always saves full trace for both passing and failing runs
                </span>
              </button>

              {/* OFF */}
              <button
                type="button"
                onClick={() => handleTraceModeChange('OFF')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.traceRecordingMode === 'OFF'
                    ? 'bg-indigo-500/10 border-indigo-500 text-foreground shadow-sm ring-1 ring-indigo-500'
                    : 'bg-surface border-border text-foreground/80 hover:bg-surface-raised'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">OFF</span>
                  {settings.traceRecordingMode === 'OFF' && (
                    <Check className="w-3.5 h-3.5 text-indigo-600 dark:text-indigo-400" />
                  )}
                </div>
                <span className="text-[11px] text-muted-foreground leading-tight">
                  Disables trace capture completely for maximum execution speed
                </span>
              </button>
            </div>
          </div>

          {/* Section 2: Screenshot Evidence Controls */}
          <div className="space-y-3">
            <label className="text-xs font-bold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
              <Camera className="w-4 h-4 text-rose-600 dark:text-rose-400" />
              <span>Screenshot Capture Settings</span>
            </label>

            <div className="space-y-2">
              {/* captureScreenshotsOnFailure */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-surface border border-border hover:bg-surface-raised cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                    <span>Capture Screenshot on Failure</span>
                    <span className="text-[10px] px-1.5 py-0.2 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 font-mono">
                      Default
                    </span>
                  </div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Automatically snapshots the page DOM whenever a step fails or times out.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureScreenshotsOnFailure}
                  onChange={() => handleToggle('captureScreenshotsOnFailure')}
                  className="mt-0.5 w-4 h-4 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
                />
              </label>

              {/* captureScreenshotsBeforeStep */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-surface border border-border hover:bg-surface-raised cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-foreground">Capture Screenshot Before Step</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Captures a snapshot immediately before each step action is performed.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureScreenshotsBeforeStep}
                  onChange={() => handleToggle('captureScreenshotsBeforeStep')}
                  className="mt-0.5 w-4 h-4 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
                />
              </label>

              {/* captureScreenshotsAfterStep */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-surface border border-border hover:bg-surface-raised cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-foreground">Capture Screenshot After Step</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Captures a snapshot immediately after each step action completes.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureScreenshotsAfterStep}
                  onChange={() => handleToggle('captureScreenshotsAfterStep')}
                  className="mt-0.5 w-4 h-4 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
                />
              </label>

              {/* captureFullPageScreenshots */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-surface border border-border hover:bg-surface-raised cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-foreground">Full-Page Screenshots</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Captures the full scrollable DOM height instead of clipping to the viewport.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureFullPageScreenshots}
                  onChange={() => handleToggle('captureFullPageScreenshots')}
                  className="mt-0.5 w-4 h-4 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
                />
              </label>
            </div>
          </div>

          {/* Section 3: Revision-Aware Execution */}
          <div className="space-y-2 pt-2 border-t border-border">
            <label className="text-xs font-bold uppercase tracking-wider text-muted-foreground flex items-center justify-between">
              <span>Execution Git Revision</span>
              <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-brand-500/15 text-brand-700 dark:text-brand-300 border border-brand-500/30">
                {settings.gitRevision ? settings.gitRevision.substring(0, 7) : 'HEAD (Current)'}
              </span>
            </label>
            <input
              type="text"
              value={settings.gitRevision || ''}
              onChange={(e) => onSettingsChange({ ...settings, gitRevision: e.target.value.trim() || undefined })}
              placeholder="Leave blank for HEAD, or paste commit SHA"
              className="w-full px-3 py-2 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
            />
            <p className="text-[11px] text-muted-foreground leading-relaxed">
              When specified, Playwright resolves all test cases and referenced objects immutably from this Git commit tree.
            </p>
          </div>

          {/* Section 4: Execution Target Selector (Local Engine / Distributed Grid / My Local PC) */}
          <div className="pt-2 border-t border-border">
            <ExecutionTargetSelector
              executionTarget={resolveEffectiveExecutionTarget(settings)}
              targetWorkerId={settings.targetWorkerId}
              headless={settings.headless}
              browserEngine={settings.browserEngine || 'CHROMIUM'}
              onChange={({ executionTarget, distributed, targetWorkerId, headless }) =>
                onSettingsChange({
                  ...settings,
                  executionTarget,
                  distributed,
                  targetWorkerId,
                  ...(headless !== undefined ? { headless } : {}),
                })
              }
            />
          </div>

          {/* Section 5: Video Recording & Diagnostics (Phase 10) */}
          <div className="space-y-3 pt-2 border-t border-border">
            <div className="flex items-center justify-between">
              <label className="text-xs font-bold uppercase tracking-wider text-muted-foreground flex items-center gap-1.5">
                <Video className="w-4 h-4 text-purple-600 dark:text-purple-400" />
                <span>Video Recording &amp; Diagnostics</span>
              </label>
            </div>

            {/* recordVideo */}
            <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-surface border border-border hover:bg-surface-raised cursor-pointer transition-colors">
              <div className="space-y-0.5">
                <div className="text-xs font-semibold text-foreground">Record Execution Video (1280x720 WebM)</div>
                <p className="text-[11px] text-muted-foreground leading-snug">
                  Captures deterministic 1280x720 WebM video recordings of browser execution, including primary tab and popups.
                </p>
              </div>
              <input
                type="checkbox"
                checked={Boolean(settings.recordVideo)}
                onChange={() => handleToggle('recordVideo' as any)}
                className="mt-0.5 w-4 h-4 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
              />
            </label>

            {/* captureConsoleLogs */}
            <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-surface border border-border hover:bg-surface-raised cursor-pointer transition-colors">
              <div className="space-y-0.5">
                <div className="text-xs font-semibold text-foreground">Capture Browser Console &amp; JS Errors</div>
                <p className="text-[11px] text-muted-foreground leading-snug">
                  Streams and correlates browser console logs and uncaught runtime JavaScript exceptions to test steps.
                </p>
              </div>
              <input
                type="checkbox"
                checked={Boolean(settings.captureConsoleLogs)}
                onChange={() => handleToggle('captureConsoleLogs' as any)}
                className="mt-0.5 w-4 h-4 rounded border-border bg-background text-brand-600 focus:ring-brand-500"
              />
            </label>

            {/* slowMoMs */}
            <div className="p-3 rounded-xl bg-surface border border-border space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <div>
                  <div className="text-xs font-semibold text-foreground">Step Execution Speed (Slow Motion)</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Adds a delay before each Playwright action so both the live browser window and recorded WebM video are easier to follow.
                  </p>
                </div>
                <span className="px-2 py-0.5 rounded bg-background border border-border text-[11px] font-mono text-sky-700 dark:text-sky-300 shrink-0">
                  {(settings.slowMoMs ?? 0) === 0 ? 'Normal (0 ms)' : `${settings.slowMoMs} ms`}
                </span>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {[
                  { label: 'Normal (0 ms)', value: 0 },
                  { label: '250 ms', value: 250 },
                  { label: '500 ms', value: 500 },
                  { label: '1000 ms', value: 1000 },
                  { label: '1500 ms', value: 1500 },
                ].map((preset) => {
                  const active = (settings.slowMoMs ?? 0) === preset.value;
                  return (
                    <button
                      key={preset.value}
                      type="button"
                      onClick={() => onSettingsChange({ ...settings, slowMoMs: preset.value })}
                      className={`px-2.5 py-1 rounded-lg text-[11px] font-medium border transition-colors ${
                        active
                          ? 'bg-sky-500/15 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200 border-sky-500/60'
                          : 'bg-background text-muted-foreground border-border hover:text-foreground'
                      }`}
                    >
                      {preset.label}
                    </button>
                  );
                })}
              </div>
              <div className="flex items-center gap-3">
                <input
                  type="range"
                  aria-label="Step Execution Speed (ms)"
                  min={0}
                  max={2000}
                  step={50}
                  value={Math.min(2000, settings.slowMoMs ?? 0)}
                  onChange={(e) =>
                    onSettingsChange({ ...settings, slowMoMs: Math.max(0, Math.min(5000, Number(e.target.value) || 0)) })
                  }
                  className="flex-1 accent-sky-500 cursor-pointer"
                />
                <span className="text-[11px] font-mono text-muted-foreground w-16 text-right">
                  {settings.slowMoMs ?? 0} ms
                </span>
              </div>
            </div>

            {/* executionTimeoutMs (Global Execution Timeout) */}
            <div className="p-3 rounded-xl bg-surface border border-border space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <div>
                  <div className="text-xs font-semibold text-foreground">Global Execution Timeout</div>
                  <p className="text-[11px] text-muted-foreground leading-snug">
                    Maximum total duration allowed for a single test case run before it times out.
                  </p>
                </div>
                <span className="px-2 py-0.5 rounded bg-background border border-border text-[11px] font-mono text-emerald-700 dark:text-emerald-300 shrink-0">
                  {settings.executionTimeoutMs && settings.executionTimeoutMs > 0
                    ? `${Math.round(settings.executionTimeoutMs / 60000)} min (${settings.executionTimeoutMs} ms)`
                    : 'Auto (5–60 min)'}
                </span>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {[
                  { label: 'Auto (Default)', value: undefined },
                  { label: '5 min', value: 300000 },
                  { label: '10 min', value: 600000 },
                  { label: '15 min', value: 900000 },
                  { label: '30 min', value: 1800000 },
                  { label: '60 min', value: 3600000 },
                ].map((preset) => {
                  const active = (settings.executionTimeoutMs ?? undefined) === preset.value;
                  return (
                    <button
                      key={preset.label}
                      type="button"
                      onClick={() => onSettingsChange({ ...settings, executionTimeoutMs: preset.value })}
                      className={`px-2.5 py-1 rounded-lg text-[11px] font-medium border transition-colors ${
                        active
                          ? 'bg-emerald-500/15 text-emerald-800 dark:bg-emerald-500/20 dark:text-emerald-200 border-emerald-500/60'
                          : 'bg-background text-muted-foreground border-border hover:text-foreground'
                      }`}
                    >
                      {preset.label}
                    </button>
                  );
                })}
              </div>
              <div className="flex items-center gap-2">
                <label className="text-[11px] text-muted-foreground shrink-0">Custom (ms):</label>
                <input
                  type="number"
                  aria-label="Global Execution Timeout (ms)"
                  min={1000}
                  max={7200000}
                  step={30000}
                  placeholder="Auto (300000+ ms)"
                  value={settings.executionTimeoutMs ?? ''}
                  onChange={(e) => {
                    const raw = e.target.value.trim();
                    if (!raw) {
                      onSettingsChange({ ...settings, executionTimeoutMs: undefined });
                      return;
                    }
                    const parsed = Number(raw);
                    if (Number.isFinite(parsed) && parsed > 0) {
                      onSettingsChange({
                        ...settings,
                        executionTimeoutMs: Math.max(1000, Math.min(7200000, Math.round(parsed))),
                      });
                    }
                  }}
                  className="w-44 px-2.5 py-1 rounded-lg bg-background border border-border text-xs font-mono text-foreground focus:outline-none focus:border-emerald-500"
                />
              </div>
              <p className="text-[11px] text-amber-800 dark:text-amber-300 bg-amber-500/10 border border-amber-500/25 rounded-lg px-2.5 py-1.5 leading-snug">
                Note: If any Wait Until block or Wait step in a test case has a timeout greater than this Global Execution Timeout, that wait step&apos;s timeout overrides the global limit for that execution.
              </p>
            </div>
          </div>

          {/* Effective Configuration Summary Preview */}
          <div className="p-3 rounded-xl bg-surface border border-border space-y-1.5">
            <div className="flex items-center gap-1.5 text-xs font-semibold text-foreground/85">
              <Info className="w-3.5 h-3.5 text-brand-600 dark:text-brand-400" />
              <span>Effective Configuration Preview</span>
            </div>
            <div className="flex flex-wrap gap-1.5 text-[11px]">
              <span className="px-2 py-0.5 rounded bg-sky-500/15 text-sky-700 dark:text-sky-300 border border-sky-500/30 font-mono">
                Engine: {settings.browserEngine || 'CHROMIUM'}
              </span>
              <span className={`px-2 py-0.5 rounded font-mono border ${
                resolveEffectiveExecutionTarget(settings) === 'PERSONAL_AGENT'
                  ? 'bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/30'
                  : resolveEffectiveExecutionTarget(settings) === 'DISTRIBUTED_GRID'
                    ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
                    : 'bg-surface-raised text-muted-foreground border-border'
              }`}>
                Dispatch:{' '}
                {resolveEffectiveExecutionTarget(settings) === 'PERSONAL_AGENT'
                  ? 'MY LOCAL PC'
                  : resolveEffectiveExecutionTarget(settings) === 'DISTRIBUTED_GRID'
                    ? 'GRID'
                    : 'LOCAL'}
              </span>
              <span className="px-2 py-0.5 rounded bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30 font-mono">
                Tracing: {settings.traceRecordingMode}
              </span>
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.captureScreenshotsOnFailure
                    ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/30'
                    : 'bg-surface-raised text-muted-foreground border-border'
                }`}
              >
                Fail Shot: {settings.captureScreenshotsOnFailure ? 'ON' : 'OFF'}
              </span>
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.captureScreenshotsBeforeStep || settings.captureScreenshotsAfterStep
                    ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
                    : 'bg-surface-raised text-muted-foreground border-border'
                }`}
              >
                Step Shots:{' '}
                {settings.captureScreenshotsBeforeStep && settings.captureScreenshotsAfterStep
                  ? 'BEFORE & AFTER'
                  : settings.captureScreenshotsBeforeStep
                  ? 'BEFORE'
                  : settings.captureScreenshotsAfterStep
                  ? 'AFTER'
                  : 'NONE'}
              </span>
              {settings.captureFullPageScreenshots && (
                <span className="px-2 py-0.5 rounded bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30 font-mono">
                  Full Page
                </span>
              )}
              {(settings.slowMoMs ?? 0) > 0 && (
                <span className="px-2 py-0.5 rounded bg-sky-500/15 text-sky-700 dark:text-sky-300 border border-sky-500/30 font-mono">
                  SlowMo: {settings.slowMoMs}ms
                </span>
              )}
              {settings.executionTimeoutMs && settings.executionTimeoutMs > 0 && (
                <span className="px-2 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30 font-mono">
                  Timeout: {Math.round(settings.executionTimeoutMs / 60000)}m
                </span>
              )}
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.recordVideo
                    ? 'bg-purple-500/15 text-purple-700 dark:text-purple-300 border-purple-500/30'
                    : 'bg-surface-raised text-muted-foreground border-border'
                }`}
              >
                Video: {settings.recordVideo ? 'ON' : 'OFF'}
              </span>
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.captureConsoleLogs
                    ? 'bg-cyan-500/15 text-cyan-700 dark:text-cyan-300 border-cyan-500/30'
                    : 'bg-surface-raised text-muted-foreground border-border'
                }`}
              >
                Console: {settings.captureConsoleLogs ? 'ON' : 'OFF'}
              </span>
            </div>
          </div>
        </div>

        {/* Footer */}
        <div className="flex items-center justify-between px-6 py-4 border-t border-border bg-surface/80">
          <button
            type="button"
            onClick={handleResetDefaults}
            className="inline-flex items-center gap-1.5 text-xs text-muted-foreground hover:text-foreground transition-colors"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Reset to Defaults</span>
          </button>

          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl bg-brand-600 hover:bg-brand-500 text-white font-semibold text-xs transition-colors shadow-sm"
          >
            Done
          </button>
        </div>
      </div>
    </div>
  );
};

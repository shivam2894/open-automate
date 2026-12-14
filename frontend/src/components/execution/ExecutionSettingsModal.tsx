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
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/80 backdrop-blur-sm animate-fadeIn"
      role="dialog"
      aria-modal="true"
      aria-labelledby="execution-settings-title"
    >
      <div className="relative w-full max-w-lg bg-slate-900 border border-slate-700/80 rounded-2xl shadow-2xl overflow-hidden text-slate-100">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800 bg-slate-900/90">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-xl bg-brand-500/10 border border-brand-500/20 text-brand-400">
              <Settings className="w-5 h-5" />
            </div>
            <div>
              <h2 id="execution-settings-title" className="text-base font-bold text-white leading-tight">
                Execution &amp; Evidence Settings
              </h2>
              <p className="text-xs text-slate-400">
                Configure screenshot capture and Playwright trace recording
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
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
              <label className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
                <Globe className="w-4 h-4 text-sky-400" />
                <span>Browser Engine</span>
              </label>
              <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-sky-950/60 text-sky-300 border border-sky-700/40">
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
                    ? 'bg-sky-950/50 border-sky-500 text-white shadow-sm ring-1 ring-sky-500'
                    : 'bg-slate-800/60 border-slate-700/70 text-slate-300 hover:bg-slate-800 hover:border-slate-600'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">Chromium</span>
                  {(settings.browserEngine || 'CHROMIUM') === 'CHROMIUM' && (
                    <Check className="w-3.5 h-3.5 text-sky-400" />
                  )}
                </div>
                <span className="text-[11px] text-slate-400 leading-tight">
                  Google Chrome &amp; Chromium engine (Default)
                </span>
              </button>

              {/* FIREFOX */}
              <button
                type="button"
                onClick={() => handleBrowserEngineChange('FIREFOX')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.browserEngine === 'FIREFOX'
                    ? 'bg-sky-950/50 border-sky-500 text-white shadow-sm ring-1 ring-sky-500'
                    : 'bg-slate-800/60 border-slate-700/70 text-slate-300 hover:bg-slate-800 hover:border-slate-600'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">Firefox</span>
                  {settings.browserEngine === 'FIREFOX' && (
                    <Check className="w-3.5 h-3.5 text-sky-400" />
                  )}
                </div>
                <span className="text-[11px] text-slate-400 leading-tight">
                  Mozilla Firefox Gecko engine
                </span>
              </button>

              {/* WEBKIT */}
              <button
                type="button"
                onClick={() => handleBrowserEngineChange('WEBKIT')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.browserEngine === 'WEBKIT'
                    ? 'bg-sky-950/50 border-sky-500 text-white shadow-sm ring-1 ring-sky-500'
                    : 'bg-slate-800/60 border-slate-700/70 text-slate-300 hover:bg-slate-800 hover:border-slate-600'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">WebKit</span>
                  {settings.browserEngine === 'WEBKIT' && (
                    <Check className="w-3.5 h-3.5 text-sky-400" />
                  )}
                </div>
                <span className="text-[11px] text-slate-400 leading-tight">
                  Apple Safari WebKit engine
                </span>
              </button>
            </div>
          </div>

          {/* Section 2: Playwright Tracing */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <label className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
                <Film className="w-4 h-4 text-indigo-400" />
                <span>Playwright Tracing Mode</span>
              </label>
              <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-indigo-950/60 text-indigo-300 border border-indigo-700/40">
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
                    ? 'bg-indigo-950/50 border-indigo-500 text-white shadow-sm ring-1 ring-indigo-500'
                    : 'bg-slate-800/60 border-slate-700/70 text-slate-300 hover:bg-slate-800 hover:border-slate-600'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">ON_FAILURE</span>
                  {settings.traceRecordingMode === 'ON_FAILURE' && (
                    <Check className="w-3.5 h-3.5 text-indigo-400" />
                  )}
                </div>
                <span className="text-[11px] text-slate-400 leading-tight">
                  Retains traces on failure; discards on pass (Recommended)
                </span>
              </button>

              {/* ALL */}
              <button
                type="button"
                onClick={() => handleTraceModeChange('ALL')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.traceRecordingMode === 'ALL'
                    ? 'bg-indigo-950/50 border-indigo-500 text-white shadow-sm ring-1 ring-indigo-500'
                    : 'bg-slate-800/60 border-slate-700/70 text-slate-300 hover:bg-slate-800 hover:border-slate-600'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">ALL</span>
                  {settings.traceRecordingMode === 'ALL' && (
                    <Check className="w-3.5 h-3.5 text-indigo-400" />
                  )}
                </div>
                <span className="text-[11px] text-slate-400 leading-tight">
                  Always saves full trace for both passing and failing runs
                </span>
              </button>

              {/* OFF */}
              <button
                type="button"
                onClick={() => handleTraceModeChange('OFF')}
                className={`flex flex-col text-left p-3 rounded-xl border transition-all ${
                  settings.traceRecordingMode === 'OFF'
                    ? 'bg-indigo-950/50 border-indigo-500 text-white shadow-sm ring-1 ring-indigo-500'
                    : 'bg-slate-800/60 border-slate-700/70 text-slate-300 hover:bg-slate-800 hover:border-slate-600'
                }`}
              >
                <div className="flex items-center justify-between w-full mb-1">
                  <span className="text-xs font-bold">OFF</span>
                  {settings.traceRecordingMode === 'OFF' && (
                    <Check className="w-3.5 h-3.5 text-indigo-400" />
                  )}
                </div>
                <span className="text-[11px] text-slate-400 leading-tight">
                  Disables trace capture completely for maximum execution speed
                </span>
              </button>
            </div>
          </div>

          {/* Section 2: Screenshot Evidence Controls */}
          <div className="space-y-3">
            <label className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
              <Camera className="w-4 h-4 text-rose-400" />
              <span>Screenshot Capture Settings</span>
            </label>

            <div className="space-y-2">
              {/* captureScreenshotsOnFailure */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 hover:bg-slate-800 cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-white flex items-center gap-1.5">
                    <span>Capture Screenshot on Failure</span>
                    <span className="text-[10px] px-1.5 py-0.2 rounded bg-emerald-500/20 text-emerald-300 font-mono">
                      Default
                    </span>
                  </div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Automatically snapshots the page DOM whenever a step fails or times out.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureScreenshotsOnFailure}
                  onChange={() => handleToggle('captureScreenshotsOnFailure')}
                  className="mt-0.5 w-4 h-4 rounded border-slate-600 bg-slate-700 text-brand-600 focus:ring-brand-500"
                />
              </label>

              {/* captureScreenshotsBeforeStep */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 hover:bg-slate-800 cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-white">Capture Screenshot Before Step</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Captures a snapshot immediately before each step action is performed.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureScreenshotsBeforeStep}
                  onChange={() => handleToggle('captureScreenshotsBeforeStep')}
                  className="mt-0.5 w-4 h-4 rounded border-slate-600 bg-slate-700 text-brand-600 focus:ring-brand-500"
                />
              </label>

              {/* captureScreenshotsAfterStep */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 hover:bg-slate-800 cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-white">Capture Screenshot After Step</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Captures a snapshot immediately after each step action completes.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureScreenshotsAfterStep}
                  onChange={() => handleToggle('captureScreenshotsAfterStep')}
                  className="mt-0.5 w-4 h-4 rounded border-slate-600 bg-slate-700 text-brand-600 focus:ring-brand-500"
                />
              </label>

              {/* captureFullPageScreenshots */}
              <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 hover:bg-slate-800 cursor-pointer transition-colors">
                <div className="space-y-0.5">
                  <div className="text-xs font-semibold text-white">Full-Page Screenshots</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Captures the full scrollable DOM height instead of clipping to the viewport.
                  </p>
                </div>
                <input
                  type="checkbox"
                  checked={settings.captureFullPageScreenshots}
                  onChange={() => handleToggle('captureFullPageScreenshots')}
                  className="mt-0.5 w-4 h-4 rounded border-slate-600 bg-slate-700 text-brand-600 focus:ring-brand-500"
                />
              </label>
            </div>
          </div>

          {/* Section 3: Revision-Aware Execution */}
          <div className="space-y-2 pt-2 border-t border-slate-800">
            <label className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center justify-between">
              <span>Execution Git Revision</span>
              <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-brand-950/60 text-brand-300 border border-brand-700/40">
                {settings.gitRevision ? settings.gitRevision.substring(0, 7) : 'HEAD (Current)'}
              </span>
            </label>
            <input
              type="text"
              value={settings.gitRevision || ''}
              onChange={(e) => onSettingsChange({ ...settings, gitRevision: e.target.value.trim() || undefined })}
              placeholder="Leave blank for HEAD, or paste commit SHA"
              className="w-full px-3 py-2 bg-slate-950 border border-slate-700 rounded-lg text-xs font-mono text-white placeholder-slate-500 focus:outline-none focus:border-brand-500"
            />
            <p className="text-[11px] text-slate-400 leading-relaxed">
              When specified, Playwright resolves all test cases and referenced objects immutably from this Git commit tree.
            </p>
          </div>

          {/* Section 4: Execution Target Selector (Local Engine / Distributed Grid / My Local PC) */}
          <div className="pt-2 border-t border-slate-800">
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
          <div className="space-y-3 pt-2 border-t border-slate-800">
            <div className="flex items-center justify-between">
              <label className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
                <Video className="w-4 h-4 text-purple-400" />
                <span>Video Recording &amp; Diagnostics</span>
              </label>
            </div>

            {/* recordVideo */}
            <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 hover:bg-slate-800 cursor-pointer transition-colors">
              <div className="space-y-0.5">
                <div className="text-xs font-semibold text-white">Record Execution Video (1280x720 WebM)</div>
                <p className="text-[11px] text-slate-400 leading-snug">
                  Captures deterministic 1280x720 WebM video recordings of browser execution, including primary tab and popups.
                </p>
              </div>
              <input
                type="checkbox"
                checked={Boolean(settings.recordVideo)}
                onChange={() => handleToggle('recordVideo' as any)}
                className="mt-0.5 w-4 h-4 rounded border-slate-600 bg-slate-700 text-brand-600 focus:ring-brand-500"
              />
            </label>

            {/* captureConsoleLogs */}
            <label className="flex items-start justify-between gap-3 p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 hover:bg-slate-800 cursor-pointer transition-colors">
              <div className="space-y-0.5">
                <div className="text-xs font-semibold text-white">Capture Browser Console &amp; JS Errors</div>
                <p className="text-[11px] text-slate-400 leading-snug">
                  Streams and correlates browser console logs and uncaught runtime JavaScript exceptions to test steps.
                </p>
              </div>
              <input
                type="checkbox"
                checked={Boolean(settings.captureConsoleLogs)}
                onChange={() => handleToggle('captureConsoleLogs' as any)}
                className="mt-0.5 w-4 h-4 rounded border-slate-600 bg-slate-700 text-brand-600 focus:ring-brand-500"
              />
            </label>

            {/* slowMoMs */}
            <div className="p-3 rounded-xl bg-slate-800/50 border border-slate-700/70 space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <div>
                  <div className="text-xs font-semibold text-white">Step Execution Speed (Slow Motion)</div>
                  <p className="text-[11px] text-slate-400 leading-snug">
                    Adds a delay before each Playwright action so both the live browser window and recorded WebM video are easier to follow.
                  </p>
                </div>
                <span className="px-2 py-0.5 rounded bg-slate-900 border border-slate-700 text-[11px] font-mono text-sky-300 shrink-0">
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
                          ? 'bg-sky-500/20 text-sky-200 border-sky-500/60'
                          : 'bg-slate-900 text-slate-400 border-slate-700 hover:text-slate-200'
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
                <span className="text-[11px] font-mono text-slate-400 w-16 text-right">
                  {settings.slowMoMs ?? 0} ms
                </span>
              </div>
            </div>
          </div>

          {/* Effective Configuration Summary Preview */}
          <div className="p-3 rounded-xl bg-slate-950/60 border border-slate-800 space-y-1.5">
            <div className="flex items-center gap-1.5 text-xs font-semibold text-slate-300">
              <Info className="w-3.5 h-3.5 text-brand-400" />
              <span>Effective Configuration Preview</span>
            </div>
            <div className="flex flex-wrap gap-1.5 text-[11px]">
              <span className="px-2 py-0.5 rounded bg-sky-950 text-sky-300 border border-sky-800/60 font-mono">
                Engine: {settings.browserEngine || 'CHROMIUM'}
              </span>
              <span className={`px-2 py-0.5 rounded font-mono border ${
                resolveEffectiveExecutionTarget(settings) === 'PERSONAL_AGENT'
                  ? 'bg-sky-950 text-sky-300 border-sky-800/60'
                  : resolveEffectiveExecutionTarget(settings) === 'DISTRIBUTED_GRID'
                    ? 'bg-emerald-950 text-emerald-300 border-emerald-800/60'
                    : 'bg-slate-800 text-slate-400 border-slate-700'
              }`}>
                Dispatch:{' '}
                {resolveEffectiveExecutionTarget(settings) === 'PERSONAL_AGENT'
                  ? 'MY LOCAL PC'
                  : resolveEffectiveExecutionTarget(settings) === 'DISTRIBUTED_GRID'
                    ? 'GRID'
                    : 'LOCAL'}
              </span>
              <span className="px-2 py-0.5 rounded bg-indigo-950 text-indigo-300 border border-indigo-800/60 font-mono">
                Tracing: {settings.traceRecordingMode}
              </span>
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.captureScreenshotsOnFailure
                    ? 'bg-rose-950/60 text-rose-300 border-rose-800/60'
                    : 'bg-slate-800 text-slate-400 border-slate-700'
                }`}
              >
                Fail Shot: {settings.captureScreenshotsOnFailure ? 'ON' : 'OFF'}
              </span>
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.captureScreenshotsBeforeStep || settings.captureScreenshotsAfterStep
                    ? 'bg-emerald-950/60 text-emerald-300 border-emerald-800/60'
                    : 'bg-slate-800 text-slate-400 border-slate-700'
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
                <span className="px-2 py-0.5 rounded bg-amber-950/60 text-amber-300 border border-amber-800/60 font-mono">
                  Full Page
                </span>
              )}
              {(settings.slowMoMs ?? 0) > 0 && (
                <span className="px-2 py-0.5 rounded bg-sky-950/60 text-sky-300 border border-sky-800/60 font-mono">
                  SlowMo: {settings.slowMoMs}ms
                </span>
              )}
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.recordVideo
                    ? 'bg-purple-950/60 text-purple-300 border-purple-800/60'
                    : 'bg-slate-800 text-slate-400 border-slate-700'
                }`}
              >
                Video: {settings.recordVideo ? 'ON' : 'OFF'}
              </span>
              <span
                className={`px-2 py-0.5 rounded border font-mono ${
                  settings.captureConsoleLogs
                    ? 'bg-cyan-950/60 text-cyan-300 border-cyan-800/60'
                    : 'bg-slate-800 text-slate-400 border-slate-700'
                }`}
              >
                Console: {settings.captureConsoleLogs ? 'ON' : 'OFF'}
              </span>
            </div>
          </div>
        </div>

        {/* Footer */}
        <div className="flex items-center justify-between px-6 py-4 border-t border-slate-800 bg-slate-900/90">
          <button
            type="button"
            onClick={handleResetDefaults}
            className="inline-flex items-center gap-1.5 text-xs text-slate-400 hover:text-white transition-colors"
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

import { TraceRecordingMode, ExecutionRequest, StartSuiteExecutionPayload, BrowserEngine, ExecutionTarget } from '../types';

export interface ExecutionSettings {
  captureScreenshotsOnFailure: boolean;
  captureScreenshotsBeforeStep: boolean;
  captureScreenshotsAfterStep: boolean;
  captureFullPageScreenshots: boolean;
  traceRecordingMode: TraceRecordingMode;
  browserEngine?: BrowserEngine;
  gitRevision?: string;
  distributed?: boolean;
  executionTarget?: ExecutionTarget;
  targetWorkerId?: string;
  headless?: boolean;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
  slowMoMs?: number;
  executionTimeoutMs?: number;
}

export const DEFAULT_EXECUTION_SETTINGS: ExecutionSettings = {
  captureScreenshotsOnFailure: true,
  captureScreenshotsBeforeStep: false,
  captureScreenshotsAfterStep: false,
  captureFullPageScreenshots: false,
  traceRecordingMode: 'ON_FAILURE',
  browserEngine: 'CHROMIUM',
  gitRevision: undefined,
  distributed: true,
  executionTarget: 'DISTRIBUTED_GRID',
  targetWorkerId: undefined,
  headless: true,
  recordVideo: false,
  captureConsoleLogs: false,
  slowMoMs: 0,
  executionTimeoutMs: undefined,
};

export function resolveEffectiveExecutionTarget(settings: ExecutionSettings): ExecutionTarget {
  if (
    settings.executionTarget === 'LOCAL_ENGINE' ||
    settings.executionTarget === 'DISTRIBUTED_GRID' ||
    settings.executionTarget === 'PERSONAL_AGENT'
  ) {
    return settings.executionTarget;
  }
  return settings.distributed === false ? 'LOCAL_ENGINE' : 'DISTRIBUTED_GRID';
}

export const STORAGE_KEY = 'openautomate_execution_settings_v1';
export const LEGACY_STORAGE_KEY = 'openautomate_execution_settings';

/**
 * Loads persisted execution preferences from localStorage, falling back safely to defaults.
 * Validates types to guarantee no corrupted state.
 */
export function loadExecutionSettings(): ExecutionSettings {
  if (typeof window === 'undefined' || !window.localStorage) {
    return { ...DEFAULT_EXECUTION_SETTINGS };
  }

  try {
    let raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      raw = window.localStorage.getItem(LEGACY_STORAGE_KEY);
    }
    if (!raw) {
      return { ...DEFAULT_EXECUTION_SETTINGS };
    }

    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') {
      return { ...DEFAULT_EXECUTION_SETTINGS };
    }

    const traceMode: TraceRecordingMode =
      parsed.traceRecordingMode === 'ALL' ||
      parsed.traceRecordingMode === 'OFF' ||
      parsed.traceRecordingMode === 'ON_FAILURE'
        ? parsed.traceRecordingMode
        : DEFAULT_EXECUTION_SETTINGS.traceRecordingMode;

    const browserEngine: BrowserEngine =
      parsed.browserEngine === 'FIREFOX' ||
      parsed.browserEngine === 'WEBKIT' ||
      parsed.browserEngine === 'CHROMIUM'
        ? parsed.browserEngine
        : DEFAULT_EXECUTION_SETTINGS.browserEngine;

    return {
      captureScreenshotsOnFailure:
        typeof parsed.captureScreenshotsOnFailure === 'boolean'
          ? parsed.captureScreenshotsOnFailure
          : DEFAULT_EXECUTION_SETTINGS.captureScreenshotsOnFailure,
      captureScreenshotsBeforeStep:
        typeof parsed.captureScreenshotsBeforeStep === 'boolean'
          ? parsed.captureScreenshotsBeforeStep
          : DEFAULT_EXECUTION_SETTINGS.captureScreenshotsBeforeStep,
      captureScreenshotsAfterStep:
        typeof parsed.captureScreenshotsAfterStep === 'boolean'
          ? parsed.captureScreenshotsAfterStep
          : DEFAULT_EXECUTION_SETTINGS.captureScreenshotsAfterStep,
      captureFullPageScreenshots:
        typeof parsed.captureScreenshotsBeforeStep === 'boolean' && typeof parsed.captureFullPageScreenshots === 'boolean'
          ? parsed.captureFullPageScreenshots
          : DEFAULT_EXECUTION_SETTINGS.captureFullPageScreenshots,
      traceRecordingMode: traceMode,
      browserEngine,
      gitRevision: typeof parsed.gitRevision === 'string' && parsed.gitRevision.trim() !== '' ? parsed.gitRevision.trim() : undefined,
      distributed: typeof parsed.distributed === 'boolean' ? parsed.distributed : DEFAULT_EXECUTION_SETTINGS.distributed,
      executionTarget:
        parsed.executionTarget === 'LOCAL_ENGINE' ||
        parsed.executionTarget === 'DISTRIBUTED_GRID' ||
        parsed.executionTarget === 'PERSONAL_AGENT'
          ? parsed.executionTarget
          : parsed.distributed === false
            ? 'LOCAL_ENGINE'
            : 'DISTRIBUTED_GRID',
      targetWorkerId:
        typeof parsed.targetWorkerId === 'string' && parsed.targetWorkerId.trim() !== ''
          ? parsed.targetWorkerId.trim()
          : undefined,
      headless: typeof parsed.headless === 'boolean' ? parsed.headless : DEFAULT_EXECUTION_SETTINGS.headless,
      recordVideo: typeof parsed.recordVideo === 'boolean' ? parsed.recordVideo : DEFAULT_EXECUTION_SETTINGS.recordVideo,
      captureConsoleLogs: typeof parsed.captureConsoleLogs === 'boolean' ? parsed.captureConsoleLogs : DEFAULT_EXECUTION_SETTINGS.captureConsoleLogs,
      slowMoMs:
        typeof parsed.slowMoMs === 'number' && Number.isFinite(parsed.slowMoMs)
          ? Math.max(0, Math.min(5000, Math.round(parsed.slowMoMs)))
          : DEFAULT_EXECUTION_SETTINGS.slowMoMs,
      executionTimeoutMs:
        typeof parsed.executionTimeoutMs === 'number' && Number.isFinite(parsed.executionTimeoutMs) && parsed.executionTimeoutMs > 0
          ? Math.max(1000, Math.min(7200000, Math.round(parsed.executionTimeoutMs)))
          : undefined,
    };
  } catch {
    return { ...DEFAULT_EXECUTION_SETTINGS };
  }
}

/**
 * Persists user execution preferences to localStorage.
 * Only stores execution flags; never stores secrets or tokens.
 */
export function saveExecutionSettings(settings: ExecutionSettings): void {
  if (typeof window === 'undefined' || !window.localStorage) {
    return;
  }

  try {
    const safePayload: ExecutionSettings = {
      captureScreenshotsOnFailure: Boolean(settings.captureScreenshotsOnFailure),
      captureScreenshotsBeforeStep: Boolean(settings.captureScreenshotsBeforeStep),
      captureScreenshotsAfterStep: Boolean(settings.captureScreenshotsAfterStep),
      captureFullPageScreenshots: Boolean(settings.captureFullPageScreenshots),
      traceRecordingMode:
        settings.traceRecordingMode === 'ALL' ||
        settings.traceRecordingMode === 'OFF' ||
        settings.traceRecordingMode === 'ON_FAILURE'
          ? settings.traceRecordingMode
          : 'ON_FAILURE',
      browserEngine:
        settings.browserEngine === 'FIREFOX' ||
        settings.browserEngine === 'WEBKIT' ||
        settings.browserEngine === 'CHROMIUM'
          ? settings.browserEngine
          : 'CHROMIUM',
      gitRevision: settings.gitRevision && settings.gitRevision.trim() !== '' ? settings.gitRevision.trim() : undefined,
      distributed: resolveEffectiveExecutionTarget(settings) !== 'LOCAL_ENGINE',
      executionTarget: resolveEffectiveExecutionTarget(settings),
      targetWorkerId:
        resolveEffectiveExecutionTarget(settings) === 'PERSONAL_AGENT' &&
        settings.targetWorkerId &&
        settings.targetWorkerId.trim() !== ''
          ? settings.targetWorkerId.trim()
          : undefined,
      headless: typeof settings.headless === 'boolean' ? settings.headless : true,
      recordVideo: Boolean(settings.recordVideo),
      captureConsoleLogs: Boolean(settings.captureConsoleLogs),
      slowMoMs:
        typeof settings.slowMoMs === 'number' && Number.isFinite(settings.slowMoMs)
          ? Math.max(0, Math.min(5000, Math.round(settings.slowMoMs)))
          : 0,
      executionTimeoutMs:
        typeof settings.executionTimeoutMs === 'number' && Number.isFinite(settings.executionTimeoutMs) && settings.executionTimeoutMs > 0
          ? Math.max(1000, Math.min(7200000, Math.round(settings.executionTimeoutMs)))
          : undefined,
    };
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(safePayload));
  } catch (err) {
    console.warn('Failed to save execution settings to localStorage', err);
  }
}

/**
 * Converts ExecutionSettings into an ExecutionRequest payload suitable for backend API calls.
 */
export function toExecutionRequestPayload(
  settings: ExecutionSettings,
  overrides?: Partial<ExecutionRequest>
): ExecutionRequest {
  const effectiveTarget = resolveEffectiveExecutionTarget(settings);
  const effectiveHeadless =
    effectiveTarget === 'PERSONAL_AGENT'
      ? settings.headless ?? false
      : true;
  return {
    screenshotOnFailure: settings.captureScreenshotsOnFailure,
    screenshotBeforeStep: settings.captureScreenshotsBeforeStep,
    screenshotAfterStep: settings.captureScreenshotsAfterStep,
    fullPageScreenshot: settings.captureFullPageScreenshots,
    traceMode: settings.traceRecordingMode,
    captureScreenshotsOnFailure: settings.captureScreenshotsOnFailure,
    captureScreenshotsBeforeStep: settings.captureScreenshotsBeforeStep,
    captureScreenshotsAfterStep: settings.captureScreenshotsAfterStep,
    captureFullPageScreenshots: settings.captureFullPageScreenshots,
    traceRecordingMode: settings.traceRecordingMode,
    browser: settings.browserEngine || 'CHROMIUM',
    browserEngine: settings.browserEngine || 'CHROMIUM',
    headless: effectiveHeadless,
    executionTarget: effectiveTarget,
    distributed: effectiveTarget !== 'LOCAL_ENGINE',
    targetWorkerId:
      effectiveTarget === 'PERSONAL_AGENT' && settings.targetWorkerId
        ? settings.targetWorkerId.trim()
        : undefined,
    gitRevision: settings.gitRevision && settings.gitRevision.trim() !== '' ? settings.gitRevision.trim() : undefined,
    recordVideo: settings.recordVideo,
    captureConsoleLogs: settings.captureConsoleLogs,
    slowMoMs:
      typeof settings.slowMoMs === 'number' && Number.isFinite(settings.slowMoMs)
        ? Math.max(0, Math.min(5000, Math.round(settings.slowMoMs)))
        : 0,
    executionTimeoutMs:
      typeof settings.executionTimeoutMs === 'number' && Number.isFinite(settings.executionTimeoutMs) && settings.executionTimeoutMs > 0
        ? Math.max(1000, Math.min(7200000, Math.round(settings.executionTimeoutMs)))
        : undefined,
    ...overrides,
  };
}

/**
 * Converts ExecutionSettings into a StartSuiteExecutionPayload suitable for suite executions.
 */
export function toSuiteExecutionPayload(
  settings: ExecutionSettings,
  overrides?: Partial<StartSuiteExecutionPayload>
): StartSuiteExecutionPayload {
  const effectiveTarget = resolveEffectiveExecutionTarget(settings);
  const effectiveHeadless =
    effectiveTarget === 'PERSONAL_AGENT'
      ? settings.headless ?? false
      : true;
  return {
    screenshotOnFailure: settings.captureScreenshotsOnFailure,
    screenshotBeforeStep: settings.captureScreenshotsBeforeStep,
    screenshotAfterStep: settings.captureScreenshotsAfterStep,
    fullPageScreenshot: settings.captureFullPageScreenshots,
    traceMode: settings.traceRecordingMode,
    captureScreenshotsOnFailure: settings.captureScreenshotsOnFailure,
    captureScreenshotsBeforeStep: settings.captureScreenshotsBeforeStep,
    captureScreenshotsAfterStep: settings.captureScreenshotsAfterStep,
    captureFullPageScreenshots: settings.captureFullPageScreenshots,
    traceRecordingMode: settings.traceRecordingMode,
    browser: settings.browserEngine || 'CHROMIUM',
    browserEngine: settings.browserEngine || 'CHROMIUM',
    headless: effectiveHeadless,
    executionTarget: effectiveTarget,
    targetWorkerId:
      effectiveTarget === 'PERSONAL_AGENT' && settings.targetWorkerId
        ? settings.targetWorkerId.trim()
        : undefined,
    gitRevision: settings.gitRevision && settings.gitRevision.trim() !== '' ? settings.gitRevision.trim() : undefined,
    recordVideo: settings.recordVideo,
    captureConsoleLogs: settings.captureConsoleLogs,
    slowMoMs:
      typeof settings.slowMoMs === 'number' && Number.isFinite(settings.slowMoMs)
        ? Math.max(0, Math.min(5000, Math.round(settings.slowMoMs)))
        : 0,
    executionTimeoutMs:
      typeof settings.executionTimeoutMs === 'number' && Number.isFinite(settings.executionTimeoutMs) && settings.executionTimeoutMs > 0
        ? Math.max(1000, Math.min(7200000, Math.round(settings.executionTimeoutMs)))
        : undefined,
    ...overrides,
  };
}

/**
 * Formats a human-readable execution target label, respecting historical NULL fallback
 * and never exposing internal worker IDs.
 */
export function formatExecutionTargetLabel(exec: {
  executionTarget?: ExecutionTarget | null;
  distributed?: boolean;
  targetAgentName?: string | null;
}): string {
  if (exec.executionTarget === 'PERSONAL_AGENT') {
    return exec.targetAgentName ? `My Local PC — ${exec.targetAgentName}` : 'My Local PC';
  }
  if (exec.executionTarget === 'DISTRIBUTED_GRID') {
    return 'Distributed Grid';
  }
  if (exec.executionTarget === 'LOCAL_ENGINE') {
    return 'Local Engine';
  }
  return exec.distributed ? 'Distributed Grid' : 'Local Engine';
}

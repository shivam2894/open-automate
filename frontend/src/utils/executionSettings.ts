import { TraceRecordingMode, ExecutionRequest, StartSuiteExecutionPayload, BrowserEngine } from '../types';

export interface ExecutionSettings {
  captureScreenshotsOnFailure: boolean;
  captureScreenshotsBeforeStep: boolean;
  captureScreenshotsAfterStep: boolean;
  captureFullPageScreenshots: boolean;
  traceRecordingMode: TraceRecordingMode;
  browserEngine?: BrowserEngine;
  gitRevision?: string;
  distributed?: boolean;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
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
  recordVideo: false,
  captureConsoleLogs: false,
};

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
      recordVideo: typeof parsed.recordVideo === 'boolean' ? parsed.recordVideo : DEFAULT_EXECUTION_SETTINGS.recordVideo,
      captureConsoleLogs: typeof parsed.captureConsoleLogs === 'boolean' ? parsed.captureConsoleLogs : DEFAULT_EXECUTION_SETTINGS.captureConsoleLogs,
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
      distributed: typeof settings.distributed === 'boolean' ? settings.distributed : true,
      recordVideo: Boolean(settings.recordVideo),
      captureConsoleLogs: Boolean(settings.captureConsoleLogs),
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
    headless: true,
    distributed: settings.distributed !== undefined ? settings.distributed : true,
    gitRevision: settings.gitRevision && settings.gitRevision.trim() !== '' ? settings.gitRevision.trim() : undefined,
    recordVideo: settings.recordVideo,
    captureConsoleLogs: settings.captureConsoleLogs,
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
    headless: true,
    gitRevision: settings.gitRevision && settings.gitRevision.trim() !== '' ? settings.gitRevision.trim() : undefined,
    recordVideo: settings.recordVideo,
    captureConsoleLogs: settings.captureConsoleLogs,
    ...overrides,
  };
}

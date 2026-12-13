/**
 * OpenAutomate Browser Extension — Storage Abstraction (Phase E2)
 *
 * Implements:
 * - Persistent configuration & approved origins in chrome.storage.local
 * - Active pairing state in chrome.storage.local
 * - Ephemeral pending pairing challenge in chrome.storage.session (max 60s TTL)
 * - In-memory recording buffer in chrome.storage.session (Decision 2)
 * - In-memory fallback for unit testing in Node/Vitest environments
 */

import { DEFAULT_SERVER_URL, EXTENSION_VERSION, STORAGE_KEYS } from './constants';
import type {
  ActivePairingContext,
  ExtensionConfig,
  PendingPairingChallenge,
  RecordedStepItem,
  SessionBufferState,
  SpySessionState,
  SpyStatus,
} from './types';

// In-memory fallback store for unit tests or environments without chrome.storage
const memoryStore = new Map<string, unknown>();

function hasChromeStorageLocal(): boolean {
  return typeof chrome !== 'undefined' && Boolean(chrome.storage?.local);
}

function hasChromeStorageSession(): boolean {
  return typeof chrome !== 'undefined' && Boolean(chrome.storage?.session);
}

/**
 * Retrieves the persisted extension configuration from chrome.storage.local.
 */
export async function getExtensionConfig(): Promise<ExtensionConfig> {
  const defaultCfg: ExtensionConfig = {
    serverUrl: DEFAULT_SERVER_URL,
    paired: false,
    version: EXTENSION_VERSION,
  };

  if (!hasChromeStorageLocal()) {
    const mem = memoryStore.get(STORAGE_KEYS.CONFIG) as ExtensionConfig | undefined;
    return mem || defaultCfg;
  }

  try {
    const result = await chrome.storage.local.get(STORAGE_KEYS.CONFIG);
    if (result && result[STORAGE_KEYS.CONFIG]) {
      return result[STORAGE_KEYS.CONFIG] as ExtensionConfig;
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to read local config from chrome.storage.local:', err);
  }

  return defaultCfg;
}

/**
 * Updates the extension configuration in chrome.storage.local.
 */
export async function saveExtensionConfig(config: Partial<ExtensionConfig>): Promise<ExtensionConfig> {
  const current = await getExtensionConfig();
  const updated: ExtensionConfig = {
    ...current,
    ...config,
    version: EXTENSION_VERSION,
  };

  if (!hasChromeStorageLocal()) {
    memoryStore.set(STORAGE_KEYS.CONFIG, updated);
    return updated;
  }

  await chrome.storage.local.set({ [STORAGE_KEYS.CONFIG]: updated });
  return updated;
}

/**
 * Retrieves approved origins list from chrome.storage.local.
 */
export async function getApprovedOrigins(): Promise<string[]> {
  if (!hasChromeStorageLocal()) {
    return (memoryStore.get(STORAGE_KEYS.APPROVED_ORIGINS) as string[]) || [];
  }

  try {
    const result = await chrome.storage.local.get(STORAGE_KEYS.APPROVED_ORIGINS);
    if (result && Array.isArray(result[STORAGE_KEYS.APPROVED_ORIGINS])) {
      return result[STORAGE_KEYS.APPROVED_ORIGINS] as string[];
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to read approved origins:', err);
  }

  return [];
}

/**
 * Adds an origin to approved origins list in chrome.storage.local.
 */
export async function addApprovedOrigin(origin: string): Promise<void> {
  const normalized = origin.trim();
  const origins = await getApprovedOrigins();
  if (!origins.includes(normalized)) {
    origins.push(normalized);
    if (!hasChromeStorageLocal()) {
      memoryStore.set(STORAGE_KEYS.APPROVED_ORIGINS, origins);
      return;
    }
    await chrome.storage.local.set({ [STORAGE_KEYS.APPROVED_ORIGINS]: origins });
  }
}

/**
 * Removes an origin from approved origins in chrome.storage.local.
 */
export async function removeApprovedOrigin(origin: string): Promise<void> {
  const normalized = origin.trim();
  let origins = await getApprovedOrigins();
  origins = origins.filter((o) => o !== normalized);
  if (!hasChromeStorageLocal()) {
    memoryStore.set(STORAGE_KEYS.APPROVED_ORIGINS, origins);
    return;
  }
  await chrome.storage.local.set({ [STORAGE_KEYS.APPROVED_ORIGINS]: origins });
}

/**
 * Checks if an origin is already approved.
 */
export async function isOriginApproved(origin: string): Promise<boolean> {
  const origins = await getApprovedOrigins();
  return origins.includes(origin.trim());
}

/**
 * Retrieves active pairing context from chrome.storage.local.
 */
export async function getActivePairing(): Promise<ActivePairingContext | null> {
  if (!hasChromeStorageLocal()) {
    return (memoryStore.get(STORAGE_KEYS.ACTIVE_PAIRING) as ActivePairingContext) || null;
  }

  try {
    const result = await chrome.storage.local.get(STORAGE_KEYS.ACTIVE_PAIRING);
    if (result && result[STORAGE_KEYS.ACTIVE_PAIRING]) {
      return result[STORAGE_KEYS.ACTIVE_PAIRING] as ActivePairingContext;
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to read active pairing:', err);
  }

  return null;
}

/**
 * Saves active pairing context to chrome.storage.local and updates extension config.
 */
export async function saveActivePairing(pairing: ActivePairingContext): Promise<void> {
  if (!hasChromeStorageLocal()) {
    memoryStore.set(STORAGE_KEYS.ACTIVE_PAIRING, pairing);
  } else {
    await chrome.storage.local.set({ [STORAGE_KEYS.ACTIVE_PAIRING]: pairing });
  }

  await saveExtensionConfig({
    serverUrl: pairing.origin,
    activeProjectId: pairing.projectId,
    paired: true,
    lastPairedAt: new Date(pairing.pairedAt).toISOString(),
  });
}

/**
 * Clears active pairing from chrome.storage.local and marks extension config unpaired.
 */
export async function clearActivePairing(): Promise<void> {
  if (!hasChromeStorageLocal()) {
    memoryStore.delete(STORAGE_KEYS.ACTIVE_PAIRING);
  } else {
    await chrome.storage.local.remove(STORAGE_KEYS.ACTIVE_PAIRING);
  }

  await saveExtensionConfig({
    paired: false,
    activeProjectId: undefined,
  });
}

/**
 * Retrieves ephemeral pending pairing challenge from chrome.storage.session.
 * Checks for expiration (TTL).
 */
export async function getPendingChallenge(): Promise<PendingPairingChallenge | null> {
  let challenge: PendingPairingChallenge | null = null;

  if (!hasChromeStorageSession()) {
    challenge = (memoryStore.get(STORAGE_KEYS.PENDING_CHALLENGE) as PendingPairingChallenge) || null;
  } else {
    try {
      const result = await chrome.storage.session.get(STORAGE_KEYS.PENDING_CHALLENGE);
      if (result && result[STORAGE_KEYS.PENDING_CHALLENGE]) {
        challenge = result[STORAGE_KEYS.PENDING_CHALLENGE] as PendingPairingChallenge;
      }
    } catch (err) {
      console.warn('[OpenAutomate Extension] Failed to read pending challenge:', err);
    }
  }

  if (challenge) {
    // Check if challenge expired
    if (Date.now() > challenge.expiresAt) {
      await clearPendingChallenge();
      return null;
    }
  }

  return challenge;
}

/**
 * Saves ephemeral pending pairing challenge into chrome.storage.session.
 */
export async function savePendingChallenge(challenge: PendingPairingChallenge): Promise<void> {
  if (!hasChromeStorageSession()) {
    memoryStore.set(STORAGE_KEYS.PENDING_CHALLENGE, challenge);
    return;
  }

  await chrome.storage.session.set({ [STORAGE_KEYS.PENDING_CHALLENGE]: challenge });
}

/**
 * Clears pending challenge from chrome.storage.session upon approval, rejection, or timeout.
 */
export async function clearPendingChallenge(): Promise<void> {
  if (!hasChromeStorageSession()) {
    memoryStore.delete(STORAGE_KEYS.PENDING_CHALLENGE);
    return;
  }

  await chrome.storage.session.remove(STORAGE_KEYS.PENDING_CHALLENGE);
}

/**
 * Decision 2: In-memory recording buffer in chrome.storage.session.
 */
export async function getSessionBuffer(): Promise<SessionBufferState | null> {
  if (!hasChromeStorageSession()) {
    return (memoryStore.get(STORAGE_KEYS.SESSION_BUFFER) as SessionBufferState) || null;
  }

  try {
    const result = await chrome.storage.session.get(STORAGE_KEYS.SESSION_BUFFER);
    if (result && result[STORAGE_KEYS.SESSION_BUFFER]) {
      return result[STORAGE_KEYS.SESSION_BUFFER] as SessionBufferState;
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to read session buffer from chrome.storage.session:', err);
  }

  return null;
}

/**
 * Decision 2: Updates or initializes the recording buffer in chrome.storage.session.
 */
export async function saveSessionBuffer(state: SessionBufferState): Promise<void> {
  state.lastUpdatedAt = new Date().toISOString();

  if (!hasChromeStorageSession()) {
    memoryStore.set(STORAGE_KEYS.SESSION_BUFFER, state);
    return;
  }

  await chrome.storage.session.set({ [STORAGE_KEYS.SESSION_BUFFER]: state });
}

/**
 * Decision 2: Clears the recording buffer from chrome.storage.session.
 */
export async function clearSessionBuffer(): Promise<void> {
  if (!hasChromeStorageSession()) {
    memoryStore.delete(STORAGE_KEYS.SESSION_BUFFER);
    return;
  }

  await chrome.storage.session.remove(STORAGE_KEYS.SESSION_BUFFER);
}

/**
 * Phase E3: Initializes a new recording session buffer.
 */
export async function initSessionBuffer(
  sessionId: string,
  tabId: number,
  targetUrl: string,
  projectId?: string,
  origin?: string
): Promise<SessionBufferState> {
  const now = new Date().toISOString();
  const initialState: SessionBufferState = {
    sessionId,
    tabId,
    mainTabId: tabId,
    trackedTabIds: [tabId],
    tabUrls: { [tabId]: targetUrl },
    targetUrl,
    status: 'RECORDING',
    steps: [],
    sequenceCounter: 0,
    pairedProjectId: projectId,
    pairedOrigin: origin,
    startedAt: now,
    lastUpdatedAt: now,
  };

  await saveSessionBuffer(initialState);
  return initialState;
}

let bufferLock: Promise<any> = Promise.resolve();

export function withBufferLock<T>(fn: () => Promise<T>): Promise<T> {
  const next = bufferLock.then(fn, fn);
  bufferLock = next.then(() => {}, () => {});
  return next;
}

/**
 * Executes an atomic mutation on the session buffer under a serialize lock,
 * ensuring no stale in-memory state can clobber subsequent updates.
 */
export async function mutateSessionBuffer<T>(
  mutator: (buffer: SessionBufferState) => T | Promise<T>
): Promise<{ success: boolean; result?: T; buffer?: SessionBufferState; error?: string }> {
  return withBufferLock(async () => {
    const buffer = await getSessionBuffer();
    if (!buffer) {
      return { success: false, error: 'No active recording session buffer found.' };
    }
    const result = await mutator(buffer);
    await saveSessionBuffer(buffer);
    return { success: true, result, buffer };
  });
}

/**
 * Phase E3: Atomically appends a validated step to the active session buffer
 * with in-place text coalescing for active input fields.
 */
export async function appendStepToSessionBuffer(
  step: Omit<RecordedStepItem, 'sequence'>
): Promise<{ success: boolean; sequence?: number; stepCount?: number; isUpdate?: boolean; step?: RecordedStepItem; error?: string }> {
  return withBufferLock(async () => {
    const buffer = await getSessionBuffer();
    if (!buffer) {
      return { success: false, error: 'No active recording session buffer found.' };
    }

    if (buffer.status !== 'RECORDING') {
      return { success: false, error: `Cannot record actions while status is '${buffer.status}'.` };
    }

    // Coalesce text input on the same field
    const isTextInput = step.action === 'SET_TEXT';
    const fieldSig = step.elementSignature;
    if (
      isTextInput &&
      fieldSig &&
      buffer.pendingTextFieldSignature === fieldSig &&
      buffer.pendingTextStepSequence !== undefined
    ) {
      const existingStep = buffer.steps.find((s) => s.sequence === buffer.pendingTextStepSequence);
      if (existingStep && existingStep.action === 'SET_TEXT') {
        existingStep.textValue = step.textValue;
        existingStep.timestamp = step.timestamp;
        existingStep.isSensitive = step.isSensitive;
        if (step.locators && step.locators.length > 0) {
          existingStep.locators = step.locators;
        }
        await saveSessionBuffer(buffer);
        return {
          success: true,
          sequence: existingStep.sequence,
          stepCount: buffer.steps.length,
          isUpdate: true,
          step: existingStep,
        };
      }
    }

    // Non-text interaction or different field: finalize pending text tracking
    if (!isTextInput || !fieldSig) {
      buffer.pendingTextFieldSignature = undefined;
      buffer.pendingTextStepSequence = undefined;
    }

    if (buffer.steps.length >= 500) {
      return { success: false, error: 'Maximum recording action limit (500 steps) reached.' };
    }

    buffer.sequenceCounter = (buffer.sequenceCounter || 0) + 1;
    const newStep: RecordedStepItem = {
      ...step,
      sequence: buffer.sequenceCounter,
    };

    if (isTextInput && fieldSig) {
      buffer.pendingTextFieldSignature = fieldSig;
      buffer.pendingTextStepSequence = newStep.sequence;
    }

    buffer.steps.push(newStep);
    await saveSessionBuffer(buffer);

    return {
      success: true,
      sequence: newStep.sequence,
      stepCount: buffer.steps.length,
      isUpdate: false,
      step: newStep,
    };
  });
}

/**
 * Phase E3: Updates the lifecycle status of the recording session buffer.
 */
export async function updateSessionBufferStatus(
  status: SessionBufferState['status'],
  reason?: string
): Promise<SessionBufferState | null> {
  return withBufferLock(async () => {
    const buffer = await getSessionBuffer();
    if (!buffer) {
      return null;
    }

    buffer.status = status;
    if (reason) {
      buffer.interruptedReason = reason;
    }
    await saveSessionBuffer(buffer);
    return buffer;
  });
}

/**
 * Phase E4: Retrieves the active Object Spy session from chrome.storage.session.
 */
export async function getSpySession(): Promise<SpySessionState | null> {
  if (!hasChromeStorageSession()) {
    return (memoryStore.get(STORAGE_KEYS.SPY_SESSION) as SpySessionState) || null;
  }

  try {
    const result = await chrome.storage.session.get(STORAGE_KEYS.SPY_SESSION);
    if (result && result[STORAGE_KEYS.SPY_SESSION]) {
      return result[STORAGE_KEYS.SPY_SESSION] as SpySessionState;
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to read spy session:', err);
  }
  return null;
}

/**
 * Phase E4: Stores the active Object Spy session in chrome.storage.session.
 */
export async function saveSpySession(session: SpySessionState): Promise<void> {
  session.lastUpdatedAt = new Date().toISOString();

  if (!hasChromeStorageSession()) {
    memoryStore.set(STORAGE_KEYS.SPY_SESSION, session);
    return;
  }

  await chrome.storage.session.set({ [STORAGE_KEYS.SPY_SESSION]: session });
}

/**
 * Phase E4: Clears the Object Spy session from chrome.storage.session.
 */
export async function clearSpySession(): Promise<void> {
  if (!hasChromeStorageSession()) {
    memoryStore.delete(STORAGE_KEYS.SPY_SESSION);
    return;
  }

  await chrome.storage.session.remove(STORAGE_KEYS.SPY_SESSION);
}

/**
 * Phase E4: Initializes a new Object Spy session.
 */
export async function initSpySession(
  sessionId: string,
  tabId: number,
  targetUrl: string,
  projectId?: string,
  origin?: string
): Promise<SpySessionState> {
  const now = new Date().toISOString();
  const initialState: SpySessionState = {
    sessionId,
    tabId,
    targetUrl,
    status: 'INSPECTING',
    pairedProjectId: projectId,
    pairedOrigin: origin,
    startedAt: now,
    lastUpdatedAt: now,
  };

  await saveSpySession(initialState);
  return initialState;
}

/**
 * Phase E4: Updates the status of the active Object Spy session.
 */
export async function updateSpySessionStatus(
  status: SpyStatus,
  reason?: string
): Promise<SpySessionState | null> {
  const session = await getSpySession();
  if (!session) {
    return null;
  }

  session.status = status;
  if (reason) {
    session.interruptedReason = reason;
  }
  await saveSpySession(session);
  return session;
}

/**
 * For testing purposes: resets in-memory mock store.
 */
export function _resetMemoryStore(): void {
  memoryStore.clear();
}

/**
 * OpenAutomate Browser Extension — Background Service Worker (Phase E2)
 *
 * Implements:
 * - Manifest V3 service worker lifecycle handling (onInstalled, onStartup)
 * - E2 Secure Pairing state machine with cryptographic challenge nonces
 * - User approval workflow coordination with the extension popup
 * - Storage synchronization with chrome.storage.local and chrome.storage.session
 */

import {
  EXTENSION_VERSION,
  PAIRING_CHALLENGE_TTL_MS,
  PROTOCOL_VERSION,
  SENSITIVE_FIELD_REGEX,
} from '../common/constants';
import {
  addApprovedOrigin,
  appendStepToSessionBuffer,
  clearActivePairing,
  clearPendingChallenge,
  clearSessionBuffer,
  clearSpySession,
  getActivePairing,
  getExtensionConfig,
  getPendingChallenge,
  getSessionBuffer,
  getSpySession,
  initSessionBuffer,
  initSpySession,
  isOriginApproved,
  saveActivePairing,
  saveExtensionConfig,
  savePendingChallenge,
  saveSessionBuffer,
  saveSpySession,
  updateSessionBufferStatus,
  updateSpySessionStatus,
  withBufferLock,
} from '../common/storage';
import type {
  ActivePairingContext,
  ErrorPayload,
  ExtensionMessage,
  InspectedElementMetadata,
  LocatorCandidate,
  LocatorValidationRequest,
  LocatorValidationResult,
  PendingPairingChallenge,
  ProtocolMessageEnvelope,
  RecordedStepItem,
  SessionBufferState,
  SpySessionState,
  SpyStatus,
} from '../common/types';
import {
  isEligibleUrlForRecording,
  isTrustedOrigin,
  validateInspectedElementMetadata,
  validateLocatorValidationRequest,
  validateProtocolEnvelope,
  validateRecordedStepItem,
} from '../common/validation';

console.info(`[OpenAutomate Extension] Service Worker initializing (v${EXTENSION_VERSION})...`);

export const INTERACTION_NAVIGATION_WINDOW_MS = 10_000;
export const REDIRECT_CHAIN_WINDOW_MS = 1_000;

export function isInternalExtensionSender(sender?: chrome.runtime.MessageSender): boolean {
  if (!sender) return false;
  if (typeof chrome !== 'undefined' && chrome.runtime?.id) {
    if (sender.id && sender.id !== chrome.runtime.id) return false;
  }
  // Messages from content scripts have sender.tab defined or http/https URLs
  if (sender.tab) return false;
  if (sender.url && !sender.url.startsWith('chrome-extension://')) return false;
  if (sender.origin && !sender.origin.startsWith('chrome-extension://')) return false;
  return true;
}

export function generateNonce(): string {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID();
  }
  return 'nonce_' + Date.now() + '_' + Math.random().toString(36).slice(2, 11);
}

export async function checkAndRecoverSession(): Promise<void> {
  try {
    const buffer = await getSessionBuffer();
    if (buffer && (buffer.status === 'RECORDING' || buffer.status === 'PAUSED')) {
      if (typeof chrome !== 'undefined' && chrome.tabs?.get && buffer.tabId) {
        try {
          const tab = await chrome.tabs.get(buffer.tabId);
          if (!tab || !isEligibleUrlForRecording(tab.url)) {
            console.warn('[OpenAutomate Extension] Target tab no longer eligible; marking session INTERRUPTED.');
            await updateSessionBufferStatus('INTERRUPTED', 'Target tab is no longer available or ineligible.');
          }
        } catch {
          console.warn('[OpenAutomate Extension] Target tab closed during worker inactivity; marking session INTERRUPTED.');
          await updateSessionBufferStatus('INTERRUPTED', 'Target tab closed while service worker was inactive.');
        }
      }
    }

    const spySession = await getSpySession();
    if (spySession && (spySession.status === 'INSPECTING' || spySession.status === 'PAUSED')) {
      if (typeof chrome !== 'undefined' && chrome.tabs?.get && spySession.tabId) {
        try {
          const tab = await chrome.tabs.get(spySession.tabId);
          if (!tab || !isEligibleUrlForRecording(tab.url)) {
            console.warn('[OpenAutomate Extension] Target tab no longer eligible; marking spy session INTERRUPTED.');
            await updateSpySessionStatus('INTERRUPTED', 'Target tab is no longer available or ineligible.');
            await broadcastToPairedWebApps({
              type: 'SPY_STATE_UPDATE',
              payload: { status: 'INTERRUPTED', message: 'Target tab is no longer available or ineligible.' },
            });
          }
        } catch {
          console.warn('[OpenAutomate Extension] Target tab closed during worker inactivity; marking spy session INTERRUPTED.');
          await updateSpySessionStatus('INTERRUPTED', 'Target tab closed while service worker was inactive.');
          await broadcastToPairedWebApps({
            type: 'SPY_STATE_UPDATE',
            payload: { status: 'INTERRUPTED', message: 'Target tab closed while service worker was inactive.' },
          });
        }
      }
    }
    const pending = await getPendingChallenge();
    if (!pending) {
      await clearPairingIndicator();
    }
  } catch (err) {
    console.error('[OpenAutomate Extension] Error checking session recovery on startup:', err);
  }
}

/**
 * Broadcast an event to all open tabs that belong to a trusted OpenAutomate WebApp origin.
 */
export async function broadcastToPairedWebApps(message: { type: string; payload: unknown }): Promise<void> {
  if (typeof chrome === 'undefined' || !chrome.tabs?.query) {
    return;
  }
  try {
    const tabs = await chrome.tabs.query({});
    for (const t of tabs) {
      if (t.id && t.url) {
        try {
          const origin = new URL(t.url).origin;
          if (isTrustedOrigin(origin)) {
            chrome.tabs.sendMessage(t.id, message).catch(() => {});
          }
        } catch {}
      }
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to broadcast message to paired WebApps:', err);
  }
}

/**
 * Wait for a target tab to finish loading its DOM and commit navigation (status === 'complete').
 */
export async function waitForTabComplete(tabId: number, timeoutMs = 15000): Promise<chrome.tabs.Tab | undefined> {
  if (typeof chrome === 'undefined' || typeof chrome.tabs?.get !== 'function') {
    return undefined;
  }

  try {
    const existing = await chrome.tabs.get(tabId);
    if (existing?.status === 'complete') {
      return existing;
    }
  } catch (err) {
    return undefined;
  }

  return new Promise((resolve) => {
    let timer: any = null;

    const listener = (updatedTabId: number, changeInfo: chrome.tabs.TabChangeInfo, tab: chrome.tabs.Tab) => {
      if (updatedTabId === tabId && changeInfo.status === 'complete') {
        cleanup();
        resolve(tab);
      }
    };

    const cleanup = () => {
      if (timer) clearTimeout(timer);
      if (chrome.tabs?.onUpdated?.removeListener) {
        chrome.tabs.onUpdated.removeListener(listener);
      }
    };

    timer = setTimeout(async () => {
      cleanup();
      try {
        const tab = await chrome.tabs.get(tabId);
        resolve(tab);
      } catch {
        resolve(undefined);
      }
    }, timeoutMs);

    if (chrome.tabs?.onUpdated?.addListener) {
      chrome.tabs.onUpdated.addListener(listener);
    }
  });
}

/**
 * Best-effort attempt to open the extension toolbar popup programmatically.
 * Gracefully catches and ignores any unsupported or permission/user-gesture rejection errors.
 */
export async function tryOpenExtensionPopup(windowId?: number): Promise<boolean> {
  if (typeof chrome === 'undefined' || typeof chrome.action?.openPopup !== 'function') {
    return false;
  }
  try {
    if (windowId) {
      try {
        await chrome.action.openPopup({ windowId });
        return true;
      } catch (err) {
        console.debug('[OpenAutomate Extension] openPopup with windowId failed, falling back:', err);
      }
    }
    if (typeof chrome.windows?.getLastFocused === 'function') {
      try {
        const win = await chrome.windows.getLastFocused();
        if (win?.id) {
          await chrome.action.openPopup({ windowId: win.id });
          return true;
        }
      } catch (err) {
        console.debug('[OpenAutomate Extension] openPopup with lastFocused failed:', err);
      }
    }
    if (typeof chrome.windows?.getCurrent === 'function') {
      try {
        const win = await chrome.windows.getCurrent();
        if (win?.id) {
          await chrome.action.openPopup({ windowId: win.id });
          return true;
        }
      } catch {
        // Fallback to calling openPopup without windowId
      }
    }
    await chrome.action.openPopup();
    return true;
  } catch (err) {
    console.debug('[OpenAutomate Extension] Programmatic openPopup not permitted in current context:', err);
    return false;
  }
}

/**
 * Set a visible badge ('PAIR') and tooltip on the extension icon to indicate a pending pairing request.
 */
export async function setPendingPairingIndicator(origin: string): Promise<void> {
  if (typeof chrome === 'undefined' || !chrome.action) {
    return;
  }
  try {
    if (typeof chrome.action.setBadgeText === 'function') {
      await chrome.action.setBadgeText({ text: 'PAIR' });
    }
    if (typeof chrome.action.setBadgeBackgroundColor === 'function') {
      await chrome.action.setBadgeBackgroundColor({ color: '#0d9488' });
    }
    if (typeof chrome.action.setTitle === 'function') {
      await chrome.action.setTitle({ title: `OpenAutomate — Pairing request waiting from ${origin}` });
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to set badge/tooltip indicator:', err);
  }
}

/**
 * Clear the extension action badge and reset tooltip to default state.
 */
export async function clearPairingIndicator(): Promise<void> {
  if (typeof chrome === 'undefined' || !chrome.action) {
    return;
  }
  try {
    if (typeof chrome.action.setBadgeText === 'function') {
      await chrome.action.setBadgeText({ text: '' });
    }
    if (typeof chrome.action.setTitle === 'function') {
      await chrome.action.setTitle({ title: 'OpenAutomate Recorder & Spy' });
    }
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to clear badge/tooltip indicator:', err);
  }
}

// 1. Extension Lifecycle: Installation & Updates
if (typeof chrome !== 'undefined' && chrome.runtime?.onInstalled?.addListener) {
  chrome.runtime.onInstalled.addListener(async (details) => {
    console.info(`[OpenAutomate Extension] onInstalled: reason=${details.reason}`);

    try {
      const existingConfig = await getExtensionConfig();
      if (!existingConfig.serverUrl) {
        await saveExtensionConfig({
          paired: false,
          version: EXTENSION_VERSION,
        });
        console.info('[OpenAutomate Extension] Default configuration initialized.');
      }
      await checkAndRecoverSession();

      // Automatically inject webapp-bridge into already open OpenAutomate tabs
      if (typeof chrome.tabs?.query === 'function' && typeof chrome.scripting?.executeScript === 'function') {
        try {
          const openautomateTabs = await chrome.tabs.query({
            url: [
              'http://localhost/*',
              'http://127.0.0.1/*',
              'http://egov-oam.pune.cdac.in/*',
              'https://egov-oam.pune.cdac.in/*',
            ],
          });
          for (const tab of openautomateTabs) {
            if (tab.id) {
              try {
                await chrome.scripting.executeScript({
                  target: { tabId: tab.id },
                  files: ['content/webapp-bridge.js'],
                });
                console.info(`[OpenAutomate Extension] Injected webapp-bridge into existing tab ${tab.id}`);
              } catch (e) {
                // Ignore if cannot inject (e.g. restricted tab)
              }
            }
          }
        } catch (queryErr) {
          console.warn('[OpenAutomate Extension] Failed to inject content script on install:', queryErr);
        }
      }
    } catch (err) {
      console.error('[OpenAutomate Extension] Error initializing config on install:', err);
    }
  });
}

// 2. Extension Lifecycle: Startup
if (typeof chrome !== 'undefined' && chrome.runtime?.onStartup?.addListener) {
  chrome.runtime.onStartup.addListener(async () => {
    console.info('[OpenAutomate Extension] onStartup: Service Worker activated.');
    await checkAndRecoverSession();
  });
}

// 2b. Phase E3: Target Tab Lifecycle Observers (Navigation, Multi-Tab/Window & Dialog Hook)
function isTrackedRecorderTab(buffer: { tabId?: number; trackedTabIds?: number[] } | null, tabId?: number): boolean {
  if (!buffer || tabId === undefined) return false;
  if (buffer.tabId === tabId) return true;
  return Array.isArray(buffer.trackedTabIds) && buffer.trackedTabIds.includes(tabId);
}

function installMainWorldDialogHook(): void {
  const w = window as unknown as {
    __openAutomateDialogHookInstalled?: boolean;
    alert: (message?: unknown) => void;
    confirm: (message?: unknown) => boolean;
    prompt: (message?: unknown, defaultText?: unknown) => string | null;
  };
  if (w.__openAutomateDialogHookInstalled) return;
  w.__openAutomateDialogHookInstalled = true;

  const origAlert = w.alert.bind(w);
  const origConfirm = w.confirm.bind(w);
  const origPrompt = w.prompt.bind(w);

  w.alert = function (message?: unknown): void {
    const msgStr = message !== undefined && message !== null ? String(message) : '';
    try {
      return origAlert(message);
    } finally {
      window.postMessage(
        {
          source: 'OPENAUTOMATE_DIALOG_HOOK',
          dialogType: 'ALERT',
          operation: 'ACCEPT',
          expectedMessage: msgStr,
        },
        '*'
      );
    }
  };

  w.confirm = function (message?: unknown): boolean {
    const msgStr = message !== undefined && message !== null ? String(message) : '';
    const accepted = origConfirm(message);
    window.postMessage(
      {
        source: 'OPENAUTOMATE_DIALOG_HOOK',
        dialogType: 'CONFIRM',
        operation: accepted ? 'ACCEPT' : 'DISMISS',
        expectedMessage: msgStr,
      },
      '*'
    );
    return accepted;
  };

  w.prompt = function (message?: unknown, defaultText?: unknown): string | null {
    const msgStr = message !== undefined && message !== null ? String(message) : '';
    const entered = origPrompt(message, defaultText);
    window.postMessage(
      {
        source: 'OPENAUTOMATE_DIALOG_HOOK',
        dialogType: 'PROMPT',
        operation: entered !== null ? 'ACCEPT' : 'DISMISS',
        expectedMessage: msgStr,
        ...(entered !== null ? { promptText: entered } : {}),
      },
      '*'
    );
    return entered;
  };
}

async function injectRecorderScripts(tabId: number): Promise<void> {
  if (typeof chrome === 'undefined' || !chrome.scripting?.executeScript) return;
  try {
    await chrome.scripting.executeScript({
      target: { tabId },
      files: ['content/recorder-agent.js'],
    });
  } catch (err) {
    console.warn('[OpenAutomate Extension] Failed to inject recorder agent into tab:', err);
  }
  try {
    await chrome.scripting.executeScript({
      target: { tabId, allFrames: true },
      world: 'MAIN' as chrome.scripting.ExecutionWorld,
      func: installMainWorldDialogHook,
    });
  } catch {
    // Some frames or mocked environments may not support MAIN-world injection
  }
}

export async function recordTabOrWindowSwitch(newTabId: number, tabInfo?: chrome.tabs.Tab): Promise<void> {
  let broadcastPayload: Record<string, unknown> | null = null;
  await withBufferLock(async () => {
    const buffer = await getSessionBuffer();
    if (!buffer || buffer.status !== 'RECORDING') return;
    if (!isTrackedRecorderTab(buffer, newTabId) || buffer.tabId === newTabId) return;

    const mainTabId = buffer.mainTabId ?? buffer.tabId;
    if (!buffer.mainTabId && mainTabId !== undefined) {
      buffer.mainTabId = mainTabId;
    }
    if (!Array.isArray(buffer.trackedTabIds)) {
      buffer.trackedTabIds = mainTabId !== undefined ? [mainTabId] : [];
    }
    if (!buffer.trackedTabIds.includes(newTabId)) {
      buffer.trackedTabIds.push(newTabId);
    }

    buffer.tabId = newTabId;
    const isMain = newTabId === buffer.mainTabId;
    const tabIndex = buffer.trackedTabIds.indexOf(newTabId);

    let resolvedTab = tabInfo;
    if (!resolvedTab && typeof chrome !== 'undefined' && chrome.tabs?.get) {
      try {
        resolvedTab = await chrome.tabs.get(newTabId);
      } catch {
        // Ignore tab lookup failure
      }
    }

    if (resolvedTab?.url) {
      buffer.targetUrl = resolvedTab.url;
      buffer.tabUrls = { ...(buffer.tabUrls || {}), [newTabId]: resolvedTab.url };
    }

    buffer.sequenceCounter = (buffer.sequenceCounter || 0) + 1;
    const switchStep: RecordedStepItem = isMain
      ? {
          action: 'SWITCH_TO_MAIN_TAB',
          sequence: buffer.sequenceCounter,
          timestamp: Date.now(),
          tabId: newTabId,
          targetDescription: 'Switch to main tab',
        }
      : {
          action: 'SWITCH_TAB',
          sequence: buffer.sequenceCounter,
          timestamp: Date.now(),
          tabId: newTabId,
          targetDescription: resolvedTab?.title ? `Switch to tab '${resolvedTab.title}'` : `Switch to tab #${tabIndex}`,
          parameters: {
            tabIndex: tabIndex >= 0 ? tabIndex : 1,
            ...(resolvedTab?.title ? { title: resolvedTab.title } : {}),
          },
        };

    buffer.steps.push(switchStep);
    await saveSessionBuffer(buffer);

    broadcastPayload = {
      status: buffer.status,
      stepCount: buffer.steps.length,
      sessionId: buffer.sessionId,
      step: switchStep,
      steps: buffer.steps,
      targetUrl: buffer.targetUrl,
    };
  });

  if (broadcastPayload) {
    await broadcastToPairedWebApps({
      type: 'RECORDER_STATE_UPDATE',
      payload: broadcastPayload,
    });
  }
}

export async function handleTabUpdated(
  tabId: number,
  changeInfo: chrome.tabs.TabChangeInfo,
  tab: chrome.tabs.Tab
): Promise<void> {
  try {
    const initialBuffer = await getSessionBuffer();
    if (initialBuffer && isTrackedRecorderTab(initialBuffer, tabId) && initialBuffer.status === 'RECORDING') {
      if ((changeInfo.status === 'complete' || changeInfo.url) && tab.url) {
        if (!isEligibleUrlForRecording(tab.url)) {
          await updateSessionBufferStatus('INTERRUPTED', 'Navigated to an ineligible browser page.');
          return;
        }

        const prevTabUrl = initialBuffer.tabUrls?.[tabId] ?? (initialBuffer.tabId === tabId ? initialBuffer.targetUrl : undefined);

        // Handle URL navigation atomically under bufferLock
        if (tab.url !== prevTabUrl) {
          const now = Date.now();
          const newUrl = tab.url;

          await withBufferLock(async () => {
            const freshBuffer = await getSessionBuffer();
            if (!freshBuffer || freshBuffer.status !== 'RECORDING') {
              return;
            }
            const freshPrevUrl = freshBuffer.tabUrls?.[tabId] ?? (freshBuffer.tabId === tabId ? freshBuffer.targetUrl : undefined);
            if (freshPrevUrl === newUrl) {
              return;
            }
            freshBuffer.tabUrls = { ...(freshBuffer.tabUrls || {}), [tabId]: newUrl };

            const lastInteractionTime = freshBuffer.lastInteractionTimestamp || 0;
            const lastRedirectTime = freshBuffer.lastRedirectTimestamp || 0;
            const isExplicit = Boolean(freshBuffer.explicitNavigationInProgress || freshBuffer.steps.length === 0);

            // Check if last step was an interaction that caused navigation
            const lastStep = freshBuffer.steps.length > 0 ? freshBuffer.steps[freshBuffer.steps.length - 1] : null;
            const lastInteractionAlreadyNavigated = Boolean(lastStep && lastStep.navigatedTo);
            const isRedirectChain = !isExplicit && lastStep && lastRedirectTime > 0 && (now - lastRedirectTime) < REDIRECT_CHAIN_WINDOW_MS;
            const isCausedByInteraction = !isExplicit && lastInteractionTime > 0 && !lastInteractionAlreadyNavigated && (now - lastInteractionTime) < INTERACTION_NAVIGATION_WINDOW_MS;

            freshBuffer.targetUrl = newUrl;

            if (isCausedByInteraction || isRedirectChain) {
              if (lastStep) {
                lastStep.navigatedTo = newUrl;
              }
              freshBuffer.lastRedirectTimestamp = now;
              await saveSessionBuffer(freshBuffer);
              console.info(
                `[OpenAutomate Extension] Correlated navigation to '${newUrl}' with originating action step (action=${lastStep?.action}, seq=${lastStep?.sequence}).`
              );

              // Broadcast targetUrl update without creating a redundant OPEN_URL step
              await broadcastToPairedWebApps({
                type: 'RECORDER_STATE_UPDATE',
                payload: {
                  status: 'RECORDING',
                  stepCount: freshBuffer.steps.length,
                  sessionId: freshBuffer.sessionId,
                  steps: freshBuffer.steps,
                  targetUrl: newUrl,
                },
              });
            } else if (!isExplicit) {
              // Pre-racing navigation: URL changed before the in-flight click event reached the worker
              freshBuffer.pendingNavigationUrl = newUrl;
              freshBuffer.pendingNavigationTimestamp = now;
              await saveSessionBuffer(freshBuffer);
              console.info(
                `[OpenAutomate Extension] Buffered pending navigation to '${newUrl}' awaiting in-flight interaction event.`
              );

              // Safety timeout: if no interaction consumes this pending navigation within 1500ms, commit as standalone OPEN_URL
              setTimeout(async () => {
                await withBufferLock(async () => {
                  const checkBuffer = await getSessionBuffer();
                  if (
                    checkBuffer &&
                    checkBuffer.status === 'RECORDING' &&
                    checkBuffer.pendingNavigationUrl === newUrl
                  ) {
                    checkBuffer.pendingNavigationUrl = undefined;
                    checkBuffer.pendingNavigationTimestamp = undefined;
                    const navStep: RecordedStepItem = {
                      sequence: (checkBuffer.sequenceCounter || 0) + 1,
                      action: 'OPEN_URL',
                      targetUrl: newUrl,
                      timestamp: now,
                      targetDescription: `Navigate to ${newUrl}`,
                    };
                    checkBuffer.sequenceCounter = navStep.sequence;
                    checkBuffer.steps.push(navStep);
                    await saveSessionBuffer(checkBuffer);

                    await broadcastToPairedWebApps({
                      type: 'RECORDER_STATE_UPDATE',
                      payload: {
                        status: 'RECORDING',
                        stepCount: checkBuffer.steps.length,
                        sessionId: checkBuffer.sessionId,
                        step: navStep,
                        steps: checkBuffer.steps,
                        targetUrl: newUrl,
                      },
                    });
                  }
                });
              }, 1500);
            } else {
              // Explicit user navigation or initial session URL
              freshBuffer.explicitNavigationInProgress = false;
              freshBuffer.lastInteractionTimestamp = undefined;
              freshBuffer.pendingNavigationUrl = undefined;
              freshBuffer.pendingNavigationTimestamp = undefined;

              const isDuplicateNav = lastStep && lastStep.action === 'OPEN_URL' && lastStep.targetUrl === newUrl;
              if (!isDuplicateNav) {
                const navStep: RecordedStepItem = {
                  sequence: (freshBuffer.sequenceCounter || 0) + 1,
                  action: 'OPEN_URL',
                  targetUrl: newUrl,
                  timestamp: now,
                  targetDescription: `Navigate to ${newUrl}`,
                };
                freshBuffer.sequenceCounter = navStep.sequence;
                freshBuffer.steps.push(navStep);
                await saveSessionBuffer(freshBuffer);

                await broadcastToPairedWebApps({
                  type: 'RECORDER_STATE_UPDATE',
                  payload: {
                    status: 'RECORDING',
                    stepCount: freshBuffer.steps.length,
                    sessionId: freshBuffer.sessionId,
                    step: navStep,
                    steps: freshBuffer.steps,
                    targetUrl: newUrl,
                  },
                });
              }
            }
          });
        }

        // Re-inject recorder agent, MAIN-world dialog hook, and HUD on document replacement
        if (changeInfo.status === 'complete') {
          await injectRecorderScripts(tabId);
        }
      }
    }

      // Phase E4: Re-inject Object Spy agent on navigation (SW-03)
      const spySession = await getSpySession();
      if (
        spySession &&
        spySession.tabId === tabId &&
        (spySession.status === 'INSPECTING' ||
          spySession.status === 'ELEMENT_SELECTED' ||
          spySession.status === 'PAUSED')
      ) {
        if (changeInfo.status === 'complete' && tab.url) {
          if (!isEligibleUrlForRecording(tab.url)) {
            await updateSpySessionStatus('INTERRUPTED', 'Navigated to an ineligible browser page.');
            await broadcastToPairedWebApps({
              type: 'SPY_STATE_UPDATE',
              payload: { status: 'INTERRUPTED', message: 'Navigated to an ineligible browser page.' },
            });
            return;
          }
          spySession.targetUrl = tab.url;

          // If navigation happened during ELEMENT_SELECTED, reset to INSPECTING on the new document
          if (spySession.status === 'ELEMENT_SELECTED') {
            spySession.status = 'INSPECTING';
            spySession.selectedElement = null;
            spySession.candidates = [];
            spySession.suggestedName = undefined;
          }

          await saveSpySession(spySession);

          // Re-inject spy agent only if actively inspecting
          if (spySession.status === 'INSPECTING' && typeof chrome !== 'undefined' && chrome.scripting?.executeScript) {
            try {
              await chrome.scripting.executeScript({
                target: { tabId },
                files: ['content/spy-agent.js'],
              });
            } catch (err) {
              console.warn('[OpenAutomate Extension] Failed to re-inject spy agent on navigation:', err);
            }
          }
        }
      }
  } catch (err) {
    console.error('[OpenAutomate Extension] Error handling tab onUpdated:', err);
  }
}

if (typeof chrome !== 'undefined' && chrome.tabs?.onUpdated?.addListener) {
  chrome.tabs.onUpdated.addListener(handleTabUpdated);
}

if (typeof chrome !== 'undefined' && chrome.tabs?.onCreated?.addListener) {
  chrome.tabs.onCreated.addListener(async (tab) => {
    try {
      if (!tab.id || tab.openerTabId === undefined) return;
      const buffer = await getSessionBuffer();
      if (!buffer || buffer.status !== 'RECORDING' || !isTrackedRecorderTab(buffer, tab.openerTabId)) {
        return;
      }
      if (tab.url && !isEligibleUrlForRecording(tab.url)) {
        return;
      }
      await withBufferLock(async () => {
        const fresh = await getSessionBuffer();
        if (!fresh || fresh.status !== 'RECORDING' || !tab.id) return;
        const mainTabId = fresh.mainTabId ?? fresh.tabId;
        if (!fresh.mainTabId && mainTabId !== undefined) fresh.mainTabId = mainTabId;
        if (!Array.isArray(fresh.trackedTabIds)) {
          fresh.trackedTabIds = mainTabId !== undefined ? [mainTabId] : [];
        }
        if (!fresh.trackedTabIds.includes(tab.id)) {
          fresh.trackedTabIds.push(tab.id);
        }
        if (tab.url) {
          fresh.tabUrls = { ...(fresh.tabUrls || {}), [tab.id]: tab.url };
        }
        await saveSessionBuffer(fresh);
      });
      if (tab.active) {
        await recordTabOrWindowSwitch(tab.id, tab);
      }
    } catch (err) {
      console.error('[OpenAutomate Extension] Error handling tab onCreated:', err);
    }
  });
}

if (typeof chrome !== 'undefined' && chrome.tabs?.onActivated?.addListener) {
  chrome.tabs.onActivated.addListener(async (activeInfo) => {
    try {
      await recordTabOrWindowSwitch(activeInfo.tabId);
    } catch (err) {
      console.error('[OpenAutomate Extension] Error handling tab onActivated:', err);
    }
  });
}

if (typeof chrome !== 'undefined' && chrome.windows?.onFocusChanged?.addListener) {
  chrome.windows.onFocusChanged.addListener(async (windowId) => {
    try {
      if (windowId === chrome.windows.WINDOW_ID_NONE) return;
      const buffer = await getSessionBuffer();
      if (!buffer || buffer.status !== 'RECORDING') return;
      if (typeof chrome.tabs?.query !== 'function') return;
      const activeTabs = await chrome.tabs.query({ active: true, windowId });
      const activeTab = activeTabs[0];
      if (activeTab?.id && isTrackedRecorderTab(buffer, activeTab.id)) {
        await recordTabOrWindowSwitch(activeTab.id, activeTab);
      }
    } catch (err) {
      console.error('[OpenAutomate Extension] Error handling window onFocusChanged:', err);
    }
  });
}

if (typeof chrome !== 'undefined' && chrome.tabs?.onRemoved?.addListener) {
  chrome.tabs.onRemoved.addListener(async (tabId) => {
    try {
      const buffer = await getSessionBuffer();
      if (buffer && isTrackedRecorderTab(buffer, tabId) && (buffer.status === 'RECORDING' || buffer.status === 'PAUSED')) {
        const mainTabId = buffer.mainTabId ?? buffer.tabId;
        const remaining = (buffer.trackedTabIds || []).filter((id) => id !== tabId);

        if (tabId !== mainTabId && remaining.length > 0) {
          let closeBroadcast: Record<string, unknown> | null = null;
          await withBufferLock(async () => {
            const fresh = await getSessionBuffer();
            if (!fresh || (fresh.status !== 'RECORDING' && fresh.status !== 'PAUSED')) return;
            const nextTracked = (fresh.trackedTabIds || []).filter((id) => id !== tabId);
            fresh.trackedTabIds = nextTracked;
            if (fresh.tabUrls) {
              delete fresh.tabUrls[tabId];
            }
            const nextActive = (fresh.mainTabId && nextTracked.includes(fresh.mainTabId))
              ? fresh.mainTabId
              : nextTracked[nextTracked.length - 1];
            fresh.tabId = nextActive;

            if (fresh.status === 'RECORDING') {
              fresh.sequenceCounter = (fresh.sequenceCounter || 0) + 1;
              const closeStep: RecordedStepItem = {
                action: 'CLOSE_TAB',
                sequence: fresh.sequenceCounter,
                timestamp: Date.now(),
                tabId,
                targetDescription: 'Close tab',
              };
              fresh.steps.push(closeStep);
              closeBroadcast = {
                status: fresh.status,
                stepCount: fresh.steps.length,
                sessionId: fresh.sessionId,
                step: closeStep,
                steps: fresh.steps,
                targetUrl: fresh.targetUrl,
              };
            }
            await saveSessionBuffer(fresh);
          });

          if (closeBroadcast) {
            await broadcastToPairedWebApps({
              type: 'RECORDER_STATE_UPDATE',
              payload: closeBroadcast,
            });
          }
          return;
        }

        console.info('[OpenAutomate Extension] Recorded tab closed, marking session INTERRUPTED.');
        await updateSessionBufferStatus('INTERRUPTED', 'Target tab was closed.');
        await broadcastToPairedWebApps({
          type: 'RECORDER_STATE_UPDATE',
          payload: {
            status: 'STOPPED',
            sessionId: buffer.sessionId,
            message: 'Target tab was closed.',
          },
        });
      }

      // Phase E4: Spy tab closure handling
      const spySession = await getSpySession();
      if (
        spySession &&
        spySession.tabId === tabId &&
        (spySession.status === 'INSPECTING' ||
          spySession.status === 'PAUSED' ||
          spySession.status === 'ELEMENT_SELECTED')
      ) {
        console.info('[OpenAutomate Extension] Inspected tab closed, marking spy session INTERRUPTED.');
        await updateSpySessionStatus('INTERRUPTED', 'Target tab was closed.');
        await broadcastToPairedWebApps({
          type: 'SPY_STATE_UPDATE',
          payload: { status: 'INTERRUPTED', message: 'Target tab was closed.' },
        });
      }
    } catch (err) {
      console.error('[OpenAutomate Extension] Error handling tab onRemoved:', err);
    }
  });
}

// Internal privileged operations restricted to extension popup / options UI
const INTERNAL_OPERATIONS = new Set<string>([
  'PAIR_APPROVE_INTERNAL',
  'PAIR_REJECT_INTERNAL',
  'GET_CONFIG',
  'SET_CONFIG',
  'GET_SESSION_BUFFER',
  'CLEAR_SESSION_BUFFER',
]);

/**
 * Core Service Worker Message Handler
 */
export async function handleServiceWorkerMessage(
  message: unknown,
  sender: chrome.runtime.MessageSender | undefined,
  sendResponse: (response?: unknown) => void
): Promise<void> {
  const rawMsg = message as { source?: string; type?: string; origin?: string };
  if (!rawMsg || typeof rawMsg !== 'object') {
    return;
  }

  // 1. Guard internal privileged operations against external / content-script invocation
  if (rawMsg.type && INTERNAL_OPERATIONS.has(rawMsg.type)) {
    if (!isInternalExtensionSender(sender)) {
      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'ERROR_RESPONSE',
        version: PROTOCOL_VERSION,
        requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
        timestamp: Date.now(),
        payload: {
          code: 'UNAUTHORIZED_INTERNAL_OPERATION',
          message: `Operation '${rawMsg.type}' is restricted to internal extension views.`,
          recoverable: false,
        },
      });
      return;
    }
  }

  // 2. Determine calling origin using browser-verified metadata first
  let senderOrigin = '';
  if (sender?.origin && (sender.origin.startsWith('http://') || sender.origin.startsWith('https://'))) {
    senderOrigin = sender.origin;
  } else if (sender?.url && (sender.url.startsWith('http://') || sender.url.startsWith('https://'))) {
    try {
      senderOrigin = new URL(sender.url).origin;
    } catch {}
  } else if (sender?.tab?.url && (sender.tab.url.startsWith('http://') || sender.tab.url.startsWith('https://'))) {
    try {
      senderOrigin = new URL(sender.tab.url).origin;
    } catch {}
  } else if (!sender?.tab && rawMsg.origin && typeof rawMsg.origin === 'string') {
    // Mocked test runners where sender object is synthesized without origin
    senderOrigin = rawMsg.origin;
  }

  // Defense-in-depth: if sender.tab is present and rawMsg.origin conflicts with browser-verified origin, reject spoofing
  if (sender?.tab && rawMsg.origin && senderOrigin && rawMsg.origin !== senderOrigin) {
    sendResponse({
      source: 'OPENAUTOMATE_EXTENSION',
      type: 'ERROR_RESPONSE',
      version: PROTOCOL_VERSION,
      requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
      timestamp: Date.now(),
      payload: {
        code: 'UNTRUSTED_ORIGIN',
        message: 'Origin spoofing detected: message payload origin does not match browser sender origin.',
        recoverable: false,
      },
    });
    return;
  }

  switch (rawMsg.type) {
    // Basic E1 maintenance operations (internal)
    case 'PING':
      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'PONG',
        version: EXTENSION_VERSION,
        timestamp: Date.now(),
      });
      break;

    case 'GET_CONFIG': {
      const config = await getExtensionConfig();
      sendResponse({ success: true, data: config });
      break;
    }

    case 'GET_SESSION_BUFFER': {
      const buffer = await getSessionBuffer();
      sendResponse({ success: true, data: buffer });
      break;
    }

    case 'CLEAR_SESSION_BUFFER': {
      await clearSessionBuffer();
      sendResponse({ success: true });
      break;
    }

    // Phase E3: Recording Lifecycle Operations
    case 'RECORDER_START': {
      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: {
            code: 'UNTRUSTED_ORIGIN',
            message: `Origin '${senderOrigin}' is not authorized to start recording.`,
            recoverable: false,
          },
        });
        break;
      }

      // Phase E4 Mutual Exclusion: Reject recorder start if Spy is actively inspecting
      const activeSpy = await getSpySession();
      if (
        activeSpy &&
        (activeSpy.status === 'INSPECTING' || activeSpy.status === 'ELEMENT_SELECTED')
      ) {
        sendResponse({
          success: false,
          error: {
            code: 'INVALID_STATE_TRANSITION',
            message: 'Cannot start recording while Object Spy is inspecting. Close or pause Object Spy first.',
            recoverable: true,
          },
        });
        break;
      }

      const payload = (rawMsg as any).payload || {};
      let targetUrl: string | undefined = payload.targetUrl;
      let targetTabId: number | undefined = payload.tabId;

      // Validate URL scheme if targetUrl is provided
      if (targetUrl) {
        targetUrl = targetUrl.trim();
        if (!targetUrl.startsWith('http://') && !targetUrl.startsWith('https://')) {
          if (/^localhost:\d+/.test(targetUrl) || /^127\.0\.0\.1:\d+/.test(targetUrl)) {
            targetUrl = 'http://' + targetUrl;
          } else if (!/^[a-zA-Z][a-zA-Z0-9+.-]*:(\/\/)?/.test(targetUrl)) {
            targetUrl = 'https://' + targetUrl;
          }
        }
        try {
          const parsed = new URL(targetUrl);
          if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
            sendResponse({
              success: false,
              error: {
                code: 'RECORDER_INELIGIBLE_PAGE',
                message: `Invalid URL protocol '${parsed.protocol}'. Only http:// and https:// URLs can be recorded.`,
                recoverable: false,
              },
            });
            break;
          }
        } catch {
          sendResponse({
            success: false,
            error: {
              code: 'INVALID_URL',
              message: `Malformed target URL: '${targetUrl}'.`,
              recoverable: false,
            },
          });
          break;
        }

        if (!isEligibleUrlForRecording(targetUrl)) {
          sendResponse({
            success: false,
            error: {
              code: 'RECORDER_INELIGIBLE_PAGE',
              message: `Cannot record internal or restricted browser page (${targetUrl}). Navigate to an HTTP or HTTPS web application.`,
              recoverable: false,
            },
          });
          break;
        }
      }

      // If targetTabId is NOT explicitly provided, but targetUrl is provided:
      // Always create a new tab for the target URL!
      if (!targetTabId && targetUrl) {
        if (typeof chrome !== 'undefined' && chrome.tabs?.create) {
          try {
            const newTab = await chrome.tabs.create({ url: targetUrl, active: true });
            targetTabId = newTab.id;
          } catch (err: any) {
            sendResponse({
              success: false,
              error: {
                code: 'TAB_CREATE_FAILED',
                message: `Failed to open new browser tab: ${err?.message || 'Unknown error'}`,
                recoverable: true,
              },
            });
            break;
          }
        }
      }

      // If still no targetTabId (e.g. launched from extension popup with no URL provided):
      if (!targetTabId) {
        if (sender?.tab?.id && isInternal) {
          targetTabId = sender.tab.id;
          targetUrl = sender.tab.url || targetUrl;
        } else if (typeof chrome !== 'undefined' && chrome.tabs?.query) {
          try {
            const [activeTab] = await chrome.tabs.query({ active: true, currentWindow: true });
            if (activeTab && activeTab.id) {
              targetTabId = activeTab.id;
              targetUrl = activeTab.url || targetUrl;
            }
          } catch {}
        }
      }

      if (!targetTabId || !targetUrl) {
        sendResponse({
          success: false,
          error: {
            code: 'TAB_NOT_FOUND',
            message: 'No active target tab found for recording.',
            recoverable: true,
          },
        });
        break;
      }

      if (!isEligibleUrlForRecording(targetUrl)) {
        sendResponse({
          success: false,
          error: {
            code: 'RECORDER_INELIGIBLE_PAGE',
            message: `Cannot record internal or restricted browser page (${targetUrl}). Navigate to an HTTP or HTTPS web application.`,
            recoverable: false,
          },
        });
        break;
      }

      const existingBuffer = await getSessionBuffer();
      if (existingBuffer && existingBuffer.status === 'RECORDING') {
        if (existingBuffer.tabId === targetTabId) {
          // Idempotent start on same tab
          sendResponse({
            success: true,
            data: {
              sessionId: existingBuffer.sessionId,
              tabId: existingBuffer.tabId,
              status: 'RECORDING',
              stepCount: existingBuffer.steps.length,
              steps: existingBuffer.steps,
              targetUrl: existingBuffer.targetUrl,
            },
          });
          break;
        } else {
          sendResponse({
            success: false,
            error: {
              code: 'INVALID_STATE_TRANSITION',
              message: `A recording session is already actively running on tab ${existingBuffer.tabId}. Stop or discard it first.`,
              recoverable: true,
            },
          });
          break;
        }
      }

      // Wait for target tab to finish loading before injecting recorder agent
      if (typeof chrome !== 'undefined' && typeof chrome.tabs?.get === 'function') {
        const loadedTab = await waitForTabComplete(targetTabId, 15000);
        if (loadedTab?.url) {
          targetUrl = loadedTab.url;
        }
      }

      // Verify tab is still open and eligible after wait
      if (typeof chrome !== 'undefined' && typeof chrome.tabs?.get === 'function') {
        try {
          const tabCheck = await chrome.tabs.get(targetTabId);
          if (!tabCheck) {
            sendResponse({
              success: false,
              error: {
                code: 'TAB_NOT_FOUND',
                message: 'Target tab was closed before recording could start.',
                recoverable: true,
              },
            });
            break;
          }
        } catch {
          sendResponse({
            success: false,
            error: {
              code: 'TAB_NOT_FOUND',
              message: 'Target tab was closed before recording could start.',
              recoverable: true,
            },
          });
          break;
        }
      }

      if (!isEligibleUrlForRecording(targetUrl)) {
        sendResponse({
          success: false,
          error: {
            code: 'RECORDER_INELIGIBLE_PAGE',
            message: `Cannot record internal or restricted browser page (${targetUrl}). Navigate to an HTTP or HTTPS web application.`,
            recoverable: false,
          },
        });
        break;
      }

      const activePairing = await getActivePairing();
      const sessionId = 'rec_' + generateNonce();
      await initSessionBuffer(
        sessionId,
        targetTabId,
        targetUrl,
        activePairing?.projectId,
        activePairing?.origin
      );

      // Emit initial navigation step
      const initialStep: RecordedStepItem = {
        action: 'OPEN_URL',
        targetUrl: targetUrl,
        timestamp: Date.now(),
        targetDescription: `Open ${targetUrl}`,
        sequence: 1,
      };
      await appendStepToSessionBuffer(initialStep);

      // Inject recorder agent script & MAIN-world dialog hook into the tab
      await injectRecorderScripts(targetTabId);

      // Broadcast to paired WebApps
      await broadcastToPairedWebApps({
        type: 'RECORDER_STATE_UPDATE',
        payload: {
          status: 'RECORDING',
          stepCount: 1,
          step: initialStep,
          steps: [initialStep],
          sessionId,
          targetUrl,
        },
      });

      sendResponse({
        success: true,
        data: {
          sessionId,
          tabId: targetTabId,
          status: 'RECORDING',
          stepCount: 1,
          steps: [initialStep],
          targetUrl,
          pairedProjectId: activePairing?.projectId || null,
        },
      });
      break;
    }

    case 'RECORDER_PAUSE': {
      const buffer = await getSessionBuffer();
      if (!buffer) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No recording session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || !isTrackedRecorderTab(buffer, sender.tab.id)) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized tab attempted to pause session.', recoverable: false },
        });
        break;
      }

      if (buffer.status === 'PAUSED') {
        // Idempotent pause
        sendResponse({ success: true, status: 'PAUSED', stepCount: buffer.steps.length });
        break;
      }

      if (buffer.status !== 'RECORDING') {
        sendResponse({
          success: false,
          error: {
            code: 'INVALID_STATE_TRANSITION',
            message: `Cannot pause recording when status is '${buffer.status}'.`,
            recoverable: true,
          },
        });
        break;
      }

      await updateSessionBufferStatus('PAUSED');

      // Broadcast update to target tab
      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && buffer.tabId) {
        try {
          await chrome.tabs.sendMessage(buffer.tabId, {
            type: 'RECORDER_STATE_UPDATE',
            payload: { status: 'PAUSED', stepCount: buffer.steps.length, message: 'Recording paused' },
          });
        } catch {}
      }

      await broadcastToPairedWebApps({
        type: 'RECORDER_STATE_UPDATE',
        payload: { status: 'PAUSED', stepCount: buffer.steps.length, sessionId: buffer.sessionId },
      });

      sendResponse({ success: true, status: 'PAUSED', stepCount: buffer.steps.length });
      break;
    }

    case 'RECORDER_RESUME': {
      const buffer = await getSessionBuffer();
      if (!buffer) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No recording session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || !isTrackedRecorderTab(buffer, sender.tab.id)) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to resume session.', recoverable: false },
        });
        break;
      }

      // E4-R1-B: Mutual exclusion guard against active Object Spy
      const spySession = await getSpySession();
      if (spySession && (spySession.status === 'INSPECTING' || spySession.status === 'ELEMENT_SELECTED')) {
        sendResponse({
          success: false,
          error: {
            code: 'RECORDER_CONFLICT_SPY',
            message: 'Cannot resume Web Recorder while Object Spy is actively inspecting. Stop or pause Object Spy first.',
            recoverable: true,
          },
        });
        break;
      }

      if (buffer.status === 'RECORDING') {
        // Idempotent resume
        sendResponse({ success: true, status: 'RECORDING', stepCount: buffer.steps.length });
        break;
      }

      if (buffer.status !== 'PAUSED') {
        sendResponse({
          success: false,
          error: {
            code: 'INVALID_STATE_TRANSITION',
            message: `Cannot resume recording when status is '${buffer.status}'.`,
            recoverable: true,
          },
        });
        break;
      }

      await updateSessionBufferStatus('RECORDING');

      // Broadcast update to target tab
      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && buffer.tabId) {
        try {
          await chrome.tabs.sendMessage(buffer.tabId, {
            type: 'RECORDER_STATE_UPDATE',
            payload: { status: 'RECORDING', stepCount: buffer.steps.length, message: 'Recording resumed' },
          });
        } catch {}
      }

      await broadcastToPairedWebApps({
        type: 'RECORDER_STATE_UPDATE',
        payload: { status: 'RECORDING', stepCount: buffer.steps.length, sessionId: buffer.sessionId },
      });

      sendResponse({ success: true, status: 'RECORDING', stepCount: buffer.steps.length });
      break;
    }

    case 'RECORDER_STOP': {
      const buffer = await getSessionBuffer();
      if (!buffer) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No recording session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || !isTrackedRecorderTab(buffer, sender.tab.id)) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized tab attempted to stop session.', recoverable: false },
        });
        break;
      }

      // Flush pending text inputs from recorded tab before finalizing
      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && buffer.tabId) {
        try {
          await new Promise<void>((resolve) => {
            const timer = setTimeout(resolve, 350);
            chrome.tabs.sendMessage(buffer.tabId!, { type: 'RECORDER_FLUSH' }, () => {
              clearTimeout(timer);
              resolve();
            });
          });
        } catch {}
      }

      const stopResult = await withBufferLock(async () => {
        const freshBuffer = await getSessionBuffer();
        if (!freshBuffer) {
          return { success: false, error: 'No recording session found.' };
        }

        if (freshBuffer.status === 'STOPPED') {
          return {
            success: true,
            status: 'STOPPED' as const,
            stepCount: freshBuffer.steps.length,
            sessionId: freshBuffer.sessionId,
            steps: freshBuffer.steps,
          };
        }

        if (freshBuffer.status !== 'RECORDING' && freshBuffer.status !== 'PAUSED') {
          return {
            success: false,
            error: `Cannot stop recording when status is '${freshBuffer.status}'.`,
          };
        }

        freshBuffer.status = 'STOPPED';
        await saveSessionBuffer(freshBuffer);

        return {
          success: true,
          status: 'STOPPED' as const,
          stepCount: freshBuffer.steps.length,
          sessionId: freshBuffer.sessionId,
          steps: freshBuffer.steps,
        };
      });

      if (!stopResult.success) {
        sendResponse({
          success: false,
          error: {
            code: 'INVALID_STATE_TRANSITION',
            message: stopResult.error || 'Failed to stop recording',
            recoverable: true,
          },
        });
        break;
      }

      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && buffer.tabId) {
        try {
          await chrome.tabs.sendMessage(buffer.tabId, {
            type: 'RECORDER_STATE_UPDATE',
            payload: { status: 'STOPPED', stepCount: stopResult.stepCount, message: 'Recording stopped (saved in buffer)' },
          });
        } catch {}
      }

      await broadcastToPairedWebApps({
        type: 'RECORDER_STATE_UPDATE',
        payload: { status: 'STOPPED', stepCount: stopResult.stepCount, sessionId: stopResult.sessionId, steps: stopResult.steps },
      });

      sendResponse(stopResult);
      break;
    }

    case 'RECORDER_DISCARD': {
      const buffer = await getSessionBuffer();
      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && buffer?.tabId && sender?.tab?.id !== buffer.tabId && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized tab attempted to discard session.', recoverable: false },
        });
        break;
      }

      const targetTabId = buffer?.tabId;
      await clearSessionBuffer();

      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && targetTabId) {
        try {
          await chrome.tabs.sendMessage(targetTabId, {
            type: 'RECORDER_STATE_UPDATE',
            payload: { status: 'IDLE', stepCount: 0, message: 'Recording discarded' },
          });
        } catch {}
      }

      await broadcastToPairedWebApps({
        type: 'RECORDER_STATE_UPDATE',
        payload: { status: 'IDLE', stepCount: 0 },
      });

      sendResponse({ success: true, status: 'IDLE' });
      break;
    }

    case 'RECORDER_GET_STATE': {
      const buffer = await getSessionBuffer();
      const isRecordedTab = Boolean(sender?.tab?.id && buffer?.tabId && sender.tab.id === buffer.tabId);
      if (senderOrigin && !isTrustedOrigin(senderOrigin) && !isRecordedTab) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to query recorder state.', recoverable: false },
        });
        break;
      }

      sendResponse({
        success: true,
        data: buffer || {
          status: 'IDLE',
          steps: [],
          sequenceCounter: 0,
        },
      });
      break;
    }

    case 'RECORDER_EVENT': {
      const isInternal = isInternalExtensionSender(sender);
      const rawStep = (rawMsg as any).payload;
      if (!rawStep || typeof rawStep !== 'object') {
        sendResponse({ success: false, error: 'Malformed event payload.' });
        break;
      }

      // Strict privacy verification: never accept sensitive values, ensure SET_TEXT action
      if (rawStep.isSensitive) {
        rawStep.textValue = '';
        if (rawStep.action === 'CLEAR_TEXT') {
          rawStep.action = 'SET_TEXT';
        }
      }

      const now = Date.now();
      let broadcastPayload: any = null;

      const appendResult = await withBufferLock(async () => {
        const buffer = await getSessionBuffer();
        if (!buffer) {
          return { success: false, error: 'No active recording session found.' };
        }

        if (buffer.status !== 'RECORDING') {
          return { success: false, error: `Recording is in '${buffer.status}' state; action ignored.` };
        }

        if (!isInternal && sender?.tab?.id && !isTrackedRecorderTab(buffer, sender.tab.id)) {
          return { success: false, error: 'Unauthorized tab attempted to record action.' };
        }

        // Correlate with pre-racing navigation if pendingNavigationUrl was buffered within window
        if (
          buffer.pendingNavigationUrl &&
          buffer.pendingNavigationTimestamp &&
          now - buffer.pendingNavigationTimestamp < INTERACTION_NAVIGATION_WINDOW_MS
        ) {
          rawStep.navigatedTo = buffer.pendingNavigationUrl;
          console.info(
            `[OpenAutomate Extension] Correlated pre-racing navigation to '${buffer.pendingNavigationUrl}' with newly arrived ${rawStep.action} step.`
          );
          buffer.pendingNavigationUrl = undefined;
          buffer.pendingNavigationTimestamp = undefined;
          buffer.lastRedirectTimestamp = now;
        }

        // Track interaction for subsequent navigation attribution
        if (['CLICK', 'DOUBLE_CLICK', 'RIGHT_CLICK', 'HOVER', 'DRAG_TO', 'SUBMIT', 'PRESS_KEY'].includes(rawStep.action)) {
          buffer.lastInteractionTimestamp = now;
        }

        // In-place double-click deduplication: prune preceding redundant CLICK steps on same target
        if (rawStep.action === 'DOUBLE_CLICK' && buffer.steps.length > 0) {
          let pruned = 0;
          while (
            buffer.steps.length > 0 &&
            pruned < 2 &&
            buffer.steps[buffer.steps.length - 1].action === 'CLICK'
          ) {
            const lastStep = buffer.steps[buffer.steps.length - 1];
            const sameSig = Boolean(rawStep.elementSignature && lastStep.elementSignature === rawStep.elementSignature);
            const sameLoc = Boolean(rawStep.locators && lastStep.locators && rawStep.locators.some((l1) =>
              lastStep.locators.some((l2) => l1.strategy === l2.strategy && l1.value === l2.value)
            ));
            if (sameSig || sameLoc) {
              console.info(`[OpenAutomate Extension] Deduplicating generic CLICK step preceding DOUBLE_CLICK on same target.`);
              buffer.steps.pop();
              pruned++;
            } else {
              break;
            }
          }
        }

        // Phase 9 Stage B5: Prune preceding generic CLICK if replaced by semantic composite action on same target
        if (
          ['SELECT_COMBOBOX_OPTION', 'SELECT_CALENDAR_DATE', 'INTERACT_TABLE_CELL', 'SELECT_TREE_NODE', 'EXPAND_TREE_NODE'].includes(rawStep.action) &&
          buffer.steps.length > 0 &&
          buffer.steps[buffer.steps.length - 1].action === 'CLICK'
        ) {
          const lastStep = buffer.steps[buffer.steps.length - 1];
          const sameSig = Boolean(rawStep.elementSignature && lastStep.elementSignature === rawStep.elementSignature);
          if (sameSig) {
            console.info(`[OpenAutomate Extension] Pruning preceding CLICK step replaced by semantic ${rawStep.action}`);
            buffer.steps.pop();
          }
        }

        // Native Dialog Hook Coalescing:
        // Convert preceding CLICK into an Atomic HANDLE_DIALOG on that trigger button,
        // or insert HANDLE_DIALOG immediately BEFORE a preceding non-click trigger (Pattern B).
        if (rawStep.action === 'HANDLE_DIALOG' && buffer.steps.length > 0) {
          const prevStep = buffer.steps[buffer.steps.length - 1];
          const withinWindow = Math.abs((rawStep.timestamp || now) - (prevStep.timestamp || 0)) < 15000;
          if (
            withinWindow &&
            prevStep.action === 'CLICK' &&
            Array.isArray(prevStep.locators) &&
            prevStep.locators.length > 0
          ) {
            prevStep.action = 'HANDLE_DIALOG';
            prevStep.operation = rawStep.operation;
            prevStep.parameters = rawStep.parameters;
            prevStep.timestamp = rawStep.timestamp || now;
            await saveSessionBuffer(buffer);

            broadcastPayload = {
              status: buffer.status,
              stepCount: buffer.steps.length,
              sessionId: buffer.sessionId,
              step: prevStep,
              steps: buffer.steps,
              isUpdate: true,
            };

            return {
              success: true,
              sequence: prevStep.sequence,
              stepCount: buffer.steps.length,
              isUpdate: true,
              step: prevStep,
            };
          } else if (withinWindow && prevStep.action !== 'HANDLE_DIALOG') {
            buffer.sequenceCounter = (buffer.sequenceCounter || 0) + 1;
            const armedStep: RecordedStepItem = {
              ...rawStep,
              sequence: prevStep.sequence,
            };
            prevStep.sequence = buffer.sequenceCounter;
            buffer.steps.splice(buffer.steps.length - 1, 0, armedStep);
            await saveSessionBuffer(buffer);

            broadcastPayload = {
              status: buffer.status,
              stepCount: buffer.steps.length,
              sessionId: buffer.sessionId,
              step: armedStep,
              steps: buffer.steps,
              isUpdate: true,
            };

            return {
              success: true,
              sequence: armedStep.sequence,
              stepCount: buffer.steps.length,
              isUpdate: false,
              step: armedStep,
            };
          }
        }

        // In-place text & slider coalescing
        const isTextInput = rawStep.action === 'SET_TEXT' || rawStep.action === 'SET_CONTENTEDITABLE_TEXT';
        const isSliderInput = rawStep.action === 'SET_SLIDER_VALUE';
        const fieldSig = rawStep.elementSignature;

        if (
          (isTextInput || isSliderInput) &&
          fieldSig &&
          buffer.pendingTextFieldSignature === fieldSig &&
          buffer.pendingTextStepSequence !== undefined
        ) {
          const existingStep = buffer.steps.find((s) => s.sequence === buffer.pendingTextStepSequence);
          if (existingStep && (existingStep.action === rawStep.action || (isTextInput && (existingStep.action === 'SET_TEXT' || existingStep.action === 'SET_CONTENTEDITABLE_TEXT')))) {
            if (isTextInput) {
              existingStep.textValue = rawStep.textValue;
              existingStep.isSensitive = rawStep.isSensitive;
            }
            if (isSliderInput) {
              existingStep.targetValue = rawStep.targetValue;
              existingStep.value = rawStep.value;
            }
            if (rawStep.parameters) {
              existingStep.parameters = { ...existingStep.parameters, ...rawStep.parameters };
            }
            existingStep.timestamp = rawStep.timestamp;
            if (rawStep.locators && rawStep.locators.length > 0) {
              existingStep.locators = rawStep.locators;
            }
            await saveSessionBuffer(buffer);

            broadcastPayload = {
              status: buffer.status,
              stepCount: buffer.steps.length,
              sessionId: buffer.sessionId,
              step: existingStep,
              steps: buffer.steps,
              isUpdate: true,
            };

            return {
              success: true,
              sequence: existingStep.sequence,
              stepCount: buffer.steps.length,
              isUpdate: true,
              step: existingStep,
            };
          }
        }

        // Non-coalescing interaction or different field: finalize pending tracking
        if ((!isTextInput && !isSliderInput) || !fieldSig) {
          buffer.pendingTextFieldSignature = undefined;
          buffer.pendingTextStepSequence = undefined;
        }

        if (buffer.steps.length >= 500) {
          return { success: false, error: 'Maximum recording action limit (500 steps) reached.' };
        }

        buffer.sequenceCounter = (buffer.sequenceCounter || 0) + 1;
        const newStep: RecordedStepItem = {
          ...rawStep,
          sequence: buffer.sequenceCounter,
        };

        if ((isTextInput || isSliderInput) && fieldSig) {
          buffer.pendingTextFieldSignature = fieldSig;
          buffer.pendingTextStepSequence = newStep.sequence;
        }

        buffer.steps.push(newStep);
        buffer.lastInteractionStepSequence = newStep.sequence;
        await saveSessionBuffer(buffer);

        broadcastPayload = {
          status: buffer.status,
          stepCount: buffer.steps.length,
          sessionId: buffer.sessionId,
          step: newStep,
          steps: buffer.steps,
          isUpdate: false,
        };

        return {
          success: true,
          sequence: newStep.sequence,
          stepCount: buffer.steps.length,
          isUpdate: false,
          step: newStep,
        };
      });

      if (appendResult.success && broadcastPayload) {
        broadcastToPairedWebApps({
          type: 'RECORDER_STATE_UPDATE',
          payload: broadcastPayload,
        });
      }

      sendResponse(appendResult);
      break;
    }

    // Phase E4: Object Spy Management
    case 'SPY_START': {
      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: {
            code: 'UNTRUSTED_ORIGIN',
            message: `Origin '${senderOrigin}' is not authorized to start Object Spy.`,
            recoverable: false,
          },
        });
        break;
      }

      // Mutual Exclusion: Reject if Recorder is actively recording
      const recorderBuffer = await getSessionBuffer();
      if (recorderBuffer && recorderBuffer.status === 'RECORDING') {
        sendResponse({
          success: false,
          error: {
            code: 'SPY_CONFLICT_RECORDING',
            message: 'Cannot start Object Spy while Web Recorder is actively recording. Pause or stop recording first.',
            recoverable: true,
          },
        });
        break;
      }

      const payload = (rawMsg as any).payload || {};
      let targetUrl: string | undefined = payload.targetUrl;
      let targetTabId: number | undefined = payload.tabId;

      // Validate URL scheme if targetUrl is provided
      if (targetUrl) {
        targetUrl = targetUrl.trim();
        try {
          const parsed = new URL(targetUrl);
          if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
            sendResponse({
              success: false,
              error: {
                code: 'SPY_INELIGIBLE_PAGE',
                message: `Invalid URL protocol '${parsed.protocol}'. Only http:// and https:// URLs can be inspected.`,
                recoverable: false,
              },
            });
            break;
          }
        } catch {
          sendResponse({
            success: false,
            error: {
              code: 'INVALID_URL',
              message: `Malformed target URL: '${targetUrl}'.`,
              recoverable: false,
            },
          });
          break;
        }

        if (!isEligibleUrlForRecording(targetUrl)) {
          sendResponse({
            success: false,
            error: {
              code: 'SPY_INELIGIBLE_PAGE',
              message: `Cannot inspect internal or restricted browser page (${targetUrl}). Navigate to an HTTP or HTTPS web application.`,
              recoverable: false,
            },
          });
          break;
        }
      }

      // If targetTabId is NOT explicitly provided, but targetUrl is provided:
      // Always create a new tab for the target URL!
      if (!targetTabId && targetUrl) {
        if (typeof chrome !== 'undefined' && chrome.tabs?.create) {
          try {
            const newTab = await chrome.tabs.create({ url: targetUrl, active: true });
            targetTabId = newTab.id;
          } catch (err: any) {
            sendResponse({
              success: false,
              error: {
                code: 'TAB_CREATE_FAILED',
                message: `Failed to open new browser tab: ${err?.message || 'Unknown error'}`,
                recoverable: true,
              },
            });
            break;
          }
        }
      }

      // If still no targetTabId (e.g. launched from extension popup with no URL provided):
      if (!targetTabId) {
        if (sender?.tab?.id && isInternal) {
          targetTabId = sender.tab.id;
          targetUrl = sender.tab.url || targetUrl;
        } else if (typeof chrome !== 'undefined' && chrome.tabs?.query) {
          try {
            const [activeTab] = await chrome.tabs.query({ active: true, currentWindow: true });
            if (activeTab && activeTab.id) {
              targetTabId = activeTab.id;
              targetUrl = activeTab.url || targetUrl;
            }
          } catch {}
        }
      }

      if (!targetTabId || !targetUrl) {
        sendResponse({
          success: false,
          error: {
            code: 'TAB_NOT_FOUND',
            message: 'No active target tab found for Object Spy.',
            recoverable: true,
          },
        });
        break;
      }

      if (!isEligibleUrlForRecording(targetUrl)) {
        sendResponse({
          success: false,
          error: {
            code: 'SPY_INELIGIBLE_PAGE',
            message: `Cannot inspect internal or restricted browser page (${targetUrl}). Navigate to an HTTP or HTTPS web application.`,
            recoverable: false,
          },
        });
        break;
      }

      const existingSpy = await getSpySession();
      if (existingSpy && (existingSpy.status === 'INSPECTING' || existingSpy.status === 'ELEMENT_SELECTED' || existingSpy.status === 'PAUSED')) {
        if (existingSpy.tabId === targetTabId) {
          // Idempotent start on same tab
          sendResponse({
            success: true,
            data: {
              sessionId: existingSpy.sessionId,
              tabId: existingSpy.tabId,
              status: existingSpy.status,
              targetUrl: existingSpy.targetUrl,
            },
          });
          break;
        } else {
          sendResponse({
            success: false,
            error: {
              code: 'INVALID_STATE_TRANSITION',
              message: `An Object Spy session is already actively running on tab ${existingSpy.tabId}. Stop it first.`,
              recoverable: true,
            },
          });
          break;
        }
      }

      // Wait for target tab to finish loading before injecting spy agent
      if (typeof chrome !== 'undefined' && typeof chrome.tabs?.get === 'function') {
        await waitForTabComplete(targetTabId, 15000);
      }

      const activePairing = await getActivePairing();
      const sessionId = 'spy_' + generateNonce();
      await initSpySession(
        sessionId,
        targetTabId,
        targetUrl,
        activePairing?.projectId,
        activePairing?.origin
      );

      // Inject spy agent script into target tab
      if (typeof chrome !== 'undefined' && chrome.scripting?.executeScript) {
        try {
          await chrome.scripting.executeScript({
            target: { tabId: targetTabId },
            files: ['content/spy-agent.js'],
          });
        } catch (err) {
          console.warn('[OpenAutomate Extension] Failed to inject spy agent into tab:', err);
        }
      }

      // Broadcast state update to paired WebApps
      await broadcastToPairedWebApps({
        type: 'SPY_STATE_UPDATE',
        payload: {
          sessionId,
          status: 'INSPECTING',
          tabId: targetTabId,
          targetUrl,
          message: 'Object Spy started',
        },
      });

      sendResponse({
        success: true,
        data: {
          sessionId,
          tabId: targetTabId,
          status: 'INSPECTING',
          targetUrl,
          pairedProjectId: activePairing?.projectId || null,
        },
      });
      break;
    }

    case 'SPY_STOP': {
      const session = await getSpySession();
      if (!session) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No active Object Spy session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || sender.tab.id !== session.tabId) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to stop spy session.', recoverable: false },
        });
        break;
      }

      const targetTabId = session.tabId;
      await clearSpySession();

      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && targetTabId) {
        try {
          await chrome.tabs.sendMessage(targetTabId, {
            type: 'SPY_STOP',
          });
        } catch {}
      }

      // Broadcast update to paired WebApp
      await broadcastToPairedWebApps({
        type: 'SPY_STATE_UPDATE',
        payload: { status: 'IDLE', message: 'Object Spy stopped' },
      });

      sendResponse({ success: true, status: 'IDLE' });
      break;
    }

    case 'SPY_PAUSE': {
      const session = await getSpySession();
      if (!session) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No active Object Spy session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || sender.tab.id !== session.tabId) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to pause spy session.', recoverable: false },
        });
        break;
      }

      await updateSpySessionStatus('PAUSED');

      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && session.tabId) {
        try {
          await chrome.tabs.sendMessage(session.tabId, {
            type: 'SPY_STATE_UPDATE',
            payload: { status: 'PAUSED', message: 'Inspection paused' },
          });
        } catch {}
      }

      await broadcastToPairedWebApps({
        type: 'SPY_STATE_UPDATE',
        payload: { status: 'PAUSED', tabId: session.tabId, targetUrl: session.targetUrl, message: 'Inspection paused' },
      });

      sendResponse({ success: true, status: 'PAUSED' });
      break;
    }

    case 'SPY_RESUME': {
      const session = await getSpySession();
      if (!session) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No active Object Spy session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || sender.tab.id !== session.tabId) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to resume spy session.', recoverable: false },
        });
        break;
      }

      // E4-R1-B: Mutual exclusion guard against active Recorder
      const recorderBuffer = await getSessionBuffer();
      if (recorderBuffer && recorderBuffer.status === 'RECORDING') {
        sendResponse({
          success: false,
          error: {
            code: 'SPY_CONFLICT_RECORDING',
            message: 'Cannot resume Object Spy while Web Recorder is actively recording.',
            recoverable: true,
          },
        });
        break;
      }

      await updateSpySessionStatus('INSPECTING');

      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && session.tabId) {
        try {
          await chrome.tabs.sendMessage(session.tabId, {
            type: 'SPY_STATE_UPDATE',
            payload: { status: 'INSPECTING', message: 'Inspection resumed' },
          });
        } catch {}
      }

      await broadcastToPairedWebApps({
        type: 'SPY_STATE_UPDATE',
        payload: { status: 'INSPECTING', tabId: session.tabId, targetUrl: session.targetUrl, message: 'Inspection resumed' },
      });

      sendResponse({ success: true, status: 'INSPECTING' });
      break;
    }

    case 'SPY_GET_STATE': {
      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to query spy state.', recoverable: false },
        });
        break;
      }

      const session = await getSpySession();
      sendResponse({
        success: true,
        data: session || {
          status: 'IDLE',
        },
      });
      break;
    }

    case 'SPY_CLEAR_SELECTION': {
      const session = await getSpySession();
      if (!session) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No active Object Spy session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || sender.tab.id !== session.tabId) && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to clear spy selection.', recoverable: false },
        });
        break;
      }

      session.status = 'INSPECTING';
      session.selectedElement = null;
      session.candidates = [];
      session.suggestedName = undefined;
      await saveSpySession(session);

      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage && session.tabId) {
        try {
          await chrome.tabs.sendMessage(session.tabId, {
            type: 'SPY_CLEAR_SELECTION',
          });
        } catch {}
      }
      sendResponse({ success: true, status: 'INSPECTING' });
      break;
    }

    case 'SPY_ELEMENT_SELECTED': {
      const session = await getSpySession();
      if (!session) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No active Object Spy session found.', recoverable: true },
        });
        break;
      }

      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && (!sender?.tab?.id || sender.tab.id !== session.tabId)) {
        sendResponse({
          success: false,
          error: 'Unauthorized tab attempted to send spy element.',
        });
        break;
      }

      const payload = (rawMsg as any).payload;
      if (!payload || typeof payload !== 'object' || !payload.metadata) {
        sendResponse({
          success: false,
          error: { code: 'INVALID_PAYLOAD', message: 'Malformed spy element payload.', recoverable: true },
        });
        break;
      }

      const metadata: InspectedElementMetadata = payload.metadata;
      const candidates: LocatorCandidate[] = Array.isArray(payload.candidates) ? payload.candidates : [];
      const suggestedName: string = payload.suggestedName || '';

      // Strict defense-in-depth privacy validation (SW-04)
      const name = (metadata.name || '').toLowerCase();
      const id = (metadata.id || '').toLowerCase();
      const type = (metadata.type || '').toLowerCase();
      const placeholder = (metadata.placeholder || '').toLowerCase();
      const isIndependentlySensitive =
        type === 'password' ||
        type === 'hidden' ||
        type === 'file' ||
        metadata.isSensitive === true ||
        SENSITIVE_FIELD_REGEX.test(`${name} ${id} ${placeholder} ${metadata.accessibleName || ''}`);

      if (isIndependentlySensitive) {
        metadata.isSensitive = true;
        metadata.textPreview = '';
      }

      session.status = 'ELEMENT_SELECTED';
      session.selectedElement = metadata;
      session.candidates = candidates;
      session.suggestedName = suggestedName;
      await saveSpySession(session);

      // Broadcast SPY_ELEMENT_SELECTED to paired WebApp
      if (typeof chrome !== 'undefined' && chrome.tabs?.query) {
        try {
          const tabs = await chrome.tabs.query({});
          for (const t of tabs) {
            if (t.id && t.url) {
              try {
                const origin = new URL(t.url).origin;
                if (isTrustedOrigin(origin)) {
                  chrome.tabs.sendMessage(t.id, {
                    type: 'SPY_ELEMENT_SELECTED',
                    payload: {
                      sessionId: session.sessionId,
                      metadata,
                      candidates,
                      suggestedName,
                    },
                  }).catch(() => {});
                }
              } catch {}
            }
          }
        } catch {}
      }

      sendResponse({ success: true, status: 'ELEMENT_SELECTED' });
      break;
    }

    case 'SPY_VALIDATE_LOCATOR': {
      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal && !isTrustedOrigin(senderOrigin)) {
        sendResponse({
          success: false,
          error: { code: 'UNTRUSTED_ORIGIN', message: 'Unauthorized sender attempted to validate locator.', recoverable: false },
        });
        break;
      }

      const session = await getSpySession();
      if (!session) {
        sendResponse({
          success: false,
          error: { code: 'SESSION_NOT_FOUND', message: 'No active Object Spy session found.', recoverable: true },
        });
        break;
      }

      const payload = (rawMsg as any).payload;
      const validation = validateLocatorValidationRequest(payload);
      if (!validation.valid) {
        sendResponse({
          success: false,
          error: { code: 'LOCATOR_SYNTAX_ERROR', message: validation.error || 'Invalid locator expression', recoverable: true },
        });
        break;
      }

      if (!session.tabId) {
        sendResponse({
          success: false,
          error: { code: 'TAB_NOT_FOUND', message: 'Target tab for Object Spy is not available.', recoverable: true },
        });
        break;
      }

      // Forward to target tab content script
      if (typeof chrome !== 'undefined' && chrome.tabs?.sendMessage) {
        try {
          const result = await chrome.tabs.sendMessage(session.tabId, {
            type: 'SPY_VALIDATE_LOCATOR',
            payload,
          });
          sendResponse(result);
          break;
        } catch (err: any) {
          sendResponse({
            success: false,
            error: { code: 'TARGET_ELEMENT_LOST', message: 'Target tab is not responding: ' + err.message, recoverable: true },
          });
          break;
        }
      }

      sendResponse({ success: false, error: 'chrome.tabs is not available in environment' });
      break;
    }

    // Phase E2: Presence Detection
    case 'PING_EXTENSION': {
      const activePairing = await getActivePairing();
      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'PONG_EXTENSION',
        version: PROTOCOL_VERSION,
        requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
        timestamp: Date.now(),
        payload: {
          status: activePairing ? 'PAIRED' : 'UNPAIRED',
          extensionVersion: EXTENSION_VERSION,
          pairedOrigin: activePairing?.origin || null,
          pairedProjectId: activePairing?.projectId || null,
        },
      });
      break;
    }

    // Phase E2: Pairing Handshake Request
    case 'PAIR_REQUEST': {
      const validation = validateProtocolEnvelope<{ projectId?: string; projectName?: string }>(
        message,
        'OPENAUTOMATE_WEBAPP'
      );

      if (!validation.valid || !validation.envelope) {
        sendResponse({
          source: 'OPENAUTOMATE_EXTENSION',
          type: 'ERROR_RESPONSE',
          version: PROTOCOL_VERSION,
          requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
          timestamp: Date.now(),
          payload: validation.error,
        });
        break;
      }

      const env = validation.envelope;
      const originToPair = senderOrigin || '';

      // Validate origin trustworthiness
      if (!isTrustedOrigin(originToPair)) {
        const err: ErrorPayload = {
          code: 'UNTRUSTED_ORIGIN',
          message: `Origin '${originToPair}' is not an authorized OpenAutomate application host.`,
          recoverable: false,
        };
        sendResponse({
          source: 'OPENAUTOMATE_EXTENSION',
          type: 'ERROR_RESPONSE',
          version: PROTOCOL_VERSION,
          requestId: env.requestId,
          timestamp: Date.now(),
          payload: err,
        });
        break;
      }

      const projectId = env.payload?.projectId;
      const projectName = env.payload?.projectName;

      // 3. Check existing active pairing
      const active = await getActivePairing();
      if (active) {
        // If already actively paired to the exact same origin and project: idempotent success
        if (active.origin === originToPair && (active.projectId || undefined) === (projectId || undefined)) {
          sendResponse({
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'PAIR_SUCCESS',
            version: PROTOCOL_VERSION,
            requestId: env.requestId,
            timestamp: Date.now(),
            payload: {
              pairingId: active.pairingId,
              pairedOrigin: active.origin,
              pairedProjectId: active.projectId || null,
              pairedAt: active.pairedAt,
            },
          });
          break;
        }

        // If actively paired to a different project or origin: reject silent switch!
        const err: ErrorPayload = {
          code: 'INVALID_STATE_TRANSITION',
          message: `Extension is already actively paired to project '${active.projectName || active.projectId || 'Workspace'}' on '${active.origin}'. Explicitly unpair before switching projects.`,
          recoverable: true,
        };
        sendResponse({
          source: 'OPENAUTOMATE_EXTENSION',
          type: 'ERROR_RESPONSE',
          version: PROTOCOL_VERSION,
          requestId: env.requestId,
          timestamp: Date.now(),
          payload: err,
        });
        break;
      }

      // 4. Check if origin is already approved by the user
      const alreadyApproved = await isOriginApproved(originToPair);

      if (alreadyApproved) {
        // Fast-track auto-re-pair for previously approved origins
        const pairingId = generateNonce();
        const pairingContext: ActivePairingContext = {
          pairingId,
          origin: originToPair,
          projectId,
          projectName,
          pairedAt: Date.now(),
        };

        await saveActivePairing(pairingContext);
        await clearPendingChallenge();
        await clearPairingIndicator();

        console.info(`[OpenAutomate Extension] Auto-paired with approved origin: ${originToPair} (Project: ${projectId || 'None'})`);

        sendResponse({
          source: 'OPENAUTOMATE_EXTENSION',
          type: 'PAIR_SUCCESS',
          version: PROTOCOL_VERSION,
          requestId: env.requestId,
          timestamp: Date.now(),
          payload: {
            pairingId,
            pairedOrigin: originToPair,
            pairedProjectId: projectId || null,
            pairedAt: pairingContext.pairedAt,
          },
        });
      } else {
        // Check for existing pending challenge
        const existingPending = await getPendingChallenge();
        if (existingPending && existingPending.expiresAt > Date.now()) {
          if (existingPending.origin === originToPair && (existingPending.projectId || undefined) === (projectId || undefined)) {
            // Idempotent pending challenge: set indicator & attempt popup opening
            await setPendingPairingIndicator(originToPair);
            await tryOpenExtensionPopup(sender?.tab?.windowId);
            sendResponse({
              source: 'OPENAUTOMATE_EXTENSION',
              type: 'PAIR_PENDING_APPROVAL',
              version: PROTOCOL_VERSION,
              requestId: env.requestId,
              timestamp: Date.now(),
              payload: {
                pairingId: existingPending.pairingId,
                expiresAt: existingPending.expiresAt,
                message: 'Pairing approval requested. Please click the OpenAutomate extension icon in your browser toolbar and select Accept Pairing.',
              },
            });
            break;
          } else if (existingPending.origin !== originToPair) {
            // Conflicting pending challenge from another origin
            const err: ErrorPayload = {
              code: 'INVALID_STATE_TRANSITION',
              message: `Another pairing request is already pending for origin '${existingPending.origin}'. Please resolve or await expiration.`,
              recoverable: true,
            };
            sendResponse({
              source: 'OPENAUTOMATE_EXTENSION',
              type: 'ERROR_RESPONSE',
              version: PROTOCOL_VERSION,
              requestId: env.requestId,
              timestamp: Date.now(),
              payload: err,
            });
            break;
          }
        }

        // Require explicit user confirmation in extension popup
        const pairingId = generateNonce();
        const challenge = generateNonce();
        const now = Date.now();
        const expiresAt = now + PAIRING_CHALLENGE_TTL_MS;

        const pendingChallenge: PendingPairingChallenge = {
          pairingId,
          origin: originToPair,
          projectId,
          projectName,
          challenge,
          requestedAt: now,
          expiresAt,
        };

        await savePendingChallenge(pendingChallenge);
        await setPendingPairingIndicator(originToPair);
        await tryOpenExtensionPopup(sender?.tab?.windowId);

        console.info(`[OpenAutomate Extension] Created pending pairing challenge for: ${originToPair} (expires in 60s)`);

        sendResponse({
          source: 'OPENAUTOMATE_EXTENSION',
          type: 'PAIR_PENDING_APPROVAL',
          version: PROTOCOL_VERSION,
          requestId: env.requestId,
          timestamp: Date.now(),
          payload: {
            pairingId,
            expiresAt,
            message: 'Pairing approval requested. Please click the OpenAutomate extension icon in your browser toolbar and select Accept Pairing.',
          },
        });
      }
      break;
    }

    // Phase E2: Internal User Approval (From Extension Popup)
    case 'PAIR_APPROVE_INTERNAL': {
      const pending = await getPendingChallenge();
      if (!pending) {
        sendResponse({
          success: false,
          error: {
            code: 'CHALLENGE_EXPIRED',
            message: 'No active pairing challenge found or challenge expired.',
            recoverable: true,
          },
        });
        break;
      }

      // Add origin to approved list
      await addApprovedOrigin(pending.origin);

      const pairingContext: ActivePairingContext = {
        pairingId: pending.pairingId,
        origin: pending.origin,
        projectId: pending.projectId,
        projectName: pending.projectName,
        pairedAt: Date.now(),
      };

      await saveActivePairing(pairingContext);
      await clearPendingChallenge();
      await clearPairingIndicator();

      console.info(`[OpenAutomate Extension] User approved pairing with: ${pending.origin}`);

      // Broadcast PAIR_SUCCESS to paired WebApp
      await broadcastToPairedWebApps({
        type: 'PAIR_SUCCESS',
        payload: {
          pairingId: pairingContext.pairingId,
          pairedOrigin: pairingContext.origin,
          pairedProjectId: pairingContext.projectId || null,
          pairedAt: pairingContext.pairedAt,
        },
      });

      sendResponse({
        success: true,
        data: pairingContext,
      });
      break;
    }

    // Phase E2: Internal User Rejection (From Extension Popup)
    case 'PAIR_REJECT_INTERNAL': {
      await clearPendingChallenge();
      await clearPairingIndicator();
      console.info('[OpenAutomate Extension] User rejected pending pairing request.');

      // Broadcast PAIR_REJECTED to paired WebApp
      await broadcastToPairedWebApps({
        type: 'PAIR_REJECTED',
        payload: {
          message: 'Pairing request was declined in the extension popup.',
        },
      });

      sendResponse({ success: true });
      break;
    }

    // Phase E2: Pairing Challenge Cancellation from WebApp
    case 'PAIR_CANCEL': {
      const pending = await getPendingChallenge();
      if (pending) {
        await clearPendingChallenge();
        await clearPairingIndicator();
        console.info('[OpenAutomate Extension] Pending pairing challenge was cancelled by WebApp.');
      }
      const active = await getActivePairing();
      await broadcastToPairedWebApps({
        type: 'PAIR_REJECTED',
        payload: {
          cancelled: true,
          status: active ? 'PAIRED' : 'UNPAIRED',
          pairedOrigin: active?.origin || null,
          pairedProjectId: active?.projectId || null,
          message: 'Pairing request was cancelled.',
        },
      });
      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'PAIRING_STATUS_RESPONSE',
        version: PROTOCOL_VERSION,
        requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
        timestamp: Date.now(),
        payload: {
          status: active ? 'PAIRED' : 'UNPAIRED',
          pairedOrigin: active?.origin || null,
          pairedProjectId: active?.projectId || null,
        },
      });
      break;
    }

    // Phase E2: Unpairing Request
    case 'UNPAIR_REQUEST': {
      const active = await getActivePairing();
      if (!active) {
        // If a pending pairing challenge is being cancelled, clear challenge & indicator
        const pending = await getPendingChallenge();
        if (pending) {
          await clearPendingChallenge();
          await clearPairingIndicator();
          await broadcastToPairedWebApps({
            type: 'UNPAIR_SUCCESS',
            payload: {
              status: 'UNPAIRED',
              unpairedAt: Date.now(),
            },
          });
          sendResponse({
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'UNPAIR_SUCCESS',
            version: PROTOCOL_VERSION,
            requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
            timestamp: Date.now(),
            payload: {
              status: 'UNPAIRED',
              unpairedAt: Date.now(),
            },
          });
          break;
        }

        const err: ErrorPayload = {
          code: 'INVALID_STATE_TRANSITION',
          message: 'Cannot unpair: Extension is not currently paired.',
          recoverable: true,
        };
        sendResponse({
          source: 'OPENAUTOMATE_EXTENSION',
          type: 'ERROR_RESPONSE',
          version: PROTOCOL_VERSION,
          requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
          timestamp: Date.now(),
          payload: err,
        });
        break;
      }

      // Validate unpair authority: popup internal can always unpair; web app must match active origin
      const isInternal = isInternalExtensionSender(sender);
      if (!isInternal) {
        if (!isTrustedOrigin(senderOrigin) || senderOrigin !== active.origin) {
          const err: ErrorPayload = {
            code: 'UNTRUSTED_ORIGIN',
            message: `Origin '${senderOrigin}' is not authorized to unpair active session bound to '${active.origin}'.`,
            recoverable: false,
          };
          sendResponse({
            source: 'OPENAUTOMATE_EXTENSION',
            type: 'ERROR_RESPONSE',
            version: PROTOCOL_VERSION,
            requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
            timestamp: Date.now(),
            payload: err,
          });
          break;
        }
      }

      await clearActivePairing();
      await clearPendingChallenge();
      await clearPairingIndicator();

      console.info(`[OpenAutomate Extension] Unpaired from origin: ${active.origin}`);

      await broadcastToPairedWebApps({
        type: 'UNPAIR_SUCCESS',
        payload: {
          status: 'UNPAIRED',
          unpairedAt: Date.now(),
        },
      });

      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'UNPAIR_SUCCESS',
        version: PROTOCOL_VERSION,
        requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
        timestamp: Date.now(),
        payload: {
          status: 'UNPAIRED',
          unpairedAt: Date.now(),
        },
      });
      break;
    }

    // Phase E2: Query Pairing Status
    case 'GET_PAIRING_STATUS': {
      const active = await getActivePairing();
      const pending = await getPendingChallenge();
      sendResponse({
        success: true,
        data: {
          paired: Boolean(active),
          activePairing: active,
          pendingChallenge: pending,
        },
      });
      break;
    }

    default:
      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'ERROR_RESPONSE',
        version: PROTOCOL_VERSION,
        requestId: (rawMsg as ProtocolMessageEnvelope).requestId || generateNonce(),
        timestamp: Date.now(),
        payload: {
          code: 'SCHEMA_VALIDATION_ERROR',
          message: `Unknown or unhandled message type: ${rawMsg.type}`,
          recoverable: true,
        },
      });
      break;
  }
}

// 3. Message Dispatcher Listener Registration
if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage?.addListener) {
  chrome.runtime.onMessage.addListener((message: unknown, sender, sendResponse) => {
    handleServiceWorkerMessage(message, sender, sendResponse).catch((err) => {
      console.error('[OpenAutomate Extension] Uncaught message handler error:', err);
      sendResponse({
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'ERROR_RESPONSE',
        version: PROTOCOL_VERSION,
        requestId: generateNonce(),
        timestamp: Date.now(),
        payload: {
          code: 'SCHEMA_VALIDATION_ERROR',
          message: String(err),
          recoverable: true,
        },
      });
    });

    return true; // Keep message channel open for async response
  });
}

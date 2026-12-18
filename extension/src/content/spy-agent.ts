/**
 * OpenAutomate Browser Extension — Object Spy Agent (Phase E4)
 *
 * Injected into target web pages for live element inspection.
 * Observes element hover, renders highlight overlay & tag badge,
 * intercepts click selection, generates 8-strategy canonical locators,
 * calculates live DOM uniqueness, scrubs sensitive fields,
 * and maintains the in-page Floating Spy HUD.
 */

import {
  CANONICAL_LOCATOR_STRATEGIES,
  MAX_LOCATOR_VALUE_LENGTH,
  MAX_METADATA_TEXT_LENGTH,
  MAX_SUGGESTED_NAME_LENGTH,
  SENSITIVE_FIELD_REGEX,
  SPY_THROTTLE_DELAY_MS,
} from '../common/constants';
import type {
  CanonicalLocatorStrategy,
  InspectedElementMetadata,
  LocatorCandidate,
  LocatorValidationResult,
  SpyStatus,
} from '../common/types';
import {
  computeCssSelector,
  computeXPath,
  evaluateSelectorMatch,
  extractMetadata,
  generateLocatorCandidates,
  getImplicitAriaRole,
  isSensitiveField,
  resolveDeepestEventTarget,
  suggestObjectName,
} from './locator-engine';
import { SpyHud } from './spy-hud';

(() => {
  // Prevent duplicate agent initialization on re-injection
  const win = window as unknown as {
    __openautomate_spy_agent_initialized?: boolean;
    __openautomate_spy_teardown?: () => void;
  };

  if (win.__openautomate_spy_agent_initialized) {
    return;
  }
  win.__openautomate_spy_agent_initialized = true;

  console.info('[OpenAutomate Extension] Object Spy Agent initializing on', window.location.href);

  let currentStatus: SpyStatus = 'INSPECTING';
  let hoveredElement: HTMLElement | null = null;
  let selectedElement: HTMLElement | null = null;
  let lastMoveTime = 0;

  // 1. Floating Highlight Overlay & Badge
  const overlay = document.createElement('div');
  overlay.id = '__openautomate_spy_overlay';
  overlay.setAttribute('data-openautomate-hud', 'true');
  overlay.style.cssText = `
    position: fixed;
    display: none;
    pointer-events: none;
    z-index: 2147483646;
    border: 2px solid #06b6d4;
    background-color: rgba(6, 182, 212, 0.15);
    border-radius: 4px;
    box-shadow: 0 0 12px rgba(6, 182, 212, 0.4);
    transition: all 0.05s ease-out;
  `;

  const badge = document.createElement('div');
  badge.id = '__openautomate_spy_badge';
  badge.style.cssText = `
    position: absolute;
    bottom: 100%;
    left: 0;
    margin-bottom: 4px;
    padding: 2px 8px;
    background-color: #0f172a;
    color: #67e8f9;
    border: 1px solid #06b6d4;
    border-radius: 4px;
    font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
    font-size: 11px;
    font-weight: 600;
    white-space: nowrap;
    box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.5);
  `;
  overlay.appendChild(badge);

  function ensureOverlayAttached(): void {
    if (!document.body.contains(overlay)) {
      (document.body || document.documentElement).appendChild(overlay);
    }
  }

  function updateOverlay(el: HTMLElement | null, customLabel?: string, isSelected = false): void {
    if (!el || currentStatus === 'PAUSED' || currentStatus === 'STOPPED') {
      overlay.style.display = 'none';
      return;
    }

    ensureOverlayAttached();
    const rect = el.getBoundingClientRect();
    if (rect.width === 0 && rect.height === 0) {
      overlay.style.display = 'none';
      return;
    }

    overlay.style.display = 'block';
    overlay.style.top = `${rect.top}px`;
    overlay.style.left = `${rect.left}px`;
    overlay.style.width = `${rect.width}px`;
    overlay.style.height = `${rect.height}px`;

    if (isSelected) {
      overlay.style.borderColor = '#10b981';
      overlay.style.backgroundColor = 'rgba(16, 185, 129, 0.2)';
      overlay.style.boxShadow = '0 0 14px rgba(16, 185, 129, 0.5)';
      badge.style.borderColor = '#10b981';
      badge.style.color = '#6ee7b7';
    } else {
      overlay.style.borderColor = '#06b6d4';
      overlay.style.backgroundColor = 'rgba(6, 182, 212, 0.15)';
      overlay.style.boxShadow = '0 0 12px rgba(6, 182, 212, 0.4)';
      badge.style.borderColor = '#06b6d4';
      badge.style.color = '#67e8f9';
    }

    badge.textContent = customLabel || getElementSummary(el);
  }

  // 2. Initialize In-Page Floating HUD
  const hud = new SpyHud({
    onPause: () => {
      currentStatus = 'PAUSED';
      updateOverlay(null);
      hud.updateState('PAUSED', undefined, undefined, 'Inspection paused');
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'SPY_PAUSE' });
      }
    },
    onResume: () => {
      currentStatus = 'INSPECTING';
      hud.updateState('INSPECTING', undefined, undefined, 'Inspection resumed');
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'SPY_RESUME' });
      }
    },
    onClearSelection: () => {
      selectedElement = null;
      currentStatus = 'INSPECTING';
      updateOverlay(null);
      hud.updateState('INSPECTING', '', '', 'Selection cleared. Click another element.');
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'SPY_CLEAR_SELECTION' });
      }
    },
    onClose: () => {
      teardown();
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'SPY_STOP' });
      }
    },
  });

  hud.mount();

  // 3. Safe Element Summary for Overlay Badge
  function getElementSummary(el: HTMLElement): string {
    const tag = el.tagName.toLowerCase();
    let label = tag;
    if (el.id) {
      label += `#${el.id}`;
    } else if (el.className && typeof el.className === 'string') {
      const cls = el.className.trim().split(/\s+/).slice(0, 2).join('.');
      if (cls && !cls.includes(':')) {
        label += `.${cls}`;
      }
    }
    return label;
  }

  // 4. User Interaction Event Listeners


  // Throttled mouse move for hover tracking
  const onMouseMove = (e: MouseEvent): void => {
    if (currentStatus !== 'INSPECTING') return;

    const now = Date.now();
    if (now - lastMoveTime < SPY_THROTTLE_DELAY_MS) return;
    lastMoveTime = now;

    const { target } = resolveDeepestEventTarget(e);
    if (!target) return;

    // Ignore overlay, HUD, and internal extension elements
    if (
      target === overlay ||
      overlay.contains(target) ||
      target.closest('#openautomate-spy-hud-host') ||
      target.closest('[data-openautomate-hud]')
    ) {
      return;
    }

    if (target !== hoveredElement) {
      hoveredElement = target;
      updateOverlay(target, undefined, false);
    }
  };

  // Capturing click listener to intercept element selection
  const onClickCapture = (e: MouseEvent): void => {
    if (currentStatus !== 'INSPECTING') return;

    const { target, blockedByClosedShadow } = resolveDeepestEventTarget(e);
    if (!target) return;

    if (blockedByClosedShadow) {
      e.preventDefault();
      e.stopPropagation();
      e.stopImmediatePropagation();
      hud.updateState(
        'ELEMENT_SELECTED',
        `<${target.tagName.toLowerCase()}> (closed ShadowRoot)`,
        '',
        'Closed ShadowRoot cannot be inspected per W3C web standards.'
      );
      return;
    }

    // Ignore clicks inside the Floating HUD
    if (
      target === overlay ||
      overlay.contains(target) ||
      target.closest('#openautomate-spy-hud-host') ||
      target.closest('[data-openautomate-hud]')
    ) {
      return;
    }

    // Intercept click: prevent target page links, buttons, or form submissions
    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();

    selectedElement = target;
    currentStatus = 'ELEMENT_SELECTED';

    // Extract safe metadata and candidates
    const metadata = extractMetadata(target);
    const candidates = generateLocatorCandidates(target, metadata);
    const suggestedName = suggestObjectName(metadata);
    const summary = getElementSummary(target);
    const archLabel = metadata.archetype && metadata.archetype !== 'STANDARD' ? `[${metadata.archetype}] ` : '';

    // Update overlay & HUD
    updateOverlay(target, `✓ ${archLabel}${suggestedName} (${summary})`, true);
    hud.updateState(
      'ELEMENT_SELECTED',
      summary,
      suggestedName,
      'Element captured! Sent to OpenAutomate.',
      metadata.archetype,
      metadata.interactionCapabilities
    );

    // Dispatch element selected to service worker
    if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage && chrome.runtime?.id) {
      try {
        chrome.runtime.sendMessage({
          type: 'SPY_ELEMENT_SELECTED',
          payload: {
            timestamp: Date.now(),
            metadata,
            candidates,
            suggestedName,
          },
        });
      } catch (err: unknown) {
        const errMsg = err instanceof Error ? err.message : String(err);
        if (!errMsg.includes('Extension context invalidated')) {
          console.error('[OpenAutomate Extension] Failed to send SPY_ELEMENT_SELECTED:', err);
        }
      }
    }
  };

  // Esc key to cancel inspection
  const onKeyDown = (e: KeyboardEvent): void => {
    if (e.key === 'Escape' && currentStatus === 'INSPECTING') {
      teardown();
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'SPY_STOP' });
      }
    }
  };

  document.addEventListener('mousemove', onMouseMove, true);
  document.addEventListener('click', onClickCapture, true);
  document.addEventListener('keydown', onKeyDown, true);

  // 8. Service Worker Message Listener
  const onRuntimeMessage = (message: unknown, _sender: unknown, sendResponse: (res: any) => void) => {
    const msg = message as { type?: string; payload?: any };
    if (!msg || typeof msg !== 'object') return;

    if (msg.type === 'SPY_VALIDATE_LOCATOR') {
      const payload = msg.payload as { strategy: CanonicalLocatorStrategy; value: string };
      if (!payload || !payload.strategy || !payload.value) {
        sendResponse({ success: false, error: 'Malformed locator validation request' });
        return;
      }

      const result = evaluateSelectorMatch(payload.strategy, payload.value, selectedElement);

      // Temporarily highlight matched elements if any
      if (result.isValid && result.matchCount > 0) {
        try {
          let firstMatch: HTMLElement | null = null;
          if (payload.strategy === 'XPATH' || payload.value.startsWith('//')) {
            const xp = payload.value.startsWith('xpath=') ? payload.value.substring(6) : payload.value;
            const res = document.evaluate(xp, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null);
            firstMatch = res.singleNodeValue as HTMLElement | null;
          } else {
            firstMatch = document.querySelector(payload.value) as HTMLElement | null;
          }
          if (firstMatch && firstMatch !== selectedElement) {
            updateOverlay(firstMatch, `Match (${result.matchCount})`, false);
          }
        } catch {}
      }

      sendResponse({ success: true, data: result });
      return true;
    }

    if (msg.type === 'SPY_STATE_UPDATE') {
      currentStatus = msg.payload?.status || currentStatus;
      if (currentStatus === 'INSPECTING' && !selectedElement) {
        updateOverlay(null);
      }
      hud.updateState(currentStatus, undefined, undefined, msg.payload?.message);
      sendResponse({ success: true });
      return;
    }

    if (msg.type === 'SPY_CLEAR_SELECTION') {
      selectedElement = null;
      currentStatus = 'INSPECTING';
      updateOverlay(null);
      hud.updateState('INSPECTING', '', '');
      sendResponse({ success: true });
      return;
    }

    if (msg.type === 'SPY_STOP' || msg.type === 'SPY_TEARDOWN') {
      teardown();
      sendResponse({ success: true });
      return;
    }
  };

  if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage) {
    chrome.runtime.onMessage.addListener(onRuntimeMessage);
  }

  // 9. Teardown & Cleanup
  function teardown(): void {
    currentStatus = 'STOPPED';

    document.removeEventListener('mousemove', onMouseMove, true);
    document.removeEventListener('click', onClickCapture, true);
    document.removeEventListener('keydown', onKeyDown, true);

    if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage) {
      chrome.runtime.onMessage.removeListener(onRuntimeMessage);
    }

    if (overlay.parentNode) {
      overlay.parentNode.removeChild(overlay);
    }

    hud.unmount();

    delete win.__openautomate_spy_agent_initialized;
    delete win.__openautomate_spy_teardown;
    console.info('[OpenAutomate Extension] Object Spy Agent torn down cleanly.');
  }

  win.__openautomate_spy_teardown = teardown;
})();


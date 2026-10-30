/**
 * OpenAutomate Browser Extension — Web Recorder Agent (Phase E3)
 *
 * Injected into target web pages being recorded.
 * Observes user interactions, extracts 8-strategy locator candidates,
 * debounces and coalesces text input, scrubs sensitive values,
 * and maintains the in-page Floating Recorder HUD.
 */

import {
  INPUT_DEBOUNCE_DELAY_MS,
  MAX_INPUT_TEXT_LENGTH,
  SENSITIVE_FIELD_REGEX,
} from '../common/constants';
import type {
  LocatorCandidate,
  RecordedStepItem,
  RecordingStatus,
} from '../common/types';
import { RecorderHud } from './recorder-hud';

(() => {
  // Prevent duplicate agent initialization on client-side routing or reinjection
  const win = window as unknown as { __openautomate_recorder_agent_initialized?: boolean };
  if (win.__openautomate_recorder_agent_initialized) {
    return;
  }
  win.__openautomate_recorder_agent_initialized = true;

  console.info('[OpenAutomate Extension] Recorder Agent initializing on', window.location.href);

  let currentStatus: RecordingStatus = 'RECORDING';
  let stepCount = 0;
  let activeField: {
    element: HTMLElement;
    currentValue: string;
    isSensitive: boolean;
    hasCommitted: boolean;
    lastReportedValue: string | null;
  } | null = null;
  let debounceTimeout: number | null = null;
  let lastSubmitButtonClickTime = 0;
  let lastSubmitButtonElement: HTMLElement | null = null;

  function computeElementSignature(el: HTMLElement | null): string {
    if (!el) return '';
    const tag = el.tagName.toLowerCase();
    const id = el.id || '';
    const name = el.getAttribute('name') || '';
    const type = el.getAttribute('type') || '';
    const testId = el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-cy') || '';
    return `${tag}:${id}:${name}:${type}:${testId}`;
  }

  // 1. Initialize Floating HUD
  const hud = new RecorderHud({
    onPause: () => {
      flushActiveField(true);
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'RECORDER_PAUSE' });
      }
    },
    onResume: () => {
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'RECORDER_RESUME' });
      }
    },
    onStop: () => {
      flushActiveField(true);
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'RECORDER_STOP' });
      }
    },
    onDiscard: () => {
      flushActiveField(true);
      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        chrome.runtime.sendMessage({ type: 'RECORDER_DISCARD' });
      }
    },
  });

  hud.mount();

  // 2. Sensitive Field Heuristics
  function isSensitiveField(el: Element | null): boolean {
    if (!el) return false;
    const type = (el.getAttribute('type') || '').toLowerCase();
    if (type === 'password' || type === 'hidden' || type === 'file') return true;

    const autocomplete = (el.getAttribute('autocomplete') || '').toLowerCase();
    if (
      autocomplete.includes('password') ||
      autocomplete.includes('cc-') ||
      autocomplete.includes('cvc') ||
      autocomplete.includes('current-password') ||
      autocomplete.includes('new-password') ||
      autocomplete.includes('one-time-code')
    ) {
      return true;
    }

    const name = (el.getAttribute('name') || '').toLowerCase();
    const id = (el.getAttribute('id') || '').toLowerCase();
    const ariaLabel = (el.getAttribute('aria-label') || '').toLowerCase();
    const placeholder = (el.getAttribute('placeholder') || '').toLowerCase();

    return SENSITIVE_FIELD_REGEX.test(`${name} ${id} ${ariaLabel} ${placeholder}`);
  }

  // 3. Multi-Strategy Locator Generation (8 Canonical Strategies)
  function escapeXPathAttr(value: string): string {
    if (!value) return "''";
    if (!value.includes("'")) return `'${value}'`;
    if (!value.includes('"')) return `"${value}"`;
    const parts = value.split("'").map((p) => `'${p}'`);
    return `concat(${parts.join(', "\'", ')})`;
  }

  function computeXPath(el: Element): string {
    if (!el || el.nodeType !== Node.ELEMENT_NODE) return '';
    const tag = el.tagName.toLowerCase();

    if (el.id) {
      return `//${tag}[@id=${escapeXPathAttr(el.id)}]`;
    }

    const testId = el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-cy');
    if (testId) {
      return `//${tag}[@data-testid=${escapeXPathAttr(testId)}]`;
    }

    const name = el.getAttribute('name');
    if (name) {
      return `//${tag}[@name=${escapeXPathAttr(name)}]`;
    }

    // Hierarchical path fallback
    const parts: string[] = [];
    let curr: Node | null = el;
    while (curr && curr.nodeType === Node.ELEMENT_NODE) {
      const elem = curr as Element;
      let index = 1;
      let sibling = elem.previousElementSibling;
      while (sibling) {
        if (sibling.tagName === elem.tagName) {
          index++;
        }
        sibling = sibling.previousElementSibling;
      }
      const curTag = elem.tagName.toLowerCase();
      parts.unshift(index > 1 ? `${curTag}[${index}]` : curTag);
      curr = elem.parentElement;
      if (curr && (curr as Element).tagName?.toLowerCase() === 'body') {
        break;
      }
    }
    return `//${parts.join('/')}`;
  }

  function computeCssSelector(el: Element): string {
    if (!el || el.nodeType !== Node.ELEMENT_NODE) return '';
    const tag = el.tagName.toLowerCase();

    if (el.id) {
      return `#${CSS.escape(el.id)}`;
    }

    const testId = el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-cy');
    if (testId) {
      return `[data-testid="${CSS.escape(testId)}"]`;
    }

    let sel = tag;
    const name = el.getAttribute('name');
    if (name) {
      sel += `[name="${CSS.escape(name)}"]`;
      try {
        if (document.querySelectorAll(sel).length === 1) return sel;
      } catch {}
    }

    if (el.className && typeof el.className === 'string') {
      const classes = el.className.trim().split(/\s+/).filter(Boolean).slice(0, 2);
      if (classes.length > 0) {
        const classSel = sel + '.' + classes.map((c) => CSS.escape(c)).join('.');
        try {
          if (document.querySelectorAll(classSel).length === 1) return classSel;
        } catch {}
      }
    }

    // E4-R1-C (LOC-05): Construct a valid hierarchical CSS selector path instead of returning XPath
    const path: string[] = [];
    let current: Element | null = el;
    while (current && current !== document.body && current !== document.documentElement) {
      let selector = current.tagName.toLowerCase();
      if (current.id) {
        selector += `#${CSS.escape(current.id)}`;
        path.unshift(selector);
        break;
      }
      const parent: Element | null = current.parentElement;
      if (parent) {
        const currentTag = current.tagName;
        const siblings = Array.from(parent.children).filter((c) => c.tagName === currentTag);
        if (siblings.length > 1) {
          const index = siblings.indexOf(current) + 1;
          selector += `:nth-of-type(${index})`;
        }
      }
      path.unshift(selector);
      current = parent;
    }

    if (path.length > 0) {
      return path.join(' > ');
    }

    return tag;
  }

  function generateLocatorCandidates(el: HTMLElement): LocatorCandidate[] {
    const candidates: LocatorCandidate[] = [];

    // Strategy 1: TEST_ID
    const testId =
      el.getAttribute('data-testid') ||
      el.getAttribute('data-test') ||
      el.getAttribute('data-test-id') ||
      el.getAttribute('data-automation-id') ||
      el.getAttribute('data-qa') ||
      el.getAttribute('data-cy');
    if (testId) {
      candidates.push({ strategy: 'TEST_ID', value: `[data-testid="${testId}"]`, score: 100 });
    }

    // Strategy 2: ROLE
    let role = el.getAttribute('role') || '';
    if (!role) {
      const tag = el.tagName.toLowerCase();
      if (tag === 'button') role = 'button';
      else if (tag === 'a' && el.hasAttribute('href')) role = 'link';
      else if (tag === 'select') role = 'combobox';
      else if (tag === 'input') {
        const type = (el.getAttribute('type') || 'text').toLowerCase();
        if (type === 'checkbox') role = 'checkbox';
        else if (type === 'radio') role = 'radio';
        else if (type === 'button' || type === 'submit') role = 'button';
        else role = 'textbox';
      }
    }
    const accessibleName = el.getAttribute('aria-label') || (el.innerText || el.textContent || '').trim().slice(0, 40);
    if (role && accessibleName) {
      candidates.push({ strategy: 'ROLE', value: `${role}[name="${accessibleName}"]`, score: 90 });
    }

    // Strategy 3: LABEL
    let labelText = '';
    if (el.id) {
      const labelEl = document.querySelector(`label[for="${el.id}"]`);
      if (labelEl) labelText = (labelEl.textContent || '').trim();
    }
    if (!labelText && el.closest('label')) {
      labelText = (el.closest('label')?.textContent || '').trim();
    }
    if (labelText) {
      candidates.push({ strategy: 'LABEL', value: labelText.slice(0, 60), score: 85 });
    }

    // Strategy 4: PLACEHOLDER
    const placeholder = el.getAttribute('placeholder');
    if (placeholder) {
      candidates.push({ strategy: 'PLACEHOLDER', value: placeholder, score: 80 });
    }

    // Strategy 5: TEXT
    const text = (el.innerText || el.textContent || '').trim();
    if (text && text.length > 0 && text.length < 50 && !text.includes('\n')) {
      candidates.push({ strategy: 'TEXT', value: text, score: 75 });
    }

    // Strategy 6: ALT_TEXT
    const altText = el.getAttribute('alt') || el.getAttribute('title');
    if (altText) {
      candidates.push({ strategy: 'ALT_TEXT', value: altText, score: 70 });
    }

    // Strategy 7: CSS
    const cssSel = computeCssSelector(el);
    if (cssSel) {
      candidates.push({ strategy: 'CSS', value: cssSel, score: 60 });
    }

    // Strategy 8: XPATH
    const xpath = computeXPath(el);
    if (xpath) {
      candidates.push({ strategy: 'XPATH', value: xpath, score: 50 });
    }

    return candidates;
  }

  function getTargetDescription(el: HTMLElement): string {
    const tag = el.tagName.toLowerCase();
    const text = (el.innerText || el.textContent || '').trim().slice(0, 30);
    const label = el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.getAttribute('name') || el.id;
    if (text) return `${tag}: "${text}"`;
    if (label) return `${tag} [${label}]`;
    return tag;
  }

  // 4. Dispatch Event to Service Worker
  function dispatchRecordedAction(
    action: string,
    el: HTMLElement | null,
    textValue?: string,
    isSensitive: boolean = false,
    extra?: {
      optionValue?: string;
      optionLabel?: string;
      key?: string;
      submitter?: RecordedStepItem['submitter'];
    }
  ): void {
    if (currentStatus !== 'RECORDING') {
      return;
    }

    try {
      const locators = el ? generateLocatorCandidates(el) : [];
      const description = el ? getTargetDescription(el) : undefined;

      // Strict privacy scrub: sensitive fields MUST NEVER have textValue in payload
      const safeText = isSensitive ? '' : (textValue ? textValue.slice(0, MAX_INPUT_TEXT_LENGTH) : undefined);
      // Sensitive fields must always be SET_TEXT, never CLEAR_TEXT
      const safeAction = isSensitive ? 'SET_TEXT' : action;
      const eventId = 'evt_' + Date.now() + '_' + Math.random().toString(36).slice(2, 9);
      const elementSignature = el ? computeElementSignature(el) : undefined;

      const stepPayload: Partial<RecordedStepItem> = {
        id: eventId,
        action: safeAction,
        locators,
        targetDescription: description,
        targetUrl: window.location.href,
        elementSignature,
        textValue: safeText,
        optionValue: extra?.optionValue,
        optionLabel: extra?.optionLabel,
        key: extra?.key,
        submitter: extra?.submitter,
        isSensitive,
        timestamp: Date.now(),
      };

      if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
        if (!chrome.runtime?.id) return;
        chrome.runtime.sendMessage(
          {
            type: 'RECORDER_EVENT',
            payload: stepPayload,
          },
          (response) => {
            if (chrome.runtime?.lastError) {
              const lastErr = chrome.runtime.lastError.message || '';
              if (!lastErr.includes('Extension context invalidated')) {
                console.warn('[OpenAutomate Extension] Error sending RECORDER_EVENT:', lastErr);
              }
              return;
            }
            if (response && response.success) {
              stepCount = response.stepCount || stepCount + 1;
              hud.updateState(currentStatus, stepCount, isSensitive ? 'Sensitive input masked' : `Action: ${safeAction}`);
            }
          }
        );
      }
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : String(err);
      if (!errMsg.includes('Extension context invalidated')) {
        console.error('[OpenAutomate Extension] Exception during dispatchRecordedAction:', err);
      }
    }
  }

  // 5. Input Coalescing and Flushing
  function flushActiveField(reset = false): void {
    if (debounceTimeout) {
      clearTimeout(debounceTimeout);
      debounceTimeout = null;
    }

    if (activeField && activeField.element) {
      const el = activeField.element as HTMLInputElement;
      const isSensitive = activeField.isSensitive;
      const currentVal = isSensitive ? '' : (el.value != null ? String(el.value) : '');
      activeField.currentValue = currentVal;

      if (!activeField.hasCommitted || activeField.lastReportedValue !== currentVal) {
        activeField.lastReportedValue = currentVal;
        activeField.hasCommitted = true;

        const action = isSensitive ? 'SET_TEXT' : (currentVal.length === 0 ? 'CLEAR_TEXT' : 'SET_TEXT');
        dispatchRecordedAction(action, el, currentVal, isSensitive);
      }

      if (reset) {
        activeField = null;
      }
    }
  }

  // 6. User Interaction Event Listeners

  // Click Interception
  document.addEventListener(
    'click',
    (e: MouseEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.closest) return;

      // Ignore interactions inside the Floating HUD
      if (target.closest('#openautomate-recorder-hud-host') || target.closest('[data-openautomate-hud]')) {
        return;
      }

      // Flush pending text inputs before recording click
      if (activeField && activeField.element) {
        flushActiveField(true);
      }

      // Check if target is a text input/textarea; clicks on text fields are handled by focus/input
      const tag = target.tagName ? target.tagName.toLowerCase() : '';
      if (tag === 'textarea') return;
      if (tag === 'input') {
        const type = (target.getAttribute('type') || 'text').toLowerCase();
        if (!['button', 'submit', 'checkbox', 'radio', 'image'].includes(type)) {
          return;
        }
      }

      // Ignore clicks on labels targeting text inputs
      if (tag === 'label' || target.closest('label')) {
        const label = (tag === 'label' ? target : target.closest('label')) as HTMLLabelElement;
        const boundInput = label.htmlFor
          ? document.getElementById(label.htmlFor)
          : label.querySelector('input, textarea');
        if (boundInput) {
          const inputTag = boundInput.tagName.toLowerCase();
          const inputType = (boundInput.getAttribute('type') || 'text').toLowerCase();
          if (inputTag === 'textarea' || !['button', 'submit', 'checkbox', 'radio'].includes(inputType)) {
            return;
          }
        }
      }

      // Interactive element resolution
      const interactiveEl =
        (target.closest(
          'button, a, input[type="submit"], input[type="button"], input[type="checkbox"], input[type="radio"], select, [role="button"], [role="link"], [role="checkbox"], [role="radio"]'
        ) as HTMLElement) || target;

      const iTag = interactiveEl.tagName.toLowerCase();
      if (iTag === 'html' || iTag === 'body' || interactiveEl.isContentEditable) {
        return;
      }

      const iType = (interactiveEl.getAttribute('type') || '').toLowerCase();
      if (iTag === 'button' || iType === 'submit' || interactiveEl.closest('form')) {
        lastSubmitButtonClickTime = Date.now();
        lastSubmitButtonElement = interactiveEl;
      }

      dispatchRecordedAction('CLICK', interactiveEl);
    },
    true
  );

  // Focus Shifts: Flush Previous Active Field
  document.addEventListener(
    'focusin',
    (e: FocusEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (activeField && activeField.element && activeField.element !== target) {
        flushActiveField(true);
      }
    },
    true
  );

  // Text Inputs and Textareas
  document.addEventListener(
    'input',
    (e: Event) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLInputElement | null;
      if (!target || !target.tagName) return;

      // Ignore HUD inputs
      if (target.closest('#openautomate-recorder-hud-host')) return;

      const tag = target.tagName.toLowerCase();
      const type = (target.getAttribute('type') || 'text').toLowerCase();
      if (tag !== 'textarea' && (tag !== 'input' || ['button', 'submit', 'checkbox', 'radio', 'file'].includes(type))) {
        return;
      }

      if (activeField && activeField.element && activeField.element !== target) {
        flushActiveField(true);
      }

      const isSensitive = isSensitiveField(target);

      if (!activeField || activeField.element !== target) {
        activeField = {
          element: target,
          currentValue: isSensitive ? '' : (target.value || ''),
          isSensitive,
          hasCommitted: false,
          lastReportedValue: null,
        };
      } else {
        activeField.currentValue = isSensitive ? '' : (target.value || '');
      }

      if (debounceTimeout) {
        clearTimeout(debounceTimeout);
      }
      debounceTimeout = window.setTimeout(() => {
        flushActiveField(false);
      }, INPUT_DEBOUNCE_DELAY_MS);
    },
    true
  );

  // Dropdown / Select Option Selection & Checkbox/Radio Changes
  document.addEventListener(
    'change',
    (e: Event) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.tagName) return;
      if (target.closest('#openautomate-recorder-hud-host')) return;

      const tag = target.tagName.toLowerCase();
      if (tag === 'select') {
        const selectEl = target as HTMLSelectElement;
        const selectedOption = selectEl.options[selectEl.selectedIndex];
        const optVal = selectedOption ? selectedOption.value : '';
        const optLbl = selectedOption ? (selectedOption.text || '').trim() : '';
        dispatchRecordedAction('SELECT_OPTION', selectEl, undefined, false, {
          optionValue: optVal,
          optionLabel: optLbl,
        });
      } else if (activeField && activeField.element === target) {
        flushActiveField(false);
      }
    },
    true
  );

  // Enter Keydown Listener on Inputs & Textareas
  document.addEventListener(
    'keydown',
    (e: KeyboardEvent) => {
      if (currentStatus !== 'RECORDING') return;
      if (e.key !== 'Enter') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.tagName) return;
      if (target.closest('#openautomate-recorder-hud-host')) return;

      const tag = target.tagName.toLowerCase();
      if (tag !== 'input' && tag !== 'textarea') return;

      // Flush any pending debounced text first so input value is committed before keypress
      flushActiveField(true);

      dispatchRecordedAction('PRESS_KEY', target, undefined, false, { key: 'Enter' });
    },
    true
  );

  // Blur: Commit Field Immediately
  document.addEventListener(
    'blur',
    (e: FocusEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (activeField && activeField.element === target) {
        flushActiveField(true);
      }
    },
    true
  );

  // Form Submission
  document.addEventListener(
    'submit',
    (e: Event) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLFormElement | null;
      if (!target || !target.tagName) return;
      if (target.closest('#openautomate-recorder-hud-host')) return;

      // Disambiguate: Suppress duplicate SUBMIT if user explicitly clicked a submit button within the last 800ms
      if (Date.now() - lastSubmitButtonClickTime < 800) {
        console.debug('[OpenAutomate Extension] Suppressing duplicate SUBMIT event caused by recent submit button click.');
        return;
      }

      flushActiveField(true);

      let submitterInfo: RecordedStepItem['submitter'] | undefined = undefined;
      const submitEvent = e as SubmitEvent;
      const submitterEl = (submitEvent.submitter || document.activeElement) as HTMLElement | null;
      if (submitterEl && submitterEl !== target && submitterEl !== document.body) {
        submitterInfo = {
          tagName: submitterEl.tagName.toLowerCase(),
          id: submitterEl.id || undefined,
          name: submitterEl.getAttribute('name') || undefined,
          text: (submitterEl.innerText || submitterEl.textContent || '').trim().slice(0, 30) || undefined,
          locators: generateLocatorCandidates(submitterEl),
        };
      }

      dispatchRecordedAction('SUBMIT', target, undefined, false, { submitter: submitterInfo });
    },
    true
  );

  // Page Unload / Navigation Flush Guarantee
  window.addEventListener('beforeunload', () => {
    flushActiveField(true);
  });

  // 7. Background Message Listener (State Updates from Service Worker)
  if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage) {
    chrome.runtime.onMessage.addListener((message: unknown, _sender: unknown, sendResponse: (res: any) => void) => {
      const msg = message as { type?: string; payload?: any };
      if (!msg || typeof msg !== 'object') return;

      if (msg.type === 'RECORDER_FLUSH') {
        flushActiveField(true);
        if (typeof sendResponse === 'function') {
          sendResponse({ success: true, flushed: true });
        }
        return true;
      }

      if (msg.type === 'RECORDER_STATE_UPDATE') {
        currentStatus = msg.payload?.status || currentStatus;
        stepCount = msg.payload?.stepCount ?? stepCount;
        hud.updateState(currentStatus, stepCount, msg.payload?.message);
        if (currentStatus !== 'RECORDING') {
          flushActiveField(true);
        }
      }
    });

    // Query initial state from background
    chrome.runtime.sendMessage({ type: 'RECORDER_GET_STATE' }, (response) => {
      if (response && response.success && response.data) {
        currentStatus = response.data.status;
        stepCount = response.data.steps?.length || 0;
        hud.updateState(currentStatus, stepCount);
      }
    });
  }
})();


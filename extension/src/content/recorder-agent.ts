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
      optionValues?: string[];
      optionLabels?: string[];
      value?: any;
      key?: string;
      destinationLocators?: LocatorCandidate[];
      destinationTargetDescription?: string;
      destinationSuggestedObjectName?: string;
      direction?: string;
      amount?: number;
      deltaX?: number;
      deltaY?: number;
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
        optionValues: extra?.optionValues,
        optionLabels: extra?.optionLabels,
        value: extra?.value,
        key: extra?.key,
        destinationLocators: extra?.destinationLocators,
        destinationTargetDescription: extra?.destinationTargetDescription,
        destinationSuggestedObjectName: extra?.destinationSuggestedObjectName,
        direction: extra?.direction,
        amount: extra?.amount,
        deltaX: extra?.deltaX,
        deltaY: extra?.deltaY,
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

  function resolveInteractiveElement(target: HTMLElement): HTMLElement {
    const interactive = target.closest(
      'button, a, input[type="submit"], input[type="button"], input[type="checkbox"], input[type="radio"], select, [role="button"], [role="link"], [role="checkbox"], [role="radio"], [role="switch"], [role="treeitem"], [role="option"], [role="tab"], [role="menuitem"]'
    ) as HTMLElement | null;
    return interactive || target;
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
      const interactiveEl = resolveInteractiveElement(target);

      const iTag = interactiveEl.tagName.toLowerCase();
      if (iTag === 'html' || iTag === 'body' || interactiveEl.isContentEditable) {
        return;
      }

      const iType = (interactiveEl.getAttribute('type') || '').toLowerCase();

      // Suppress generic CLICK for select, checkbox, radio, range, color, date, time (handled semantically)
      if (iTag === 'select' || (iTag === 'input' && ['checkbox', 'radio', 'range', 'color', 'date', 'time', 'datetime-local'].includes(iType))) {
        return;
      }

      // Handle role="switch" and role="checkbox" toggle control
      const roleAttr = (interactiveEl.getAttribute('role') || '').toLowerCase();
      if (roleAttr === 'switch' || roleAttr === 'checkbox') {
        const isChecked = interactiveEl.getAttribute('aria-checked') === 'true';
        dispatchRecordedAction(isChecked ? 'UNCHECK' : 'CHECK', interactiveEl);
        return;
      }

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

  // Dropdown / Select Option Selection & Form Control Changes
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
        if (selectEl.multiple) {
          const selected = Array.from(selectEl.selectedOptions || []);
          const vals = selected.map((o) => o.value);
          const lbls = selected.map((o) => (o.text || '').trim());
          dispatchRecordedAction('SELECT_OPTION', selectEl, undefined, false, {
            optionValues: vals,
            optionLabels: lbls,
          });
        } else {
          const selectedOption = selectEl.options[selectEl.selectedIndex];
          const optVal = selectedOption ? selectedOption.value : '';
          const optLbl = selectedOption ? (selectedOption.text || '').trim() : '';
          dispatchRecordedAction('SELECT_OPTION', selectEl, undefined, false, {
            optionValue: optVal,
            optionLabel: optLbl,
          });
        }
        return;
      }

      const input = target as HTMLInputElement;
      const type = (input.getAttribute('type') || '').toLowerCase();

      // Checkbox
      if (tag === 'input' && type === 'checkbox') {
        dispatchRecordedAction(input.checked ? 'CHECK' : 'UNCHECK', input);
        return;
      }

      // Radio
      if (tag === 'input' && type === 'radio') {
        dispatchRecordedAction('SELECT_RADIO', input);
        return;
      }

      // Range slider
      if (tag === 'input' && type === 'range') {
        dispatchRecordedAction('SET_RANGE_VALUE', input, undefined, false, {
          value: parseFloat(input.value) || 0,
        });
        return;
      }

      // Color input
      if (tag === 'input' && type === 'color') {
        dispatchRecordedAction('SET_COLOR', input, undefined, false, {
          value: input.value,
        });
        return;
      }

      // Date / Time
      if (tag === 'input' && ['date', 'time', 'datetime-local'].includes(type)) {
        dispatchRecordedAction('SET_DATE_TIME', input, undefined, false, {
          value: input.value,
        });
        return;
      }

      // File Input (Phase 2 Direct DOM File Input)
      if (tag === 'input' && type === 'file') {
        const files = input.files;
        if (!files || files.length === 0) {
          dispatchRecordedAction('UPLOAD_FILE', input, undefined, false, { clear: true });
        } else if (files.length === 1) {
          // Do not fabricate project-relative paths or assume the local file exists in resources/
          dispatchRecordedAction('UPLOAD_FILE', input, undefined, false, {
            filePath: '',
            recordedFileName: files[0].name,
            unassociated: true,
          });
        } else {
          const names: string[] = [];
          for (let i = 0; i < files.length; i++) {
            names.push(files[i].name);
          }
          dispatchRecordedAction('UPLOAD_FILE', input, undefined, false, {
            filePaths: [],
            recordedFileNames: names,
            unassociated: true,
          });
        }
        return;
      }

      if (activeField && activeField.element === target) {
        flushActiveField(false);
      }
    },
    true
  );

  // Canonical Key & Command Key Detection
  const NON_PRINTABLE_COMMAND_KEYS = new Set([
    'Enter', 'Tab', 'Escape', 'Backspace', 'Delete', 'Insert',
    'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight',
    'Home', 'End', 'PageUp', 'PageDown',
    'F1', 'F2', 'F3', 'F4', 'F5', 'F6', 'F7', 'F8', 'F9', 'F10', 'F11', 'F12',
  ]);

  // Generalized Keydown & Keyboard Shortcut Listener
  document.addEventListener(
    'keydown',
    (e: KeyboardEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = (e.target as HTMLElement | null) || document.body;
      if (target.closest && target.closest('#openautomate-recorder-hud-host')) return;

      const isModifierKeyOnly = ['Control', 'Shift', 'Alt', 'Meta'].includes(e.key);
      if (isModifierKeyOnly) return;

      const hasModifier = e.ctrlKey || e.metaKey || (e.altKey && e.key.length > 1) || (e.shiftKey && e.key === 'Tab');

      if (hasModifier) {
        // Construct canonical modifier combination (e.g. Control+A, Shift+Tab)
        const mods: string[] = [];
        if (e.ctrlKey) mods.push('Control');
        if (e.altKey) mods.push('Alt');
        if (e.shiftKey) mods.push('Shift');
        if (e.metaKey) mods.push('Meta');

        let baseKey = e.key;
        if (baseKey.length === 1 && baseKey >= 'a' && baseKey <= 'z') {
          baseKey = baseKey.toUpperCase();
        }
        const canonicalCombo = [...mods, baseKey].join('+');

        flushActiveField(true);
        dispatchRecordedAction('PRESS_KEY', target !== document.body ? target : null, undefined, false, { key: canonicalCombo });
        return;
      }

      if (NON_PRINTABLE_COMMAND_KEYS.has(e.key)) {
        const tag = target.tagName ? target.tagName.toLowerCase() : '';
        const isTextInput = tag === 'input' || tag === 'textarea' || target.isContentEditable;

        // If Backspace/Delete occurs during active editing in an input, let input event coalesce the text
        if ((e.key === 'Backspace' || e.key === 'Delete') && isTextInput) {
          return;
        }

        // Flush pending typing before recording command key
        flushActiveField(true);
        dispatchRecordedAction('PRESS_KEY', target !== document.body ? target : null, undefined, false, { key: e.key });
      }
    },
    true
  );

  // Double Click Interception
  document.addEventListener(
    'dblclick',
    (e: MouseEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.closest || target.closest('#openautomate-recorder-hud-host')) return;

      flushActiveField(true);
      const interactiveEl = resolveInteractiveElement(target);

      dispatchRecordedAction('DOUBLE_CLICK', interactiveEl);
    },
    true
  );

  // Right Click (Context Menu) Interception
  document.addEventListener(
    'contextmenu',
    (e: MouseEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.closest || target.closest('#openautomate-recorder-hud-host')) return;

      flushActiveField(true);
      const interactiveEl = resolveInteractiveElement(target);

      dispatchRecordedAction('RIGHT_CLICK', interactiveEl);
    },
    true
  );

  // Drag and Drop (DRAG_TO) Capture
  let activeDragSourceElement: HTMLElement | null = null;

  document.addEventListener(
    'dragstart',
    (e: DragEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.closest || target.closest('#openautomate-recorder-hud-host')) return;
      activeDragSourceElement = target;
    },
    true
  );

  document.addEventListener(
    'drop',
    (e: DragEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const destTarget = e.target as HTMLElement | null;
      if (!destTarget || !destTarget.closest || destTarget.closest('#openautomate-recorder-hud-host')) {
        activeDragSourceElement = null;
        return;
      }
      if (activeDragSourceElement && activeDragSourceElement !== destTarget) {
        flushActiveField(true);
        const destLocators = generateLocatorCandidates(destTarget);
        const destDesc = getTargetDescription(destTarget);
        const destObjName = 'dest_' + (destTarget.id || destTarget.tagName.toLowerCase());

        dispatchRecordedAction('DRAG_TO', activeDragSourceElement, undefined, false, {
          destinationLocators: destLocators,
          destinationTargetDescription: destDesc,
          destinationSuggestedObjectName: destObjName,
        });
      }
      activeDragSourceElement = null;
    },
    true
  );

  // Meaningful Hover Detection (Debounced on menu/navigation trigger elements)
  let hoverTimeout: number | null = null;
  let hoveredCandidateEl: HTMLElement | null = null;

  document.addEventListener(
    'mouseover',
    (e: MouseEvent) => {
      if (currentStatus !== 'RECORDING') return;
      const target = e.target as HTMLElement | null;
      if (!target || !target.closest || target.closest('#openautomate-recorder-hud-host')) return;

      const hoverTriggerEl = target.closest(
        '[aria-haspopup], [data-hover-menu], [role="menuitem"], .dropdown-toggle, .has-dropdown, nav li'
      ) as HTMLElement | null;

      if (!hoverTriggerEl) {
        if (hoverTimeout) {
          clearTimeout(hoverTimeout);
          hoverTimeout = null;
        }
        hoveredCandidateEl = null;
        return;
      }

      if (hoveredCandidateEl === hoverTriggerEl) return;
      if (hoverTimeout) {
        clearTimeout(hoverTimeout);
      }
      hoveredCandidateEl = hoverTriggerEl;
      hoverTimeout = window.setTimeout(() => {
        if (currentStatus === 'RECORDING' && hoveredCandidateEl === hoverTriggerEl) {
          dispatchRecordedAction('HOVER', hoverTriggerEl);
        }
      }, 600);
    },
    true
  );

  document.addEventListener(
    'mouseout',
    () => {
      if (hoverTimeout) {
        clearTimeout(hoverTimeout);
        hoverTimeout = null;
      }
      hoveredCandidateEl = null;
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


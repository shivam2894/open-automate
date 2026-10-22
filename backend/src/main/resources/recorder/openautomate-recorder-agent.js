(() => {
  if (window.__openautomate_recorder_initialized) {
    return;
  }

  let isRecording = true;
  let stepCount = 0;
  let pendingInputTimeout = null;
  let lastInputElement = null;
  let lastInputValue = '';

  // Floating recorder status pill
  const banner = document.createElement('div');
  banner.id = '__openautomate_recorder_banner';
  banner.style.cssText = `
    position: fixed;
    top: 12px;
    right: 12px;
    z-index: 2147483647;
    background: rgba(15, 23, 42, 0.92);
    border: 1px solid rgba(239, 68, 68, 0.4);
    border-radius: 9999px;
    padding: 6px 14px;
    display: flex;
    align-items: center;
    gap: 8px;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    font-size: 11px;
    font-weight: 600;
    color: #f1f5f9;
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.4);
    backdrop-filter: blur(8px);
    user-select: none;
    pointer-events: none;
    transition: all 0.2s ease-in-out;
  `;

  const dot = document.createElement('span');
  dot.style.cssText = `
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background-color: #ef4444;
    box-shadow: 0 0 8px #ef4444;
    display: inline-block;
    animation: openautomate_pulse 1.5s infinite;
  `;

  const textLabel = document.createElement('span');
  textLabel.textContent = 'REC (0 steps)';

  banner.appendChild(dot);
  banner.appendChild(textLabel);

  function ensureBannerAttached() {
    if (document.head && !document.getElementById('__openautomate_recorder_style')) {
      const styleEl = document.createElement('style');
      styleEl.id = '__openautomate_recorder_style';
      styleEl.textContent = `
        @keyframes openautomate_pulse {
          0%, 100% { opacity: 1; transform: scale(1); }
          50% { opacity: 0.4; transform: scale(0.85); }
        }
      `;
      document.head.appendChild(styleEl);
    }
    if (document.body && !document.body.contains(banner)) {
      document.body.appendChild(banner);
    }
  }

  function updateBanner() {
    ensureBannerAttached();
    if (isRecording) {
      banner.style.borderColor = 'rgba(239, 68, 68, 0.4)';
      dot.style.backgroundColor = '#ef4444';
      dot.style.boxShadow = '0 0 8px #ef4444';
      dot.style.animation = 'openautomate_pulse 1.5s infinite';
      textLabel.textContent = `REC (${stepCount} step${stepCount === 1 ? '' : 's'})`;
    } else {
      banner.style.borderColor = 'rgba(245, 158, 11, 0.4)';
      dot.style.backgroundColor = '#f59e0b';
      dot.style.boxShadow = 'none';
      dot.style.animation = 'none';
      textLabel.textContent = `PAUSED (${stepCount} step${stepCount === 1 ? '' : 's'})`;
    }
  }

  function isSensitiveField(el) {
    if (!el) return false;
    const type = (el.getAttribute('type') || '').toLowerCase();
    if (type === 'password') return true;
    const autocomplete = (el.getAttribute('autocomplete') || '').toLowerCase();
    if (autocomplete.includes('password')) return true;
    const name = (el.getAttribute('name') || '').toLowerCase();
    const id = (el.getAttribute('id') || '').toLowerCase();
    return name.includes('password') || id.includes('password');
  }

  function extractMetadata(el) {
    if (!el) return null;

    let labelText = '';
    if (el.id) {
      const labelEl = document.querySelector(`label[for="${el.id}"]`);
      if (labelEl) labelText = (labelEl.innerText || labelEl.textContent || '').trim();
    }
    if (!labelText && el.closest('label')) {
      const clone = el.closest('label').cloneNode(true);
      if (clone.contains(clone.querySelector(el.tagName))) {
        clone.querySelector(el.tagName).remove();
      }
      labelText = (clone.innerText || clone.textContent || '').trim();
    }

    let role = el.getAttribute('role') || '';
    if (!role) {
      const tag = el.tagName.toLowerCase();
      if (tag === 'button') role = 'button';
      else if (tag === 'a' && el.hasAttribute('href')) role = 'link';
      else if (tag === 'input') {
        const type = (el.getAttribute('type') || 'text').toLowerCase();
        if (type === 'checkbox') role = 'checkbox';
        else if (type === 'radio') role = 'radio';
        else if (type === 'button' || type === 'submit') role = 'button';
        else role = 'textbox';
      } else if (tag === 'textarea') role = 'textbox';
      else if (tag === 'select') role = 'combobox';
      else if (['h1', 'h2', 'h3', 'h4', 'h5', 'h6'].includes(tag)) role = 'heading';
    }

    let testId = el.getAttribute('data-testid') ||
                   el.getAttribute('data-test') ||
                   el.getAttribute('data-test-id') ||
                   el.getAttribute('data-automation-id') ||
                   el.getAttribute('data-qa') ||
                   el.getAttribute('data-cy') || '';

    // If element has no testId, check if it contains or is contained in an element with testId
    if (!testId && el.querySelector) {
      const childWithTestId = el.querySelector('[data-testid], [data-test], [data-test-id], [data-automation-id], [data-qa], [data-cy]');
      if (childWithTestId) {
        testId = childWithTestId.getAttribute('data-testid') ||
                 childWithTestId.getAttribute('data-test') ||
                 childWithTestId.getAttribute('data-test-id') ||
                 childWithTestId.getAttribute('data-automation-id') ||
                 childWithTestId.getAttribute('data-qa') ||
                 childWithTestId.getAttribute('data-cy') || '';
      }
    }
    if (!testId && el.closest) {
      const parentWithTestId = el.closest('[data-testid], [data-test], [data-test-id], [data-automation-id], [data-qa], [data-cy]');
      if (parentWithTestId) {
        testId = parentWithTestId.getAttribute('data-testid') ||
                 parentWithTestId.getAttribute('data-test') ||
                 parentWithTestId.getAttribute('data-test-id') ||
                 parentWithTestId.getAttribute('data-automation-id') ||
                 parentWithTestId.getAttribute('data-qa') ||
                 parentWithTestId.getAttribute('data-cy') || '';
      }
    }

    // Sensitive values must NEVER be captured or persisted
    let val = '';
    if (!isSensitiveField(el)) {
      if (typeof el.value === 'string') {
        val = el.value;
      }
    }

    return {
      tagName: el.tagName.toLowerCase(),
      id: el.id || '',
      name: el.getAttribute('name') || '',
      type: el.getAttribute('type') || '',
      value: val,
      placeholder: el.getAttribute('placeholder') || '',
      title: el.getAttribute('title') || '',
      alt: el.getAttribute('alt') || '',
      testId: testId,
      role: role,
      ariaLabel: el.getAttribute('aria-label') || '',
      ariaLabelledBy: el.getAttribute('aria-labelledby') || '',
      labelText: labelText,
      innerText: (el.innerText || el.textContent || '').trim().slice(0, 100),
      className: el.className && typeof el.className === 'string' ? el.className.trim() : '',
      visible: true,
      enabled: !el.disabled,
      xpath: computeXPath(el),
      cssSelector: computeCssSelector(el)
    };
  }

  function escapeXPathAttr(value) {
    if (!value) return "''";
    if (!value.includes("'")) return `'${value}'`;
    if (!value.includes('"')) return `"${value}"`;
    const parts = value.split("'").map(p => `'${p}'`);
    return `concat(${parts.join(', "\'", ')})`;
  }

  function computeXPath(el) {
    if (!el || el.nodeType !== Node.ELEMENT_NODE) return '';
    if (el.id) {
      return `//${el.tagName.toLowerCase()}[@id=${escapeXPathAttr(el.id)}]`;
    }
    const testIdAttr = el.hasAttribute('data-testid') ? 'data-testid' :
                       el.hasAttribute('data-test') ? 'data-test' :
                       el.hasAttribute('data-test-id') ? 'data-test-id' :
                       el.hasAttribute('data-automation-id') ? 'data-automation-id' :
                       el.hasAttribute('data-qa') ? 'data-qa' :
                       el.hasAttribute('data-cy') ? 'data-cy' : null;
    if (testIdAttr) {
      return `//${el.tagName.toLowerCase()}[@${testIdAttr}=${escapeXPathAttr(el.getAttribute(testIdAttr))}]`;
    }
    if (el.name) {
      return `//${el.tagName.toLowerCase()}[@name=${escapeXPathAttr(el.name)}]`;
    }
    const parts = [];
    let curr = el;
    while (curr && curr.nodeType === Node.ELEMENT_NODE) {
      let index = 1;
      let sibling = curr.previousSibling;
      while (sibling) {
        if (sibling.nodeType === Node.ELEMENT_NODE && sibling.tagName === curr.tagName) {
          index++;
        }
        sibling = sibling.previousSibling;
      }
      const tag = curr.tagName.toLowerCase();
      parts.unshift(index > 1 ? `${tag}[${index}]` : tag);
      curr = curr.parentNode;
      if (curr && curr.tagName && curr.tagName.toLowerCase() === 'body') {
        break;
      }
    }
    return `//${parts.join('/')}`;
  }

  function computeCssSelector(el) {
    if (!el || el.nodeType !== Node.ELEMENT_NODE) return '';
    if (el.id) {
      return `#${CSS.escape(el.id)}`;
    }
    const testIdAttr = el.hasAttribute('data-testid') ? 'data-testid' :
                       el.hasAttribute('data-test') ? 'data-test' :
                       el.hasAttribute('data-test-id') ? 'data-test-id' :
                       el.hasAttribute('data-automation-id') ? 'data-automation-id' :
                       el.hasAttribute('data-qa') ? 'data-qa' :
                       el.hasAttribute('data-cy') ? 'data-cy' : null;
    if (testIdAttr) {
      return `[${testIdAttr}="${CSS.escape(el.getAttribute(testIdAttr))}"]`;
    }
    let sel = el.tagName.toLowerCase();
    if (el.name) {
      sel += `[name="${CSS.escape(el.name)}"]`;
      try {
        if (document.querySelectorAll(sel).length === 1) return sel;
      } catch (e) {}
    }
    if (el.className && typeof el.className === 'string') {
      const classes = el.className.trim().split(/\s+/).filter(Boolean).slice(0, 2);
      if (classes.length > 0) {
        const classSel = sel + '.' + classes.map(c => CSS.escape(c)).join('.');
        try {
          if (document.querySelectorAll(classSel).length === 1) return classSel;
        } catch (e) {}
      }
    }

    // Contextual ancestor traversal to build a unique selector for repeated elements
    try {
      let path = [];
      let curr = el;
      while (curr && curr.nodeType === Node.ELEMENT_NODE && curr.tagName.toLowerCase() !== 'html' && curr.tagName.toLowerCase() !== 'body') {
        let step = curr.tagName.toLowerCase();
        if (curr.id) {
          path.unshift(`#${CSS.escape(curr.id)}`);
          break;
        }
        const tid = curr.getAttribute('data-testid') || curr.getAttribute('data-test') || curr.getAttribute('data-test-id');
        if (tid) {
          path.unshift(`[data-test="${CSS.escape(tid)}"]`);
          break;
        }
        let parent = curr.parentNode;
        if (parent && parent.children) {
          let siblings = Array.from(parent.children).filter(c => c.tagName === curr.tagName);
          if (siblings.length > 1) {
            let idx = siblings.indexOf(curr) + 1;
            step += `:nth-of-type(${idx})`;
          }
        }
        path.unshift(step);
        curr = curr.parentNode;
        if (path.length >= 4) break;
      }
      if (path.length > 0) {
        const fullSel = path.join(' > ');
        if (document.querySelectorAll(fullSel).length === 1) {
          return fullSel;
        }
      }
    } catch (e) {}

    return computeXPath(el);
  }

  function getNextSequence() {
    let seq = 1;
    try {
      const stored = window.sessionStorage.getItem('__openautomate_recorder_seq');
      if (stored) {
        const parsed = parseInt(stored, 10);
        if (!isNaN(parsed) && parsed > 0) {
          seq = parsed + 1;
        }
      }
    } catch (e) {
      try {
        const val = parseInt(window.name, 10);
        if (!isNaN(val) && val > 0) seq = val + 1;
      } catch (e2) {}
    }
    try {
      window.sessionStorage.setItem('__openautomate_recorder_seq', String(seq));
    } catch (e) {
      try { window.name = String(seq); } catch (e2) {}
    }
    return seq;
  }

  let activeField = null; // { element, currentValue, isSensitive, hasCommitted, lastReportedValue }
  let debounceTimeout = null;

  function sendEventToBackend(payload) {
    payload.eventId = 'evt_' + Date.now() + '_' + Math.random().toString(36).slice(2, 9);
    payload.sequence = getNextSequence();
    payload.timestamp = Date.now();
    const payloadStr = JSON.stringify(payload);

    // 1. Direct HTTP POST dispatch to local backend (sub-millisecond latency, bypasses Playwright event loop buffering)
    if (window.__OPENAUTOMATE_CONFIG__ && window.__OPENAUTOMATE_CONFIG__.eventsUrl) {
      try {
        fetch(window.__OPENAUTOMATE_CONFIG__.eventsUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: payloadStr,
          mode: 'cors'
        }).catch(() => {});
      } catch (e) {}
    }

    // 2. Playwright exposed function binding fallback
    if (typeof window.__openautomate_recorder_event === 'function') {
      try {
        window.__openautomate_recorder_event(payloadStr);
      } catch (err) {
        console.warn('OpenAutomate Recorder: Failed to dispatch event to backend', err);
      }
    } else {
      setTimeout(() => {
        if (typeof window.__openautomate_recorder_event === 'function') {
          try {
            window.__openautomate_recorder_event(payloadStr);
          } catch (err) {
            console.warn('OpenAutomate Recorder: Failed to dispatch event to backend on retry', err);
          }
        }
      }, 50);
    }
  }

  function flushActiveField(resetField = false) {
    if (debounceTimeout) {
      clearTimeout(debounceTimeout);
      debounceTimeout = null;
    }
    if (activeField && activeField.element) {
      const el = activeField.element;
      const isSensitive = activeField.isSensitive;
      const currentVal = isSensitive ? '' : (el.value != null ? String(el.value) : '');
      activeField.currentValue = currentVal;

      // Emit if never committed, or if current value changed since last reported
      if (!activeField.hasCommitted || activeField.lastReportedValue !== currentVal) {
        activeField.lastReportedValue = currentVal;
        activeField.hasCommitted = true;
        const metadata = extractMetadata(el);
        sendEventToBackend({
          type: 'TEXT_INPUT',
          text: currentVal,
          isSensitive: isSensitive,
          metadata: metadata
        });
      }

      if (resetField) {
        activeField = null;
      }
    }
  }

  // Intercept clicks on interactive elements
  document.addEventListener('click', (e) => {
    if (!isRecording) return;
    const target = e.target;
    if (!target || !target.closest) return;

    // Ignore clicks on recorder overlay banner
    if (target.closest('#__openautomate_recorder_banner')) {
      return;
    }

    // Flush any active text input on previous fields BEFORE dispatching or ignoring the click
    if (activeField && activeField.element) {
      flushActiveField(true);
    }

    // Check if clicked element is or targets a text input/textarea
    const tag = target.tagName ? target.tagName.toLowerCase() : '';
    if (tag === 'label' || target.closest('label')) {
      const label = tag === 'label' ? target : target.closest('label');
      let boundInput = null;
      if (label.htmlFor) {
        boundInput = document.getElementById(label.htmlFor);
      } else {
        boundInput = label.querySelector('input, textarea');
      }
      if (boundInput) {
        const inputTag = boundInput.tagName.toLowerCase();
        const inputType = (boundInput.getAttribute('type') || '').toLowerCase();
        if (inputTag === 'textarea' || (inputTag === 'input' && !['button', 'submit', 'checkbox', 'radio'].includes(inputType))) {
          // Label for a text input: do not emit click step
          return;
        }
      }
    }

    const interactiveEl = target.closest('button, a, input[type="submit"], input[type="button"], input[type="checkbox"], input[type="radio"], select, [role="button"], [role="link"]') || target;
    
    // If target or interactiveEl is a text input/textarea, don't generate CLICK step; let input/focus handle it
    const iTag = interactiveEl.tagName.toLowerCase();
    const iType = (interactiveEl.getAttribute('type') || '').toLowerCase();
    if (iTag === 'textarea' || (iTag === 'input' && !['button', 'submit', 'checkbox', 'radio'].includes(iType))) {
      return;
    }
    if (iTag === 'html' || iTag === 'body') {
      return;
    }
    if (target.isContentEditable) {
      return;
    }

    const metadata = extractMetadata(interactiveEl);
    sendEventToBackend({
      type: 'CLICK',
      metadata: metadata
    });
  }, true);

  // Intercept focus shifts to immediately flush previous active field
  document.addEventListener('focusin', (e) => {
    if (!isRecording) return;
    const target = e.target;
    if (activeField && activeField.element && activeField.element !== target) {
      flushActiveField(true);
    }
  }, true);

  // Intercept text inputs and textareas
  document.addEventListener('input', (e) => {
    if (!isRecording) return;
    const target = e.target;
    if (!target || !target.tagName) return;

    const tag = target.tagName.toLowerCase();
    const type = (target.getAttribute('type') || '').toLowerCase();
    if (tag !== 'textarea' && (tag !== 'input' || ['button', 'submit', 'checkbox', 'radio', 'file'].includes(type))) {
      return;
    }

    // If moving to a different input field, flush and close the previous one first
    if (activeField && activeField.element && activeField.element !== target) {
      flushActiveField(true);
    }

    if (!activeField || activeField.element !== target) {
      activeField = {
        element: target,
        currentValue: isSensitiveField(target) ? '' : (target.value || ''),
        isSensitive: isSensitiveField(target),
        hasCommitted: false,
        lastReportedValue: null
      };
    } else {
      activeField.currentValue = isSensitiveField(target) ? '' : (target.value || '');
    }

    if (debounceTimeout) {
      clearTimeout(debounceTimeout);
    }
    // Debounce text entry by 300ms without discarding activeField
    debounceTimeout = setTimeout(() => {
      flushActiveField(false);
    }, 300);
  }, true);

  document.addEventListener('change', (e) => {
    if (!isRecording) return;
    const target = e.target;
    if (activeField && activeField.element === target) {
      flushActiveField(false);
    }
  }, true);

  document.addEventListener('blur', (e) => {
    if (!isRecording) return;
    const target = e.target;
    if (activeField && activeField.element === target) {
      flushActiveField(true);
    }
  }, true);

  // Global control interface for backend interaction
  window.__OPENAUTOMATE_RECORDER__ = {
    setRecordingState: (active) => {
      isRecording = Boolean(active);
      if (!isRecording) {
        flushActiveField(true);
      }
      updateBanner();
    },
    setStepCount: (count) => {
      stepCount = count;
      updateBanner();
    },
    flushInput: (resetField = false) => {
      flushActiveField(Boolean(resetField));
    },
    extractCurrentElementMetadata: (selector) => {
      try {
        const el = document.querySelector(selector);
        return el ? extractMetadata(el) : null;
      } catch (e) {
        return null;
      }
    }
  };

  window.__openautomate_recorder_initialized = true;

  // Mount banner on DOM ready
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', updateBanner);
  } else {
    updateBanner();
  }
})();

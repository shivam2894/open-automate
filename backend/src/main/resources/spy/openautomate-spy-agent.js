(() => {
  if (window.__openautomate_spy_initialized) {
    return;
  }
  window.__openautomate_spy_initialized = true;

  let inspectMode = true;
  let hoveredElement = null;

  // Create floating highlight overlay
  const overlay = document.createElement('div');
  overlay.id = '__openautomate_spy_overlay';
  overlay.style.cssText = `
    position: fixed;
    display: none;
    pointer-events: none;
    z-index: 2147483646;
    border: 2px solid #14b8a6;
    background-color: rgba(20, 184, 166, 0.15);
    border-radius: 4px;
    box-shadow: 0 0 12px rgba(20, 184, 166, 0.4);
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
    color: #5eead4;
    border: 1px solid #14b8a6;
    border-radius: 4px;
    font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
    font-size: 11px;
    font-weight: 600;
    white-space: nowrap;
    box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.5);
  `;
  overlay.appendChild(badge);

  function ensureOverlayAttached() {
    if (!document.body.contains(overlay)) {
      document.body.appendChild(overlay);
    }
  }

  function updateOverlay(el) {
    if (!el || !inspectMode) {
      overlay.style.display = 'none';
      return;
    }
    ensureOverlayAttached();
    const rect = el.getBoundingClientRect();
    overlay.style.display = 'block';
    overlay.style.top = `${rect.top}px`;
    overlay.style.left = `${rect.left}px`;
    overlay.style.width = `${rect.width}px`;
    overlay.style.height = `${rect.height}px`;

    let label = el.tagName.toLowerCase();
    if (el.id) label += `#${el.id}`;
    if (el.className && typeof el.className === 'string') {
      const cls = el.className.trim().split(/\s+/).slice(0, 2).join('.');
      if (cls) label += `.${cls}`;
    }
    badge.textContent = label;
  }

  function extractMetadata(el) {
    if (!el) return null;

    // Detect associated label text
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

    // Role detection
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
      } else if (tag === 'select') role = 'combobox';
      else if (/^h[1-6]$/.test(tag)) role = 'heading';
      else if (tag === 'img') role = 'img';
    }

    // Test ID lookup (including data-test-id, data-automation-id, and ancestor/child resolution)
    let testId = el.getAttribute('data-testid') ||
                 el.getAttribute('data-test') ||
                 el.getAttribute('data-test-id') ||
                 el.getAttribute('data-automation-id') ||
                 el.getAttribute('data-qa') ||
                 el.getAttribute('data-cy') || '';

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

    // Sanitized value (NEVER collect password fields!)
    let val = '';
    const type = (el.getAttribute('type') || '').toLowerCase();
    const nameLower = (el.getAttribute('name') || '').toLowerCase();
    const idLower = (el.getAttribute('id') || '').toLowerCase();
    const isPassword = type === 'password' || nameLower.includes('password') || idLower.includes('password');
    if (!isPassword && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT')) {
      val = (el.value || '').substring(0, 100);
    }

    // Inner text
    let text = (el.innerText || el.textContent || '').trim().replace(/\s+/g, ' ');
    if (text.length > 150) {
      text = text.substring(0, 150);
    }

    function escapeXPathAttr(value) {
      if (!value) return "''";
      if (!value.includes("'")) return `'${value}'`;
      if (!value.includes('"')) return `"${value}"`;
      const parts = value.split("'").map(p => `'${p}'`);
      return `concat(${parts.join(', "\'", ')})`;
    }

    // Generate concise CSS selector
    let cssSelector = '';
    if (el.id) {
      cssSelector = `#${CSS.escape(el.id)}`;
    } else if (testId) {
      const tidAttr = el.hasAttribute('data-testid') ? 'data-testid' :
                      el.hasAttribute('data-test') ? 'data-test' :
                      el.hasAttribute('data-test-id') ? 'data-test-id' :
                      el.hasAttribute('data-automation-id') ? 'data-automation-id' :
                      el.hasAttribute('data-qa') ? 'data-qa' : 'data-cy';
      cssSelector = `[${tidAttr}="${CSS.escape(testId)}"]`;
    } else if (el.name) {
      cssSelector = `${el.tagName.toLowerCase()}[name="${CSS.escape(el.name)}"]`;
    } else {
      cssSelector = el.tagName.toLowerCase();
      if (el.className && typeof el.className === 'string') {
        const firstClass = el.className.trim().split(/\s+/)[0];
        if (firstClass && !firstClass.includes(':')) {
          cssSelector += `.${CSS.escape(firstClass)}`;
        }
      }
    }

    // Generate relative XPath
    let xpath = '';
    if (el.id) {
      xpath = `//${el.tagName.toLowerCase()}[@id=${escapeXPathAttr(el.id)}]`;
    } else if (testId) {
      const tidAttr = el.hasAttribute('data-testid') ? 'data-testid' :
                      el.hasAttribute('data-test') ? 'data-test' :
                      el.hasAttribute('data-test-id') ? 'data-test-id' :
                      el.hasAttribute('data-automation-id') ? 'data-automation-id' :
                      el.hasAttribute('data-qa') ? 'data-qa' : 'data-cy';
      xpath = `//${el.tagName.toLowerCase()}[@${tidAttr}=${escapeXPathAttr(testId)}]`;
    } else if (el.name) {
      xpath = `//${el.tagName.toLowerCase()}[@name=${escapeXPathAttr(el.name)}]`;
    } else {
      xpath = `//${el.tagName.toLowerCase()}`;
    }

    return {
      tagName: el.tagName.toLowerCase(),
      id: el.id || '',
      name: el.getAttribute('name') || '',
      type: type,
      value: val,
      placeholder: el.getAttribute('placeholder') || '',
      title: el.getAttribute('title') || '',
      alt: el.getAttribute('alt') || '',
      testId: testId,
      role: role,
      ariaLabel: el.getAttribute('aria-label') || '',
      ariaLabelledBy: el.getAttribute('aria-labelledby') || '',
      labelText: labelText,
      innerText: text,
      className: typeof el.className === 'string' ? el.className.trim() : '',
      visible: Boolean(el.offsetWidth || el.offsetHeight || el.getClientRects().length),
      enabled: !el.disabled,
      xpath: xpath,
      cssSelector: cssSelector
    };
  }

  function flashCaptured(el) {
    if (!overlay) return;
    badge.textContent = '✓ Captured for Object Repository';
    badge.style.backgroundColor = '#059669';
    badge.style.color = '#ffffff';
    badge.style.borderColor = '#10b981';
    overlay.style.borderColor = '#10b981';
    overlay.style.backgroundColor = 'rgba(16, 185, 129, 0.25)';

    setTimeout(() => {
      badge.style.backgroundColor = '#0f172a';
      badge.style.color = '#5eead4';
      badge.style.borderColor = '#14b8a6';
      overlay.style.borderColor = '#14b8a6';
      overlay.style.backgroundColor = 'rgba(20, 184, 166, 0.15)';
    }, 1200);
  }

  // Mousemove listener with throttling
  let lastMove = 0;
  document.addEventListener('mousemove', (e) => {
    if (!inspectMode) return;
    const now = Date.now();
    if (now - lastMove < 25) return;
    lastMove = now;

    const el = document.elementFromPoint(e.clientX, e.clientY);
    if (el && el !== overlay && !overlay.contains(el)) {
      hoveredElement = el;
      updateOverlay(el);
    }
  }, true);

  // Click listener with capturing phase to intercept interactions
  document.addEventListener('click', (e) => {
    if (!inspectMode) return;

    // Prevent default navigation / submission while inspecting
    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();

    const el = document.elementFromPoint(e.clientX, e.clientY) || e.target;
    if (el && el !== overlay && !overlay.contains(el)) {
      flashCaptured(el);
      const metadata = extractMetadata(el);
      if (metadata && window.__openautomate_on_element_selected) {
        window.__openautomate_on_element_selected(JSON.stringify(metadata));
      }
    }
  }, true);

  // Global namespace API for backend invocation
  window.__openautomate_spy = {
    setInspectMode: (enabled) => {
      inspectMode = Boolean(enabled);
      if (!inspectMode) {
        overlay.style.display = 'none';
      }
    },
    selectBySelector: (selector) => {
      try {
        let el = null;
        if (selector.startsWith('//') || selector.startsWith('xpath=')) {
          const xp = selector.startsWith('xpath=') ? selector.substring(6) : selector;
          const result = document.evaluate(xp, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null);
          el = result.singleNodeValue;
        } else {
          el = document.querySelector(selector);
        }
        if (el) {
          updateOverlay(el);
          flashCaptured(el);
          const metadata = extractMetadata(el);
          if (metadata && window.__openautomate_on_element_selected) {
            window.__openautomate_on_element_selected(JSON.stringify(metadata));
          }
          return true;
        }
      } catch (err) {
        console.error('Error selecting element:', err);
      }
      return false;
    },
    selectByCoordinates: (x, y) => {
      const el = document.elementFromPoint(x, y);
      if (el) {
        updateOverlay(el);
        flashCaptured(el);
        const metadata = extractMetadata(el);
        if (metadata && window.__openautomate_on_element_selected) {
          window.__openautomate_on_element_selected(JSON.stringify(metadata));
        }
        return true;
      }
      return false;
    }
  };
})();

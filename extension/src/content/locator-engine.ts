/**
 * OpenAutomate Browser Extension — Locator Engine & Element Inspection (Phase E4 / E4-R1)
 *
 * Implements:
 * - 8 Canonical locator strategy candidate generation (TEST_ID, ROLE, LABEL, PLACEHOLDER, TEXT, ALT_TEXT, CSS, XPATH)
 * - Live DOM uniqueness and validity evaluation
 * - Implicit HTML role semantics
 * - Non-data-testid alternative attribute support (data-qa, data-cy, data-test)
 * - Normalized whitespace and DOM text matching (LOC-01)
 * - Label uniqueness resolution across duplicate labels (LOC-03)
 * - Pure hierarchical nth-of-type CSS path fallback (LOC-05)
 */

import {
  MAX_METADATA_TEXT_LENGTH,
  MAX_SUGGESTED_NAME_LENGTH,
  SENSITIVE_FIELD_REGEX,
} from '../common/constants';
import type {
  CanonicalLocatorStrategy,
  InspectedElementMetadata,
  LocatorCandidate,
  LocatorValidationResult,
} from '../common/types';

export function escapeCssValue(val: string): string {
  if (typeof CSS !== 'undefined' && CSS.escape) {
    return CSS.escape(val);
  }
  return val.replace(/([!"#$%&'()*+,.\/:;<=>?@[\\\]^`{|}~])/g, '\\$1');
}

export function escapeXPathAttr(value: string): string {
  if (!value) return "''";
  if (!value.includes("'")) return `'${value}'`;
  if (!value.includes('"')) return `"${value}"`;
  const parts = value.split("'").map((p) => `'${p}'`);
  return `concat(${parts.join(', "\'", ')})`;
}

export function getImplicitAriaRole(el: Element): string {
  const explicit = el.getAttribute('role');
  if (explicit) return explicit.trim().toLowerCase();

  const tag = el.tagName.toLowerCase();
  if (tag === 'button') return 'button';
  if (tag === 'a' && el.hasAttribute('href')) return 'link';
  if (tag === 'textarea') return 'textbox';
  if (tag === 'select') return el.hasAttribute('multiple') ? 'listbox' : 'combobox';
  if (tag === 'option') return 'option';
  if (tag === 'img') return 'img';
  if (/^h[1-6]$/.test(tag)) return 'heading';
  if (tag === 'nav') return 'navigation';
  if (tag === 'main') return 'main';
  if (tag === 'form') return 'form';
  if (tag === 'table') return 'table';

  if (tag === 'input') {
    const type = (el.getAttribute('type') || 'text').toLowerCase();
    if (type === 'button' || type === 'submit' || type === 'reset' || type === 'image') return 'button';
    if (type === 'checkbox') return 'checkbox';
    if (type === 'radio') return 'radio';
    if (type === 'range') return 'slider';
    return 'textbox';
  }

  return tag;
}

export function isSensitiveField(el: Element | null): boolean {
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

export function computeXPath(el: HTMLElement): string {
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

  // Hierarchical XPath with position
  const parts: string[] = [];
  let current: HTMLElement | null = el;
  while (current && current.nodeType === Node.ELEMENT_NODE && current !== document.documentElement) {
    const currentTag = current.tagName.toLowerCase();
    if (current.id) {
      parts.unshift(`${currentTag}[@id=${escapeXPathAttr(current.id)}]`);
      break;
    }
    const parent: HTMLElement | null = current.parentElement;
    if (parent) {
      const siblings = Array.from(parent.children).filter((c) => c.tagName.toLowerCase() === currentTag);
      if (siblings.length > 1) {
        const index = siblings.indexOf(current) + 1;
        parts.unshift(`${currentTag}[${index}]`);
      } else {
        parts.unshift(currentTag);
      }
    } else {
      parts.unshift(currentTag);
    }
    current = parent;
  }

  return '//' + parts.join('/');
}

export function computeCssSelector(el: HTMLElement): string {
  const tag = el.tagName.toLowerCase();
  if (el.id) {
    return `#${escapeCssValue(el.id)}`;
  }

  const testId = el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-cy');
  if (testId) {
    return `[data-testid="${escapeCssValue(testId)}"]`;
  }

  const name = el.getAttribute('name');
  if (name) {
    const nameSel = `${tag}[name="${escapeCssValue(name)}"]`;
    try {
      if (document.querySelectorAll(nameSel).length === 1) return nameSel;
    } catch {}
  }

  if (el.className && typeof el.className === 'string') {
    const classes = el.className.trim().split(/\s+/).filter(Boolean).slice(0, 2);
    if (classes.length > 0) {
      const classSel = tag + '.' + classes.map((c) => escapeCssValue(c)).join('.');
      try {
        if (document.querySelectorAll(classSel).length === 1) return classSel;
      } catch {}
    }
  }

  // E4-R1-C (LOC-05): Construct a valid hierarchical CSS selector path instead of returning XPath
  const path: string[] = [];
  let current: HTMLElement | null = el;
  while (current && current !== document.body && current !== document.documentElement) {
    let selector = current.tagName.toLowerCase();
    if (current.id) {
      selector += `#${escapeCssValue(current.id)}`;
      path.unshift(selector);
      break;
    }
    const parent: HTMLElement | null = current.parentElement;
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

export function evaluateSelectorMatch(
  strategy: CanonicalLocatorStrategy,
  value: string,
  target?: HTMLElement | null
): LocatorValidationResult {
  try {
    if (strategy === 'XPATH') {
      const xp = value.startsWith('xpath=') ? value.substring(6) : value;
      const result = document.evaluate(xp, document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
      const matchCount = result.snapshotLength;
      let matchesTarget = false;
      if (target) {
        for (let i = 0; i < matchCount; i++) {
          if (result.snapshotItem(i) === target) {
            matchesTarget = true;
            break;
          }
        }
      }
      return {
        strategy,
        value,
        matchCount,
        isUnique: matchCount === 1,
        isValid: matchCount > 0,
        matchesTarget: target ? matchesTarget : undefined,
      };
    } else if (strategy === 'TEXT') {
      // E4-R1-C (LOC-01): Strategy-aware TEXT evaluation
      const targetText = value.trim().toLowerCase();
      if (!targetText) {
        return { strategy, value, matchCount: 0, isUnique: false, isValid: false };
      }
      const allElements = Array.from(document.querySelectorAll('body *'));
      const matches = allElements.filter((el) => {
        if (!(el instanceof HTMLElement)) return false;
        if (el.tagName === 'SCRIPT' || el.tagName === 'STYLE' || el.tagName === 'NOSCRIPT') return false;
        const text = (el.innerText || el.textContent || '').trim().replace(/\s+/g, ' ');
        if (!text) return false;
        const normalized = text.toLowerCase();
        if (normalized === targetText) {
          // Filter out container elements when a child has the exact same text
          const hasChildWithExactText = Array.from(el.children).some((child) => {
            const childText = (child.textContent || '').trim().replace(/\s+/g, ' ').toLowerCase();
            return childText === targetText;
          });
          return !hasChildWithExactText;
        }
        return false;
      });

      const matchCount = matches.length;
      let matchesTarget = false;
      if (target) {
        matchesTarget = matches.some((m) => m === target || target.contains(m) || m.contains(target));
      }
      return {
        strategy,
        value,
        matchCount,
        isUnique: matchCount === 1,
        isValid: matchCount > 0,
        matchesTarget: target ? matchesTarget : undefined,
      };
    } else if (strategy === 'LABEL') {
      // E4-R1-C (LOC-03): Comprehensive LABEL matching without find() short-circuit
      const targetText = value.trim().toLowerCase();
      if (!targetText) {
        return { strategy, value, matchCount: 0, isUnique: false, isValid: false };
      }
      const labels = Array.from(document.querySelectorAll('label'));
      const matchingLabels = labels.filter((l) => {
        const txt = (l.textContent || '').trim().replace(/\s+/g, ' ').toLowerCase();
        return txt === targetText;
      });
      const effectiveLabels = matchingLabels.length > 0 ? matchingLabels : labels.filter((l) => {
        const txt = (l.textContent || '').trim().replace(/\s+/g, ' ').toLowerCase();
        return txt.includes(targetText);
      });

      const matchedElements = new Set<Element>();
      for (const lbl of effectiveLabels) {
        if (lbl.htmlFor) {
          const el = document.getElementById(lbl.htmlFor);
          if (el) matchedElements.add(el);
        }
        const innerControl = lbl.querySelector('input, select, textarea, button');
        if (innerControl) matchedElements.add(innerControl);
        if (!lbl.htmlFor && !innerControl) {
          matchedElements.add(lbl);
        }
      }

      const matches = Array.from(matchedElements);
      const matchCount = matches.length;
      let matchesTarget = false;
      if (target) {
        matchesTarget = matches.some((m) => m === target || target.contains(m) || m.contains(target));
      }
      return {
        strategy,
        value,
        matchCount,
        isUnique: matchCount === 1,
        isValid: matchCount > 0,
        matchesTarget: target ? matchesTarget : undefined,
      };
    } else if (strategy === 'ROLE') {
      // E4-R1-C (LOC-04): Support implicit HTML roles
      const roleMatch = value.match(/^([a-zA-Z0-9_-]+)(?:\[name=['"](.*)['"]\])?$/);
      if (roleMatch) {
        const roleName = roleMatch[1].toLowerCase();
        const accName = (roleMatch[2] || '').trim().toLowerCase();
        const elements = Array.from(document.querySelectorAll('*'));
        const matches = elements.filter((el) => {
          const elRole = getImplicitAriaRole(el);
          if (elRole !== roleName && el.tagName.toLowerCase() !== roleName) return false;
          if (accName) {
            const elAcc = (
              el.getAttribute('aria-label') ||
              el.getAttribute('placeholder') ||
              el.getAttribute('title') ||
              (el instanceof HTMLInputElement ? el.value : '') ||
              (el.textContent || '')
            ).trim().toLowerCase();
            return elAcc.includes(accName);
          }
          return true;
        });
        const matchCount = matches.length;
        let matchesTarget = false;
        if (target) {
          matchesTarget = matches.some((m) => m === target || target.contains(m) || m.contains(target));
        }
        return {
          strategy,
          value,
          matchCount,
          isUnique: matchCount === 1,
          isValid: matchCount > 0,
          matchesTarget: target ? matchesTarget : undefined,
        };
      }
      return {
        strategy,
        value,
        matchCount: 0,
        isUnique: false,
        isValid: false,
        errorMessage: `Invalid role locator syntax: '${value}'. Expected format: role[name="Accessible Name"]`,
      };
    } else {
      // CSS, TEST_ID, PLACEHOLDER, ALT_TEXT
      let cssQuery = value;
      if (strategy === 'TEST_ID' && !value.startsWith('[')) {
        // E4-R1-C (LOC-02): Check all standard test-id attributes
        const escaped = escapeCssValue(value);
        cssQuery = `[data-testid="${escaped}"], [data-test-id="${escaped}"], [data-test="${escaped}"], [data-qa="${escaped}"], [data-cy="${escaped}"], [data-automation-id="${escaped}"]`;
      } else if (strategy === 'PLACEHOLDER' && !value.startsWith('[')) {
        cssQuery = `[placeholder="${escapeCssValue(value)}"]`;
      } else if (strategy === 'ALT_TEXT' && !value.startsWith('[')) {
        cssQuery = `[alt="${escapeCssValue(value)}"]`;
      }

      const elements = document.querySelectorAll(cssQuery);
      const matchCount = elements.length;
      let matchesTarget = false;
      if (target) {
        for (let i = 0; i < matchCount; i++) {
          if (elements[i] === target) {
            matchesTarget = true;
            break;
          }
        }
      }
      return {
        strategy,
        value,
        matchCount,
        isUnique: matchCount === 1,
        isValid: matchCount > 0,
        matchesTarget: target ? matchesTarget : undefined,
      };
    }
  } catch (err: any) {
    return {
      strategy,
      value,
      matchCount: 0,
      isUnique: false,
      isValid: false,
      matchesTarget: false,
      errorMessage: err.message || 'Syntax error in locator expression',
    };
  }
}

export function extractMetadata(el: HTMLElement): InspectedElementMetadata {
  const tag = el.tagName.toLowerCase();
  const isSensitive = isSensitiveField(el);

  // Label resolution
  let labelText = '';
  if (el.id) {
    const labelEl = document.querySelector(`label[for="${el.id}"]`);
    if (labelEl) labelText = (labelEl.textContent || '').trim();
  }
  if (!labelText && el.closest('label')) {
    labelText = (el.closest('label')?.textContent || '').trim();
  }
  if (labelText.length > MAX_METADATA_TEXT_LENGTH) {
    labelText = labelText.slice(0, MAX_METADATA_TEXT_LENGTH);
  }

  // Role resolution (LOC-04)
  const role = getImplicitAriaRole(el);

  // Accessible name
  const rawAccessibleName =
    el.getAttribute('aria-label') ||
    (el.innerText || el.textContent || '').trim();
  const accessibleName = rawAccessibleName.slice(0, 80);

  // Test ID lookup (LOC-02)
  const testIdAttrs = ['data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id'];
  let testId = '';
  let testIdAttr = '';
  for (const attr of testIdAttrs) {
    const val = el.getAttribute(attr);
    if (val) {
      testId = val;
      testIdAttr = attr;
      break;
    }
  }

  // Safe text preview: NEVER collect sensitive field values or full text
  let textPreview = '';
  if (!isSensitive) {
    const rawText = (el.innerText || el.textContent || '').trim().replace(/\s+/g, ' ');
    textPreview = rawText.slice(0, MAX_METADATA_TEXT_LENGTH);
  }

  const rect = el.getBoundingClientRect();

  return {
    tagName: tag,
    id: el.id || '',
    name: el.getAttribute('name') || '',
    type: (el.getAttribute('type') || '').toLowerCase(),
    role,
    accessibleName,
    labelText,
    placeholder: (el.getAttribute('placeholder') || '').slice(0, 80),
    alt: (el.getAttribute('alt') || '').slice(0, 80),
    title: (el.getAttribute('title') || '').slice(0, 80),
    testId,
    testIdAttr: testIdAttr || undefined,
    textPreview,
    className: typeof el.className === 'string' ? el.className.trim() : '',
    visible: Boolean(el.offsetWidth || el.offsetHeight || el.getClientRects().length),
    enabled: !(el as HTMLInputElement).disabled,
    isSensitive,
    boundingRect: {
      top: Math.round(rect.top),
      left: Math.round(rect.left),
      width: Math.round(rect.width),
      height: Math.round(rect.height),
    },
  };
}

export function suggestObjectName(meta: InspectedElementMetadata): string {
  let prefix = 'elem';
  const tag = meta.tagName;
  const role = meta.role;
  const type = meta.type;

  if (tag === 'button' || role === 'button' || type === 'submit' || type === 'button') {
    prefix = 'btn';
  } else if (tag === 'a' || role === 'link') {
    prefix = 'lnk';
  } else if (tag === 'input' || tag === 'textarea') {
    prefix = 'txt';
  } else if (tag === 'select' || role === 'combobox') {
    prefix = 'sel';
  } else if (tag === 'img' || role === 'img') {
    prefix = 'img';
  } else if (/^h[1-6]$/.test(tag) || role === 'heading') {
    prefix = 'hdg';
  }

  let rawDescriptor =
    meta.testId ||
    meta.id ||
    meta.name ||
    meta.accessibleName ||
    meta.labelText ||
    meta.placeholder ||
    '';

  let sanitized = rawDescriptor
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, '_')
    .replace(/^_+|_+$/g, '');

  if (!sanitized) {
    sanitized = 'element';
  }

  const proposed = `${prefix}_${sanitized}`.slice(0, MAX_SUGGESTED_NAME_LENGTH);
  return proposed;
}

export function generateLocatorCandidates(el: HTMLElement, meta: InspectedElementMetadata): LocatorCandidate[] {
  const rawCandidates: { strategy: CanonicalLocatorStrategy; value: string; score: number; description?: string }[] = [];

  // 1. TEST_ID
  if (meta.testId) {
    const attr = meta.testIdAttr || 'data-testid';
    rawCandidates.push({
      strategy: 'TEST_ID',
      value: `[${attr}="${escapeCssValue(meta.testId)}"]`,
      score: 100,
      description: `Semantic Test ID attribute (${attr})`,
    });
  }

  // 2. ROLE with accessible name
  if (meta.role) {
    if (meta.accessibleName) {
      rawCandidates.push({
        strategy: 'ROLE',
        value: `${meta.role}[name="${meta.accessibleName}"]`,
        score: 90,
        description: 'ARIA role with accessible name',
      });
    } else {
      rawCandidates.push({
        strategy: 'ROLE',
        value: meta.role,
        score: 88,
        description: 'ARIA role',
      });
    }
  }

  // 3. LABEL
  if (meta.labelText) {
    rawCandidates.push({
      strategy: 'LABEL',
      value: meta.labelText,
      score: 85,
      description: 'Associated label text',
    });
  }

  // 4. PLACEHOLDER
  if (meta.placeholder) {
    rawCandidates.push({
      strategy: 'PLACEHOLDER',
      value: meta.placeholder,
      score: 80,
      description: 'Input placeholder attribute',
    });
  }

  // 5. TEXT
  if (meta.textPreview && meta.textPreview.length > 0 && meta.textPreview.length < 50 && !meta.textPreview.includes('\n')) {
    rawCandidates.push({
      strategy: 'TEXT',
      value: meta.textPreview,
      score: 75,
      description: 'Visible text content',
    });
  }

  // 6. ALT_TEXT
  if (meta.alt || meta.title) {
    rawCandidates.push({
      strategy: 'ALT_TEXT',
      value: meta.alt || meta.title,
      score: 70,
      description: 'Image alternate text or title',
    });
  }

  // 7. CSS Selector
  const cssSel = computeCssSelector(el);
  if (cssSel) {
    rawCandidates.push({
      strategy: 'CSS',
      value: cssSel,
      score: 60,
      description: 'CSS selector',
    });
  }

  // 8. XPath
  const xpath = computeXPath(el);
  if (xpath) {
    rawCandidates.push({
      strategy: 'XPATH',
      value: xpath,
      score: 50,
      description: 'XPath expression',
    });
  }

  // Test each candidate against live DOM to evaluate uniqueness & match count
  const validatedCandidates: LocatorCandidate[] = rawCandidates.map((c) => {
    const matchResult = evaluateSelectorMatch(c.strategy, c.value, el);
    return {
      strategy: c.strategy,
      value: c.value,
      score: c.score,
      description: c.description,
      matchCount: matchResult.matchCount,
      isUnique: matchResult.isUnique,
      unique: matchResult.isUnique,
      isValid: matchResult.isValid,
      valid: matchResult.isValid,
      matchesTarget: matchResult.matchesTarget,
      enabled: matchResult.isValid,
      priority: 0,
    };
  });

  // Sort candidates:
  // 1. Unique candidates first
  // 2. Valid candidates next
  // 3. Score descending
  validatedCandidates.sort((a, b) => {
    if (a.isUnique !== b.isUnique) {
      return a.isUnique ? -1 : 1;
    }
    if (a.isValid !== b.isValid) {
      return a.isValid ? -1 : 1;
    }
    return (b.score || 0) - (a.score || 0);
  });

  // Assign 1-based sequential priority and ensure at least one locator is enabled
  let foundEnabled = false;
  validatedCandidates.forEach((c, idx) => {
    c.priority = idx + 1;
    if (c.enabled) {
      foundEnabled = true;
    }
  });

  if (!foundEnabled && validatedCandidates.length > 0 && validatedCandidates[0].isValid) {
    validatedCandidates[0].enabled = true;
  }

  return validatedCandidates;
}

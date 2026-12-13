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
  type ElementArchetype,
} from '../common/constants';
import type {
  CanonicalLocatorStrategy,
  InspectedElementMetadata,
  LocatorCandidate,
  LocatorValidationResult,
} from '../common/types';

export interface ArchetypeDetectionResult {
  archetype: ElementArchetype;
  capabilities: string[];
  context: Record<string, any>;
}

/**
 * Phase 9 Stage B5: Detect composite element archetype, interaction capabilities,
 * and contextual metadata (comboboxes, rich text editors, calendars, sliders, tables, trees, virtual lists).
 */
export function detectElementArchetype(el: HTMLElement): ArchetypeDetectionResult {
  const tag = el.tagName.toLowerCase();
  const explicitRole = (el.getAttribute('role') || '').toLowerCase();
  const implicitRole = getImplicitAriaRole(el);
  const role = explicitRole || implicitRole;
  const className = typeof el.className === 'string' ? el.className.toLowerCase() : '';

  // 1. Rich Text / Contenteditable
  if (
    el.isContentEditable ||
    el.getAttribute('contenteditable') === 'true' ||
    el.closest('[contenteditable="true"]') ||
    el.closest('.ProseMirror, .monaco-editor, .ql-editor, .DraftEditor-root, .tox-edit-area, .ck-content')
  ) {
    const editorContainer = el.closest('[contenteditable="true"], .ProseMirror, .monaco-editor, .ql-editor, .DraftEditor-root, .tox-edit-area, .ck-content') as HTMLElement || el;
    let editorType = 'contenteditable';
    if (editorContainer.classList.contains('ProseMirror') || el.classList.contains('ProseMirror')) editorType = 'prosemirror';
    else if (editorContainer.classList.contains('ql-editor') || el.classList.contains('ql-editor')) editorType = 'quill';
    else if (editorContainer.classList.contains('monaco-editor') || el.classList.contains('monaco-editor')) editorType = 'monaco';
    else if (editorContainer.classList.contains('DraftEditor-root') || el.classList.contains('DraftEditor-root')) editorType = 'draftjs';

    return {
      archetype: 'RICH_TEXT',
      capabilities: ['SET_CONTENTEDITABLE_TEXT', 'FORMAT_RICH_TEXT', 'CLEAR_TEXT'],
      context: {
        editorType,
        isContentEditable: true,
      },
    };
  }

  // 2. Combobox & Autocomplete Dropdowns
  if (
    role === 'combobox' ||
    tag === 'select' ||
    el.getAttribute('aria-autocomplete') ||
    el.getAttribute('aria-haspopup') === 'listbox' ||
    el.closest('[role="combobox"]') ||
    el.closest('.ant-select, .MuiAutocomplete-root, .react-select, .select2, [data-combobox], [data-reach-combobox]')
  ) {
    const isMulti = el.hasAttribute('multiple') || el.getAttribute('aria-multiselectable') === 'true' || className.includes('multiple') || Boolean(el.closest('[aria-multiselectable="true"]'));
    return {
      archetype: 'COMBOBOX',
      capabilities: ['SELECT_COMBOBOX_OPTION', 'OPEN', 'SEARCH', 'CLEAR'],
      context: {
        isMulti,
        hasAutocomplete: Boolean(el.getAttribute('aria-autocomplete') || el.closest('[aria-autocomplete]')),
      },
    };
  }

  // 3. Calendar & Date Pickers
  const dateAttr = el.getAttribute('data-date') || el.getAttribute('data-day') || el.getAttribute('data-value');
  const isDateCell =
    Boolean(dateAttr) ||
    className.includes('calendar-day') ||
    className.includes('ant-picker-cell') ||
    className.includes('react-calendar__tile') ||
    className.includes('flatpickr-day') ||
    className.includes('datepicker--cell') ||
    (role === 'gridcell' && Boolean(el.closest('[data-datepicker], .ant-picker-panel, .react-datepicker, [role="grid"][aria-label*="calendar" i], [role="grid"][aria-label*="date" i]')));

  if (isDateCell || el.closest('[data-datepicker], .ant-picker-panel, .react-datepicker, .flatpickr-calendar, .ui-datepicker')) {
    return {
      archetype: 'CALENDAR',
      capabilities: ['SELECT_CALENDAR_DATE', 'NAVIGATE_MONTH', 'SELECT_DATE_RANGE'],
      context: {
        date: dateAttr || el.textContent?.trim() || '',
        isDateCell: Boolean(isDateCell),
      },
    };
  }

  // 4. Slider & Range Controls
  if (
    tag === 'input' && (el as HTMLInputElement).type === 'range' ||
    role === 'slider' ||
    el.closest('[role="slider"], .ant-slider, .MuiSlider-root, .noUi-target')
  ) {
    const sliderEl = (role === 'slider' ? el : el.closest('[role="slider"], input[type="range"], .ant-slider, .MuiSlider-root') || el) as HTMLElement;
    const min = parseFloat(sliderEl.getAttribute('aria-valuemin') || (sliderEl as HTMLInputElement).min || '0');
    const max = parseFloat(sliderEl.getAttribute('aria-valuemax') || (sliderEl as HTMLInputElement).max || '100');
    const currentVal = parseFloat(sliderEl.getAttribute('aria-valuenow') || (sliderEl as HTMLInputElement).value || '0');
    const handles = sliderEl.querySelectorAll('[role="slider"], .ant-slider-handle, .MuiSlider-thumb');
    const isDualHandle = handles.length > 1;

    return {
      archetype: 'SLIDER',
      capabilities: ['SET_SLIDER_VALUE', 'DRAG_HANDLE', 'STEP_INCREMENT', 'STEP_DECREMENT'],
      context: {
        min,
        max,
        currentValue: currentVal,
        isDualHandle,
      },
    };
  }

  // 5. Tree & Tree Node Controls
  if (role === 'treeitem' || el.closest('[role="treeitem"]') || className.includes('tree-node') || className.includes('ant-tree-treenode')) {
    const nodeEl = (role === 'treeitem' ? el : el.closest('[role="treeitem"]') || el) as HTMLElement;
    const isExpanded = nodeEl.getAttribute('aria-expanded') === 'true' || nodeEl.classList.contains('ant-tree-treenode-open') || nodeEl.classList.contains('open');

    // Calculate node path by traversing ancestor treeitems
    const pathSegments: string[] = [];
    let currNode: HTMLElement | null = nodeEl;
    while (currNode && currNode !== document.body) {
      if (currNode.getAttribute('role') === 'treeitem' || currNode.classList.contains('tree-node') || currNode.classList.contains('ant-tree-treenode')) {
        const text = (currNode.getAttribute('aria-label') || currNode.innerText || currNode.textContent || '').trim().split('\n')[0].trim();
        if (text) {
          pathSegments.unshift(text);
        }
      }
      currNode = currNode.parentElement ? (currNode.parentElement.closest('[role="treeitem"], .tree-node, .ant-tree-treenode') as HTMLElement | null) : null;
    }

    return {
      archetype: 'TREE_NODE',
      capabilities: ['SELECT_TREE_NODE', 'EXPAND_TREE_NODE', 'COLLAPSE_TREE_NODE'],
      context: {
        isExpanded,
        nodePath: pathSegments.length > 0 ? pathSegments : [(nodeEl.innerText || nodeEl.textContent || '').trim().split('\n')[0].trim()],
      },
    };
  }

  if (role === 'tree' || el.closest('[role="tree"]') || className.includes('ant-tree') || className.includes('treeview')) {
    return {
      archetype: 'TREE',
      capabilities: ['EXPAND_ALL', 'COLLAPSE_ALL', 'SEARCH_TREE'],
      context: {},
    };
  }

  // 6. Data Grid & Table Cell
  // Interactive form controls inside a table cell (e.g. <input>, <select>, <button>, <a>)
  // must be classified as their own control type rather than hijacked as TABLE_CELL.
  const isInteractiveControl =
    ['input', 'textarea', 'select', 'button', 'a'].includes(tag) ||
    el.isContentEditable ||
    ['textbox', 'button', 'link', 'checkbox', 'radio', 'switch', 'combobox', 'listbox', 'slider', 'spinbutton', 'menuitem', 'tab'].includes(role);

  if (
    !isInteractiveControl &&
    (tag === 'td' ||
      tag === 'th' ||
      role === 'gridcell' ||
      role === 'columnheader' ||
      role === 'rowheader' ||
      role === 'cell' ||
      el.closest('td, th, [role="gridcell"], [role="cell"]'))
  ) {
    const cellEl = (['td', 'th'].includes(tag) || ['gridcell', 'columnheader', 'rowheader', 'cell'].includes(role)
      ? el
      : el.closest('td, th, [role="gridcell"], [role="cell"]') || el) as HTMLElement;

    const rowEl = cellEl.closest('tr, [role="row"]');
    let rowIndex = -1;
    let columnIndex = -1;
    let columnHeader = '';

    if (rowEl) {
      const parentTable = rowEl.closest('table, [role="grid"], [role="table"]');
      if (parentTable) {
        const rows = Array.from(parentTable.querySelectorAll('tr, [role="row"]'));
        rowIndex = rows.indexOf(rowEl);
      }
      const cells = Array.from(rowEl.querySelectorAll('td, th, [role="gridcell"], [role="cell"]'));
      columnIndex = cells.indexOf(cellEl);

      // Attempt to find column header
      if (columnIndex >= 0 && parentTable) {
        const headerCells = Array.from(parentTable.querySelectorAll('th, [role="columnheader"]'));
        if (headerCells.length > columnIndex) {
          columnHeader = (headerCells[columnIndex].textContent || '').trim();
        }
      }
    }

    return {
      archetype: 'TABLE_CELL',
      capabilities: ['INTERACT_TABLE_CELL', 'CLICK', 'DOUBLE_CLICK', 'SET_TEXT'],
      context: {
        rowIndex,
        columnIndex,
        columnHeader,
        isHeader: tag === 'th' || role === 'columnheader' || role === 'rowheader',
      },
    };
  }

  if (tag === 'table' || role === 'table' || role === 'grid') {
    return {
      archetype: 'TABLE',
      capabilities: ['INTERACT_TABLE_CELL', 'SORT_COLUMN', 'FILTER_ROW'],
      context: {},
    };
  }

  // 7. Virtualized List / Virtual Scroller
  if (
    role === 'feed' ||
    el.hasAttribute('data-virtual-list') ||
    el.hasAttribute('data-viewport') ||
    className.includes('virtual') ||
    className.includes('react-window') ||
    className.includes('v-virtual-scroll') ||
    el.closest('[data-virtual-list], [data-viewport], .virtualized-list, .react-window, .v-virtual-scroll')
  ) {
    return {
      archetype: 'VIRTUAL_LIST',
      capabilities: ['SCROLL_TO_VIRTUAL_ITEM', 'SCROLL_PAGE'],
      context: {
        isVirtualized: true,
      },
    };
  }

  // Standard Default
  return {
    archetype: 'STANDARD',
    capabilities: ['CLICK', 'SET_TEXT', 'HOVER'],
    context: {},
  };
}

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

function isUniqueCss(selector: string): boolean {
  try {
    return document.querySelectorAll(selector).length === 1;
  } catch {
    return false;
  }
}

function isUniqueXPath(xpath: string): boolean {
  try {
    const result = document.evaluate(xpath, document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
    return result.snapshotLength === 1;
  } catch {
    return false;
  }
}

function findUniqueIdAncestor(el: HTMLElement): HTMLElement | null {
  let current: HTMLElement | null = el.parentElement;
  while (current && current !== document.body && current !== document.documentElement) {
    if (current.id && isUniqueCss(`#${escapeCssValue(current.id)}`)) {
      return current;
    }
    current = current.parentElement;
  }
  return null;
}

export function computeXPath(el: HTMLElement): string {
  const tag = el.tagName.toLowerCase();
  if (el.id) {
    const byId = `//${tag}[@id=${escapeXPathAttr(el.id)}]`;
    if (isUniqueXPath(byId)) return byId;
  }

  const testId = el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-cy');
  if (testId) {
    const byTestId = `//${tag}[@data-testid=${escapeXPathAttr(testId)}]`;
    if (isUniqueXPath(byTestId)) return byTestId;
  }

  const name = el.getAttribute('name');
  if (name) {
    const byName = `//${tag}[@name=${escapeXPathAttr(name)}]`;
    if (isUniqueXPath(byName)) return byName;
  }

  // Ancestor-scoped semantic XPath (e.g., //ul[@id='menu']//a[@id='dropdownMenuButton' and normalize-space()='Member'])
  const normalizedText = (el.innerText || el.textContent || '').trim().replace(/\s+/g, ' ');
  if (normalizedText && normalizedText.length <= 50 && !normalizedText.includes('\n')) {
    const ancestor = findUniqueIdAncestor(el);
    if (ancestor) {
      const ancPrefix = `//${ancestor.tagName.toLowerCase()}[@id=${escapeXPathAttr(ancestor.id)}]`;
      if (el.id) {
        const scopedIdText = `${ancPrefix}//${tag}[@id=${escapeXPathAttr(el.id)} and normalize-space()=${escapeXPathAttr(normalizedText)}]`;
        if (isUniqueXPath(scopedIdText)) return scopedIdText;
      }
      const scopedText = `${ancPrefix}//${tag}[normalize-space()=${escapeXPathAttr(normalizedText)}]`;
      if (isUniqueXPath(scopedText)) return scopedText;
    }
    const globalExactText = `//${tag}[normalize-space()=${escapeXPathAttr(normalizedText)}]`;
    if (isUniqueXPath(globalExactText)) return globalExactText;
  }

  // Hierarchical XPath with position (only stop on unique IDs)
  const parts: string[] = [];
  let current: HTMLElement | null = el;
  while (current && current.nodeType === Node.ELEMENT_NODE && current !== document.documentElement) {
    const currentTag = current.tagName.toLowerCase();
    if (current.id && isUniqueCss(`#${escapeCssValue(current.id)}`)) {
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
    const byId = `#${escapeCssValue(el.id)}`;
    if (isUniqueCss(byId)) return byId;
  }

  const testId = el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-cy');
  if (testId) {
    const byTestId = `[data-testid="${escapeCssValue(testId)}"]`;
    if (isUniqueCss(byTestId)) return byTestId;
  }

  const name = el.getAttribute('name');
  if (name) {
    const nameSel = `${tag}[name="${escapeCssValue(name)}"]`;
    if (isUniqueCss(nameSel)) return nameSel;
  }

  if (el.className && typeof el.className === 'string') {
    const classes = el.className.trim().split(/\s+/).filter(Boolean).slice(0, 2);
    if (classes.length > 0) {
      const classSel = tag + '.' + classes.map((c) => escapeCssValue(c)).join('.');
      if (isUniqueCss(classSel)) return classSel;
    }
  }

  // E4-R1-C (LOC-05): Construct a valid hierarchical CSS selector path (only stop on unique IDs)
  const path: string[] = [];
  let current: HTMLElement | null = el;
  while (current && current !== document.body && current !== document.documentElement) {
    let selector = current.tagName.toLowerCase();
    if (current.id && isUniqueCss(`#${escapeCssValue(current.id)}`)) {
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
        if (normalized.includes(targetText)) {
          // Match Playwright getByText(..., exact=false) semantics: count leaf-level substring matches
          const hasChildWithText = Array.from(el.children).some((child) => {
            const childText = (child.textContent || '').trim().replace(/\s+/g, ' ').toLowerCase();
            return childText.includes(targetText);
          });
          return !hasChildWithText;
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
  const archetypeResult = detectElementArchetype(el);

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
    archetype: archetypeResult.archetype,
    interactionCapabilities: archetypeResult.capabilities,
    compositeContext: archetypeResult.context,
  };
}

export function suggestObjectName(meta: InspectedElementMetadata): string {
  let prefix = 'elem';
  const tag = meta.tagName;
  const role = meta.role;
  const type = meta.type;
  const archetype = meta.archetype;

  // Phase 9 Stage B5: Archetype-driven prefix selection
  if (archetype === 'COMBOBOX') {
    prefix = 'cbo';
  } else if (archetype === 'RICH_TEXT') {
    prefix = 'editor';
  } else if (archetype === 'CALENDAR') {
    prefix = 'cal';
  } else if (archetype === 'SLIDER') {
    prefix = 'sld';
  } else if (archetype === 'TABLE') {
    prefix = 'tbl';
  } else if (archetype === 'TABLE_CELL') {
    prefix = 'cell';
  } else if (archetype === 'TREE') {
    prefix = 'tree';
  } else if (archetype === 'TREE_NODE') {
    prefix = 'node';
  } else if (archetype === 'VIRTUAL_LIST') {
    prefix = 'vlist';
  } else if (tag === 'button' || role === 'button' || type === 'submit' || type === 'button') {
    prefix = 'btn';
  } else if (tag === 'a' || role === 'link') {
    prefix = 'lnk';
  } else if (tag === 'input' || tag === 'textarea') {
    prefix = 'txt';
  } else if (tag === 'select' || role === 'combobox') {
    prefix = 'sel';
  } else if (tag === 'table' || role === 'grid' || role === 'table') {
    prefix = 'tbl';
  } else if (tag === 'td' || role === 'gridcell' || role === 'cell') {
    prefix = 'cell';
  } else if (role === 'tree') {
    prefix = 'tree';
  } else if (role === 'treeitem') {
    prefix = 'node';
  } else if (role === 'feed' || (meta.className && meta.className.includes('virtual'))) {
    prefix = 'vlist';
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

  // If table cell with row and column, incorporate coordinates into object name
  if (archetype === 'TABLE_CELL' && meta.compositeContext) {
    const { rowIndex, columnIndex, columnHeader } = meta.compositeContext;
    if (columnHeader) {
      rawDescriptor = `${columnHeader}_r${rowIndex >= 0 ? rowIndex : 0}`;
    } else if (rowIndex >= 0 && columnIndex >= 0) {
      rawDescriptor = `r${rowIndex}_c${columnIndex}`;
    }
  } else if (archetype === 'TREE_NODE' && meta.compositeContext?.nodePath) {
    const segments = meta.compositeContext.nodePath as string[];
    if (segments && segments.length > 0) {
      rawDescriptor = segments.slice(-2).join('_');
    }
  } else if (archetype === 'CALENDAR' && meta.compositeContext?.date) {
    rawDescriptor = `date_${meta.compositeContext.date}`;
  }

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

  // Phase 9 Stage B5: High-confidence semantic composite locators
  if (meta.archetype === 'TABLE_CELL' && meta.compositeContext) {
    const { rowIndex, columnIndex } = meta.compositeContext;
    if (rowIndex >= 0 && columnIndex >= 0) {
      const cellTag = el.tagName.toLowerCase();
      rawCandidates.push({
        strategy: 'CSS',
        value: `tr:nth-of-type(${rowIndex + 1}) > ${cellTag}:nth-of-type(${columnIndex + 1})`,
        score: 95,
        description: `Table cell coordinate (row ${rowIndex + 1}, col ${columnIndex + 1})`,
      });
      rawCandidates.push({
        strategy: 'XPATH',
        value: `//tr[${rowIndex + 1}]/*[self::td or self::th][${columnIndex + 1}]`,
        score: 92,
        description: `XPath table cell coordinate [${rowIndex + 1}, ${columnIndex + 1}]`,
      });
    }
  }

  if (meta.archetype === 'CALENDAR' && meta.compositeContext?.date) {
    const dateStr = String(meta.compositeContext.date);
    rawCandidates.push({
      strategy: 'CSS',
      value: `[data-date="${escapeCssValue(dateStr)}"]`,
      score: 96,
      description: `Calendar date selector (${dateStr})`,
    });
  }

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

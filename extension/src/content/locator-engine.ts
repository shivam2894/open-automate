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
import {
  beginAriaCaches,
  endAriaCaches,
  getAriaRole,
  getElementAccessibleName,
} from './vendor/playwright/roleUtils';
import { normalizeWhiteSpace } from './vendor/playwright/stringUtils';
import {
  enclosingShadowRootOrDocument,
  parentElementOrShadowHost,
} from './vendor/playwright/domUtils';
import { finder } from './vendor/finder/finder';
import { computeXPath as devtoolsComputeXPath } from './vendor/devtools/XPath';

export const LOCATOR_ENGINE_CONFIG = {
  maxCandidates: 6,
  finderTimeoutMs: 250,
  finderSeedMinLength: 3,
  finderOptimizedMinLength: 2,
  finderMaxPathChecks: 500,
  testIdAttrs: ['data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id'] as const,
  devtoolsPreferredAttrs: ['data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id', 'name', 'aria-label'] as const,
} as const;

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

const NON_ACTIONABLE_ROLES = new Set(['generic', 'none', 'presentation']);

export function getImplicitAriaRole(el: Element): string {
  beginAriaCaches();
  try {
    return getAriaRole(el) || '';
  } finally {
    endAriaCaches();
  }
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

const UUID_REGEX = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;
const LONG_NUMERIC_SUFFIX_REGEX = /(?:^|[-_:])\d{5,}$/;
const FRAMEWORK_DYNAMIC_ID_REGEX = /^(?::r[0-9a-z]+:|ember\d+|ng-tns-c\d+-\d+|cdk-[a-z-]+-\d{3,}|mat-input-\d{3,}|mui-\d{4,})$/i;
const HASHED_CLASS_REGEX = /^(?:css-[a-z0-9]{5,}|sc-[a-zA-Z0-9]{4,}(?:-\d+)?|jss\d+|.*__[a-zA-Z0-9_-]{5,})$/;
const ACCEPTED_FINDER_ATTRS = new Set([
  'data-testid',
  'data-test-id',
  'data-test',
  'data-qa',
  'data-cy',
  'data-automation-id',
  'name',
  'role',
  'aria-label',
  'type',
  'placeholder',
  'alt',
  'title',
  'href',
  'rel',
  'for',
]);

/**
 * Conservative dynamic identifier detector:
 * Rejects UUIDs, random hex hashes, 5+ digit generated suffixes, and known framework IDs,
 * while preserving valid digit-containing IDs such as `user-1`, `step2`, `col-12`, `btn-2`.
 */
export function isDynamicIdentifier(value: string): boolean {
  const trimmed = (value || '').trim();
  if (!trimmed) return true;
  if (UUID_REGEX.test(trimmed)) return true;
  if (FRAMEWORK_DYNAMIC_ID_REGEX.test(trimmed)) return true;
  if (LONG_NUMERIC_SUFFIX_REGEX.test(trimmed)) return true;

  // Check hyphen/underscore-delimited tokens for random hex hashes (>= 8 hex chars with both digits and a-f)
  const tokens = trimmed.split(/[-_:]+/);
  for (const token of tokens) {
    if (token.length >= 8 && /^[0-9a-f]+$/i.test(token) && /\d/.test(token) && /[a-f]/i.test(token)) {
      return true;
    }
  }
  return false;
}

/**
 * Conservative dynamic CSS class detector (Emotion, styled-components, CSS Modules, JSS).
 * Preserves utility and semantic digit-containing classes such as `btn-2`, `col-md-6`, `mt-4`.
 */
export function isDynamicClassName(name: string): boolean {
  const trimmed = (name || '').trim();
  if (!trimmed) return true;
  if (HASHED_CLASS_REGEX.test(trimmed)) return true;
  if (UUID_REGEX.test(trimmed)) return true;
  return false;
}

function isUniqueXPath(xpath: string): boolean {
  try {
    const result = document.evaluate(xpath, document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
    return result.snapshotLength === 1;
  } catch {
    return false;
  }
}

export interface ElementContextInfo {
  isDetached: boolean;
  isInsideShadowRoot: boolean;
  shadowDepth: number;
  shadowHostChain: HTMLElement[];
  rootNode: Document | ShadowRoot;
  ownerDoc: Document;
  rootsVisited: number;
  nodesVisited: number;
}

function isShadowRootNode(node: Node | null | undefined): node is ShadowRoot {
  if (!node) return false;
  if (typeof ShadowRoot !== 'undefined' && node instanceof ShadowRoot) return true;
  return node.nodeType === 11 /* DOCUMENT_FRAGMENT_NODE */ && Boolean((node as ShadowRoot).host);
}

/**
 * Discovers the full document/ShadowRoot context chain for an element,
 * reusing Playwright's `enclosingShadowRootOrDocument` and `parentElementOrShadowHost`
 * with visited-root cycle protection and detached-element safety.
 */
export function discoverElementContext(el: Element): ElementContextInfo {
  const ownerDoc = el.ownerDocument || document;
  const visitedRoots = new Set<Node>();
  const shadowHostChain: HTMLElement[] = [];
  let rootsVisited = 0;
  let nodesVisited = 0;

  let current: Element | undefined = el;
  let immediateRoot: Document | ShadowRoot = ownerDoc;
  let first = true;

  while (current) {
    nodesVisited++;
    const root = enclosingShadowRootOrDocument(current) || (current.getRootNode() as Document | ShadowRoot);
    if (first) {
      immediateRoot = isShadowRootNode(root) ? root : ownerDoc;
      first = false;
    }
    if (root && !visitedRoots.has(root)) {
      visitedRoots.add(root);
      rootsVisited++;
    }
    if (isShadowRootNode(root)) {
      const host = root.host as HTMLElement | undefined;
      if (!host || visitedRoots.has(host)) {
        break;
      }
      shadowHostChain.unshift(host);
      current = host;
    } else {
      break;
    }
  }

  // Fallback walk for detached elements or environments where getRootNode() returns a disconnected element
  const isDetached =
    typeof el.isConnected === 'boolean'
      ? !el.isConnected
      : !ownerDoc.documentElement?.contains(shadowHostChain[0] || el);

  return {
    isDetached,
    isInsideShadowRoot: shadowHostChain.length > 0,
    shadowDepth: shadowHostChain.length,
    shadowHostChain,
    rootNode: immediateRoot,
    ownerDoc,
    rootsVisited,
    nodesVisited,
  };
}

/**
 * Resolves the deepest accessible HTMLElement from a DOM MouseEvent/Event,
 * descending through open ShadowRoots via `composedPath()` and `shadowRoot.elementFromPoint()`.
 * Never fabricates inner targets for closed ShadowRoots.
 */
export function resolveDeepestEventTarget(e: Event): {
  target: HTMLElement | null;
  blockedByClosedShadow: boolean;
} {
  let candidate: HTMLElement | null = null;
  if (typeof e.composedPath === 'function') {
    const path = e.composedPath();
    for (const node of path) {
      if (node && (node as Node).nodeType === 1) {
        candidate = node as HTMLElement;
        break;
      }
    }
  }

  const mouseEvt = e as MouseEvent;
  if (!candidate && typeof mouseEvt.clientX === 'number' && typeof mouseEvt.clientY === 'number') {
    let el = document.elementFromPoint(mouseEvt.clientX, mouseEvt.clientY) as HTMLElement | null;
    const visited = new Set<ShadowRoot>();
    while (el && el.shadowRoot && !visited.has(el.shadowRoot)) {
      visited.add(el.shadowRoot);
      const inner = el.shadowRoot.elementFromPoint(mouseEvt.clientX, mouseEvt.clientY) as HTMLElement | null;
      if (!inner || inner === el) break;
      el = inner;
    }
    candidate = el;
  }

  if (!candidate && e.target && (e.target as Node).nodeType === 1) {
    candidate = e.target as HTMLElement;
  }

  if (!candidate) {
    return { target: null, blockedByClosedShadow: false };
  }

  // If event targeted a custom-element host with no open shadowRoot and no light DOM children,
  // it may be encapsulating a closed ShadowRoot (inaccessible per W3C spec).
  const isCustomHost = candidate.tagName.includes('-');
  const blockedByClosedShadow = isCustomHost && !candidate.shadowRoot && candidate.children.length === 0;
  return { target: candidate, blockedByClosedShadow };
}

function collectAccessibleOpenRoots(doc: Document): Array<Document | ShadowRoot> {
  const roots: Array<Document | ShadowRoot> = [doc];
  const visited = new Set<Node>([doc]);
  const queue: Array<Document | ShadowRoot> = [doc];

  while (queue.length > 0) {
    const root = queue.shift()!;
    const all = root.querySelectorAll('*');
    for (let i = 0; i < all.length; i++) {
      const sr = (all[i] as HTMLElement).shadowRoot;
      if (sr && !visited.has(sr)) {
        visited.add(sr);
        roots.push(sr);
        queue.push(sr);
      }
    }
  }
  return roots;
}

function countMatchesAcrossOpenRoots(doc: Document, cssSelector: string): {
  totalMatches: number;
  matchedElements: Element[];
} {
  const roots = collectAccessibleOpenRoots(doc);
  const matchedElements: Element[] = [];
  for (const r of roots) {
    try {
      const found = r.querySelectorAll(cssSelector);
      for (let i = 0; i < found.length; i++) {
        matchedElements.push(found[i]);
      }
    } catch {
      // ignore invalid selector in a root
    }
  }
  return { totalMatches: matchedElements.length, matchedElements };
}

/**
 * Evaluates a CSS selector across open ShadowRoot boundaries (matching Playwright Java 1.49.0 CSS piercing semantics).
 * Supports both single-root selectors and descendant-chained host selectors (e.g. `#host-a #inner-btn`).
 */
export function evaluateShadowPiercingCss(
  doc: Document,
  selector: string,
  target?: HTMLElement | null
): { matchCount: number; matchesTarget: boolean } {
  const parts = selector.trim().split(/\s+/).filter(Boolean);
  if (parts.length <= 1) {
    const res = countMatchesAcrossOpenRoots(doc, selector);
    return {
      matchCount: res.totalMatches,
      matchesTarget: target ? res.matchedElements.some((m) => m === target) : false,
    };
  }

  // First try normal single-root query across open roots (for standard descendant selectors like `form#a > input`)
  const directRes = countMatchesAcrossOpenRoots(doc, selector);
  if (directRes.totalMatches > 0) {
    return {
      matchCount: directRes.totalMatches,
      matchesTarget: target ? directRes.matchedElements.some((m) => m === target) : false,
    };
  }

  // Otherwise evaluate host-chain piercing segments: segment[0] in doc/roots -> shadowRoot -> segment[1] ...
  let currentRoots: Array<Document | ShadowRoot> = [doc];
  let finalMatches: Element[] = [];
  for (let idx = 0; idx < parts.length; idx++) {
    const seg = parts[idx];
    const nextElements: Element[] = [];
    for (const r of currentRoots) {
      try {
        const found = r.querySelectorAll(seg);
        for (let j = 0; j < found.length; j++) {
          nextElements.push(found[j]);
        }
      } catch {
        // invalid segment
      }
    }
    if (idx === parts.length - 1) {
      finalMatches = nextElements;
    } else {
      const nextRoots: ShadowRoot[] = [];
      for (const el of nextElements) {
        if ((el as HTMLElement).shadowRoot) {
          nextRoots.push((el as HTMLElement).shadowRoot!);
        }
      }
      currentRoots = nextRoots;
      if (currentRoots.length === 0) {
        return { matchCount: 0, matchesTarget: false };
      }
    }
  }

  return {
    matchCount: finalMatches.length,
    matchesTarget: target ? finalMatches.some((m) => m === target) : false,
  };
}

function runFinderInRoot(el: HTMLElement, searchRoot: Element): string {
  return finder(el, {
    root: searchRoot,
    idName: (name) => !isDynamicIdentifier(name),
    className: (name) => !isDynamicClassName(name),
    tagName: () => true,
    attr: (name, value) => {
      if (!value || value.length >= 100) return false;
      const lower = name.toLowerCase();
      if (!ACCEPTED_FINDER_ATTRS.has(lower) && !lower.startsWith('data-')) return false;
      return !isDynamicIdentifier(value);
    },
    timeoutMs: LOCATOR_ENGINE_CONFIG.finderTimeoutMs,
    seedMinLength: LOCATOR_ENGINE_CONFIG.finderSeedMinLength,
    optimizedMinLength: LOCATOR_ENGINE_CONFIG.finderOptimizedMinLength,
    maxNumberOfPathChecks: LOCATOR_ENGINE_CONFIG.finderMaxPathChecks,
  });
}

function isUniqueXPathForTarget(xpath: string, target: HTMLElement): boolean {
  try {
    const doc = target.ownerDocument || document;
    const result = doc.evaluate(xpath, doc, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
    return result.snapshotLength === 1 && result.snapshotItem(0) === target;
  } catch {
    return false;
  }
}

function isUniqueCssForTarget(selector: string, target: HTMLElement): boolean {
  try {
    const ctx = discoverElementContext(target);
    if (ctx.isDetached) return false;
    if (ctx.isInsideShadowRoot) {
      const pierced = evaluateShadowPiercingCss(ctx.ownerDoc, selector, target);
      return pierced.matchCount === 1 && pierced.matchesTarget;
    }
    const matches = ctx.rootNode.querySelectorAll(selector);
    return matches.length === 1 && matches[0] === target;
  } catch {
    return false;
  }
}

/**
 * Generates an XPath expression using vendored Chrome DevTools Recorder `XPath.ts`
 * (`computeXPath`), returning empty string for ShadowRoot or detached elements
 * where XPath is unsupported by both DevTools and Playwright.
 */
export function computeXPath(el: HTMLElement): string {
  const ctx = discoverElementContext(el);
  if (ctx.isDetached || ctx.isInsideShadowRoot) {
    return '';
  }

  const attrs = [...LOCATOR_ENGINE_CONFIG.devtoolsPreferredAttrs];
  let primary = '';
  try {
    const res = devtoolsComputeXPath(el, true, attrs);
    if (Array.isArray(res) && res.length > 0) {
      primary = res[0];
    } else if (typeof res === 'string') {
      primary = res;
    }
  } catch {
    primary = '';
  }

  // If DevTools XPath picked a dynamic ID (e.g., //*[@id="uuid"]), prefer a non-ID alternative if available
  const idMatch = primary.match(/@id=["']([^"']+)["']/);
  const primaryUsesDynamicId = Boolean(idMatch && isDynamicIdentifier(idMatch[1]));

  if (primary && !primaryUsesDynamicId && isUniqueXPathForTarget(primary, el)) {
    return primary;
  }

  // Try concise semantic text XPath if element has short unique text
  const tag = el.tagName.toLowerCase();
  const normalizedText = normalizeWhiteSpace(el.innerText || el.textContent || '');
  if (normalizedText && normalizedText.length <= 50 && !normalizedText.includes('\n')) {
    const textXp = `//${tag}[normalize-space()=${escapeXPathAttr(normalizedText)}]`;
    if (isUniqueXPathForTarget(textXp, el)) {
      return textXp;
    }
  }

  // Try non-optimized DevTools XPath (structural path without dynamic ID shortcut)
  if (primaryUsesDynamicId) {
    try {
      const structural = devtoolsComputeXPath(el, false);
      const structuralStr = Array.isArray(structural) ? structural[0] : structural;
      if (structuralStr && isUniqueXPathForTarget(structuralStr, el)) {
        return structuralStr;
      }
    } catch {
      // ignore
    }
  }

  return primary;
}

/**
 * Generates a unique CSS selector using vendored `@medv/finder` v4.0.2,
 * configured with OpenAutomate's stability filters (allowing valid digit-containing
 * identifiers while rejecting UUIDs, random hex hashes, and CSS-in-JS hashed classes).
 */
export function computeCssSelector(el: HTMLElement): string {
  const ctx = discoverElementContext(el);
  if (ctx.isDetached) {
    return '';
  }

  const searchRoot = isShadowRootNode(ctx.rootNode)
    ? (ctx.rootNode as unknown as Element)
    : ctx.ownerDoc.body || ctx.ownerDoc.documentElement;

  let innerCss = '';
  try {
    innerCss = runFinderInRoot(el, searchRoot);
  } catch {
    innerCss = '';
  }

  if (innerCss && isUniqueCssForTarget(innerCss, el)) {
    return innerCss;
  }

  // If element is inside one or more open ShadowRoots and innerCss is ambiguous across sibling ShadowRoots,
  // build a shadow-host-piercing CSS chain (`#host-a #inner-btn`) compatible with Playwright Java 1.49.0.
  if (ctx.isInsideShadowRoot && innerCss && ctx.shadowHostChain.length > 0) {
    const hostSelectors: string[] = [];
    let validChain = true;
    for (const host of ctx.shadowHostChain) {
      const hostRootNode = host.getRootNode();
      const hostSearchRoot = isShadowRootNode(hostRootNode)
        ? (hostRootNode as unknown as Element)
        : ctx.ownerDoc.body || ctx.ownerDoc.documentElement;
      try {
        const hostCss = runFinderInRoot(host, hostSearchRoot);
        if (!hostCss) {
          validChain = false;
          break;
        }
        hostSelectors.push(hostCss);
      } catch {
        validChain = false;
        break;
      }
    }
    if (validChain && hostSelectors.length === ctx.shadowHostChain.length) {
      const pierced = `${hostSelectors.join(' ')} ${innerCss}`;
      if (isUniqueCssForTarget(pierced, el)) {
        return pierced;
      }
    }
  }

  const tag = el.tagName.toLowerCase();
  if (el.id && !isDynamicIdentifier(el.id)) {
    const byId = `#${escapeCssValue(el.id)}`;
    if (isUniqueCssForTarget(byId, el)) return byId;
  }
  const name = el.getAttribute('name');
  if (name && !isDynamicIdentifier(name)) {
    const byName = `${tag}[name="${escapeCssValue(name)}"]`;
    if (isUniqueCssForTarget(byName, el)) return byName;
  }
  return '';
}

export function evaluateSelectorMatch(
  strategy: CanonicalLocatorStrategy,
  value: string,
  target?: HTMLElement | null
): LocatorValidationResult {
  try {
    const ctx = target ? discoverElementContext(target) : null;
    if (ctx?.isDetached) {
      return {
        strategy,
        value,
        matchCount: 0,
        isUnique: false,
        isValid: false,
        matchesTarget: false,
        errorMessage: 'Target element is detached from DOM',
      };
    }
    const queryRoot: Document | ShadowRoot = ctx ? ctx.rootNode : document;
    const ownerDoc: Document = ctx ? ctx.ownerDoc : document;

    if (strategy === 'XPATH') {
      if (ctx?.isInsideShadowRoot) {
        return {
          strategy,
          value,
          matchCount: 0,
          isUnique: false,
          isValid: false,
          matchesTarget: false,
          errorMessage: 'XPath is not supported inside ShadowRoot',
        };
      }
      const xp = value.startsWith('xpath=') ? value.substring(6) : value;
      const result = ownerDoc.evaluate(xp, ownerDoc, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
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
        isUnique: matchCount === 1 && (!target || matchesTarget),
        isValid: matchCount > 0 && (!target || matchesTarget),
        matchesTarget: target ? matchesTarget : undefined,
      };
    } else if (strategy === 'TEXT') {
      // E4-R1-C (LOC-01): Strategy-aware TEXT evaluation across the active root (and open roots for Playwright parity)
      const targetText = value.trim().toLowerCase();
      if (!targetText) {
        return { strategy, value, matchCount: 0, isUnique: false, isValid: false };
      }
      const rootsToScan: Array<Document | ShadowRoot> = ctx?.isInsideShadowRoot
        ? collectAccessibleOpenRoots(ownerDoc)
        : [queryRoot];
      const matches: HTMLElement[] = [];
      for (const r of rootsToScan) {
        const allElements = Array.from(r.querySelectorAll('*'));
        for (const el of allElements) {
          if (typeof HTMLElement !== 'undefined' ? !(el instanceof HTMLElement) : el.nodeType !== 1) continue;
          const htmlEl = el as HTMLElement;
          if (htmlEl.tagName === 'SCRIPT' || htmlEl.tagName === 'STYLE' || htmlEl.tagName === 'NOSCRIPT') continue;
          const text = (htmlEl.innerText || htmlEl.textContent || '').trim().replace(/\s+/g, ' ');
          if (!text) continue;
          const normalized = text.toLowerCase();
          if (normalized.includes(targetText)) {
            const hasChildWithText = Array.from(htmlEl.children).some((child) => {
              const childText = (child.textContent || '').trim().replace(/\s+/g, ' ').toLowerCase();
              return childText.includes(targetText);
            });
            if (!hasChildWithText) {
              matches.push(htmlEl);
            }
          }
        }
      }

      const matchCount = matches.length;
      let matchesTarget = false;
      if (target) {
        matchesTarget = matches.some((m) => m === target || target.contains(m) || m.contains(target));
      }
      return {
        strategy,
        value,
        matchCount,
        isUnique: matchCount === 1 && (!target || matchesTarget),
        isValid: matchCount > 0 && (!target || matchesTarget),
        matchesTarget: target ? matchesTarget : undefined,
      };
    } else if (strategy === 'LABEL') {
      // E4-R1-C (LOC-03): Comprehensive LABEL matching scoped to active root
      const targetText = value.trim().toLowerCase();
      if (!targetText) {
        return { strategy, value, matchCount: 0, isUnique: false, isValid: false };
      }
      const labels = Array.from(queryRoot.querySelectorAll('label'));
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
          const el =
            typeof (queryRoot as Document).getElementById === 'function'
              ? (queryRoot as Document).getElementById(lbl.htmlFor)
              : queryRoot.querySelector(`#${escapeCssValue(lbl.htmlFor)}`);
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
        isUnique: matchCount === 1 && (!target || matchesTarget),
        isValid: matchCount > 0 && (!target || matchesTarget),
        matchesTarget: target ? matchesTarget : undefined,
      };
    } else if (strategy === 'ROLE') {
      const roleMatch = value.trim().match(/^([a-zA-Z0-9_-]+)(?:\[name=['"](.*)['"]\])?$/);
      if (roleMatch) {
        const roleName = roleMatch[1].toLowerCase();
        const accName = normalizeWhiteSpace(roleMatch[2] || '').toLowerCase();
        beginAriaCaches();
        try {
          const rootsToScan: Array<Document | ShadowRoot> = ctx?.isInsideShadowRoot
            ? collectAccessibleOpenRoots(ownerDoc)
            : [queryRoot];
          const matches: Element[] = [];
          for (const r of rootsToScan) {
            const elements = Array.from(r.querySelectorAll('*'));
            for (const el of elements) {
              const elRole = getAriaRole(el);
              if (!elRole || elRole !== roleName) continue;
              if (accName) {
                const elAcc = normalizeWhiteSpace(getElementAccessibleName(el, false)).toLowerCase();
                if (!elAcc.includes(accName)) continue;
              }
              matches.push(el);
            }
          }
          const matchCount = matches.length;
          let matchesTarget = false;
          if (target) {
            matchesTarget = matches.some((m) => m === target);
          }
          return {
            strategy,
            value,
            matchCount,
            isUnique: matchCount === 1 && (!target || matchesTarget),
            isValid: matchCount > 0 && (!target || matchesTarget),
            matchesTarget: target ? matchesTarget : undefined,
          };
        } finally {
          endAriaCaches();
        }
      }
      return {
        strategy,
        value,
        matchCount: 0,
        isUnique: false,
        isValid: false,
        matchesTarget: target ? false : undefined,
        errorMessage: `Invalid role locator syntax: '${value}'. Expected format: role[name="Accessible Name"]`,
      };
    } else {
      // CSS, TEST_ID, PLACEHOLDER, ALT_TEXT
      const trimmedVal = value.trim();
      if (!trimmedVal) {
        return {
          strategy,
          value,
          matchCount: 0,
          isUnique: false,
          isValid: false,
          matchesTarget: target ? false : undefined,
          errorMessage: `Empty ${strategy} locator value`,
        };
      }
      let cssQuery = trimmedVal;
      if (strategy === 'TEST_ID') {
        const escaped = escapeCssValue(trimmedVal);
        cssQuery = `[data-testid="${escaped}"], [data-test-id="${escaped}"], [data-test="${escaped}"], [data-qa="${escaped}"], [data-cy="${escaped}"], [data-automation-id="${escaped}"]`;
      } else if (strategy === 'PLACEHOLDER' && !trimmedVal.startsWith('[')) {
        cssQuery = `[placeholder="${escapeCssValue(trimmedVal)}"]`;
      } else if (strategy === 'ALT_TEXT' && !trimmedVal.startsWith('[')) {
        cssQuery = `[alt="${escapeCssValue(trimmedVal)}"]`;
      }

      if (ctx?.isInsideShadowRoot) {
        const pierced = evaluateShadowPiercingCss(ownerDoc, cssQuery, target);
        return {
          strategy,
          value,
          matchCount: pierced.matchCount,
          isUnique: pierced.matchCount === 1 && pierced.matchesTarget,
          isValid: pierced.matchCount > 0 && pierced.matchesTarget,
          matchesTarget: target ? pierced.matchesTarget : undefined,
        };
      }

      const elements = queryRoot.querySelectorAll(cssQuery);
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
        isUnique: matchCount === 1 && (!target || matchesTarget),
        isValid: matchCount > 0 && (!target || matchesTarget),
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

  // Label resolution (context-aware across ShadowRoot and same-origin iframe)
  const ctx = discoverElementContext(el);
  let labelText = '';
  if (el.id) {
    const labelEl = ctx.rootNode.querySelector(`label[for="${escapeCssValue(el.id)}"]`);
    if (labelEl) labelText = (labelEl.textContent || '').trim();
  }
  if (!labelText && el.closest('label')) {
    labelText = (el.closest('label')?.textContent || '').trim();
  }
  if (labelText.length > MAX_METADATA_TEXT_LENGTH) {
    labelText = labelText.slice(0, MAX_METADATA_TEXT_LENGTH);
  }

  // Role and Accessible Name resolution (Playwright v1.49.0 roleUtils)
  beginAriaCaches();
  let role = '';
  let accessibleName = '';
  try {
    role = getAriaRole(el) || '';
    if (!isSensitive) {
      accessibleName = normalizeWhiteSpace(getElementAccessibleName(el, false)).slice(0, 80);
    }
  } finally {
    endAriaCaches();
  }

  // Test ID lookup (LOC-02)
  const testIdAttrs = ['data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id'];
  let testId = '';
  let testIdAttr = '';
  for (const attr of testIdAttrs) {
    const val = (el.getAttribute(attr) || '').trim();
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

export const SCORING_WEIGHTS = {
  baseStrategy: {
    TEST_ID: 100,
    ROLE_NAMED: 92,
    LABEL: 86,
    PLACEHOLDER: 80,
    ALT_TEXT: 76,
    TEXT: 70,
    CSS: 65,
    XPATH: 55,
    ROLE_NAMELESS: 42,
  },
  bonuses: {
    stableIdCss: 23,       // 65 + 23 = 88 for clean #stable-id
    semanticAttrCss: 17,   // 65 + 17 = 82 for [data-testid=...], [name=...], [aria-label=...]
    stableIdXPath: 23,     // 55 + 23 = 78 for //*[@id="stable-id"]
    semanticAttrXPath: 17, // 55 + 17 = 72 for //*[@data-testid=...] or //*[@name=...]
    conciseSelector: 3,    // <= 32 chars
  },
  penalties: {
    perExtraDepth: 3,          // per segment beyond 2
    perCombinator: 4,          // per '>' or descendant combinator beyond 1
    perPositionalPseudo: 20,   // per :nth-child / :nth-of-type
    perPositionalXPath: 15,    // per [n] positional index in XPath
    absoluteHtmlRoot: 15,      // /html/body/... XPath
    longSelector: 5,           // > 80 chars
  },
} as const;

export interface StabilityEvaluation {
  isStable: boolean;
  isRejected: boolean;
  penalty: number;
  bonus: number;
  reason?: string;
}

export function normalizeLocatorValue(strategy: CanonicalLocatorStrategy, value: string): string {
  const trimmed = (value || '').trim();
  if (!trimmed) return '';
  if (strategy === 'XPATH') {
    return trimmed.startsWith('xpath=') ? trimmed.slice(6).trim() : trimmed;
  }
  if (strategy === 'CSS') {
    return trimmed.replace(/\s*>\s*/g, ' > ').replace(/\s+/g, ' ');
  }
  if (strategy === 'TEXT' || strategy === 'LABEL' || strategy === 'PLACEHOLDER' || strategy === 'ALT_TEXT') {
    return normalizeWhiteSpace(trimmed);
  }
  return trimmed;
}

export function evaluateSelectorStability(
  strategy: CanonicalLocatorStrategy,
  value: string,
  meta?: InspectedElementMetadata
): StabilityEvaluation {
  const trimmed = (value || '').trim();
  if (!trimmed) {
    return { isStable: false, isRejected: true, penalty: 100, bonus: 0, reason: 'Empty locator value' };
  }

  if (strategy === 'TEST_ID') {
    if (isDynamicIdentifier(trimmed)) {
      return { isStable: false, isRejected: true, penalty: 100, bonus: 0, reason: 'Dynamic TEST_ID value' };
    }
    return { isStable: true, isRejected: false, penalty: 0, bonus: 0 };
  }

  if (strategy === 'CSS') {
    // Reject CSS selectors that rely on dynamic IDs or hashed CSS-in-JS classes
    const idTokens = Array.from(trimmed.matchAll(/#([a-zA-Z0-9_:-]+)/g)).map((m) => m[1]);
    for (const idTok of idTokens) {
      if (isDynamicIdentifier(idTok)) {
        return { isStable: false, isRejected: true, penalty: 100, bonus: 0, reason: `Dynamic ID in CSS: #${idTok}` };
      }
    }
    const classTokens = Array.from(trimmed.matchAll(/\.([a-zA-Z0-9_-]+)/g)).map((m) => m[1]);
    for (const clsTok of classTokens) {
      if (isDynamicClassName(clsTok)) {
        return { isStable: false, isRejected: true, penalty: 100, bonus: 0, reason: `Dynamic hashed class in CSS: .${clsTok}` };
      }
    }

    let penalty = 0;
    let bonus = 0;
    const isTableCellCoordinate = meta?.archetype === 'TABLE_CELL' && /^tr:nth-of-type\(\d+\)\s*>\s*(?:td|th):nth-of-type\(\d+\)$/.test(trimmed);

    if (/^#[a-zA-Z0-9_-]+$/.test(trimmed)) {
      bonus += SCORING_WEIGHTS.bonuses.stableIdCss;
    } else if (/^\[(?:data-testid|data-test-id|data-test|data-qa|data-cy|data-automation-id|name|aria-label)=/.test(trimmed)) {
      bonus += SCORING_WEIGHTS.bonuses.semanticAttrCss;
    }

    if (!isTableCellCoordinate) {
      const nthCount = (trimmed.match(/:nth-(?:child|of-type)\(/g) || []).length;
      penalty += nthCount * SCORING_WEIGHTS.penalties.perPositionalPseudo;
    }

    const segments = trimmed.split(/\s*(?:>| )\s*/).filter(Boolean);
    if (segments.length > 2) {
      penalty += (segments.length - 2) * SCORING_WEIGHTS.penalties.perExtraDepth;
    }
    const combinators = (trimmed.match(/\s+>\s+|\s+/g) || []).length;
    if (combinators > 1) {
      penalty += (combinators - 1) * SCORING_WEIGHTS.penalties.perCombinator;
    }

    if (trimmed.length <= 32) {
      bonus += SCORING_WEIGHTS.bonuses.conciseSelector;
    } else if (trimmed.length > 80) {
      penalty += SCORING_WEIGHTS.penalties.longSelector;
    }

    return {
      isStable: penalty < 25,
      isRejected: false,
      penalty,
      bonus,
    };
  }

  if (strategy === 'XPATH') {
    const idMatches = Array.from(trimmed.matchAll(/@id=["']([^"']+)["']/g)).map((m) => m[1]);
    for (const idVal of idMatches) {
      if (isDynamicIdentifier(idVal)) {
        return { isStable: false, isRejected: true, penalty: 100, bonus: 0, reason: `Dynamic ID in XPath: @id=${idVal}` };
      }
    }

    let penalty = 0;
    let bonus = 0;
    const isTableCellCoordinate = meta?.archetype === 'TABLE_CELL' && /^\/\/tr\[\d+\]\/\*\[self::td or self::th\]\[\d+\]$/.test(trimmed);

    if (/^\/\/(?:\*|[a-z0-9-]+)\[@id=["'][^"']+["']\]$/i.test(trimmed)) {
      bonus += SCORING_WEIGHTS.bonuses.stableIdXPath;
    } else if (/^\/\/(?:\*|[a-z0-9-]+)\[@(?:data-testid|data-test-id|data-test|data-qa|data-cy|data-automation-id|name|aria-label)=/i.test(trimmed)) {
      bonus += SCORING_WEIGHTS.bonuses.semanticAttrXPath;
    }

    if (!isTableCellCoordinate) {
      const posMatches = (trimmed.match(/\[\d+\]/g) || []).length;
      penalty += posMatches * SCORING_WEIGHTS.penalties.perPositionalXPath;
    }
    if (trimmed.startsWith('/html/')) {
      penalty += SCORING_WEIGHTS.penalties.absoluteHtmlRoot;
    }
    const segments = trimmed.split('/').filter(Boolean);
    if (segments.length > 3) {
      penalty += (segments.length - 3) * SCORING_WEIGHTS.penalties.perExtraDepth;
    }
    if (trimmed.length <= 36) {
      bonus += SCORING_WEIGHTS.bonuses.conciseSelector;
    } else if (trimmed.length > 90) {
      penalty += SCORING_WEIGHTS.penalties.longSelector;
    }

    return {
      isStable: penalty < 25,
      isRejected: false,
      penalty,
      bonus,
    };
  }

  return { isStable: true, isRejected: false, penalty: 0, bonus: 0 };
}

export function scoreCandidate(
  strategy: CanonicalLocatorStrategy,
  value: string,
  meta: InspectedElementMetadata,
  stability: StabilityEvaluation,
  overrideBaseScore?: number
): number {
  let base: number;
  if (typeof overrideBaseScore === 'number') {
    base = overrideBaseScore;
  } else if (strategy === 'ROLE') {
    base = meta.accessibleName ? SCORING_WEIGHTS.baseStrategy.ROLE_NAMED : SCORING_WEIGHTS.baseStrategy.ROLE_NAMELESS;
  } else {
    base = SCORING_WEIGHTS.baseStrategy[strategy];
  }

  const rawScore = base + stability.bonus - stability.penalty;
  return Math.max(1, Math.min(100, Math.round(rawScore)));
}

const SEMANTIC_CONTAINER_SELECTOR =
  'dialog, [role="dialog"], form, nav, section, article, [data-testid], [data-qa], [data-card]';

/**
 * Generates a container-scoped CSS selector when the target resides inside a unique,
 * stably identifiable semantic container (dialog, form, nav, section, card) and the
 * combined `<container> <inner>` selector is non-positional and unique.
 */
export function generateContainerScopedCss(
  el: HTMLElement,
  ctx?: ElementContextInfo
): string {
  const context = ctx || discoverElementContext(el);
  if (context.isDetached || context.isInsideShadowRoot) {
    return '';
  }

  const container = el.parentElement?.closest(SEMANTIC_CONTAINER_SELECTOR) as HTMLElement | null;
  if (!container || container === el || container === context.ownerDoc.body || container === context.ownerDoc.documentElement) {
    return '';
  }

  const searchRoot = context.ownerDoc.body || context.ownerDoc.documentElement;
  let containerCss = '';
  try {
    containerCss = runFinderInRoot(container, searchRoot);
  } catch {
    return '';
  }
  if (!containerCss || /:nth-(?:child|of-type)\(/.test(containerCss)) {
    return '';
  }
  if (!evaluateSelectorStability('CSS', containerCss).isStable) {
    return '';
  }

  let innerCss = '';
  try {
    innerCss = runFinderInRoot(el, container);
  } catch {
    return '';
  }
  if (!innerCss || /:nth-(?:child|of-type)\(/.test(innerCss)) {
    return '';
  }

  const scoped = `${containerCss} ${innerCss}`;
  if (!evaluateSelectorStability('CSS', scoped).isStable) {
    return '';
  }
  const match = evaluateSelectorMatch('CSS', scoped, el);
  return match.isUnique && match.matchesTarget !== false ? scoped : '';
}

export function generateLocatorCandidates(el: HTMLElement, meta: InspectedElementMetadata): LocatorCandidate[] {
  const ctx = discoverElementContext(el);
  if (ctx.isDetached) {
    return [];
  }
  const rawCandidates: { strategy: CanonicalLocatorStrategy; value: string; overrideBaseScore?: number; description?: string }[] = [];

  // Phase 9 Stage B5: High-confidence semantic composite locators
  if (meta.archetype === 'TABLE_CELL' && meta.compositeContext) {
    const { rowIndex, columnIndex } = meta.compositeContext;
    if (rowIndex >= 0 && columnIndex >= 0) {
      const cellTag = el.tagName.toLowerCase();
      rawCandidates.push({
        strategy: 'CSS',
        value: `tr:nth-of-type(${rowIndex + 1}) > ${cellTag}:nth-of-type(${columnIndex + 1})`,
        overrideBaseScore: 95,
        description: `Table cell coordinate (row ${rowIndex + 1}, col ${columnIndex + 1})`,
      });
      rawCandidates.push({
        strategy: 'XPATH',
        value: `//tr[${rowIndex + 1}]/*[self::td or self::th][${columnIndex + 1}]`,
        overrideBaseScore: 92,
        description: `XPath table cell coordinate [${rowIndex + 1}, ${columnIndex + 1}]`,
      });
    }
  }

  if (meta.archetype === 'CALENDAR' && meta.compositeContext?.date) {
    const dateStr = String(meta.compositeContext.date);
    rawCandidates.push({
      strategy: 'CSS',
      value: `[data-date="${escapeCssValue(dateStr)}"]`,
      overrideBaseScore: 96,
      description: `Calendar date selector (${dateStr})`,
    });
  }

  // 1. TEST_ID (canonical raw value contract)
  const rawTestId = (meta.testId || '').trim();
  if (rawTestId) {
    const attr = meta.testIdAttr || 'data-testid';
    rawCandidates.push({
      strategy: 'TEST_ID',
      value: rawTestId,
      description: `Semantic Test ID attribute (${attr})`,
    });
  }

  // 2. ROLE with accessible name (valid computed WAI-ARIA roles only)
  if (meta.role && !NON_ACTIONABLE_ROLES.has(meta.role)) {
    if (meta.accessibleName) {
      rawCandidates.push({
        strategy: 'ROLE',
        value: `${meta.role}[name="${meta.accessibleName}"]`,
        description: 'ARIA role with accessible name',
      });
    } else {
      rawCandidates.push({
        strategy: 'ROLE',
        value: meta.role,
        description: 'ARIA role',
      });
    }
  }

  // 3. LABEL
  if (meta.labelText) {
    rawCandidates.push({
      strategy: 'LABEL',
      value: meta.labelText,
      description: 'Associated label text',
    });
  }

  // 4. PLACEHOLDER
  if (meta.placeholder) {
    rawCandidates.push({
      strategy: 'PLACEHOLDER',
      value: meta.placeholder,
      description: 'Input placeholder attribute',
    });
  }

  // 5. TEXT
  if (meta.textPreview && meta.textPreview.length > 0 && meta.textPreview.length < 50 && !meta.textPreview.includes('\n')) {
    rawCandidates.push({
      strategy: 'TEXT',
      value: meta.textPreview,
      description: 'Visible text content',
    });
  }

  // 6. ALT_TEXT
  if (meta.alt || meta.title) {
    rawCandidates.push({
      strategy: 'ALT_TEXT',
      value: meta.alt || meta.title,
      description: 'Image alternate text or title',
    });
  }

  // 7. CSS Selector (vendored @medv/finder v4.0.2)
  const cssSel = computeCssSelector(el);
  if (cssSel) {
    rawCandidates.push({
      strategy: 'CSS',
      value: cssSel,
      description: ctx.isInsideShadowRoot ? 'Shadow-aware Finder CSS selector' : 'Finder CSS selector',
    });
  }

  // 7b. Container-scoped CSS selector (unique semantic container + non-positional inner selector)
  const scopedCss = generateContainerScopedCss(el, ctx);
  if (scopedCss && scopedCss !== cssSel) {
    rawCandidates.push({
      strategy: 'CSS',
      value: scopedCss,
      overrideBaseScore: 76,
      description: 'Container-scoped CSS selector',
    });
  }

  // 8. XPath (vendored Chrome DevTools Recorder XPath.ts)
  const xpath = computeXPath(el);
  if (xpath) {
    rawCandidates.push({
      strategy: 'XPATH',
      value: xpath,
      description: 'DevTools XPath expression',
    });
  }

  // Evaluate hard gates (uniqueness, exact target identity, stability) and score deterministically
  const evaluatedCandidates: LocatorCandidate[] = [];
  for (const c of rawCandidates) {
    const normalizedValue = normalizeLocatorValue(c.strategy, c.value);
    if (!normalizedValue) continue;

    const stability = evaluateSelectorStability(c.strategy, normalizedValue, meta);
    if (stability.isRejected) continue;

    const matchResult = evaluateSelectorMatch(c.strategy, normalizedValue, el);
    const matchesIntendedTarget = matchResult.matchesTarget !== false;
    const isValidForTarget = matchResult.isValid && matchesIntendedTarget;
    const isUniqueForTarget = matchResult.isUnique && matchesIntendedTarget;

    // Hard gate: reject candidates matching 0 elements, wrong target, or >1 elements
    if (!isValidForTarget || !isUniqueForTarget) {
      continue;
    }

    const score = scoreCandidate(c.strategy, normalizedValue, meta, stability, c.overrideBaseScore);
    evaluatedCandidates.push({
      strategy: c.strategy,
      value: normalizedValue,
      score,
      description: c.description,
      matchCount: matchResult.matchCount,
      isUnique: true,
      unique: true,
      isValid: true,
      valid: true,
      matchesTarget: matchResult.matchesTarget,
      enabled: true,
      priority: 0,
    });
  }

  // Sort deterministically: score descending, then strategy, then value lexicographically
  evaluatedCandidates.sort((a, b) => {
    const scoreDiff = (b.score || 0) - (a.score || 0);
    if (scoreDiff !== 0) return scoreDiff;
    const stratDiff = a.strategy.localeCompare(b.strategy);
    if (stratDiff !== 0) return stratDiff;
    return a.value.localeCompare(b.value);
  });

  // Deduplicate per (strategy, normalizedValue), keeping the highest-scored representative
  const seenKeys = new Set<string>();
  const deduped: LocatorCandidate[] = [];
  for (const cand of evaluatedCandidates) {
    const key = `${cand.strategy}::${cand.value}`;
    if (seenKeys.has(key)) continue;
    seenKeys.add(key);
    deduped.push(cand);
    if (deduped.length >= LOCATOR_ENGINE_CONFIG.maxCandidates) {
      break;
    }
  }

  // Assign 1-based sequential priority
  deduped.forEach((c, idx) => {
    c.priority = idx + 1;
  });

  return deduped;
}

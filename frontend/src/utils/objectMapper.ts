/**
 * OpenAutomate Frontend — Object Repository Mapper & Normalizer (Phase E5A)
 *
 * Implements:
 * - Strategy-aware mapping of locally staged Object Spy elements (StagedTestObject)
 *   to the canonical backend CreateTestObjectPayload contract.
 * - Rigorous TEST_ID attribute unwrapping: converts bracketed attribute selectors
 *   ([data-testid="foo"], [data-qa='bar'], [data-cy="baz"]) to bare token identifiers
 *   compatible with PlaywrightLocatorResolver.
 * - Validation of object name syntax, locator availability, and value integrity.
 * - Sequential priority assignment and modifier preservation.
 */

import {
  CreateTestObjectPayload,
  LocatorCandidate,
  LocatorStrategy,
  StagedTestObject,
  TestObjectLocator,
} from '../types';

export class ObjectMappingError extends Error {
  field?: string;

  constructor(message: string, field?: string) {
    super(message);
    this.name = 'ObjectMappingError';
    this.field = field;
  }
}

/**
 * 8 Canonical locator strategies defined by backend LocatorStrategy.java.
 * Only these 8 strategies are valid enum values in the backend REST API contract.
 */
export const CANONICAL_LOCATOR_STRATEGIES: readonly LocatorStrategy[] = [
  'TEST_ID',
  'ROLE',
  'LABEL',
  'PLACEHOLDER',
  'TEXT',
  'ALT_TEXT',
  'CSS',
  'XPATH',
] as const;

/**
 * Legacy or convenience alias strategies that can be converted to canonical CSS selectors.
 */
export const SUPPORTED_LOCATOR_ALIASES = ['ID', 'NAME', 'CLASS_NAME'] as const;

/**
 * Backend object name pattern constraint (from CreateTestObjectRequest.java):
 * ^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$
 */
const OBJECT_NAME_REGEX = /^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$/;

/**
 * Regex matching standard bracketed test ID attributes:
 * [data-testid="..."], [data-test="..."], [data-test-id="..."],
 * [data-qa="..."], [data-cy="..."], [data-automation-id="..."]
 */
const BRACKETED_TEST_ID_REGEX =
  /^\[\s*(?:data-testid|data-test|data-test-id|data-qa|data-cy|data-automation-id)\s*=\s*(?:["'](.*)["']|([^\]\s"']+))\s*\]$/;

/**
 * Normalizes a TEST_ID locator value into a bare token suitable for PlaywrightLocatorResolver.
 *
 * Examples:
 * - `[data-testid="submit-btn"]` -> `submit-btn`
 * - `[data-qa='checkout-button']` -> `checkout-button`
 * - `[data-cy="nav-link"]` -> `nav-link`
 * - `submit-btn` -> `submit-btn` (already normalized)
 *
 * If the value is an unrecognized CSS selector or invalid format, throws an ObjectMappingError.
 */
export function normalizeTestIdValue(rawValue: string, metadataTestId?: string | null): string {
  const trimmed = rawValue.trim();
  if (!trimmed) {
    throw new ObjectMappingError('TEST_ID locator value cannot be blank', 'locators');
  }

  // 1. Check if it matches a standard bracketed test ID attribute selector
  const match = trimmed.match(BRACKETED_TEST_ID_REGEX);
  if (match) {
    const extracted = match[1] !== undefined ? match[1] : match[2];
    const unescaped = extracted.replace(/\\(["'])/g, '$1').trim();
    if (unescaped) {
      return unescaped;
    }
  }

  // 2. If it is already a bare token (starts with alphanumeric/hyphen/underscore, not a CSS class or ID)
  const BARE_TOKEN_REGEX = /^[a-zA-Z0-9_-][a-zA-Z0-9_\-.:]*$/;
  if (BARE_TOKEN_REGEX.test(trimmed)) {
    return trimmed;
  }

  // 3. If metadataTestId is available and non-empty, use it as fallback
  if (metadataTestId && metadataTestId.trim()) {
    return metadataTestId.trim();
  }

  // 4. Ambiguous / invalid selector for TEST_ID strategy
  throw new ObjectMappingError(
    `Cannot normalize TEST_ID locator '${trimmed}': expected bare identifier or [data-testid="..."] selector.`,
    'locators'
  );
}

/**
 * Normalizes a single locator value based on strategy and metadata.
 * Validates that the strategy is either one of the 8 canonical backend strategies
 * or a supported alias (ID, NAME, CLASS_NAME).
 */
export function normalizeLocator(
  strategy: LocatorStrategy | string,
  rawValue: string,
  metadata?: StagedTestObject['metadata']
): string {
  const trimmed = rawValue.trim();
  if (!trimmed) {
    throw new ObjectMappingError(`Locator value cannot be blank for strategy: ${strategy}`, 'locators');
  }

  switch (strategy) {
    case 'TEST_ID':
      return normalizeTestIdValue(trimmed, metadata?.testId);

    case 'PLACEHOLDER': {
      // If candidate was generated as [placeholder="..."], strip down to raw placeholder text
      const placeholderMatch = trimmed.match(/^\[\s*placeholder\s*=\s*["'](.*)["']\s*\]$/);
      if (placeholderMatch && placeholderMatch[1]) {
        return placeholderMatch[1].replace(/\\(["'])/g, '$1').trim();
      }
      return trimmed;
    }

    case 'ALT_TEXT': {
      // If candidate was generated as [alt="..."], strip down to raw alt text
      const altMatch = trimmed.match(/^\[\s*alt\s*=\s*["'](.*)["']\s*\]$/);
      if (altMatch && altMatch[1]) {
        return altMatch[1].replace(/\\(["'])/g, '$1').trim();
      }
      return trimmed;
    }

    case 'ROLE':
    case 'LABEL':
    case 'TEXT':
    case 'CSS':
    case 'XPATH':
      return trimmed;

    // Supported legacy / convenience aliases converted to CSS
    case 'ID':
      return trimmed.startsWith('#') ? trimmed : `#${trimmed}`;

    case 'NAME':
      return trimmed.startsWith('[name=') ? trimmed : `[name="${trimmed.replace(/"/g, '\\"')}"]`;

    case 'CLASS_NAME': {
      if (trimmed.startsWith('.')) {
        return trimmed;
      }
      return '.' + trimmed.split(/\s+/).filter(Boolean).join('.');
    }

    default:
      throw new ObjectMappingError(
        `Unsupported locator strategy: '${strategy}'. Supported canonical strategies are: ${CANONICAL_LOCATOR_STRATEGIES.join(
          ', '
        )}`,
        'locators'
      );
  }
}

/**
 * Validates and maps a StagedTestObject into a CreateTestObjectPayload for the backend REST API.
 *
 * Enforces:
 * - Object name: 1-64 characters, valid pattern
 * - Description: max 500 characters
 * - Category: max 64 characters
 * - Locators: at least 1 enabled locator, normalized values, 1-based sequential priority
 * - Canonical Strategy Enforcement: All locators emitted in the payload are guaranteed to match
 *   one of the 8 canonical backend LocatorStrategy enum values (TEST_ID, ROLE, LABEL,
 *   PLACEHOLDER, TEXT, ALT_TEXT, CSS, XPATH).
 */
export function mapStagedObjectToCreatePayload(staged: StagedTestObject): CreateTestObjectPayload {
  if (!staged) {
    throw new ObjectMappingError('Staged object definition is required');
  }

  // 1. Validate object name
  const rawName = staged.name || '';
  if (!rawName.trim()) {
    throw new ObjectMappingError('Object name is required', 'name');
  }
  if (rawName.startsWith(' ')) {
    throw new ObjectMappingError(
      'Object name must contain only alphanumeric characters, underscores, hyphens, and spaces, and cannot start with a space',
      'name'
    );
  }
  const name = rawName.trim();
  if (name.length > 64) {
    throw new ObjectMappingError('Object name cannot exceed 64 characters', 'name');
  }
  if (!OBJECT_NAME_REGEX.test(name)) {
    throw new ObjectMappingError(
      'Object name must contain only alphanumeric characters, underscores, hyphens, and spaces, and cannot start with a space',
      'name'
    );
  }

  // 2. Validate description
  const description = staged.description?.trim();
  if (description && description.length > 500) {
    throw new ObjectMappingError('Description cannot exceed 500 characters', 'description');
  }

  // 3. Validate category
  const category = staged.category?.trim();
  if (category && category.length > 64) {
    throw new ObjectMappingError('Category cannot exceed 64 characters', 'category');
  }

  // 4. Filter and validate locators
  const candidates = staged.locators || [];
  const enabledCandidates = candidates.filter((c) => c.enabled !== false);

  if (enabledCandidates.length === 0) {
    throw new ObjectMappingError('At least one locator strategy must be enabled to save this object', 'locators');
  }

  // Sort by candidate priority ascending
  const sorted = [...enabledCandidates].sort((a, b) => (a.priority || 1) - (b.priority || 1));

  // Map to backend TestObjectLocator format
  const mappedLocators: TestObjectLocator[] = sorted.map((cand, index) => {
    const rawStrategy = cand.strategy as string;
    let targetStrategy: LocatorStrategy;

    if (CANONICAL_LOCATOR_STRATEGIES.includes(rawStrategy as LocatorStrategy)) {
      targetStrategy = rawStrategy as LocatorStrategy;
    } else if (rawStrategy === 'ID' || rawStrategy === 'NAME' || rawStrategy === 'CLASS_NAME') {
      // Explicit alias conversion: backend does not have ID/NAME/CLASS_NAME in LocatorStrategy enum.
      // Convert to canonical CSS selector.
      targetStrategy = 'CSS';
    } else {
      throw new ObjectMappingError(
        `Unsupported locator strategy '${rawStrategy}'. Supported canonical strategies are: ${CANONICAL_LOCATOR_STRATEGIES.join(
          ', '
        )}`,
        'locators'
      );
    }

    const normalizedValue = normalizeLocator(rawStrategy, cand.value, staged.metadata);
    return {
      strategy: targetStrategy,
      value: normalizedValue,
      priority: index + 1, // Ensure sequential 1-based priority
      enabled: true,
      exact: cand.exact !== undefined ? Boolean(cand.exact) : undefined,
    };
  });

  return {
    name,
    description: description || undefined,
    category: category || undefined,
    locators: mappedLocators,
  };
}

/**
 * Normalizes a locator candidate from extension, bridge, or event payloads into the canonical frontend LocatorCandidate contract.
 *
 * Canonical Contract & Conflict Resolution:
 * 1. When `matchCount` is a valid number, it is the authoritative measurement of DOM elements:
 *    - `matchCount === 1` => `unique: true`, `valid: true`.
 *    - `matchCount > 1`   => `unique: false`, `valid: true`.
 *    - `matchCount === 0` => `unique: false`, `valid: false`.
 *    Any conflicting boolean flag (e.g., unique=true when matchCount=2) is overridden by matchCount.
 * 2. When `matchCount` is absent or undefined (e.g. legacy payloads):
 *    - If `unique` or legacy `isUnique` is true => `matchCount: 1`, `unique: true`, `valid: true`.
 *    - If false or absent => `matchCount: 0`, `unique: false`, `valid: Boolean(valid ?? isValid ?? false)`.
 * 3. Strategy, value, priority, enabled, score, and description are safely normalized.
 */
export function normalizeCandidate(c: any): LocatorCandidate {
  if (!c || typeof c !== 'object') {
    return {
      strategy: 'CSS',
      value: '',
      exact: false,
      priority: 1,
      enabled: false,
      matchCount: 0,
      unique: false,
      valid: false,
    };
  }

  const hasCount = typeof c.matchCount === 'number' && !isNaN(c.matchCount);
  const matchCount = hasCount ? Math.max(0, c.matchCount) : (c.unique ?? c.isUnique) ? 1 : 0;
  const unique = hasCount ? matchCount === 1 : Boolean(c.unique ?? c.isUnique);
  const valid = hasCount ? matchCount > 0 : Boolean(c.valid ?? c.isValid ?? unique);

  return {
    strategy: c.strategy || 'CSS',
    value: c.value || '',
    exact: c.exact !== undefined ? Boolean(c.exact) : false,
    priority: typeof c.priority === 'number' ? c.priority : 1,
    enabled: c.enabled !== false,
    matchCount,
    unique,
    valid,
    score: typeof c.score === 'number' ? c.score : undefined,
    description: c.description,
  };
}


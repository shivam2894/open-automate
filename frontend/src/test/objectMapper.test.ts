import { describe, expect, it } from 'vitest';
import {
  CANONICAL_LOCATOR_STRATEGIES,
  mapStagedObjectToCreatePayload,
  normalizeCandidate,
  normalizeLocator,
  normalizeTestIdValue,
  ObjectMappingError,
} from '../utils/objectMapper';
import type { LocatorCandidate, StagedTestObject } from '../types';

describe('Object Mapper & Normalization (Phase E5A)', () => {
  describe('normalizeTestIdValue', () => {
    it('normalizes standard [data-testid="..."] selector to bare identifier', () => {
      expect(normalizeTestIdValue('[data-testid="submit-btn"]')).toBe('submit-btn');
    });

    it('normalizes single-quoted [data-testid=\'...\'] selector', () => {
      expect(normalizeTestIdValue("[data-testid='submit-btn']")).toBe('submit-btn');
    });

    it('normalizes alternative test ID attributes (data-qa, data-cy, data-test, data-test-id)', () => {
      expect(normalizeTestIdValue('[data-qa="checkout-btn"]')).toBe('checkout-btn');
      expect(normalizeTestIdValue('[data-cy="nav-item"]')).toBe('nav-item');
      expect(normalizeTestIdValue('[data-test="search-input"]')).toBe('search-input');
      expect(normalizeTestIdValue('[data-test-id="user-profile"]')).toBe('user-profile');
      expect(normalizeTestIdValue('[data-automation-id="login-field"]')).toBe('login-field');
    });

    it('preserves already-normalized bare test ID identifiers', () => {
      expect(normalizeTestIdValue('btn-checkout')).toBe('btn-checkout');
      expect(normalizeTestIdValue('login_field_1')).toBe('login_field_1');
      expect(normalizeTestIdValue('app.header.logo')).toBe('app.header.logo');
    });

    it('falls back to metadata.testId if the raw value is an ambiguous selector', () => {
      expect(normalizeTestIdValue('div.submit[data-qa="btn"]', 'btn')).toBe('btn');
    });

    it('throws ObjectMappingError for blank value', () => {
      expect(() => normalizeTestIdValue('   ')).toThrow(ObjectMappingError);
    });

    it('throws ObjectMappingError for invalid/unrecognized test ID selector without metadata fallback', () => {
      expect(() => normalizeTestIdValue('#btn-submit')).toThrow(ObjectMappingError);
      expect(() => normalizeTestIdValue('.primary-button')).toThrow(ObjectMappingError);
    });
  });

  describe('normalizeLocator for all 8 strategies', () => {
    it('normalizes PLACEHOLDER selector if generated with brackets', () => {
      expect(normalizeLocator('PLACEHOLDER', '[placeholder="Enter email"]')).toBe('Enter email');
      expect(normalizeLocator('PLACEHOLDER', 'Enter email')).toBe('Enter email');
    });

    it('normalizes ALT_TEXT selector if generated with brackets', () => {
      expect(normalizeLocator('ALT_TEXT', '[alt="Company Logo"]')).toBe('Company Logo');
      expect(normalizeLocator('ALT_TEXT', 'Company Logo')).toBe('Company Logo');
    });

    it('preserves ROLE expression format matching PlaywrightLocatorResolver', () => {
      expect(normalizeLocator('ROLE', 'button[name="Submit Order"]')).toBe('button[name="Submit Order"]');
      expect(normalizeLocator('ROLE', 'textbox')).toBe('textbox');
    });

    it('preserves LABEL text', () => {
      expect(normalizeLocator('LABEL', 'Username')).toBe('Username');
    });

    it('preserves TEXT value', () => {
      expect(normalizeLocator('TEXT', 'Sign In with SSO')).toBe('Sign In with SSO');
    });

    it('preserves CSS selector as-is', () => {
      expect(normalizeLocator('CSS', 'div.card > button.primary:nth-of-type(1)')).toBe(
        'div.card > button.primary:nth-of-type(1)'
      );
    });

    it('preserves XPATH expression as-is', () => {
      expect(normalizeLocator('XPATH', '//button[@type="submit" and text()="Login"]')).toBe(
        '//button[@type="submit" and text()="Login"]'
      );
    });

    it('normalizes legacy ID alias to valid CSS ID selector', () => {
      expect(normalizeLocator('ID', 'submit-btn')).toBe('#submit-btn');
      expect(normalizeLocator('ID', '#submit-btn')).toBe('#submit-btn');
    });

    it('normalizes legacy NAME alias to valid CSS attribute selector', () => {
      expect(normalizeLocator('NAME', 'username')).toBe('[name="username"]');
      expect(normalizeLocator('NAME', '[name="username"]')).toBe('[name="username"]');
    });

    it('normalizes legacy CLASS_NAME alias to valid CSS class selector', () => {
      expect(normalizeLocator('CLASS_NAME', 'btn primary')).toBe('.btn.primary');
      expect(normalizeLocator('CLASS_NAME', '.btn.primary')).toBe('.btn.primary');
    });

    it('rejects unsupported locator strategies with ObjectMappingError', () => {
      expect(() => normalizeLocator('INVALID_STRATEGY' as any, 'div')).toThrow(
        /Unsupported locator strategy: 'INVALID_STRATEGY'/
      );
      expect(() => normalizeLocator('TAG_NAME' as any, 'button')).toThrow(
        /Unsupported locator strategy: 'TAG_NAME'/
      );
    });
  });

  describe('mapStagedObjectToCreatePayload', () => {
    const validCandidate: LocatorCandidate = {
      strategy: 'CSS',
      value: 'button#btn-submit',
      exact: true,
      priority: 1,
      enabled: true,
      matchCount: 1,
      unique: true,
      valid: true,
    };

    it('maps valid StagedTestObject to CreateTestObjectPayload', () => {
      const staged: StagedTestObject = {
        id: 'staged_1',
        name: 'Submit_Button',
        description: 'Main form submit button',
        category: 'Checkout',
        locators: [
          {
            strategy: 'TEST_ID',
            value: '[data-qa="btn-checkout"]',
            exact: false,
            priority: 2,
            enabled: true,
            matchCount: 1,
            unique: true,
            valid: true,
          },
          {
            strategy: 'ROLE',
            value: 'button[name="Checkout"]',
            exact: true,
            priority: 1,
            enabled: true,
            matchCount: 1,
            unique: true,
            valid: true,
          },
        ],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      const payload = mapStagedObjectToCreatePayload(staged);

      expect(payload.name).toBe('Submit_Button');
      expect(payload.description).toBe('Main form submit button');
      expect(payload.category).toBe('Checkout');
      expect(payload.locators).toHaveLength(2);

      // Verify locators sorted by priority (1 then 2)
      expect(payload.locators[0].strategy).toBe('ROLE');
      expect(payload.locators[0].value).toBe('button[name="Checkout"]');
      expect(payload.locators[0].priority).toBe(1);
      expect(payload.locators[0].exact).toBe(true);

      // Verify TEST_ID was normalized to bare token
      expect(payload.locators[1].strategy).toBe('TEST_ID');
      expect(payload.locators[1].value).toBe('btn-checkout');
      expect(payload.locators[1].priority).toBe(2);
      expect(payload.locators[1].exact).toBe(false);
    });

    it('filters out disabled locator candidates', () => {
      const staged: StagedTestObject = {
        id: 'staged_2',
        name: 'Login_Link',
        locators: [
          validCandidate,
          {
            ...validCandidate,
            strategy: 'XPATH',
            value: '/html/body/div/a',
            enabled: false,
            priority: 2,
          },
        ],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      const payload = mapStagedObjectToCreatePayload(staged);
      expect(payload.locators).toHaveLength(1);
      expect(payload.locators[0].strategy).toBe('CSS');
    });

    it('rejects if no locators are enabled', () => {
      const staged: StagedTestObject = {
        id: 'staged_3',
        name: 'Disabled_Object',
        locators: [
          {
            ...validCandidate,
            enabled: false,
          },
        ],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      expect(() => mapStagedObjectToCreatePayload(staged)).toThrow(
        'At least one locator strategy must be enabled'
      );
    });

    it('validates name constraints (empty, regex, max length)', () => {
      const baseStaged: StagedTestObject = {
        id: 'staged_4',
        name: '',
        locators: [validCandidate],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      // Empty name
      expect(() => mapStagedObjectToCreatePayload(baseStaged)).toThrow('Object name is required');

      // Invalid character (starts with space)
      expect(() =>
        mapStagedObjectToCreatePayload({ ...baseStaged, name: ' Invalid_Name' })
      ).toThrow('cannot start with a space');

      // Invalid characters (@!$)
      expect(() =>
        mapStagedObjectToCreatePayload({ ...baseStaged, name: 'Button@#$%^' })
      ).toThrow('must contain only alphanumeric characters');

      // Exceeds 64 characters
      const longName = 'A'.repeat(65);
      expect(() =>
        mapStagedObjectToCreatePayload({ ...baseStaged, name: longName })
      ).toThrow('cannot exceed 64 characters');
    });

    it('validates description and category length', () => {
      const baseStaged: StagedTestObject = {
        id: 'staged_5',
        name: 'Valid_Name',
        locators: [validCandidate],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      expect(() =>
        mapStagedObjectToCreatePayload({
          ...baseStaged,
          description: 'A'.repeat(501),
        })
      ).toThrow('Description cannot exceed 500 characters');

      expect(() =>
        mapStagedObjectToCreatePayload({
          ...baseStaged,
          category: 'C'.repeat(65),
        })
      ).toThrow('Category cannot exceed 64 characters');
    });

    it('converts legacy alias strategies (ID, NAME, CLASS_NAME) to canonical CSS strategy in payload', () => {
      const staged: StagedTestObject = {
        id: 'staged_alias',
        name: 'Legacy_Elements',
        locators: [
          { strategy: 'ID' as any, value: 'login-btn', priority: 1, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'NAME' as any, value: 'user_email', priority: 2, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'CLASS_NAME' as any, value: 'btn primary submit', priority: 3, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
        ],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      const payload = mapStagedObjectToCreatePayload(staged);
      expect(payload.locators).toHaveLength(3);

      // All 3 should be converted to canonical CSS strategy
      expect(payload.locators[0].strategy).toBe('CSS');
      expect(payload.locators[0].value).toBe('#login-btn');
      expect(payload.locators[0].priority).toBe(1);

      expect(payload.locators[1].strategy).toBe('CSS');
      expect(payload.locators[1].value).toBe('[name="user_email"]');
      expect(payload.locators[1].priority).toBe(2);

      expect(payload.locators[2].strategy).toBe('CSS');
      expect(payload.locators[2].value).toBe('.btn.primary.submit');
      expect(payload.locators[2].priority).toBe(3);
    });

    it('rejects unsupported locator strategies in mapStagedObjectToCreatePayload', () => {
      const staged: StagedTestObject = {
        id: 'staged_unsupported',
        name: 'Invalid_Element',
        locators: [
          { strategy: 'CUSTOM_UNKNOWN' as any, value: 'custom-val', priority: 1, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
        ],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      expect(() => mapStagedObjectToCreatePayload(staged)).toThrow(
        /Unsupported locator strategy 'CUSTOM_UNKNOWN'/
      );
    });

    it('produces a serialized JSON payload that strictly conforms to backend CreateTestObjectRequest contract', () => {
      const staged: StagedTestObject = {
        id: 'staged_contract',
        name: 'Checkout_Submit_Button',
        description: 'Primary checkout submission button',
        category: 'Checkout',
        locators: [
          { strategy: 'TEST_ID', value: '[data-testid="checkout-submit"]', priority: 1, enabled: true, exact: true, matchCount: 1, unique: true, valid: true },
          { strategy: 'ROLE', value: 'button[name="Place Order"]', priority: 2, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'PLACEHOLDER', value: '[placeholder="Enter Coupon"]', priority: 3, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'ALT_TEXT', value: '[alt="Shopping Cart"]', priority: 4, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'LABEL', value: 'I agree to Terms', priority: 5, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'TEXT', value: 'Place Order', priority: 6, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'CSS', value: '#checkout-btn', priority: 7, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
          { strategy: 'XPATH', value: '//button[@id="checkout-btn"]', priority: 8, enabled: true, exact: false, matchCount: 1, unique: true, valid: true },
        ],
        stagedAt: new Date().toISOString(),
        status: 'STAGED_LOCAL',
      };

      const payload = mapStagedObjectToCreatePayload(staged);
      const json = JSON.stringify(payload);
      const parsed = JSON.parse(json);

      // Verify top-level DTO fields
      expect(parsed.name).toBe('Checkout_Submit_Button');
      expect(parsed.description).toBe('Primary checkout submission button');
      expect(parsed.category).toBe('Checkout');
      expect(Array.isArray(parsed.locators)).toBe(true);
      expect(parsed.locators).toHaveLength(8);

      // Verify every locator has a strategy strictly present in CANONICAL_LOCATOR_STRATEGIES
      for (const loc of parsed.locators) {
        expect(CANONICAL_LOCATOR_STRATEGIES).toContain(loc.strategy);
        expect(typeof loc.priority).toBe('number');
        expect(loc.priority).toBeGreaterThan(0);
        expect(loc.enabled).toBe(true);
        expect(typeof loc.value).toBe('string');
        expect(loc.value.length).toBeGreaterThan(0);
      }

      // Verify exact normalized values
      expect(parsed.locators[0].strategy).toBe('TEST_ID');
      expect(parsed.locators[0].value).toBe('checkout-submit'); // bare token

      expect(parsed.locators[2].strategy).toBe('PLACEHOLDER');
      expect(parsed.locators[2].value).toBe('Enter Coupon'); // unwrapped

      expect(parsed.locators[3].strategy).toBe('ALT_TEXT');
      expect(parsed.locators[3].value).toBe('Shopping Cart'); // unwrapped
    });
  });

  describe('normalizeCandidate (Phase D Data Contract & Normalization)', () => {
    it('normalizes candidate with exactly 1 match to unique=true and valid=true', () => {
      const candidate = normalizeCandidate({
        strategy: 'CSS',
        value: '#submit-btn',
        matchCount: 1,
      });

      expect(candidate.matchCount).toBe(1);
      expect(candidate.unique).toBe(true);
      expect(candidate.valid).toBe(true);
      expect(candidate.enabled).toBe(true);
    });

    it('normalizes candidate with multiple matches to unique=false and valid=true', () => {
      const candidate = normalizeCandidate({
        strategy: 'CSS',
        value: '.btn-action',
        matchCount: 4,
      });

      expect(candidate.matchCount).toBe(4);
      expect(candidate.unique).toBe(false);
      expect(candidate.valid).toBe(true);
    });

    it('normalizes candidate with 0 matches to unique=false and valid=false', () => {
      const candidate = normalizeCandidate({
        strategy: 'XPATH',
        value: '//button[@id="missing"]',
        matchCount: 0,
      });

      expect(candidate.matchCount).toBe(0);
      expect(candidate.unique).toBe(false);
      expect(candidate.valid).toBe(false);
    });

    it('resolves contradiction: authoritative matchCount overrides conflicting unique=true flag', () => {
      const candidate = normalizeCandidate({
        strategy: 'ROLE',
        value: 'button[name="Submit"]',
        matchCount: 2,
        unique: true, // Contradictory flag
        isUnique: true,
      });

      // matchCount === 2 MUST take precedence: not unique!
      expect(candidate.matchCount).toBe(2);
      expect(candidate.unique).toBe(false);
      expect(candidate.valid).toBe(true);
    });

    it('normalizes legacy payload containing only isUnique=true when matchCount is absent', () => {
      const candidate = normalizeCandidate({
        strategy: 'TEST_ID',
        value: 'username-field',
        isUnique: true,
      });

      expect(candidate.matchCount).toBe(1);
      expect(candidate.unique).toBe(true);
      expect(candidate.valid).toBe(true);
    });

    it('normalizes modern payload containing unique=true when matchCount is absent', () => {
      const candidate = normalizeCandidate({
        strategy: 'LABEL',
        value: 'Password',
        unique: true,
      });

      expect(candidate.matchCount).toBe(1);
      expect(candidate.unique).toBe(true);
      expect(candidate.valid).toBe(true);
    });

    it('safely handles absent, empty, or non-object candidate payloads', () => {
      const fromNull = normalizeCandidate(null);
      expect(fromNull.matchCount).toBe(0);
      expect(fromNull.unique).toBe(false);
      expect(fromNull.valid).toBe(false);
      expect(fromNull.enabled).toBe(false);

      const fromEmpty = normalizeCandidate({});
      expect(fromEmpty.strategy).toBe('CSS');
      expect(fromEmpty.matchCount).toBe(0);
      expect(fromEmpty.unique).toBe(false);
      expect(fromEmpty.valid).toBe(false);
      expect(fromEmpty.enabled).toBe(true);
    });
  });
});


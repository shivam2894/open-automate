/**
 * OpenAutomate Frontend & Locator Engine Regression Tests (Phase E4-R1)
 *
 * Verifies:
 * - LOC-01: Broken TEXT evaluation resolved (ordinary text, quotes/brackets, Unicode, nested markup)
 * - LOC-02: Non-data-testid attributes (data-qa, data-cy, data-test) preserve source attribute
 * - LOC-03: LABEL uniqueness properly counts all matching controls without find() short-circuit
 * - LOC-04: Implicit HTML roles recognized (<input type="text"> as textbox, <button> as button, etc.)
 * - LOC-05: CSS computation fallback emits valid hierarchical CSS, never XPath syntax
 * - STG-01: Local staging isolated per project during SPA navigation without bleed
 */

import { renderHook, act } from '@testing-library/react';
import { describe, expect, it, beforeEach, afterEach } from 'vitest';
import {
  computeCssSelector,
  evaluateSelectorMatch,
  extractMetadata,
  generateLocatorCandidates,
  getImplicitAriaRole,
} from '../../../extension/src/content/locator-engine';
import { useExtensionBridge } from '../hooks/useExtensionBridge';

describe('Phase E4-R1 Locator Engine Regression Suite', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
  });

  afterEach(() => {
    document.body.innerHTML = '';
  });

  describe('LOC-01: TEXT Strategy Evaluation', () => {
    it('evaluates ordinary text without throwing querySelectorAll SyntaxError', () => {
      document.body.innerHTML = `
        <button id="btn1">Sign In</button>
        <button id="btn2">Create Account</button>
      `;
      const btn = document.getElementById('btn1') as HTMLElement;

      const result = evaluateSelectorMatch('TEXT', 'Sign In', btn);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
      expect(result.matchesTarget).toBe(true);
    });

    it('evaluates text containing quotes, brackets, and special characters', () => {
      document.body.innerHTML = `
        <div id="item1">Add to "Cart" [Special Edition]</div>
        <div id="item2">Price: $49.99 (USD)</div>
      `;
      const item1 = document.getElementById('item1') as HTMLElement;

      const result = evaluateSelectorMatch('TEXT', 'Add to "Cart" [Special Edition]', item1);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
      expect(result.matchesTarget).toBe(true);

      const result2 = evaluateSelectorMatch('TEXT', 'Price: $49.99 (USD)');
      expect(result2.isValid).toBe(true);
      expect(result2.isUnique).toBe(true);
    });

    it('evaluates Unicode and multi-language text correctly', () => {
      document.body.innerHTML = `
        <span id="jp">ユーザー登録</span>
        <span id="fr">Café & Thé</span>
      `;
      const jp = document.getElementById('jp') as HTMLElement;

      const result = evaluateSelectorMatch('TEXT', 'ユーザー登録', jp);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);

      const resultFr = evaluateSelectorMatch('TEXT', 'Café & Thé');
      expect(resultFr.isValid).toBe(true);
      expect(resultFr.isUnique).toBe(true);
    });

    it('handles nested markup without duplicate container matches', () => {
      document.body.innerHTML = `
        <button id="outer">
          <span id="inner">Checkout Now</span>
        </button>
      `;
      const inner = document.getElementById('inner') as HTMLElement;

      // Only the innermost element with exact text should be counted
      const result = evaluateSelectorMatch('TEXT', 'Checkout Now', inner);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
      expect(result.matchesTarget).toBe(true);
    });

    it('correctly reports non-uniqueness for repeated text in DOM', () => {
      document.body.innerHTML = `
        <div class="row"><button>Select</button></div>
        <div class="row"><button>Select</button></div>
        <div class="row"><button>Select</button></div>
      `;

      const result = evaluateSelectorMatch('TEXT', 'Select');
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(false);
      expect(result.matchCount).toBe(3);
    });

    it('reports zero matches and invalid for missing text', () => {
      document.body.innerHTML = `<div>Welcome back</div>`;
      const result = evaluateSelectorMatch('TEXT', 'Log Out');
      expect(result.isValid).toBe(false);
      expect(result.isUnique).toBe(false);
      expect(result.matchCount).toBe(0);
    });
  });

  describe('LOC-02: Alternative Test ID Attributes', () => {
    it('captures data-qa attribute and generates [data-qa="..."] candidate', () => {
      document.body.innerHTML = `<button data-qa="login-submit-btn">Submit</button>`;
      const btn = document.querySelector('button') as HTMLElement;

      const meta = extractMetadata(btn);
      expect(meta.testId).toBe('login-submit-btn');
      expect(meta.testIdAttr).toBe('data-qa');

      const candidates = generateLocatorCandidates(btn, meta);
      const testIdCand = candidates.find((c) => c.strategy === 'TEST_ID');
      expect(testIdCand).toBeDefined();
      expect(testIdCand?.value).toBe('[data-qa="login-submit-btn"]');
      expect(testIdCand?.isUnique).toBe(true);
      expect(testIdCand?.matchCount).toBe(1);
    });

    it('captures data-cy attribute and generates [data-cy="..."] candidate', () => {
      document.body.innerHTML = `<input data-cy="email-input" type="email" />`;
      const input = document.querySelector('input') as HTMLElement;

      const meta = extractMetadata(input);
      expect(meta.testId).toBe('email-input');
      expect(meta.testIdAttr).toBe('data-cy');

      const candidates = generateLocatorCandidates(input, meta);
      const testIdCand = candidates.find((c) => c.strategy === 'TEST_ID');
      expect(testIdCand?.value).toBe('[data-cy="email-input"]');
      expect(testIdCand?.isUnique).toBe(true);
    });

    it('evaluates bare test-ID values across all supported attributes in evaluateSelectorMatch', () => {
      document.body.innerHTML = `
        <div data-qa="qa-widget">Widget 1</div>
        <div data-cy="cy-widget">Widget 2</div>
      `;

      const qaRes = evaluateSelectorMatch('TEST_ID', 'qa-widget');
      expect(qaRes.isValid).toBe(true);
      expect(qaRes.isUnique).toBe(true);
      expect(qaRes.matchCount).toBe(1);

      const cyRes = evaluateSelectorMatch('TEST_ID', 'cy-widget');
      expect(cyRes.isValid).toBe(true);
      expect(cyRes.isUnique).toBe(true);
      expect(cyRes.matchCount).toBe(1);
    });
  });

  describe('LOC-03: LABEL Strategy Uniqueness Evaluation', () => {
    it('identifies unique associated label and control', () => {
      document.body.innerHTML = `
        <form>
          <label for="username">Username</label>
          <input id="username" type="text" />
        </form>
      `;
      const input = document.getElementById('username') as HTMLElement;

      const result = evaluateSelectorMatch('LABEL', 'Username', input);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
      expect(result.matchesTarget).toBe(true);
    });

    it('accurately reports non-uniqueness when duplicate labels exist in different forms', () => {
      document.body.innerHTML = `
        <form id="billing">
          <label for="b_email">Email Address</label>
          <input id="b_email" type="email" />
        </form>
        <form id="shipping">
          <label for="s_email">Email Address</label>
          <input id="s_email" type="email" />
        </form>
      `;

      const result = evaluateSelectorMatch('LABEL', 'Email Address');
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(false);
      expect(result.matchCount).toBe(2);
    });

    it('handles wrapping label controls', () => {
      document.body.innerHTML = `
        <label>
          Subscribe to newsletter
          <input type="checkbox" id="newsletter" />
        </label>
      `;
      const chk = document.getElementById('newsletter') as HTMLElement;

      const result = evaluateSelectorMatch('LABEL', 'Subscribe to newsletter', chk);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
      expect(result.matchesTarget).toBe(true);
    });
  });

  describe('LOC-04: Implicit HTML Role Semantics', () => {
    it('recognizes <input type="text"> as implicit textbox role', () => {
      document.body.innerHTML = `<input type="text" aria-label="First Name" />`;
      const input = document.querySelector('input') as HTMLElement;

      expect(getImplicitAriaRole(input)).toBe('textbox');

      const result = evaluateSelectorMatch('ROLE', 'textbox[name="First Name"]', input);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
      expect(result.matchesTarget).toBe(true);
    });

    it('recognizes <textarea> as implicit textbox role', () => {
      document.body.innerHTML = `<textarea placeholder="Leave a comment"></textarea>`;
      const textarea = document.querySelector('textarea') as HTMLElement;

      expect(getImplicitAriaRole(textarea)).toBe('textbox');

      const result = evaluateSelectorMatch('ROLE', 'textbox[name="Leave a comment"]', textarea);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
    });

    it('recognizes <a href="..."> as implicit link role', () => {
      document.body.innerHTML = `<a href="/dashboard">Go to Dashboard</a>`;
      const link = document.querySelector('a') as HTMLElement;

      expect(getImplicitAriaRole(link)).toBe('link');

      const result = evaluateSelectorMatch('ROLE', 'link[name="Go to Dashboard"]', link);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
      expect(result.matchCount).toBe(1);
    });

    it('recognizes <button> as implicit button role', () => {
      document.body.innerHTML = `<button>Confirm Order</button>`;
      const btn = document.querySelector('button') as HTMLElement;

      expect(getImplicitAriaRole(btn)).toBe('button');

      const result = evaluateSelectorMatch('ROLE', 'button[name="Confirm Order"]', btn);
      expect(result.isValid).toBe(true);
      expect(result.isUnique).toBe(true);
    });

    it('recognizes Phase 1 form controls implicit ARIA roles correctly', () => {
      document.body.innerHTML = `
        <input id="chk" type="checkbox" />
        <input id="rad" type="radio" />
        <input id="rng" type="range" min="0" max="100" />
        <select id="single-sel"><option id="opt1">Opt 1</option></select>
        <select id="multi-sel" multiple><option id="opt2">Opt 2</option></select>
      `;
      const chk = document.getElementById('chk') as HTMLElement;
      const rad = document.getElementById('rad') as HTMLElement;
      const rng = document.getElementById('rng') as HTMLElement;
      const singleSel = document.getElementById('single-sel') as HTMLElement;
      const multiSel = document.getElementById('multi-sel') as HTMLElement;
      const opt1 = document.getElementById('opt1') as HTMLElement;

      expect(getImplicitAriaRole(chk)).toBe('checkbox');
      expect(getImplicitAriaRole(rad)).toBe('radio');
      expect(getImplicitAriaRole(rng)).toBe('slider');
      expect(getImplicitAriaRole(singleSel)).toBe('combobox');
      expect(getImplicitAriaRole(multiSel)).toBe('listbox');
      expect(getImplicitAriaRole(opt1)).toBe('option');
    });
  });

  describe('LOC-06: Phase 1 Web Spy Candidate Generation Across Form Controls', () => {
    it('generates valid candidates for all 11+ Phase 1 form controls', () => {
      document.body.innerHTML = `
        <form id="test-form">
          <input id="chk-terms" type="checkbox" aria-label="Accept Terms" />
          <input id="rad-card" type="radio" name="pay" aria-label="Credit Card" />
          <div id="sw-dark" role="switch" aria-label="Dark Mode" aria-checked="false"></div>
          <div id="aria-chk" role="checkbox" aria-label="Newsletter" aria-checked="false"></div>
          <select id="sel-country" aria-label="Country"><option value="US">USA</option></select>
          <select id="sel-skills" multiple aria-label="Skills"><option value="ts">TypeScript</option></select>
          <input id="rng-vol" type="range" aria-label="Volume" min="0" max="100" />
          <input id="clr-theme" type="color" aria-label="Theme Color" value="#3b82f6" />
          <input id="dt-start" type="date" aria-label="Start Date" />
          <input id="tm-alarm" type="time" aria-label="Alarm Time" />
          <input id="dt-meeting" type="datetime-local" aria-label="Meeting Time" />
          <div id="custom-dropdown-trigger" role="combobox" aria-label="Custom Select" aria-expanded="false">Select Option</div>
          <div id="custom-opt-1" role="option" aria-label="Custom Option 1">Option 1</div>
        </form>
      `;

      const controls = [
        'chk-terms',
        'rad-card',
        'sw-dark',
        'aria-chk',
        'sel-country',
        'sel-skills',
        'rng-vol',
        'clr-theme',
        'dt-start',
        'tm-alarm',
        'dt-meeting',
        'custom-dropdown-trigger',
        'custom-opt-1',
      ];

      for (const id of controls) {
        const el = document.getElementById(id) as HTMLElement;
        expect(el).not.toBeNull();
        const meta = extractMetadata(el);
        const candidates = generateLocatorCandidates(el, meta);
        expect(candidates.length).toBeGreaterThan(0);
        // Best candidate should have high score and match the element
        const best = candidates[0];
        expect(best.strategy).toBeDefined();
        expect(best.value).toBeDefined();
        const evalResult = evaluateSelectorMatch(best.strategy, best.value, el);
        expect(evalResult.isValid).toBe(true);
        expect(evalResult.isUnique).toBe(true);
      }
    });
  });

  describe('LOC-05: CSS Hierarchy & Fallback Correctness', () => {
    it('computes hierarchical CSS selector path instead of falling back to XPath', () => {
      document.body.innerHTML = `
        <main>
          <section>
            <div>
              <span>Target Content</span>
            </div>
          </section>
        </main>
      `;
      const span = document.querySelector('span') as HTMLElement;

      const cssSel = computeCssSelector(span);
      // Must NOT be an XPath expression
      expect(cssSel.startsWith('//')).toBe(false);
      expect(cssSel).toContain('span');

      // Must be valid CSS queryable via document.querySelectorAll without throwing
      const matches = document.querySelectorAll(cssSel);
      expect(matches.length).toBe(1);
      expect(matches[0]).toBe(span);
    });

    it('strictly separates CSS from XPath evaluation in evaluateSelectorMatch', () => {
      document.body.innerHTML = `<div id="card">Card Item</div>`;

      // CSS strategy with invalid selector returns structured error
      const badCss = evaluateSelectorMatch('CSS', 'div:invalid-pseudo-class(');
      expect(badCss.isValid).toBe(false);
      expect(badCss.errorMessage).toBeDefined();

      // XPath strategy evaluates valid XPath
      const xpathRes = evaluateSelectorMatch('XPATH', '//div[@id="card"]');
      expect(xpathRes.isValid).toBe(true);
      expect(xpathRes.isUnique).toBe(true);
      expect(xpathRes.matchCount).toBe(1);
    });
  });
});

describe('Phase E4-R1 STG-01: Project-Scoped Staging Isolation', () => {
  beforeEach(() => {
    sessionStorage.clear();
  });

  afterEach(() => {
    sessionStorage.clear();
  });

  it('isolates staged objects between projects when navigating in React SPA', () => {
    // 1. Mount hook on Project A
    const { result, rerender } = renderHook(
      ({ projectId }) => useExtensionBridge(projectId, 'Project ' + projectId),
      { initialProps: { projectId: 'project_alpha' } }
    );

    // Initial state in Project A is empty
    expect(result.current.stagedObjects).toEqual([]);

    // 2. Stage object in Project A
    act(() => {
      result.current.stageObject({
        name: 'btn_submit_alpha',
        locators: [
          {
            strategy: 'CSS',
            value: '#submit-alpha',
            exact: true,
            priority: 1,
            enabled: true,
            matchCount: 1,
            unique: true,
            valid: true,
          },
        ],
      });
    });

    expect(result.current.stagedObjects.length).toBe(1);
    expect(result.current.stagedObjects[0].name).toBe('btn_submit_alpha');
    expect(result.current.stagedObjects[0].projectId).toBe('project_alpha');
    expect(result.current.stagedObjects[0].status).toBe('STAGED_LOCAL');

    // Verify sessionStorage has Project A's key
    const rawAlpha = sessionStorage.getItem('openautomate_staged_objects_project_alpha');
    expect(rawAlpha).not.toBeNull();
    expect(JSON.parse(rawAlpha!).length).toBe(1);

    // 3. Switch SPA route to Project B (re-render with new projectId)
    rerender({ projectId: 'project_beta' });

    // Project B must NOT see Project A's staged objects!
    expect(result.current.stagedObjects).toEqual([]);

    // 4. Stage an object in Project B
    act(() => {
      result.current.stageObject({
        name: 'btn_login_beta',
        locators: [
          {
            strategy: 'CSS',
            value: '#login-beta',
            exact: true,
            priority: 1,
            enabled: true,
            matchCount: 1,
            unique: true,
            valid: true,
          },
        ],
      });
    });

    expect(result.current.stagedObjects.length).toBe(1);
    expect(result.current.stagedObjects[0].name).toBe('btn_login_beta');
    expect(result.current.stagedObjects[0].projectId).toBe('project_beta');

    // Verify sessionStorage maintains both keys isolated
    const rawBeta = sessionStorage.getItem('openautomate_staged_objects_project_beta');
    expect(rawBeta).not.toBeNull();
    expect(JSON.parse(rawBeta!).length).toBe(1);
    expect(JSON.parse(rawAlpha!).length).toBe(1);

    // 5. Switch back to Project A
    rerender({ projectId: 'project_alpha' });

    // Project A's staged objects must be restored
    expect(result.current.stagedObjects.length).toBe(1);
    expect(result.current.stagedObjects[0].name).toBe('btn_submit_alpha');

    // 6. Clear Project A
    act(() => {
      result.current.clearStagedObjects();
    });

    expect(result.current.stagedObjects).toEqual([]);

    // Switch to Project B and verify Project B is completely unaffected
    rerender({ projectId: 'project_beta' });
    expect(result.current.stagedObjects.length).toBe(1);
    expect(result.current.stagedObjects[0].name).toBe('btn_login_beta');
  });
});

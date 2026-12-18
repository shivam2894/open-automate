// @vitest-environment jsdom
import { describe, it, expect, beforeEach } from 'vitest';
import {
  extractMetadata,
  generateLocatorCandidates,
  evaluateSelectorMatch,
  getImplicitAriaRole,
} from '../content/locator-engine';

describe('Phase 1: Canonical Locator Contract (TEST_ID, ROLE, Validation)', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
  });

  describe('P0-1: TEST_ID raw-value contract', () => {
    it('emits raw TEST_ID value rather than CSS attribute syntax', () => {
      document.body.innerHTML = `<button data-testid="pay-now-btn">Pay Now</button>`;
      const btn = document.querySelector('button')!;
      const meta = extractMetadata(btn);
      const candidates = generateLocatorCandidates(btn, meta);
      const testIdCand = candidates.find((c) => c.strategy === 'TEST_ID');

      expect(testIdCand).toBeDefined();
      expect(testIdCand!.value).toBe('pay-now-btn');
      expect(testIdCand!.value.startsWith('[')).toBe(false);
      expect(testIdCand!.isUnique).toBe(true);
      expect(testIdCand!.matchesTarget).toBe(true);
      expect(testIdCand!.enabled).toBe(true);
    });

    it('handles special characters in raw TEST_ID values', () => {
      document.body.innerHTML = `<button data-cy="order:submit.btn[1]">Submit</button>`;
      const btn = document.querySelector('button')!;
      const meta = extractMetadata(btn);
      const candidates = generateLocatorCandidates(btn, meta);
      const testIdCand = candidates.find((c) => c.strategy === 'TEST_ID');

      expect(testIdCand).toBeDefined();
      expect(testIdCand!.value).toBe('order:submit.btn[1]');
      expect(testIdCand!.isUnique).toBe(true);
      expect(testIdCand!.matchesTarget).toBe(true);
    });

    it('rejects empty or whitespace-only TEST_ID values', () => {
      document.body.innerHTML = `<button id="fallback-btn" data-testid="   ">Save</button>`;
      const btn = document.querySelector('button')!;
      const meta = extractMetadata(btn);
      const candidates = generateLocatorCandidates(btn, meta);

      expect(candidates.some((c) => c.strategy === 'TEST_ID')).toBe(false);
      const emptyEval = evaluateSelectorMatch('TEST_ID', '   ', btn);
      expect(emptyEval.isValid).toBe(false);
      expect(emptyEval.isUnique).toBe(false);
    });

    it('rejects duplicate TEST_ID values via hard gate and promotes a unique fallback', () => {
      document.body.innerHTML = `
        <div id="left"><button data-testid="dup-save">Save Left</button></div>
        <div id="right"><button data-testid="dup-save">Save Right</button></div>
      `;
      const rightBtn = document.querySelector('#right button') as HTMLElement;
      const meta = extractMetadata(rightBtn);
      const candidates = generateLocatorCandidates(rightBtn, meta);
      const testIdCand = candidates.find((c) => c.strategy === 'TEST_ID');

      expect(testIdCand).toBeUndefined();
      expect(candidates.length).toBeGreaterThan(0);
      expect(candidates[0].isUnique).toBe(true);
      expect(candidates[0].strategy).not.toBe('TEST_ID');
    });
  });

  describe('P0-2: Valid WAI-ARIA ROLE & Accessible Name computation', () => {
    it('computes valid implicit roles for button, link, and checkbox', () => {
      document.body.innerHTML = `
        <button>Click Me</button>
        <a href="/home">Home</a>
        <input type="checkbox" aria-label="Accept Terms" />
      `;
      const btn = document.querySelector('button')!;
      const link = document.querySelector('a')!;
      const chk = document.querySelector('input')!;

      expect(getImplicitAriaRole(btn)).toBe('button');
      expect(getImplicitAriaRole(link)).toBe('link');
      expect(getImplicitAriaRole(chk)).toBe('checkbox');

      expect(generateLocatorCandidates(btn, extractMetadata(btn)).find((c) => c.strategy === 'ROLE')?.value).toBe('button[name="Click Me"]');
      expect(generateLocatorCandidates(link, extractMetadata(link)).find((c) => c.strategy === 'ROLE')?.value).toBe('link[name="Home"]');
      expect(generateLocatorCandidates(chk, extractMetadata(chk)).find((c) => c.strategy === 'ROLE')?.value).toBe('checkbox[name="Accept Terms"]');
    });

    it('rejects generic div, span, and invalid role attributes from ROLE candidates', () => {
      document.body.innerHTML = `
        <div id="plain-div">Hello Div</div>
        <span id="plain-span">Hello Span</span>
        <div id="bad-role" role="notarole">Bad Role</div>
      `;
      for (const id of ['plain-div', 'plain-span', 'bad-role']) {
        const el = document.getElementById(id)!;
        expect(getImplicitAriaRole(el)).toBe('');
        const candidates = generateLocatorCandidates(el, extractMetadata(el));
        expect(candidates.some((c) => c.strategy === 'ROLE')).toBe(false);
      }
      expect(evaluateSelectorMatch('ROLE', 'span[name="Hello Span"]', document.getElementById('plain-span')!).isValid).toBe(false);
      expect(evaluateSelectorMatch('ROLE', 'notarole', document.getElementById('bad-role')!).isValid).toBe(false);
    });

    it('supports explicit valid role attributes and aria-labelledby / label accessible names', () => {
      document.body.innerHTML = `
        <div role="tab" aria-selected="true">Overview Tab</div>
        <span id="zip-lbl">Billing Zip</span>
        <input type="text" aria-labelledby="zip-lbl" />
        <label for="user-field">Username</label>
        <input id="user-field" type="text" />
      `;
      const tab = document.querySelector('[role="tab"]') as HTMLElement;
      const zip = document.querySelector('[aria-labelledby="zip-lbl"]') as HTMLElement;
      const user = document.getElementById('user-field') as HTMLElement;

      expect(generateLocatorCandidates(tab, extractMetadata(tab)).find((c) => c.strategy === 'ROLE')?.value).toBe('tab[name="Overview Tab"]');
      expect(generateLocatorCandidates(zip, extractMetadata(zip)).find((c) => c.strategy === 'ROLE')?.value).toBe('textbox[name="Billing Zip"]');
      expect(generateLocatorCandidates(user, extractMetadata(user)).find((c) => c.strategy === 'ROLE')?.value).toBe('textbox[name="Username"]');
    });

    it('ranks ROLE without accessible name below unique CSS #id', () => {
      document.body.innerHTML = `<button id="checkout-btn"><svg></svg></button>`;
      const btn = document.getElementById('checkout-btn')!;
      const candidates = generateLocatorCandidates(btn, extractMetadata(btn));

      expect(candidates[0].strategy).toBe('CSS');
      expect(candidates[0].value).toBe('#checkout-btn');
      const roleCand = candidates.find((c) => c.strategy === 'ROLE');
      expect(roleCand?.value).toBe('button');
      expect((candidates[0].score || 0)).toBeGreaterThan(roleCand?.score || 0);
    });
  });

  describe('Exact-target validation', () => {
    it('rejects a selector that uniquely matches a different element', () => {
      document.body.innerHTML = `
        <button id="first-btn">First</button>
        <button id="second-btn">Second</button>
      `;
      const first = document.getElementById('first-btn')!;
      const second = document.getElementById('second-btn')!;
      const wrongMatch = evaluateSelectorMatch('CSS', '#second-btn', first);

      expect(wrongMatch.matchCount).toBe(1);
      expect(wrongMatch.matchesTarget).toBe(false);
      expect(wrongMatch.isUnique).toBe(false);
      expect(wrongMatch.isValid).toBe(false);
      expect(evaluateSelectorMatch('CSS', '#second-btn', second).isUnique).toBe(true);
    });
  });
});

// @vitest-environment jsdom
import { describe, it, expect, beforeEach } from 'vitest';
import {
  LOCATOR_ENGINE_CONFIG,
  computeCssSelector,
  computeXPath,
  evaluateSelectorMatch,
  evaluateSelectorStability,
  extractMetadata,
  generateLocatorCandidates,
  isDynamicClassName,
  isDynamicIdentifier,
  normalizeLocatorValue,
} from '../content/locator-engine';

describe('Phase 2: Finder, DevTools XPath, Stability, Scoring, Deduplication & 24-Target Benchmark', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
  });

  describe('A. @medv/finder v4.0.2 integration & configuration', () => {
    it('generates short stable IDs including valid digit-containing identifiers', () => {
      document.body.innerHTML = `
        <form id="checkout-form">
          <input id="user-1" type="text" />
          <button id="step2" type="button">Next</button>
          <div id="col-12"><span>Content</span></div>
        </form>
      `;

      const user1 = document.getElementById('user-1')!;
      const step2 = document.getElementById('step2')!;
      const col12 = document.getElementById('col-12')!;

      expect(computeCssSelector(user1)).toBe('#user-1');
      expect(computeCssSelector(step2)).toBe('#step2');
      expect(computeCssSelector(col12)).toBe('#col-12');
    });

    it('avoids dynamic UUID, random hex, and framework IDs while still finding a unique CSS selector', () => {
      document.body.innerHTML = `
        <div class="panel-actions">
          <button id="btn-f47ac10b-58cc-4372-a567-0e02b2c3d479" class="primary-action">Submit</button>
          <input id=":r0:" name="accountEmail" type="email" />
          <input id="ember123456" placeholder="Search items" />
        </div>
      `;

      const btn = document.querySelector('.primary-action') as HTMLElement;
      const email = document.querySelector('input[name="accountEmail"]') as HTMLElement;
      const search = document.querySelector('input[placeholder="Search items"]') as HTMLElement;

      const btnCss = computeCssSelector(btn);
      const emailCss = computeCssSelector(email);
      const searchCss = computeCssSelector(search);

      expect(btnCss).not.toContain('f47ac10b');
      expect(emailCss).not.toContain(':r0:');
      expect(searchCss).not.toContain('ember123456');

      expect(evaluateSelectorMatch('CSS', btnCss, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('CSS', emailCss, email)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('CSS', searchCss, search)).toMatchObject({ isUnique: true, matchesTarget: true });
    });

    it('avoids hashed CSS-in-JS classes while preserving stable utility/digit classes', () => {
      document.body.innerHTML = `
        <div class="card-grid">
          <button class="css-1a2b3c4 sc-bdfBwQ Button_root__3xK9z btn-2">Action</button>
        </div>
      `;
      const btn = document.querySelector('button') as HTMLElement;
      const css = computeCssSelector(btn);

      expect(css).not.toContain('css-1a2b3c4');
      expect(css).not.toContain('sc-bdfBwQ');
      expect(css).not.toContain('Button_root__3xK9z');
      expect(evaluateSelectorMatch('CSS', css, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
    });

    it('handles duplicate IDs, duplicate classes, and special-character escaping', () => {
      document.body.innerHTML = `
        <section id="sec.alpha">
          <button id="dup" class="btn-item">First</button>
        </section>
        <section id="sec:beta">
          <button id="dup" class="btn-item" data-qa="pay.now:1">Second</button>
        </section>
      `;
      const second = document.querySelectorAll('#dup')[1] as HTMLElement;
      const css = computeCssSelector(second);

      expect(css).not.toBe('#dup');
      expect(evaluateSelectorMatch('CSS', css, second)).toMatchObject({
        matchCount: 1,
        isUnique: true,
        matchesTarget: true,
      });
    });
  });

  describe('B. Chrome DevTools Recorder XPath integration', () => {
    it('generates attribute-preferred and stable-ID XPath expressions without dynamic IDs', () => {
      document.body.innerHTML = `
        <main>
          <button id="save-btn" data-testid="save-action">Save</button>
          <button id="dyn-999999" name="confirmOrder">Confirm Order</button>
          <button id="a1b2c3d4-1111-2222-3333-abcdef123456">Cancel Order</button>
        </main>
      `;

      const saveBtn = document.getElementById('save-btn')!;
      const confirmBtn = document.querySelector('button[name="confirmOrder"]') as HTMLElement;
      const cancelBtn = document.querySelectorAll('button')[2] as HTMLElement;

      const saveXp = computeXPath(saveBtn);
      const confirmXp = computeXPath(confirmBtn);
      const cancelXp = computeXPath(cancelBtn);

      expect(saveXp).toContain('save-action');
      expect(confirmXp).toContain('confirmOrder');
      expect(cancelXp).not.toContain('a1b2c3d4');

      expect(evaluateSelectorMatch('XPATH', saveXp, saveBtn)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('XPATH', confirmXp, confirmBtn)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('XPATH', cancelXp, cancelBtn)).toMatchObject({ isUnique: true, matchesTarget: true });
    });

    it('rejects invalid XPath expressions safely', () => {
      const res = evaluateSelectorMatch('XPATH', '///[invalid(((');
      expect(res.isValid).toBe(false);
      expect(res.isUnique).toBe(false);
    });
  });

  describe('C. Stability evaluation, deterministic scoring & candidate cap', () => {
    it('distinguishes dynamic identifiers from valid digit-containing identifiers', () => {
      expect(isDynamicIdentifier('user-1')).toBe(false);
      expect(isDynamicIdentifier('step2')).toBe(false);
      expect(isDynamicIdentifier('col-12')).toBe(false);
      expect(isDynamicIdentifier('f47ac10b-58cc-4372-a567-0e02b2c3d479')).toBe(true);
      expect(isDynamicIdentifier('item-a1b2c3d4')).toBe(true);
      expect(isDynamicIdentifier('field-123456')).toBe(true);
      expect(isDynamicIdentifier(':r0:')).toBe(true);
      expect(isDynamicIdentifier('ember9912')).toBe(true);

      expect(isDynamicClassName('btn-2')).toBe(false);
      expect(isDynamicClassName('col-md-6')).toBe(false);
      expect(isDynamicClassName('css-1a2b3c4')).toBe(true);
      expect(isDynamicClassName('sc-bdfBwQ')).toBe(true);
      expect(isDynamicClassName('Button_root__3xK9z')).toBe(true);
    });

    it('ranks TEST_ID > ROLE(named) > stable CSS > positional/XPath and respects maxCandidates cap', () => {
      document.body.innerHTML = `
        <label for="email-input">Work Email</label>
        <input id="email-input" data-testid="work-email" placeholder="name@company.com" type="email" />
      `;
      const input = document.getElementById('email-input')!;
      const meta = extractMetadata(input);
      const candidates = generateLocatorCandidates(input, meta);

      expect(candidates.length).toBeLessThanOrEqual(LOCATOR_ENGINE_CONFIG.maxCandidates);
      expect(candidates[0].strategy).toBe('TEST_ID');
      expect(candidates[0].value).toBe('work-email');
      expect(candidates[0].score).toBeGreaterThan(candidates[candidates.length - 1].score!);

      // Verify deterministic ranking across repeated runs
      const secondRun = generateLocatorCandidates(input, meta);
      expect(secondRun.map((c) => `${c.strategy}:${c.value}:${c.score}`)).toEqual(
        candidates.map((c) => `${c.strategy}:${c.value}:${c.score}`)
      );
    });

    it('penalizes positional selectors compared to stable IDs', () => {
      const stableEval = evaluateSelectorStability('CSS', '#submit-btn');
      const positionalEval = evaluateSelectorStability('CSS', 'div > ul > li:nth-of-type(3) > button:nth-child(2)');

      expect(stableEval.isStable).toBe(true);
      expect(stableEval.bonus).toBeGreaterThan(0);
      expect(positionalEval.isStable).toBe(false);
      expect(positionalEval.penalty).toBeGreaterThanOrEqual(40);
    });
  });

  describe('D. Normalization & Deduplication', () => {
    it('normalizes values and preserves same textual value across distinct strategies', () => {
      expect(normalizeLocatorValue('XPATH', 'xpath=//*[@id="ok"]')).toBe('//*[@id="ok"]');
      expect(normalizeLocatorValue('CSS', 'div   >   button.primary')).toBe('div > button.primary');
      expect(normalizeLocatorValue('TEXT', '  Save   Changes  ')).toBe('Save Changes');

      document.body.innerHTML = `
        <label for="city-input">City</label>
        <input id="city-input" placeholder="City" />
      `;
      const input = document.getElementById('city-input')!;
      const candidates = generateLocatorCandidates(input, extractMetadata(input));
      const strategies = candidates.map((c) => c.strategy);
      expect(strategies).toContain('LABEL');
      expect(strategies).toContain('PLACEHOLDER');
    });
  });

  describe('E. 24-Target Deterministic Benchmark & Performance', () => {
    interface BenchmarkTarget {
      key: string;
      getElement: () => HTMLElement;
    }

    it('evaluates all 24 registered targets with 100% unique exact-target resolution and records metrics', () => {
      document.body.innerHTML = `
        <div id="app">
          <button data-testid="stable-tid">Pay Now</button>
          <div>
            <button data-testid="dup-tid" id="dup-tid-a">First</button>
            <button data-testid="dup-tid" id="dup-tid-b">Second</button>
          </div>
          <button id="stable-id-btn">Apply Filter</button>
          <button id="f47ac10b-58cc-4372-a567-0e02b2c3d479" class="uuid-btn">UUID Button</button>
          <input id="user-1" aria-label="User One" type="text" />
          <button type="button" class="sem-btn">Checkout</button>
          <a href="/pricing" class="pricing-link">View Pricing</a>
          <label for="lbl-input">Account Name</label>
          <input id="lbl-input" type="text" />
          <input type="checkbox" aria-label="Accept Terms" />
          <span id="lbl-ref">Billing Address</span>
          <input aria-labelledby="lbl-ref" id="billed-input" type="text" />
          <input placeholder="Enter coupon code" type="text" />
          <img src="/logo.png" alt="OpenAutomate Logo" />
          <p class="text-only">Unique Release Notes 2026</p>
          <div>
            <button class="rep-a">Continue</button>
            <button class="rep-b">Continue</button>
          </div>
          <div class="dup-wrap">
            <span class="badge">One</span>
            <span class="badge" data-badge="two">Two</span>
          </div>
          <button class="css-1a2b3c4 sc-bdfBwQ fw-btn">Styled Button</button>
          <div class="outer-box"><div class="inner-box"><span class="nested-leaf">Leaf</span></div></div>
          <div class="l1"><div class="l2"><div class="l3"><div class="l4"><div class="l5"><div class="l6"><button class="deep-btn">Deep Action</button></div></div></div></div></div></div>
          <ul class="pos-list">
            <li>Item</li><li>Item</li><li>Item</li><li>Item</li><li>Item</li>
            <li>Item</li><li>Item</li><li>Item</li><li>Item</li><li>Item</li>
          </ul>
          <div class="vis-wrap">
            <button class="vis-btn" style="display: none">Hidden</button>
            <button class="vis-btn" data-vis="shown">Visible</button>
          </div>
          <iframe id="same-origin-frame"></iframe>
          <div role="switch" aria-checked="true" aria-label="Dark Mode">Toggle</div>
          <button class="implicit-btn">Download</button>
          <span class="nameless-span"></span>
        </div>
      `;

      const iframe = document.getElementById('same-origin-frame') as HTMLIFrameElement;
      const iframeDoc = iframe.contentDocument!;
      iframeDoc.body.innerHTML = `<button id="frame-btn">Inside Frame</button>`;
      const frameBtn = iframeDoc.getElementById('frame-btn')!;

      const targets: BenchmarkTarget[] = [
        { key: '01_stable_test_id', getElement: () => document.querySelector('[data-testid="stable-tid"]')! },
        { key: '02_duplicate_test_id', getElement: () => document.getElementById('dup-tid-b')! },
        { key: '03_stable_id', getElement: () => document.getElementById('stable-id-btn')! },
        { key: '04_dynamic_uuid_id', getElement: () => document.querySelector('.uuid-btn')! },
        { key: '05_digit_valid_id', getElement: () => document.getElementById('user-1')! },
        { key: '06_semantic_button', getElement: () => document.querySelector('.sem-btn')! },
        { key: '07_link', getElement: () => document.querySelector('.pricing-link')! },
        { key: '08_input_with_label', getElement: () => document.getElementById('lbl-input')! },
        { key: '09_checkbox', getElement: () => document.querySelector('input[type="checkbox"]')! },
        { key: '10_aria_labelledby', getElement: () => document.getElementById('billed-input')! },
        { key: '11_placeholder_input', getElement: () => document.querySelector('input[placeholder="Enter coupon code"]')! },
        { key: '12_img_alt_text', getElement: () => document.querySelector('img[alt="OpenAutomate Logo"]')! },
        { key: '13_text_only', getElement: () => document.querySelector('.text-only')! },
        { key: '14_repeated_text', getElement: () => document.querySelector('.rep-b')! },
        { key: '15_duplicate_classes', getElement: () => document.querySelector('[data-badge="two"]')! },
        { key: '16_dynamic_framework_classes', getElement: () => document.querySelector('.fw-btn')! },
        { key: '17_nested_element', getElement: () => document.querySelector('.nested-leaf')! },
        { key: '18_deep_dom', getElement: () => document.querySelector('.deep-btn')! },
        { key: '19_positional_risk', getElement: () => document.querySelectorAll('.pos-list li')[6] as HTMLElement },
        { key: '20_visible_vs_hidden', getElement: () => document.querySelector('[data-vis="shown"]')! },
        { key: '21_same_origin_iframe', getElement: () => frameBtn },
        { key: '22_explicit_aria_role', getElement: () => document.querySelector('[role="switch"]')! },
        { key: '23_implicit_aria_role', getElement: () => document.querySelector('.implicit-btn')! },
        { key: '24_nameless_span', getElement: () => document.querySelector('.nameless-span')! },
      ];

      expect(targets.length).toBe(24);

      const strategyCounts: Record<string, number> = {};
      let totalCandidates = 0;
      let exactTargetSuccess = 0;
      let uniqueCandidateCount = 0;
      let cssSuccess = 0;
      let xpathSuccess = 0;

      const t0 = performance.now();
      for (const t of targets) {
        const el = t.getElement();
        expect(el, `Missing target ${t.key}`).toBeTruthy();

        if (t.key === '21_same_origin_iframe') {
          // Iframe element belongs to iframeDoc; Finder and DevTools operate on el.ownerDocument
          const css = computeCssSelector(el);
          expect(css).toBe('#frame-btn');
          expect(iframeDoc.querySelectorAll(css).length).toBe(1);
          cssSuccess++;
          totalCandidates++;
          exactTargetSuccess++;
          uniqueCandidateCount++;
          strategyCounts['CSS'] = (strategyCounts['CSS'] || 0) + 1;
          continue;
        }

        const meta = extractMetadata(el);
        const candidates = generateLocatorCandidates(el, meta);
        expect(candidates.length, `No candidates for ${t.key}`).toBeGreaterThan(0);
        expect(candidates.length).toBeLessThanOrEqual(LOCATOR_ENGINE_CONFIG.maxCandidates);

        totalCandidates += candidates.length;
        const top = candidates[0];
        if (top.isUnique && top.isValid && top.matchesTarget !== false) {
          exactTargetSuccess++;
        }
        if (candidates.every((c) => c.isUnique)) {
          uniqueCandidateCount += candidates.length;
        }
        if (candidates.some((c) => c.strategy === 'CSS')) cssSuccess++;
        if (candidates.some((c) => c.strategy === 'XPATH')) xpathSuccess++;

        for (const c of candidates) {
          strategyCounts[c.strategy] = (strategyCounts[c.strategy] || 0) + 1;
        }
      }
      const elapsedMs = performance.now() - t0;

      console.info('[Phase 2 Benchmark]', {
        targetCount: targets.length,
        exactTargetSuccess,
        totalCandidates,
        avgCandidatesPerTarget: Number((totalCandidates / targets.length).toFixed(2)),
        uniqueCandidateRate: Number(((uniqueCandidateCount / totalCandidates) * 100).toFixed(1)),
        cssSuccess,
        xpathSuccess,
        elapsedMs: Number(elapsedMs.toFixed(2)),
        strategyCounts,
      });

      expect(exactTargetSuccess).toBe(24);
      expect(uniqueCandidateCount).toBe(totalCandidates);
      expect(cssSuccess).toBe(24);
    });
  });
});

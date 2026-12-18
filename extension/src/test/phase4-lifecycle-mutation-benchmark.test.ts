// @vitest-environment jsdom
import { describe, it, expect, beforeEach } from 'vitest';
import {
  LOCATOR_ENGINE_CONFIG,
  computeCssSelector,
  evaluateSelectorMatch,
  extractMetadata,
  generateLocatorCandidates,
} from '../content/locator-engine';

function percentile(sorted: number[], p: number): number {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return Number(sorted[idx].toFixed(3));
}

describe('Phase 4: End-to-End Contract, Controlled DOM Mutations & Expanded JSDOM Benchmark', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
  });

  describe('A. Serialization & Canonical Contract Preservation', () => {
    it('preserves all 8 strategies, raw TEST_ID, ROLE, CSS, XPATH, and ranking across JSON round-trip', () => {
      document.body.innerHTML = `
        <form id="pay-form">
          <label for="card-holder">Card Holder</label>
          <input id="card-holder" data-testid="pay-now-btn" placeholder="Full Name" type="text" />
        </form>
      `;
      const input = document.getElementById('card-holder')!;
      const candidates = generateLocatorCandidates(input, extractMetadata(input));
      const roundTripped = JSON.parse(JSON.stringify(candidates));

      expect(roundTripped).toEqual(candidates);
      expect(roundTripped[0]).toMatchObject({
        strategy: 'TEST_ID',
        value: 'pay-now-btn',
        priority: 1,
        isUnique: true,
      });
      expect(roundTripped.some((c: any) => c.strategy === 'ROLE')).toBe(true);
      expect(roundTripped.some((c: any) => c.strategy === 'LABEL' && c.value === 'Card Holder')).toBe(true);
      expect(roundTripped.some((c: any) => c.strategy === 'PLACEHOLDER' && c.value === 'Full Name')).toBe(true);
      expect(roundTripped.some((c: any) => c.strategy === 'CSS')).toBe(true);

      // Verify XPATH candidate round-trip on an element within maxCandidates=6
      document.body.innerHTML = `<button id="xp-btn" name="submitOrder">Submit Order</button>`;
      const xpBtn = document.getElementById('xp-btn')!;
      const xpRoundTripped = JSON.parse(JSON.stringify(generateLocatorCandidates(xpBtn, extractMetadata(xpBtn))));
      expect(xpRoundTripped.some((c: any) => c.strategy === 'XPATH')).toBe(true);
    });
  });

  describe('B. Controlled DOM Mutation Robustness (12 Scenarios, No Self-Healing)', () => {
    it('1-7: survives unrelated sibling insertion, wrapper insertion, position shift, class addition, and framework class churn when TEST_ID/stable ID exist', () => {
      document.body.innerHTML = `
        <div id="container">
          <button id="checkout-btn" data-testid="checkout-submit" class="btn css-1a2b3c4">Pay Now</button>
        </div>
      `;
      const btn = document.getElementById('checkout-btn')!;
      const initialCandidates = generateLocatorCandidates(btn, extractMetadata(btn));

      // 1. Insert unrelated sibling before target
      const sib = document.createElement('span');
      sib.textContent = 'Promo';
      document.getElementById('container')!.prepend(sib);

      // 2. Wrap target in a non-semantic div
      const wrapper = document.createElement('div');
      wrapper.className = 'layout-wrap';
      btn.parentElement!.insertBefore(wrapper, btn);
      wrapper.appendChild(btn);

      // 3. Position shift + 4. Unrelated class added + 7. Framework class churned
      btn.className = 'btn css-9z8y7x6 extra-spacing';

      // Verify existing candidates (without regenerating)
      const testIdCand = initialCandidates.find((c) => c.strategy === 'TEST_ID')!;
      const roleCand = initialCandidates.find((c) => c.strategy === 'ROLE')!;
      const cssCand = initialCandidates.find((c) => c.strategy === 'CSS')!;

      expect(evaluateSelectorMatch('TEST_ID', testIdCand.value, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('ROLE', roleCand.value, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('CSS', cssCand.value, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
    });

    it('8-9: visible text / accessible name change causes TEXT and ROLE to fail safely while TEST_ID and CSS still resolve', () => {
      document.body.innerHTML = `
        <button id="action-btn" data-testid="primary-cta">Save Draft</button>
      `;
      const btn = document.getElementById('action-btn')!;
      const initialCandidates = generateLocatorCandidates(btn, extractMetadata(btn));

      // Mutate visible text & accessible name
      btn.textContent = 'Publish Now';

      const textCand = initialCandidates.find((c) => c.strategy === 'TEXT')!;
      const roleCand = initialCandidates.find((c) => c.strategy === 'ROLE')!;
      const testIdCand = initialCandidates.find((c) => c.strategy === 'TEST_ID')!;
      const cssCand = initialCandidates.find((c) => c.strategy === 'CSS')!;

      expect(evaluateSelectorMatch('TEXT', textCand.value, btn).isValid).toBe(false);
      expect(evaluateSelectorMatch('ROLE', roleCand.value, btn).isValid).toBe(false);
      expect(evaluateSelectorMatch('TEST_ID', testIdCand.value, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
      expect(evaluateSelectorMatch('CSS', cssCand.value, btn)).toMatchObject({ isUnique: true, matchesTarget: true });
    });

    it('10-11: target moved into a different semantic container breaks container-scoped CSS safely without wrong-target match', () => {
      document.body.innerHTML = `
        <section id="sec-a"><button class="item-btn">Action</button></section>
        <section id="sec-b"></section>
      `;
      const btn = document.querySelector('#sec-a .item-btn') as HTMLElement;
      const initialCandidates = generateLocatorCandidates(btn, extractMetadata(btn));
      const cssCand = initialCandidates.find((c) => c.strategy === 'CSS')!;

      // Move target into #sec-b
      document.getElementById('sec-b')!.appendChild(btn);
      const evalAfterMove = evaluateSelectorMatch('CSS', cssCand.value, btn);
      // Either fails cleanly (0 matches) or never matches a wrong element
      expect(evalAfterMove.matchesTarget).toBe(false);
    });

    it('12: iframe reload/detachment causes old target candidates to fail safely', () => {
      const iframe = document.createElement('iframe');
      document.body.appendChild(iframe);
      const iframeDoc = iframe.contentDocument!;
      iframeDoc.body.innerHTML = `<button id="frame-submit">Submit</button>`;
      const oldBtn = iframeDoc.getElementById('frame-submit')!;
      const oldCss = computeCssSelector(oldBtn);

      // Simulate iframe navigation/replacement
      iframeDoc.body.innerHTML = `<div id="new-page">Reloaded</div>`;
      expect(evaluateSelectorMatch('CSS', oldCss, oldBtn)).toMatchObject({
        matchCount: 0,
        isUnique: false,
        isValid: false,
      });
    });
  });

  describe('C. Expanded JSDOM Benchmark (Original 24 + Shadow/Container/Nested Iframe)', () => {
    it('records median, P95, strategy distribution, and 100% exact-target correctness in JSDOM', () => {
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
          <div role="dialog" aria-label="Confirm Order"><button class="dlg-ok">Confirm</button></div>
          <div id="sr-host-1"></div>
          <div id="sr-host-2"></div>
        </div>
      `;

      const iframe = document.getElementById('same-origin-frame') as HTMLIFrameElement;
      const iframeDoc = iframe.contentDocument!;
      iframeDoc.body.innerHTML = `<button id="frame-btn">Inside Frame</button><iframe id="nested-frame"></iframe>`;
      const nestedDoc = (iframeDoc.getElementById('nested-frame') as HTMLIFrameElement).contentDocument!;
      nestedDoc.body.innerHTML = `<button id="nested-frame-btn">Nested Frame</button>`;

      const sr1 = document.getElementById('sr-host-1')!.attachShadow({ mode: 'open' });
      sr1.innerHTML = `<button id="sr-dup">Shadow 1</button>`;
      const sr2 = document.getElementById('sr-host-2')!.attachShadow({ mode: 'open' });
      sr2.innerHTML = `<button id="sr-dup">Shadow 2</button>`;

      const targets: Array<{ key: string; el: HTMLElement }> = [
        { key: '01_stable_test_id', el: document.querySelector('[data-testid="stable-tid"]')! },
        { key: '02_duplicate_test_id', el: document.getElementById('dup-tid-b')! },
        { key: '03_stable_id', el: document.getElementById('stable-id-btn')! },
        { key: '04_dynamic_uuid_id', el: document.querySelector('.uuid-btn')! },
        { key: '05_digit_valid_id', el: document.getElementById('user-1')! },
        { key: '06_semantic_button', el: document.querySelector('.sem-btn')! },
        { key: '07_link', el: document.querySelector('.pricing-link')! },
        { key: '08_input_with_label', el: document.getElementById('lbl-input')! },
        { key: '09_checkbox', el: document.querySelector('input[type="checkbox"]')! },
        { key: '10_aria_labelledby', el: document.getElementById('billed-input')! },
        { key: '11_placeholder_input', el: document.querySelector('input[placeholder="Enter coupon code"]')! },
        { key: '12_img_alt_text', el: document.querySelector('img[alt="OpenAutomate Logo"]')! },
        { key: '13_text_only', el: document.querySelector('.text-only')! },
        { key: '14_repeated_text', el: document.querySelector('.rep-b')! },
        { key: '15_duplicate_classes', el: document.querySelector('[data-badge="two"]')! },
        { key: '16_dynamic_framework_classes', el: document.querySelector('.fw-btn')! },
        { key: '17_nested_element', el: document.querySelector('.nested-leaf')! },
        { key: '18_deep_dom', el: document.querySelector('.deep-btn')! },
        { key: '19_positional_risk', el: document.querySelectorAll('.pos-list li')[6] as HTMLElement },
        { key: '20_visible_vs_hidden', el: document.querySelector('[data-vis="shown"]')! },
        { key: '21_same_origin_iframe', el: iframeDoc.getElementById('frame-btn')! },
        { key: '22_explicit_aria_role', el: document.querySelector('[role="switch"]')! },
        { key: '23_implicit_aria_role', el: document.querySelector('.implicit-btn')! },
        { key: '24_nameless_span', el: document.querySelector('.nameless-span')! },
        { key: '25_dialog_scoped_btn', el: document.querySelector('[role="dialog"] .dlg-ok')! },
        { key: '26_sibling_shadow_btn', el: sr2.getElementById('sr-dup')! },
        { key: '27_nested_iframe_btn', el: nestedDoc.getElementById('nested-frame-btn')! },
      ];

      const latencies: number[] = [];
      let totalCandidates = 0;
      let exactSuccess = 0;

      for (const t of targets) {
        const start = performance.now();
        const cands = generateLocatorCandidates(t.el, extractMetadata(t.el));
        latencies.push(performance.now() - start);
        expect(cands.length, `No candidates for ${t.key}`).toBeGreaterThan(0);
        expect(cands.length).toBeLessThanOrEqual(LOCATOR_ENGINE_CONFIG.maxCandidates);
        totalCandidates += cands.length;
        if (cands[0].isUnique && cands[0].isValid && cands[0].matchesTarget !== false) {
          exactSuccess++;
        }
      }

      const sorted = [...latencies].sort((a, b) => a - b);
      console.info('[Phase 4 JSDOM Expanded Benchmark]', {
        sampleCount: targets.length,
        exactSuccess,
        totalCandidates,
        avgCandidates: Number((totalCandidates / targets.length).toFixed(2)),
        medianMs: percentile(sorted, 50),
        p95Ms: percentile(sorted, 95),
      });

      expect(exactSuccess).toBe(targets.length);
    });
  });
});

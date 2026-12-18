// @vitest-environment jsdom
import { describe, it, expect, beforeEach } from 'vitest';
import {
  computeCssSelector,
  computeXPath,
  discoverElementContext,
  evaluateSelectorMatch,
  evaluateShadowPiercingCss,
  extractMetadata,
  generateContainerScopedCss,
  generateLocatorCandidates,
  resolveDeepestEventTarget,
} from '../content/locator-engine';
import { FrameDiscoveryManager, FRAME_PROTOCOL } from '../content/frame-discovery';

describe('Phase 3: Open Shadow DOM, Nested ShadowRoots, Scoped Containers & Frame Contexts', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
  });

  describe('A. Open Shadow DOM & Nested ShadowRoots', () => {
    it('1. inspects an element inside a single open ShadowRoot and omits XPath', () => {
      const host = document.createElement('div');
      host.id = 'widget-host';
      document.body.appendChild(host);
      const sr = host.attachShadow({ mode: 'open' });
      sr.innerHTML = `<button id="shadow-save" data-testid="sr-save">Save Widget</button>`;

      const btn = sr.getElementById('shadow-save') as HTMLElement;
      const ctx = discoverElementContext(btn);
      expect(ctx.isDetached).toBe(false);
      expect(ctx.isInsideShadowRoot).toBe(true);
      expect(ctx.shadowDepth).toBe(1);
      expect(ctx.shadowHostChain).toEqual([host]);

      expect(computeXPath(btn)).toBe('');
      expect(computeCssSelector(btn)).toBe('#shadow-save');

      const meta = extractMetadata(btn);
      const candidates = generateLocatorCandidates(btn, meta);
      expect(candidates.some((c) => c.strategy === 'XPATH')).toBe(false);
      expect(candidates[0]).toMatchObject({ strategy: 'TEST_ID', value: 'sr-save', isUnique: true });
      expect(candidates.some((c) => c.strategy === 'ROLE' && c.value === 'button[name="Save Widget"]')).toBe(true);
    });

    it('2. traverses nested open ShadowRoots (2-level) and preserves host chain', () => {
      const outer = document.createElement('outer-card');
      outer.id = 'outer-host';
      document.body.appendChild(outer);
      const sr1 = outer.attachShadow({ mode: 'open' });

      const inner = document.createElement('inner-panel');
      inner.id = 'inner-host';
      sr1.appendChild(inner);
      const sr2 = inner.attachShadow({ mode: 'open' });
      sr2.innerHTML = `<button class="nested-action">Confirm</button>`;

      const btn = sr2.querySelector('.nested-action') as HTMLElement;
      const ctx = discoverElementContext(btn);
      expect(ctx.shadowDepth).toBe(2);
      expect(ctx.shadowHostChain).toEqual([outer, inner]);
      expect(ctx.rootsVisited).toBe(3);

      const css = computeCssSelector(btn);
      expect(css).toBeTruthy();
      expect(evaluateSelectorMatch('CSS', css, btn)).toMatchObject({
        matchCount: 1,
        isUnique: true,
        matchesTarget: true,
      });
    });

    it('3-6. disambiguates duplicate IDs, test IDs, and text across sibling ShadowRoots', () => {
      const hostA = document.createElement('div');
      hostA.id = 'host-a';
      const hostB = document.createElement('div');
      hostB.id = 'host-b';
      document.body.append(hostA, hostB);

      const srA = hostA.attachShadow({ mode: 'open' });
      const srB = hostB.attachShadow({ mode: 'open' });
      srA.innerHTML = `<button id="dup-btn" data-testid="dup-tid">Submit</button>`;
      srB.innerHTML = `<button id="dup-btn" data-testid="dup-tid">Submit</button>`;

      const btnB = srB.getElementById('dup-btn') as HTMLElement;

      // Cross-shadow ambiguity for bare TEST_ID, TEXT, and ROLE must be detected
      expect(evaluateSelectorMatch('TEST_ID', 'dup-tid', btnB).isUnique).toBe(false);
      expect(evaluateSelectorMatch('TEXT', 'Submit', btnB).isUnique).toBe(false);
      expect(evaluateSelectorMatch('ROLE', 'button[name="Submit"]', btnB).isUnique).toBe(false);

      // CSS generator produces host-piercing selector `#host-b #dup-btn`
      const css = computeCssSelector(btnB);
      expect(css).toBe('#host-b #dup-btn');
      expect(evaluateShadowPiercingCss(document, css, btnB)).toEqual({
        matchCount: 1,
        matchesTarget: true,
      });

      const candidates = generateLocatorCandidates(btnB, extractMetadata(btnB));
      expect(candidates.length).toBe(1);
      expect(candidates[0]).toMatchObject({ strategy: 'CSS', value: '#host-b #dup-btn', isUnique: true });
    });

    it('7-9. supports ROLE, LABEL, PLACEHOLDER, and ALT_TEXT inside open ShadowRoot', () => {
      const host = document.createElement('div');
      host.id = 'form-shadow';
      document.body.appendChild(host);
      const sr = host.attachShadow({ mode: 'open' });
      sr.innerHTML = `
        <label for="sr-email">Shadow Email</label>
        <input id="sr-email" type="email" placeholder="user@example.com" />
        <img src="/a.png" alt="Profile Avatar" />
        <div role="switch" aria-checked="false" aria-label="Notifications">Off</div>
      `;

      const email = sr.getElementById('sr-email') as HTMLElement;
      const img = sr.querySelector('img') as HTMLElement;
      const sw = sr.querySelector('[role="switch"]') as HTMLElement;

      const emailMeta = extractMetadata(email);
      expect(emailMeta.labelText).toBe('Shadow Email');
      const emailCands = generateLocatorCandidates(email, emailMeta);
      expect(emailCands.some((c) => c.strategy === 'LABEL' && c.value === 'Shadow Email')).toBe(true);
      expect(emailCands.some((c) => c.strategy === 'PLACEHOLDER' && c.value === 'user@example.com')).toBe(true);

      const imgCands = generateLocatorCandidates(img, extractMetadata(img));
      expect(imgCands.some((c) => c.strategy === 'ALT_TEXT' && c.value === 'Profile Avatar')).toBe(true);

      const swCands = generateLocatorCandidates(sw, extractMetadata(sw));
      expect(swCands.some((c) => c.strategy === 'ROLE' && c.value === 'switch[name="Notifications"]')).toBe(true);
    });

    it('10. handles detached ShadowRoot targets safely without fabricating selectors', () => {
      const detachedHost = document.createElement('div');
      const sr = detachedHost.attachShadow({ mode: 'open' });
      sr.innerHTML = `<button id="orphan-btn">Orphan</button>`;
      const btn = sr.getElementById('orphan-btn') as HTMLElement;

      const ctx = discoverElementContext(btn);
      expect(ctx.isDetached).toBe(true);
      expect(computeCssSelector(btn)).toBe('');
      expect(computeXPath(btn)).toBe('');
      expect(generateLocatorCandidates(btn, extractMetadata(btn))).toEqual([]);
    });

    it('11. respects closed ShadowRoot boundary without fabricating inner selectors', () => {
      const closedHost = document.createElement('closed-widget');
      const sr = closedHost.attachShadow({ mode: 'closed' });
      sr.innerHTML = `<button id="secret-btn">Secret</button>`;
      document.body.appendChild(closedHost);

      const fakeEvent = {
        target: closedHost,
        composedPath: () => [closedHost, document.body, document],
      } as unknown as Event;

      const resolved = resolveDeepestEventTarget(fakeEvent);
      expect(resolved.target).toBe(closedHost);
      expect(resolved.blockedByClosedShadow).toBe(true);
    });

    it('12. supports open ShadowRoot nested inside a same-origin iframe', () => {
      const iframe = document.createElement('iframe');
      document.body.appendChild(iframe);
      const iframeDoc = iframe.contentDocument!;
      const host = iframeDoc.createElement('div');
      host.id = 'iframe-shadow-host';
      iframeDoc.body.appendChild(host);
      const sr = host.attachShadow({ mode: 'open' });
      sr.innerHTML = `<button id="iframe-sr-btn">Inside Iframe Shadow</button>`;

      const btn = sr.getElementById('iframe-sr-btn') as HTMLElement;
      const ctx = discoverElementContext(btn);
      expect(ctx.isDetached).toBe(false);
      expect(ctx.isInsideShadowRoot).toBe(true);
      expect(ctx.ownerDoc).toBe(iframeDoc);
      expect(computeXPath(btn)).toBe('');
      expect(computeCssSelector(btn)).toBe('#iframe-sr-btn');
      const cands = generateLocatorCandidates(btn, extractMetadata(btn));
      expect(cands.some((c) => c.strategy === 'CSS' && c.value === '#iframe-sr-btn' && c.isUnique)).toBe(true);
    });
  });

  describe('B. Scoped & Container-Based Locators', () => {
    it('generates container-scoped CSS for unique dialog, form, and card containers', () => {
      document.body.innerHTML = `
        <button class="confirm">Global Confirm</button>
        <div role="dialog" aria-label="Delete Account">
          <button class="confirm">Delete</button>
        </div>
        <form id="checkout-form">
          <input name="zip" type="text" />
        </form>
        <div data-card="billing-summary">
          <button class="edit-btn">Edit</button>
        </div>
        <div data-card="shipping-summary">
          <button class="edit-btn">Edit</button>
        </div>
      `;

      const dialogBtn = document.querySelector('[role="dialog"] button.confirm') as HTMLElement;
      const scopedDialog = generateContainerScopedCss(dialogBtn);
      expect(scopedDialog).toContain('role="dialog"');
      expect(evaluateSelectorMatch('CSS', scopedDialog, dialogBtn)).toMatchObject({ isUnique: true, matchesTarget: true });

      const formInput = document.querySelector('#checkout-form input[name="zip"]') as HTMLElement;
      const scopedForm = generateContainerScopedCss(formInput);
      expect(scopedForm).toContain('#checkout-form');
      expect(evaluateSelectorMatch('CSS', scopedForm, formInput)).toMatchObject({ isUnique: true, matchesTarget: true });

      const shippingEdit = document.querySelector('[data-card="shipping-summary"] .edit-btn') as HTMLElement;
      const scopedCard = generateContainerScopedCss(shippingEdit);
      expect(scopedCard).toContain('shipping-summary');
      expect(evaluateSelectorMatch('CSS', scopedCard, shippingEdit)).toMatchObject({ isUnique: true, matchesTarget: true });
    });

    it('rejects duplicate containers and fragile positional containers', () => {
      document.body.innerHTML = `
        <section class="panel"><button class="ok">OK</button></section>
        <section class="panel"><button class="ok">OK</button></section>
      `;
      const firstOk = document.querySelectorAll('.ok')[0] as HTMLElement;
      // Container selector is positional (section:nth-of-type(1)), so generateContainerScopedCss returns ''
      expect(generateContainerScopedCss(firstOk)).toBe('');
    });
  });

  describe('C. Same-Origin, Nested Iframe & Cross-Origin Frame Architecture', () => {
    it('supports nested same-origin iframes with identical selectors in parent and child documents', () => {
      document.body.innerHTML = `<button id="shared-btn">Parent Button</button><iframe id="outer-frame"></iframe>`;
      const outerFrame = document.getElementById('outer-frame') as HTMLIFrameElement;
      const outerDoc = outerFrame.contentDocument!;
      outerDoc.body.innerHTML = `<button id="shared-btn">Outer Frame Button</button><iframe id="inner-frame"></iframe>`;
      const innerFrame = outerDoc.getElementById('inner-frame') as HTMLIFrameElement;
      const innerDoc = innerFrame.contentDocument!;
      innerDoc.body.innerHTML = `<button id="shared-btn">Inner Frame Button</button>`;

      const innerBtn = innerDoc.getElementById('shared-btn')!;
      expect(computeCssSelector(innerBtn)).toBe('#shared-btn');
      const innerXp = computeXPath(innerBtn);
      expect(innerXp).toBeTruthy();
      expect(evaluateSelectorMatch('XPATH', innerXp, innerBtn)).toMatchObject({ isUnique: true, matchesTarget: true });
      const cands = generateLocatorCandidates(innerBtn, extractMetadata(innerBtn));
      expect(cands.some((c) => c.strategy === 'CSS' && c.value === '#shared-btn' && c.isUnique)).toBe(true);
      expect(cands.some((c) => c.strategy === 'XPATH' && c.value === innerXp && c.isUnique)).toBe(true);
    });

    it('preserves EXPLICIT_FRAME_ANCESTRY and enforces fail-closed cross-origin quarantine', () => {
      const fdm = new FrameDiscoveryManager(1);
      const staged = fdm.createNestedFrameObject(
        [{ strategy: 'CSS', value: '#pay', priority: 1, enabled: true }],
        'btn_pay',
        [{ level: 1, frameName: 'payment-frame', locators: [{ strategy: 'CSS', value: '#pay-iframe', priority: 1, enabled: true }] }]
      );
      expect(staged.targetScope).toBe('EXPLICIT_FRAME_ANCESTRY');
      expect(staged.frameAncestry).toHaveLength(1);

      const req = fdm.registerPendingRequest('cross-frame', 'https://trusted-pay.example');
      const fakeEvent = {
        origin: 'https://untrusted.example',
        source: null,
        data: {
          protocol: FRAME_PROTOCOL,
          messageId: req.requestId,
          nonce: req.nonce,
          epoch: 1,
          senderOrigin: 'https://untrusted.example',
          action: 'INSPECT_RESPONSE',
          payload: { locators: [{ strategy: 'CSS', value: '#hack' }] },
        },
      } as unknown as MessageEvent;

      const rejected = fdm.validateIncomingMessage(fakeEvent, null, 'https://trusted-pay.example', false);
      expect(rejected.valid).toBe(false);
      expect(rejected.error).toBe('UNTRUSTED_ORIGIN');

      // Sandboxed opaque origin must quarantine as CONTAINER_ONLY_CAPTURE
      const opaqueRejected = fdm.validateIncomingMessage(
        { ...fakeEvent, origin: 'null' } as unknown as MessageEvent,
        null,
        'https://trusted-pay.example',
        true
      );
      expect(opaqueRejected.valid).toBe(false);
      expect(opaqueRejected.disposition).toBe('CONTAINER_ONLY_CAPTURE');
      expect(opaqueRejected.quarantined).toBe(true);
    });
  });

  describe('D. Performance Measurements (JSDOM)', () => {
    it('measures ShadowRoot, nested ShadowRoot, and iframe traversal & candidate generation timings', () => {
      const host = document.createElement('div');
      host.id = 'perf-outer';
      document.body.appendChild(host);
      const sr1 = host.attachShadow({ mode: 'open' });
      const inner = document.createElement('div');
      inner.id = 'perf-inner';
      sr1.appendChild(inner);
      const sr2 = inner.attachShadow({ mode: 'open' });
      sr2.innerHTML = `<button id="perf-btn">Run</button>`;
      const btn = sr2.getElementById('perf-btn') as HTMLElement;

      const t0 = performance.now();
      const ctx = discoverElementContext(btn);
      const cands = generateLocatorCandidates(btn, extractMetadata(btn));
      const elapsedMs = performance.now() - t0;

      console.info('[Phase 3 JSDOM Performance]', {
        shadowDepth: ctx.shadowDepth,
        rootsVisited: ctx.rootsVisited,
        nodesVisited: ctx.nodesVisited,
        candidateCount: cands.length,
        elapsedMs: Number(elapsedMs.toFixed(2)),
      });

      expect(cands.length).toBeGreaterThan(0);
      expect(ctx.rootsVisited).toBe(3);
    });
  });
});

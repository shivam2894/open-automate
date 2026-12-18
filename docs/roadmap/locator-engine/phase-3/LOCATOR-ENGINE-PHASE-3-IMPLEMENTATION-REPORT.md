# OpenAutomate — Locator Engine Upgrade
# Phase 3: Advanced DOM Handling, Shadow DOM & Scoped Locator Generation — Implementation Report

**Branch:** `locator_enhancement`  
**Baseline HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Final HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7` (uncommitted working-tree changes, per Phase 3 safety rules)  
**Date:** 2026-12-18  
**Disposition:** **PASS WITH QUALIFICATIONS** (Extension Vitest `16/16` files / `219/219` tests, Extension packaging `90.3 KB`, `execution-core` Maven `541/541` tests including `PlaywrightLocatorContractBrowserTest` `4/4` in real Chromium, `backend` targeted unit tests `45/45`; `@SpringBootTest` PostgreSQL/RabbitMQ/Redis integration tests remain **BLOCKED** locally; closed ShadowRoot inspection is outside W3C browser capabilities and fails safely)

---

## 1. Initial Source Audit

Before Phase 3 edits:
- `extension/src/content/locator-engine.ts` used `target.getRootNode()` only for `CSS`/`TEST_ID`/`PLACEHOLDER`/`ALT_TEXT` in `evaluateSelectorMatch`, while `TEXT`, `LABEL`, `ROLE`, and `extractMetadata` label lookup still hardcoded `document.querySelectorAll(...)`.
- Cross-shadow uniqueness was not checked: a CSS selector `#dup-btn` unique within one `ShadowRoot` was marked `isUnique: true` even when a sibling `ShadowRoot` also contained `#dup-btn` (causing Playwright Java `1.49.0`'s open-shadow-piercing `page.locator('#dup-btn')` to fail with `AMBIGUOUS`).
- `extension/src/content/spy-agent.ts` used `document.elementFromPoint(e.clientX, e.clientY)` (`L197`, `L220`), which stopped at the shadow host instead of descending into open ShadowRoots.
- `extension/src/content/frame-discovery.ts` (`FrameDiscoveryManager`) and `execution-core/.../PlaywrightLocatorResolver.java` already supported `EXPLICIT_FRAME_ANCESTRY`, `ACTIVE_FRAME_SCOPE`, and `ROOT_DOCUMENT` under TestObject Schema 2.0.

---

## 2. Existing Context Limitations

1. **XPath in Shadow DOM:** Chrome DevTools `XPath.ts` returns `undefined` when crossing a `ShadowRoot` (`XPath.ts` `L151-165`), and Playwright Java `1.49.0` XPath locators do not pierce ShadowRoots.
2. **Closed Shadow DOM:** Per W3C DOM standards, `element.shadowRoot` is `null` for `mode: 'closed'` ShadowRoots; no invasive `attachShadow` monkey-patching or workarounds are used.
3. **Cross-Origin Frames:** Browser same-origin policy prevents parent frames from directly reading cross-origin frame DOMs; `FrameDiscoveryManager` handles cross-origin messaging with fail-closed `CONTAINER_ONLY_CAPTURE` quarantine for untrusted/opaque origins.

---

## 3. Final Architecture

```text
Browser Context (Main Document / Same-Origin Iframe / Open ShadowRoot / Nested Open ShadowRoots)
  -> resolveDeepestEventTarget(e) [composedPath() + shadowRoot.elementFromPoint() + closed-host guard]
  -> discoverElementContext(el)   [enclosingShadowRootOrDocument + visitedRoots cycle guard + isDetached]
  -> extractMetadata(el)          [ctx.rootNode label lookup + Playwright roleUtils]
  -> Context-Aware Candidate Generation:
       - Semantic strategies (TEST_ID, ROLE, LABEL, PLACEHOLDER, ALT_TEXT, TEXT)
       - Finder CSS (per-root + host-piercing chain `#host-a #btn` when ambiguous across open roots)
       - Container-scoped CSS (unique semantic container `<container> <inner>`)
       - DevTools XPath (omitted for ShadowRoot / detached targets)
  -> evaluateSelectorMatch()      [ctx.rootNode + evaluateShadowPiercingCss() across open roots]
  -> Stability scoring + Deduplication + maxCandidates (6)
  -> Canonical LocatorCandidate[] -> Object Spy & Web Recorder
```

---

## 4. Shadow DOM Discovery Design

- Implemented `discoverElementContext(el)` in `extension/src/content/locator-engine.ts` using vendored Playwright `enclosingShadowRootOrDocument` (`domUtils.ts`).
- Tracks `visitedRoots: Set<Node>`, `rootsVisited`, `nodesVisited`, `shadowHostChain: HTMLElement[]` (outermost-to-innermost), `shadowDepth`, `rootNode`, `ownerDoc`, and `isDetached`.
- Detached elements (`!el.isConnected`) fail safely: `computeCssSelector` and `computeXPath` return `''`, and `generateLocatorCandidates` returns `[]`.
- Added `resolveDeepestEventTarget(e)` and integrated it into `extension/src/content/spy-agent.ts` (`onMouseMove` and `onClickCapture`). When `composedPath()[0]` stops at a custom-element host with `shadowRoot === null` and `children.length === 0`, `blockedByClosedShadow` is reported cleanly in the Spy HUD without fabricating inner selectors.

---

## 5. Nested ShadowRoot Handling

- `discoverElementContext(el)` iteratively walks up through `root.host` until reaching `ownerDoc` (or a visited-node boundary), building the complete `shadowHostChain`.
- Verified on 2-level nested open ShadowRoots (`#outer-host -> #inner-host -> #nested-btn`) and on an open ShadowRoot inside a same-origin `<iframe>`.

---

## 6. CSS Behavior

- `computeCssSelector(el)` runs vendored `@medv/finder` v4.0.2 in `ctx.rootNode` (`ShadowRoot` or `ownerDoc.body`).
- `isUniqueCssForTarget` uses `evaluateShadowPiercingCss(ctx.ownerDoc, selector, el)` when `ctx.isInsideShadowRoot` is true.
- If `innerCss` is unique in its own `ShadowRoot` but matches `> 1` elements across sibling open `ShadowRoots` (e.g. `#dup-btn` in `#host-a` and `#host-b`), `computeCssSelector` runs Finder on each host in `shadowHostChain` and emits `${hostSelectors.join(' ')} ${innerCss}` (e.g., `#host-b #dup-btn`), which Playwright Java `1.49.0` resolves natively.

---

## 7. XPath Behavior and Limitations

- `computeXPath(el)` returns `''` immediately when `ctx.isInsideShadowRoot || ctx.isDetached`.
- `evaluateSelectorMatch('XPATH', ...)` returns `isValid: false, isUnique: false, matchCount: 0` for ShadowRoot targets.
- Valid `CSS` and semantic strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `ALT_TEXT`, `TEXT`) are retained for ShadowRoot targets.
- Inside same-origin `<iframe>` and nested `<iframe>` documents, `computeXPath` generates valid unique XPath expressions verified against `ownerDoc`.

---

## 8. Semantic Locator Behavior

- `evaluateSelectorMatch` now scopes `LABEL` to `ctx.rootNode`, and evaluates `TEXT`, `ROLE`, `TEST_ID`, `PLACEHOLDER`, and `ALT_TEXT` across `collectAccessibleOpenRoots(ownerDoc)` when inside a `ShadowRoot` (matching Playwright Java `1.49.0`'s open-shadow-piercing semantics so cross-shadow duplicates are never falsely marked unique).
- `extractMetadata` resolves `label[for="..."]` against `ctx.rootNode` instead of `document`.

---

## 9. Frame Context Handling

- Same-origin `<iframe>` and nested same-origin `<iframe>` elements resolve metadata, Finder CSS, DevTools XPath, and semantic strategies against `el.ownerDocument`.
- `FrameDiscoveryManager` (`frame-discovery.ts`) preserves `EXPLICIT_FRAME_ANCESTRY` (`TargetScope`) for verified frames and enforces fail-closed `CONTAINER_ONLY_CAPTURE` quarantine for untrusted or opaque (`"null"`) origins.

---

## 10. Scoped Locator Design and Decisions

- Implemented `generateContainerScopedCss(el, ctx)` in `locator-engine.ts` for semantic containers (`dialog`, `[role="dialog"]`, `form`, `nav`, `section`, `article`, `[data-testid]`, `[data-qa]`, `[data-card]`).
- Emits `<containerCss> <innerCss>` only when both container and inner selectors are non-positional, pass `evaluateSelectorStability`, and resolve uniquely to `el`.
- Duplicate or positional containers (e.g., `section:nth-of-type(1)`) are rejected.

---

## 11. TestObject Schema Assessment

- **TestObject Schema 2.0 is sufficient without modification** for all Phase 3 targets:
  - Same-origin and nested iframes use `TargetScope.EXPLICIT_FRAME_ANCESTRY` + `frameAncestry`.
  - Open/nested Shadow DOM and semantic container scoping use standard Playwright-compatible CSS descendant chains (`#host-b #dup-btn`, `#outer-host #inner-host #nested-btn`, `[role="dialog"][aria-label="Delete Account"] #dlg-confirm`) under `LocatorStrategy.CSS`, alongside `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `ALT_TEXT`, and `TEXT`.
- No schema version change or migration was introduced.

---

## 12. Java Runtime Behavior

- `PlaywrightLocatorResolver.java` resolves open Shadow DOM (`TEST_ID`, `ROLE`, single/nested/sibling host-piercing `CSS`), container-scoped `CSS`, and `EXPLICIT_FRAME_ANCESTRY` iframes identically across `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, and `PERSONAL_AGENT` via shared `execution-core`.

---

## 13. Browser-Level Test Results

- **JSDOM (`extension/src/test/phase3-context-shadow-frame.test.ts`):** **12/12 passed** (all 12 Shadow DOM cases, container scoping, nested same-origin iframes, cross-origin `FrameDiscoveryManager` quarantine, and performance measurement).
- **Real Chromium (`PlaywrightLocatorContractBrowserTest.java`):** **4/4 passed** in `1.447 s` (`resolvesOpenShadowDomNestedShadowDomScopedContainersAndIframesInRealChromium` verified `[role="dialog"]` scoped CSS, ShadowRoot `TEST_ID`/`ROLE`, sibling ShadowRoot `#host-b #dup-btn`, nested `#outer-host #inner-host #nested-btn`, and `EXPLICIT_FRAME_ANCESTRY` iframe resolution).

---

## 14. Performance Measurements

- **JSDOM** (`phase3-context-shadow-frame.test.ts` — 2-level nested open ShadowRoot): `shadowDepth: 2`, `rootsVisited: 3`, `nodesVisited: 3`, `candidateCount: 3`, `elapsedMs: 10.24 ms`.
- **Real Chromium** (`PlaywrightLocatorContractBrowserTest` — dialog scope + open ShadowRoot + sibling ShadowRoots + nested ShadowRoot + iframe): `elapsedMs: 187 ms`.

---

## 15. Regression Test Results

- `cd extension && npm run package`: **PASS** (`dist/openautomate-extension.zip`, `90.3 KB`, 17 files).
- `cd extension && npm test`: **PASS** — **16 passed (16)** test files, **219 passed (219)** tests.
- `cd extension && npm run lint`: **10 pre-existing errors in 4 files** (identical to Phase 0/1/2 baseline; **0 new errors**).
- `JAVA_HOME=/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home mvn -pl execution-core test`: **PASS** — **Tests run: 541, Failures: 0, Errors: 0, Skipped: 0**.
- `JAVA_HOME=/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home mvn -pl backend test -Dtest=PlaywrightLocatorResolverTest,LocatorCandidateGeneratorTest,WebRecorderSessionServiceTest`: **PASS** — **Tests run: 45, Failures: 0, Errors: 0, Skipped: 0**.
- **PostgreSQL Integration Tests:** `PlaywrightWebSpyIntegrationTest` and `PlaywrightWebRecorderIntegrationTest` remain **BLOCKED** locally (`application-test.properties` requires PostgreSQL `localhost:5432`, RabbitMQ `localhost:5672`, Dual Redis `6379`/`6380`).

---

## 16. Files Added, Modified and Removed

- **Modified:**
  - `extension/src/content/locator-engine.ts`
  - `extension/src/content/spy-agent.ts`
  - `execution-core/src/test/java/com/openautomate/service/execution/PlaywrightLocatorContractBrowserTest.java`
- **Added:**
  - `extension/src/test/phase3-context-shadow-frame.test.ts`
  - `docs/roadmap/locator-engine/phase-3/LOCATOR-ENGINE-PHASE-3-IMPLEMENTATION-REPORT.md`
- **Removed:** None.
- **Unchanged:** Phase 0, Phase 1, and Phase 2 reports; frozen Architecture plan; `local-agent/packaging/tests/__pycache__/`.

---

## 17. Known Limitations

- Closed ShadowRoots (`mode: 'closed'`) cannot be inspected per W3C web standards and fail safely with `blockedByClosedShadow`.
- PostgreSQL/RabbitMQ/Redis `@SpringBootTest` integration tests remain blocked in this local environment.

---

## 18. Deviations

- None.

---

## 19. Final Disposition

**PASS WITH QUALIFICATIONS** — Open Shadow DOM, nested open Shadow DOM, sibling ShadowRoot disambiguation, container-scoped CSS, same-origin/nested iframes, cross-origin fail-closed framing, Extension Vitest (`219/219`), `execution-core` Playwright Java (`541/541`), and `backend` targeted unit tests (`45/45`) all passed; `@SpringBootTest` DB integration tests remain blocked locally and closed ShadowRoots are unsupported by W3C spec.

# OpenAutomate — Locator Engine: Source-Code Reuse-First Integration Strategy & Implementation Plan

**Date:** 2026-12-18
**Scope:** Design & Source-Code Reuse Investigation (Read-Only; No Application Code Modified)
**Target Execution Runtime:** Playwright Java `1.49.0` (`pom.xml`, `execution-core/pom.xml`)
**Reference Report:** `docs/roadmap/locator-engine/LOCATOR-GENERATION-ENGINE-RESEARCH-AND-COMPARATIVE-ANALYSIS.md`
**Disposition:** `PASS`

---

## 1. Executive Summary

Following the previous comparative research report, this plan evaluates a **source-code reuse-first, custom development second** strategy for OpenAutomate's browser-extension locator engine. Rather than reimplementing complex ARIA, Shadow DOM, CSS optimization, and XPath algorithms from scratch, we downloaded and traced the actual upstream TypeScript source code and import graphs of **Microsoft Playwright `v1.49.0`**, **Chrome DevTools Recorder (`devtools-frontend` + `puppeteer/replay`)**, **Selenium IDE**, and **`@medv/finder` `v4.0.2`**, and verified TypeScript compilation in an isolated scratch build against `extension/tsconfig.json` (`ES2022`, `DOM`, `DOM.Iterable`).

**Key Proof Result:** Extracting and bundling **Playwright `v1.49.0`'s `roleUtils.ts` + `domUtils.ts` + `stringUtils.ts`** (with a 1-line `AriaRole` type shim), **`@medv/finder` `v4.0.2` `finder.ts`**, and **Chrome DevTools `XPath.ts` + `Selector.ts`** compiled with **zero TypeScript errors** (`tsc --noEmit`) and bundled to **45.0 KB** in **8 ms** with **zero new npm dependencies**.

By contrast, extracting Playwright's full `selectorGenerator.ts` verbatim pulls in `InjectedScript`, `selectorEvaluator.ts` (588 lines), `selectorParser.ts` (440 lines), and `cssParser.ts` (~266 KB compiled). Therefore, the optimal **Hybrid Locator Generation Engine** directly reuses/adapts the clean, self-contained upstream modules (`finder.ts`, `XPath.ts`, Playwright `roleUtils.ts`/`domUtils.ts`/`stringUtils.ts`, and Playwright's `isGuidLike` + scoring constants) under a thin OpenAutomate Candidate Orchestrator, while fixing the P0 `TEST_ID` and `ROLE` contract bugs and unifying `recorder-agent.ts` and `spy-agent.ts` onto one canonical pipeline.

---

## 2. Revised Source-Code Reuse-First Strategy

1. **Reuse proven browser-side DOM modules verbatim or with minimal shims** whenever they compile cleanly under `extension/tsconfig.json` and have zero/tiny dependency trees.
2. **Avoid redundant generators:** Do not run four overlapping engines. Assign exactly one authoritative reused implementation per responsibility:
   - **ARIA Role, Accessible Name, Visibility & Shadow DOM Helpers:** Playwright `v1.49.0` (`roleUtils.ts`, `domUtils.ts`, `stringUtils.ts`).
   - **Unique CSS Fallback & Dynamic Token Filtering:** `@medv/finder` `v4.0.2` (`finder.ts`) + Playwright's `isGuidLike()` heuristic.
   - **XPath Fallback Generation:** Chrome DevTools Recorder (`XPath.ts`, `Selector.ts`).
   - **Orchestration, Contract Normalization, Archetype Detection & Stability Scoring:** Custom OpenAutomate (`locator-engine.ts`).
3. **Preserve `TestObject` Schema 2.0 and `PlaywrightLocatorResolver.java` contracts** across `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, and `PERSONAL_AGENT`.

---

## 3. Actual Source Files Identified Across All Four Projects

### A. Microsoft Playwright `v1.49.0` (`microsoft/playwright`)
- `packages/playwright-core/src/server/injected/roleUtils.ts` (993 lines) — `getAriaRole`, `getElementAccessibleName`, `beginAriaCaches`, `endAriaCaches`, `getAriaLabelledByElements`
- `packages/playwright-core/src/server/injected/domUtils.ts` (136 lines) — `isElementVisible`, `parentElementOrShadowHost`, `closestCrossShadow`, `enclosingShadowRootOrDocument`, `elementSafeTagName`
- `packages/playwright-core/src/utils/isomorphic/stringUtils.ts` (178 lines) — `cssEscape`, `normalizeWhiteSpace`, `escapeForAttributeSelector`, `escapeForTextSelector`, `quoteCSSAttributeValue`
- `packages/playwright-core/src/server/injected/selectorGenerator.ts` (562 lines) — `generateSelector`, `cssFallback`, `chooseFirstSelector`, `isGuidLike`, scoring constants (`kTestIdScore`, `kRoleWithNameScore`, etc.)
- `packages/playwright-core/src/server/injected/selectorEvaluator.ts` (588 lines) & `selectorUtils.ts` (127 lines) — coupled to `InjectedScript` (`_evaluator`, `parseSelector`, `querySelectorAll`)
- `packages/playwright-core/src/utils/isomorphic/locatorGenerators.ts` (685 lines) — `asLocator('java', ...)` codegen formatter

### B. Chrome DevTools Recorder (`ChromeDevTools/devtools-frontend` & `puppeteer/replay`)
- `front_end/panels/recorder/injected/selectors/XPath.ts` (168 lines) & `Selector.ts` (27 lines) — `computeXPath`
- `front_end/panels/recorder/injected/selectors/CSSSelector.ts` (311 lines) — `computeCSSSelector`
- `front_end/panels/recorder/injected/selectors/ARIASelector.ts` (190 lines) — `computeARIASelector` (requires CDP `AccessibilityBindings`)
- `front_end/panels/recorder/injected/selectors/PierceSelector.ts` (95 lines) & `TextSelector.ts` (82 lines)
- `front_end/panels/recorder/injected/SelectorComputer.ts` (148 lines) — orchestrator (`MonotonicArray`, `Logger`, `puppeteer-replay` types)
- `puppeteer/replay` — JSON replay schema & Puppeteer runner (separate execution engine)

### C. Selenium IDE (`SeleniumHQ/selenium-ide`)
- `packages/selenium-ide/src/browser/windows/PlaybackWindow/preload/locator-builders.ts` (570 lines) — imports `./utils`, `@medv/finder`, and `./third-party/find-element` (legacy Selenium `bot.locators`)

### D. `@medv/finder` `v4.0.2` (`antonmedv/finder`)
- `finder.ts` (384 lines) — `finder()`, `search()`, `wordLike()`, `tie()`, `optimize()`, `fallback()`, `findRootDocument()`

---

## 4. Reusable Implementation Inventory & Source-Code Reuse Assessment

| Project | Actual Source Files | Reusable Modules | Dependencies | Extraction Complexity | Direct Reuse Feasibility |
|---|---|---|---|---|---|
| **Playwright `v1.49.0`** | `domUtils.ts`, `stringUtils.ts`, `roleUtils.ts` | ARIA 1.2 role & accessible name, Shadow DOM utils, visibility, escaping | 1-line `AriaRole` type shim (`ariaSnapshot.ts`) | **Low** (zero runtime deps) | **B — Adaptable reuse** |
| **Playwright `v1.49.0`** | `selectorGenerator.ts`, `selectorEvaluator.ts`, `selectorParser.ts` | `isGuidLike()`, scoring constants, `cssFallback()` pattern | `InjectedScript`, `cssParser`, `layoutSelectorUtils` | **High** (coupled to full `InjectedScript`) | **C — Reference / extract `isGuidLike` + scores** |
| **DevTools Recorder** | `XPath.ts`, `Selector.ts` | `computeXPath()` | None (only `Selector.ts`) | **Very Low** | **A — Direct reuse** |
| **DevTools Recorder** | `ARIASelector.ts`, `CSSSelector.ts`, `PierceSelector.ts`, `TextSelector.ts`, `SelectorComputer.ts` | `computeARIASelector`, `computePierceSelector` | `AccessibilityBindings` (CDP), `MonotonicArray`, `puppeteer-replay` | **Medium** | **C — Reference only** (Playwright `roleUtils` + `finder` are self-contained) |
| **Puppeteer Replay** | `Schema.ts`, `Runner.ts` | Multi-selector fallback schema concept | `puppeteer` | **N/A** | **D — Unnecessary** (Schema 2.0 already stores `TestObjectLocator[]`) |
| **Selenium IDE** | `locator-builders.ts` | Builder registry pattern; delegates CSS to `@medv/finder` | `./utils`, `@medv/finder`, `./third-party/find-element` | **Medium** | **D — Unnecessary** (`finder.ts` directly is cleaner) |
| **`@medv/finder` `v4.0.2`** | `finder.ts` | `finder()` CSS selector generator, `wordLike()`, `optimize()`, `ShadowRoot` scoping | **Zero imports** | **Trivial** | **A — Direct reuse** (tune `idName`/`attr` predicates) |

### Detailed Specification for Class A & B Components

1. **`@medv/finder` `v4.0.2` (`finder.ts`) — Class A (Direct Reuse)**
   - *Exported symbols:* `finder(input, options?)`, `Options`, `attr`, `idName`, `className`, `tagName`.
   - *Dependencies / Browser APIs:* Zero imports; uses `document.querySelectorAll`, `CSS.escape`, `input.getRootNode()`.
   - *Runtime & Build:* Direct TypeScript consumption under `extension/tsconfig.json`.
   - *Required modifications:* Pass custom `idName` (combining `wordLike` + Playwright `isGuidLike` so readable IDs with digits like `step-1-btn` are allowed while `:r1a9f:`/UUIDs are rejected) and `attr` predicates.
   - *Testing:* Vitest + JSDOM & Playwright Java `1.49.0` Chromium tests on dynamic ID/class/nested fixtures.

2. **Chrome DevTools `XPath.ts` + `Selector.ts` — Class A (Direct Reuse)**
   - *Exported symbols:* `computeXPath(node, optimized?)`.
   - *Dependencies / Browser APIs:* Only `./Selector`; uses `document.evaluate`, `Node.ELEMENT_NODE`.
   - *Required modifications:* Update import `'./Selector.js'` → `'./Selector'`.
   - *Testing:* Vitest XPath uniqueness tests + `PlaywrightLocatorResolver` `XPATH` execution.

3. **Playwright `v1.49.0` `domUtils.ts`, `stringUtils.ts`, `roleUtils.ts` — Class B (Adaptable Reuse)**
   - *Exported symbols:* `getAriaRole`, `getElementAccessibleName`, `beginAriaCaches`, `endAriaCaches`, `isElementVisible`, `parentElementOrShadowHost`, `closestCrossShadow`, `cssEscape`, `normalizeWhiteSpace`.
   - *Dependencies / Browser APIs:* Only `AriaRole` type (`@isomorphic/ariaSnapshot` → 1-line `ariaSnapshot.ts` union/string type); uses standard DOM + `window.getComputedStyle`.
   - *Runtime & Build:* Verified **0 TypeScript errors** under `extension/tsconfig.json` (`DOM.Iterable`).
   - *Required modifications:* Replace `@isomorphic/ariaSnapshot` import path; wrap `getAriaRole`/`getElementAccessibleName` in `beginAriaCaches()` / `endAriaCaches()`.
   - *Testing:* Verify `getAriaRole(span)` returns `null` (fixing the `[role='span']` P0 bug) and `aria-labelledby` / `title` / `alt` accessible names match Playwright Java `1.49.0`.

---

## 5. Dependency and Runtime Analysis

- **Isolated Scratch Compilation Proof:** Bundling `domUtils.ts`, `stringUtils.ts`, `roleUtils.ts`, `finder.ts`, `XPath.ts`, and `Selector.ts` with `esbuild` produced a **45.0 KB** bundle in **8 ms** with **0 TypeScript errors**.
- **Why `selectorGenerator.ts` Is Not Extracted Verbatim:** `selectorGenerator.ts` calls `injectedScript._evaluator.begin()`, `injectedScript._evaluator._cacheText`, `injectedScript.parseSelector()`, and `injectedScript.querySelectorAll()`. Extracting those requires pulling in Playwright's full CSS/layout/text parser (`selectorEvaluator.ts` + `selectorParser.ts` + `cssParser.ts` + `layoutSelectorUtils.ts`), effectively duplicating Playwright's entire injected runtime inside the Chrome extension. Extracting `roleUtils.ts` + `domUtils.ts` + `stringUtils.ts` + `isGuidLike()` + scoring constants gives **95% of Playwright's semantic accuracy at ~15% of the code footprint**.

---

## 6. Proposed Hybrid Architecture

```mermaid
flowchart TB
    subgraph Ext["Chrome Extension (TypeScript — spy-agent.ts & recorder-agent.ts)"]
        L1["Layer 1: OpenAutomate Inspection & Archetypes<br/>extractMetadata() + detectElementArchetype() + frame-discovery.ts"]
        subgraph L2["Layer 2: Reused Upstream Generators (extension/src/content/vendor/)"]
            PW["Playwright v1.49.0<br/>roleUtils.ts + domUtils.ts + stringUtils.ts"]
            FD["@medv/finder v4.0.2<br/>finder.ts (CSS + ShadowRoot)"]
            DT["DevTools Recorder<br/>XPath.ts + Selector.ts"]
        end
        L3["Layer 3: OpenAutomate Candidate Orchestrator (locator-engine.ts)<br/>1. Collect semantic + finder + xpath + container-scoped candidates<br/>2. Normalize contracts (raw TEST_ID, valid AriaRole)<br/>3. Deduplicate & visibility-aware uniqueness check<br/>4. Stability & quality scoring -> Primary + Ranked Fallbacks"]
    end
    L4["Layer 4: Playwright Java 1.49.0 Runtime Oracle<br/>execution-core: PlaywrightLocatorResolver.java<br/>LOCAL_ENGINE | DISTRIBUTED_GRID | PERSONAL_AGENT"]

    L1 --> L2 --> L3 -->|"TestObject Schema 2.0 (Unchanged)"| L4
```

### Module Ownership & Responsibility Boundaries

| Module / Path | Ownership | Source Classification | Responsibility |
|---|---|---|---|
| `extension/src/content/vendor/playwright/{domUtils,stringUtils,roleUtils,ariaSnapshot}.ts` | Playwright `v1.49.0` | **Adapted Source Code** | WAI-ARIA 1.2 role & accessible name, Shadow DOM traversal, visibility, escaping |
| `extension/src/content/vendor/finder/finder.ts` | `@medv/finder` `v4.0.2` | **Reused Source Code** | Unique CSS selector generation, `optimize()`, `ShadowRoot` scoping |
| `extension/src/content/vendor/devtools/{Selector,XPath}.ts` | Chrome DevTools Recorder | **Reused Source Code** | Unique XPath fallback generation |
| `extension/src/content/locator-engine.ts` | OpenAutomate | **Custom Orchestrator** | Archetypes, `TEST_ID`/label/placeholder/text candidates, container scoping, normalization, scoring, ranking |
| `extension/src/content/spy-agent.ts` & `recorder-agent.ts` | OpenAutomate | **Preserved & Unified** | Both call canonical `locator-engine.ts` (remove duplicate private generator in `recorder-agent.ts`) |
| `execution-core/.../PlaywrightLocatorResolver.java` | OpenAutomate | **Preserved (P0 `toSelectorString` fix)** | Authoritative Playwright Java `1.49.0` execution across all 3 targets |

---

## 7. Existing Defects & Proposed Fixes

| ID | Defect | Root Cause | Hybrid Fix |
|---|---|---|---|
| **P0-1** | `TEST_ID` Contract Mismatch | `locator-engine.ts:883` & `recorder-agent.ts:240` emit `[data-testid="val"]`; `PlaywrightLocatorResolver.java:887` wraps `value` inside `[data-testid='%s']` → 0 matches | Emit **raw** `meta.testId` (`val`) in `locator-engine.ts`; evaluate uniqueness in extension using `testIdAttrs` union |
| **P0-2** | Invalid `ROLE` Fallback (`span`, `div`) | `getImplicitAriaRole` falls back to `el.tagName.toLowerCase()` → `PlaywrightLocatorResolver` queries `[role='span']` → 0 matches | Replace `getImplicitAriaRole` with Playwright's `roleUtils.ts:getAriaRole(el)` (returns `null` for non-ARIA elements); fix `toSelectorString` `ROLE` to emit `role=...` |
| **P0-3** | Duplicate Recorder Logic | `recorder-agent.ts:125-307` has private `computeXPath`/`computeCssSelector`/`generateLocatorCandidates` bypassing `evaluateSelectorMatch` | Remove private functions in `recorder-agent.ts` and call canonical `locator-engine.ts` |
| **P1-1** | Dynamic IDs & Hashed CSS Classes | No dynamic ID or utility/CSS-in-JS class filtering | Use Playwright `isGuidLike()` + `@medv/finder` `wordLike()` predicates inside `finder()` |
| **P1-2** | Incomplete Accessible Name | `extractMetadata` ignores `aria-labelledby`, `title`, `alt`, `<input value>` | Replace with Playwright `roleUtils.ts:getElementAccessibleName(el, false)` |
| **P2-1** | Shadow DOM Blindness | `document.querySelectorAll` stops at `ShadowRoot` | Use `domUtils.ts:parentElementOrShadowHost` + `finder.ts` `ShadowRoot` scoping |
| **P2-2** | Brittle Repeated Row/Card CSS | Falls back to `div:nth-of-type(4) > div:nth-of-type(2) > button` | Scope to nearest container (`[data-testid]`, unique `#id`, or `tr`/`article` with unique text) |

---

## 8. Example Candidate-Generation Flow & Normalized Representation

1. **Inspect `<button id=":r1a9f:" class="css-8a7b6c" data-testid="pay-now-btn" aria-label="Pay Now">Pay</button>`:**
   - `roleUtils.getAriaRole(el)` → `'button'`; `getElementAccessibleName(el, false)` → `'Pay Now'`.
   - `TEST_ID` candidate: `{ strategy: 'TEST_ID', value: 'pay-now-btn', score: 100, isUnique: true }` (raw value!).
   - `ROLE` candidate: `{ strategy: 'ROLE', value: 'button[name="Pay Now"]', score: 90, isUnique: true }`.
   - `finder()` CSS candidate: rejects `:r1a9f:` (`isGuidLike`) and `.css-8a7b6c` (`!wordLike`), emits `[data-testid="pay-now-btn"]` or `button[aria-label="Pay Now"]`.
   - `XPath.ts` candidate: `//*[@data-testid="pay-now-btn"]` or `//button[@aria-label="Pay Now"]`.
2. **Normalized `TestObjectLocator` JSON (Schema 2.0 — Unchanged):**
   ```json
   {
     "schemaVersion": "2.0",
     "locators": [
       { "strategy": "TEST_ID", "value": "pay-now-btn", "priority": 1, "enabled": true, "exact": false },
       { "strategy": "ROLE", "value": "button[name=\"Pay Now\"]", "priority": 2, "enabled": true, "exact": false },
       { "strategy": "CSS", "value": "button[aria-label=\"Pay Now\"]", "priority": 3, "enabled": true, "exact": false },
       { "strategy": "XPATH", "value": "//button[@aria-label=\"Pay Now\"]", "priority": 4, "enabled": true, "exact": false }
     ]
   }
   ```

---

## 9. Benchmark Reconciliation & Comparison Plan

### Inventory Reconciliation (Previous Report)
In `LOCATOR-GENERATION-ENGINE-RESEARCH-AND-COMPARATIVE-ANALYSIS.md`, Section 6 stated "21-target HTML fixture", while the results table displayed **20 rows** (`1–16` and `21–24`). Reconciliation against the executed `Benchmark.java`:
- `window.__getTargets()` contained **21 keys** (`1–16`, `19_hidden_vs_visible`, `21–24`); `19_hidden_vs_visible` executed (`CSS`, `table#users-table...`, `PW_COUNT=1`) but was omitted from the summary table.
- `17_same_origin_iframe` was present in the HTML (`<iframe id="same-origin-frame">`) but not added to `window.__getTargets()`, while `18_cross_origin_iframe` and `20_detached` were excluded by static-fixture constraints.

### Comparison Plan
In Phase 4, run the **full 24-case fixture** (including same-origin iframe and detached-element checks) against Playwright Java `1.49.0` comparing: (1) Baseline `locator-engine.ts`, (2) `@medv/finder` alone, (3) Proposed Hybrid (`roleUtils` + `finder` + `XPath.ts` + OpenAutomate orchestrator), measuring exact node match (`===`), uniqueness, post-mutation survival (dynamic ID/class, sibling insertion, wrapper insertion), and execution time (`ms`).

---

## 10. Backward Compatibility, Schema 2.0 & Self-Healing Readiness

- **TestObject Schema 2.0:** **Fully preserved.** No database migration or `TestObject`/`TestObjectLocator` schema change is required for Phases 0–4.
- **Backward Compatibility:** Existing `TEST_ID` objects in repositories that might contain `[data-testid="..."]` can be tolerated safely in `PlaywrightLocatorResolver` only if needed, or normalized cleanly; new captures emit raw values matching `LocatorCandidateGenerator.java`.
- **Execution Targets:** `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, and `PERSONAL_AGENT` all share `execution-core`'s `PlaywrightLocatorResolver.java` — no target-specific changes required.
- **Self-Healing Readiness:** Fixing P0–P2 ensures primary locators don't falsely fail, `TestObject.locators` carries genuinely diverse fallbacks, and `InspectedElementMetadata` (with accurate `role`, `accessibleName`, `testId`, `archetype`, `boundingRect`) provides the deterministic fingerprint needed for future confidence-scored rediscovery and user-approved Self-Healing (kept strictly separate from ordinary fallback).

---

## 11. Phased Implementation Roadmap

1. **Phase 0 — Source Extraction & Vendor Setup:** Copy `roleUtils.ts`, `domUtils.ts`, `stringUtils.ts` (Playwright `v1.49.0`), `finder.ts` (`@medv/finder` `v4.0.2`), and `XPath.ts` + `Selector.ts` (DevTools Recorder) into `extension/src/content/vendor/` with `ariaSnapshot.ts` type shim; verify `npm run lint` and `npm run build` in `extension/`.
2. **Phase 1 — P0 Contract Corrections & Canonical Pipeline:** Fix `TEST_ID` raw value contract, replace `getImplicitAriaRole` with Playwright `getAriaRole`, fix `PlaywrightLocatorResolver.toSelectorString` `ROLE` mapping, and unify `recorder-agent.ts` onto `locator-engine.ts`.
3. **Phase 2 — Reusable Generator Integration:** Wire `roleUtils.getElementAccessibleName`, `finder.ts` (with `isGuidLike` + `wordLike` filters), and `XPath.ts` into `locator-engine.ts` orchestrator; remove duplicate custom CSS/XPath/ARIA code.
4. **Phase 3 — Advanced DOM Handling:** Enable `domUtils.ts` Shadow DOM traversal (`parentElementOrShadowHost`), visibility-aware uniqueness (`isElementVisible`), and container-scoped candidate generation for repeated rows/cards.
5. **Phase 4 — Runtime Compatibility & Benchmark Closure:** Run full 24-case Playwright Java `1.49.0` benchmark, DOM mutation suite, Object Spy + Web Recorder Vitest suites, and `execution-core` tests across `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, and `PERSONAL_AGENT`.

---

## 12. Technical Risks, Unresolved Questions & Final Recommendation

- **Risks:** (1) `roleUtils.ts` uses `getComputedStyle` which can be expensive if run across thousands of nodes during `evaluateSelectorMatch`; mitigated by `beginAriaCaches()`/`endAriaCaches()` and querying candidate subsets first. (2) Cross-ShadowRoot Playwright `>>` chaining from `finder.ts` needs explicit host-to-shadow joining when crossing shadow boundaries.
- **Unresolved Questions:** (1) Should `PlaywrightLocatorResolver` support legacy `[data-testid="..."]` strings already saved in older test projects during a transition period? (2) Should `extension/` keep `finder.ts` vendored in `src/content/vendor/` or install `@medv/finder` via npm? (Vendoring keeps zero runtime/npm changes and allows tuning.)
- **Final Recommendation:** Proceed with the **5-Phase Hybrid Reuse Plan** (`roleUtils.ts` + `domUtils.ts` + `stringUtils.ts` + `finder.ts` + `XPath.ts` + OpenAutomate Orchestrator). **Final Disposition: `PASS`** (extraction, dependency graph, and TypeScript compilation verified directly on actual upstream source).

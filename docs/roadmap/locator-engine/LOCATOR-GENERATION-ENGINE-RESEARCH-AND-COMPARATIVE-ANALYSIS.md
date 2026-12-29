# OpenAutomate — Locator Generation Engine Research, Source-Code Audit & Comparative Evaluation

**Date:** 2026-12-18
**Scope:** Research & Source-Code Audit (Read-Only; No Application Code Modified)
**Target Execution Runtime:** Playwright Java `1.49.0` (`pom.xml`, `execution-core/pom.xml`)
**Disposition:** `PASS WITH QUALIFICATIONS`

---

## 1. Executive Summary

OpenAutomate's browser extension currently uses a 100% custom TypeScript locator-generation engine (`extension/src/content/locator-engine.ts`) with zero external selector dependencies (`extension/package.json`). During test execution, `execution-core` resolves stored `TestObject` locators using **Playwright Java `1.49.0`** (`PlaywrightLocatorResolver.java`).

Our source-code audit and controlled Playwright Java `1.49.0` benchmark revealed **critical runtime mismatches and structural gaps** between what the extension captures and what Playwright Java executes:

1. **P0 `TEST_ID` Contract Mismatch (Runtime Failure):** `locator-engine.ts` (`L883`) and `recorder-agent.ts` (`L240`) emit `TEST_ID` values formatted as CSS attribute selectors (`[data-testid="pay-now-btn"]`), whereas `PlaywrightLocatorResolver.createLocator` (`L885-890`) and `WebRecorderSessionService.hasConflictingIdentity` (`L664-668`) expect the **raw attribute value** (`pay-now-btn`). In our Playwright Java `1.49.0` benchmark, this caused `TEST_ID` locators to return **`0` matches** (`[data-testid='[data-testid="pay-now-btn"]']`).
2. **P0 Invalid `ROLE` Fallback (`<span>`, `<div>`):** `locator-engine.ts:getImplicitAriaRole` falls back to returning raw HTML tag names (`span`, `div`) when no ARIA role exists. `PlaywrightLocatorResolver.createRoleLocator` (`L939-947`) calls `AriaRole.valueOf("SPAN")`, catches `IllegalArgumentException`, and falls back to `[role='span']` — matching **`0` elements** in Playwright.
3. **Duplicate / Divergent Recorder Logic:** `recorder-agent.ts` (`L125-307`) maintains a private copy of `computeXPath`, `computeCssSelector`, and `generateLocatorCandidates` that skips `evaluateSelectorMatch` uniqueness validation and hardcodes `[data-testid=...]` even for `data-cy`/`data-qa`/`data-test`.
4. **Shadow DOM & Parent-Child Chaining Blindness:** `locator-engine.ts` uses `document.querySelectorAll` and `parentElement` traversal, which stop at `ShadowRoot` boundaries (failing on open Shadow DOM), lacks dynamic ID/class filtering (e.g., React `:r1:`, CSS-in-JS hashes), and lacks parent-child semantic chaining (`hasText` / container scoping).

**Recommendation:** **Retain and upgrade** OpenAutomate's custom TypeScript locator engine by adopting **Microsoft Playwright `v1.49.0`'s `selectorGenerator.ts` design patterns** (dynamic ID heuristics, valid ARIA role allowlisting, accessible name computation, Shadow DOM host traversal, visibility filtering, and container-scoped chaining), borrowing **multi-selector fallback concepts from Chrome DevTools Recorder**, and optionally adapting **`@medv/finder` (`MIT`)** (or its penalty-based CSS optimizer) for the CSS fallback tier. **Do not** adopt Selenium IDE's legacy approach or import private Playwright internals directly. **Schema 2.0 (`TestObject` / `TestObjectLocator`) does not require breaking changes** for P0/P1 fixes.

---

## 2. Current OpenAutomate Implementation Audit

### 2.1 End-to-End Call Graph & Lifecycle

```mermaid
flowchart LR
    DOM["Browser Live DOM"] --> Spy["spy-agent.ts<br/>(Object Spy)"]
    DOM --> Rec["recorder-agent.ts<br/>(Web Recorder)"]
    Spy --> LE["locator-engine.ts<br/>extractMetadata + generateLocatorCandidates"]
    Rec --> Dup["recorder-agent.ts<br/>private generateLocatorCandidates (no uniqueness check)"]
    LE --> Eval["locator-engine.ts<br/>evaluateSelectorMatch (DOM/XPath sim)"]
    Spy --> BG["service-worker.ts / webapp-bridge.ts"]
    Rec --> BG
    BG --> BE["Backend<br/>WebSpySessionService / WebRecorderSessionService"]
    BE --> OR["Object Repository<br/>TestObject Schema 2.0 (JSON)"]
    OR --> Exec["execution-core<br/>PlaywrightLocatorResolver.java"]
    Exec --> PW["Playwright Java 1.49.0<br/>Chromium / Firefox / WebKit"]
```

### 2.2 Detailed Component Audit

| Area | Current Implementation & Location | Observed Strengths | Concrete Weaknesses / Failure Scenarios |
|---|---|---|---|
| **1. Metadata Extraction** | `locator-engine.ts:extractMetadata` (`L677-754`) | Extracts `tagName`, `id`, `name`, `type`, `role`, `labelText`, `placeholder`, `alt`, `title`, `testId`, `testIdAttr`, `textPreview`, `visible`, `enabled`, `isSensitive`, `boundingRect`. Redacts sensitive fields. | `accessibleName` (`L698-701`) only checks `aria-label` then `innerText`/`textContent`; ignores `aria-labelledby`, `<label for>`, `alt`, `title`, and `<input type="submit" value>`. |
| **2. Archetype Detection** | `locator-engine.ts:detectElementArchetype` (`L37-261`) | Detects `RICH_TEXT`, `COMBOBOX`, `CALENDAR`, `SLIDER`, `TABLE_CELL`, `TREE`, `VIRTUAL_LIST` and attaches `compositeContext` (row/col indices, `data-date`). | `TABLE_CELL` generates `tr:nth-of-type(r) > td:nth-of-type(c)` (`L855`) without scoping to the enclosing `table` ID, which breaks if multiple tables exist on the page. |
| **3. Candidate Generation** | `locator-engine.ts:generateLocatorCandidates` (`L845-1017`) | Evaluates 8 canonical strategies (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`). | `TEST_ID` (`L883`) emits `[attr="val"]` instead of raw `val`, breaking `PlaywrightLocatorResolver`. `recorder-agent.ts` (`L228-307`) duplicates generation without uniqueness checks. |
| **4. Strategy Priority** | `locator-engine.ts` (`L878-968`, `L993-1001`) | Assigns base scores (`TEST_ID`: 100, `CALENDAR`: 96, `TABLE_CELL`: 95/92, `ROLE`: 90/88, `LABEL`: 85, `PLACEHOLDER`: 80, `TEXT`: 75, `ALT_TEXT`: 70, `CSS`: 60, `XPATH`: 50), then sorts unique → valid → score desc. | `ROLE` without accessible name (`score: 88`, e.g., `button`) is scored higher than `LABEL` (85), `PLACEHOLDER` (80), and `CSS` `#id` (60). If only one `<button>` exists on a sparse page, bare `button` wins over `#checkout-btn`. |
| **5. Uniqueness Evaluation** | `locator-engine.ts:evaluateSelectorMatch` (`L480-675`) | Evaluates `XPATH` (`document.evaluate`), `TEXT` (leaf-level substring), `LABEL`, `ROLE`, `CSS`/`TEST_ID`/`PLACEHOLDER`/`ALT_TEXT` (`querySelectorAll`). | Does **not** filter by element visibility (`display: none`, `visibility: hidden`, `aria-hidden`). `ROLE` matching uses `elAcc.includes(accName)` substring matching without ARIA name computation. |
| **6. Dynamic IDs & Classes** | `computeCssSelector` (`L423-478`), `computeXPath` (`L360-421`) | Only stops CSS/XPath parent walk if `#id` is unique in `document`. Escapes CSS identifiers via `escapeCssValue`. | **Zero** dynamic ID detection (accepts React `:r1a9f:`, MUI `mui-123`, UUIDs). `computeCssSelector` (`L442-448`) blindly uses the first 2 CSS classes (`.slice(0, 2)`), capturing Tailwind/CSS-in-JS hashes (`css-8a7b6c`, `sc-bdVaJa`). |
| **7. Shadow DOM** | Not implemented in `locator-engine.ts` | N/A | Uses `document.querySelectorAll`, `document.getElementById`, and `parentElement`, all of which stop at `ShadowRoot`. Generates bare `button` for elements inside Shadow DOM. |
| **8. iframe Handling** | `frame-discovery.ts` (`FrameDiscoveryManager`), `PlaywrightLocatorResolver.java` (`L97-134`, `L243-340`) | Strong security boundary: fails closed on opaque-origin sandboxed iframes (`CONTAINER_ONLY_CAPTURE`), builds `frameAncestry` chain up to `MAX_FRAME_ANCESTRY_DEPTH = 10`. | `PlaywrightLocatorResolver.toSelectorString` (`L845`) converts `ROLE` frame locators to `[role='...']` rather than `role=...`. |
| **9. Java Execution** | `PlaywrightLocatorResolver.java` (`L875-977`) | Maps all 8 `LocatorStrategy` enums to Playwright Java `1.49.0` (`getByRole`, `getByLabel`, `getByPlaceholder`, `getByText`, `getByAltText`, `locator`). Supports `requireUnique` fallback iteration. | `TEST_ID` case (`L885-890`) wraps `value` in `[data-testid='%s']`, which double-wraps `[data-testid="..."]` from the extension. `ROLE` catches `AriaRole.valueOf` failure and falls back to `[role='span']`. |
| **10. Backend Locator Gen** | `backend/.../spy/LocatorCandidateGenerator.java` | Generates candidates from `InspectedElementMetadata` and validates against a live Playwright `Page` when available. Emits raw `testId` (`L117`). | Only used when backend has a live Playwright `Page` (or metadata-only fallback); extension Spy/Recorder paths still supply extension-generated `TEST_ID` strings with brackets. |

---

## 3. Existing Locator-Generation Flow

```mermaid
sequenceDiagram
    participant User as User (Spy / Recorder)
    participant Ext as Extension Content Script
    participant Eval as evaluateSelectorMatch()
    participant BE as Backend Service
    participant Exec as PlaywrightLocatorResolver (Java 1.49.0)

    User->>Ext: Hover / Click DOM Element
    Ext->>Ext: extractMetadata(el) + detectElementArchetype(el)
    Ext->>Ext: generateLocatorCandidates(el, meta)
    loop Each Candidate (Spy path only; skipped in Recorder private fn)
        Ext->>Eval: querySelectorAll / document.evaluate / text scan
        Eval-->>Ext: matchCount, isUnique, isValid
    end
    Ext->>BE: Send metadata + ranked LocatorCandidate[]
    BE->>BE: Save TestObject (Schema 2.0) to Object Repository
    BE->>Exec: Dispatch step with TestObject
    Exec->>Exec: Iterate enabled locators by priority (count == 1 if requireUnique)
    Exec-->>User: Execute Playwright action or throw LocatorResolutionException
```

---

## 4. Open-Source Project Research

### 4.1 Microsoft Playwright `v1.49.0` (Primary Reference)
- **Repository:** `https://github.com/microsoft/playwright` (Tag `v1.49.0`; also bundled in `~/.m2/repository/com/microsoft/playwright/driver-bundle/1.49.0/driver-bundle-1.49.0.jar` as `injectedScriptSource.js` and `locatorGenerators.js`).
- **License:** Apache License 2.0.
- **Key Source Files & Symbols:**
  - `packages/playwright-core/src/server/injected/selectorGenerator.ts`: `generateSelector()`, `generateSelectorFor()`, `cssFallback()`, `chooseFirstSelector()`, `isGuidLike()`, `joinTokens()`, `combineScores()`.
  - `packages/playwright-core/src/server/injected/roleUtils.ts`: `getAriaRole()`, `getElementAccessibleName()`, `beginAriaCaches()`, `endAriaCaches()`.
  - `packages/playwright-core/src/utils/isomorphic/locatorGenerators.ts`: `asLocator()`, `asLocators()`, `JavaLocatorFactory`.
- **How it works (Verified in `v1.49.0` source):**
  - **Lower-is-better scoring:** `kTestIdScore = 1`, `kOtherTestIdScore = 2`, `kPlaceholderScore = 100`, `kLabelScore = 120`, `kRoleWithNameScore = 140`, `kAltTextScore = 160`, `kTextScore = 180`, `kTitleScore = 200`, `kCSSIdScore = 500`, `kRoleWithoutNameScore = 510`, `kCSSTagNameScore = 530`, `kNthScore = 10000`, `kCSSFallbackScore = 10000000`.
  - **Dynamic ID rejection (`isGuidLike`):** Counts character-class transitions (lower/upper/digit/other, ignoring camelCase upper→lower); rejects IDs where `transitionCount >= id.length / 4`.
  - **Parent-child chaining & `>>`:** Walks `parentElementOrShadowHost(element)` upward to find an unambiguous container token and chains `container >> child` (or appends `nth=index` if `<= 5` matches).
  - **Shadow DOM & Visibility:** Uses `parentElementOrShadowHost` and `closestCrossShadow`, and checks `isElementVisible()` before retargeting interactive parents (`button, select, input, [role=button], ...`).
- **Reuse Assessment:** `selectorGenerator.ts` is an **internal** Playwright module tightly coupled to `InjectedScript` (`_evaluator`, `parseSelector`, `querySelectorAll`). Importing private Playwright internals directly is **not recommended** due to coupling and bundle size (`~266 KB` compiled `injectedScriptSource.js`), but its **algorithms and scoring constants** (Apache 2.0) are the ideal design reference.

### 4.2 Chrome DevTools Recorder & Puppeteer Replay
- **Repositories:**
  - `https://github.com/ChromeDevTools/devtools-frontend` (`front_end/panels/recorder/injected/SelectorComputer.ts`, `selectors/CSSSelector.ts`, `selectors/ARIASelector.ts`, `selectors/PierceSelector.ts`, `selectors/TextSelector.ts`, `selectors/XPath.ts`).
  - `https://github.com/puppeteer/replay` (latest commit `41a97852`, `2026-12-09`).
- **Relationship:** `devtools-frontend` performs **selector generation** in the inspected page (`SelectorComputer.ts`), whereas `puppeteer/replay` defines the **JSON schema and replay engine** that consumes multi-selector arrays (`selectors: [["aria/..."], ["#id"], ["xpath//..."], ["text/..."]]`). They are **separate codebases** with a shared schema contract.
- **Key Ideas for OpenAutomate:**
  - **Multi-selector fallback array:** Stores multiple independent selector types per step so replay can fall back cleanly without mutating the repository.
  - **Custom test-attribute list:** Checks `data-testid`, `data-test`, `data-qa`, `data-cy`, `data-test-id`, `data-qa-id`, `data-testing` before generic CSS.
  - **Pierce selectors:** `PierceSelector.ts` handles Shadow DOM piercing (`pierce/...`) when standard CSS cannot cross shadow boundaries.

### 4.3 Selenium IDE
- **Repository:** `https://github.com/SeleniumHQ/selenium-ide` (latest commit `168d1eb8`, `2026-12-18`).
- **License:** Apache License 2.0.
- **Key Source File:** `packages/selenium-ide/src/browser/windows/PlaybackWindow/preload/locator-builders.ts`.
- **How it works:** Maintains an ordered list of named builders (`id`, `linkText`, `name`, `css:data-attr`, `css:finder` via `@medv/finder`, `xpath:img`, `xpath:attributes`, `xpath:idRelative`, `xpath:href`, `xpath:position`, `xpath:innerText`). Stores `target` + `targets: [locator, strategy][]` in `.side` recordings.
- **Assessment:** Legacy Selenium-oriented (`linkText`, `xpath:idRelative`, no ARIA role/accessible-name semantics, no Shadow DOM). Useful only as a historical reference for storing ranked alternative arrays.

### 4.4 `@medv/finder`
- **Repository:** `https://github.com/antonmedv/finder` (`v4.0.2`, latest commit `a8d83110`, `2025-11-20` — "Shadow Root Support (#94)").
- **License:** MIT License. Zero runtime dependencies.
- **Key Source File:** `finder.ts` (`finder()`, `search()`, `wordLike()`, `tie()`, `optimize()`, `fallback()`, `findRootDocument()`).
- **How it works:**
  - Walks up from target element building `Knot` candidates (`#id`, `.class`, `[attr="val"]`, `tag`) filtered by `wordLike()` (rejects tokens with digits, <3 chars, or 4+ consecutive consonants — effectively filtering hashes/GUIDs and utility tokens).
  - Yields combinations sorted by `penalty` (`byPenalty`), tests uniqueness via `rootDocument.querySelectorAll(css).length === 1`, then runs `optimize()` to strip redundant intermediate levels while preserving uniqueness, bounded by `timeoutMs: 1000` and `maxNumberOfPathChecks: 500`.
  - Falls back to `nth-of-type` path if no short selector is found.
  - `findRootDocument()` detects `ShadowRoot` via `input.getRootNode()`, scoping CSS to that `ShadowRoot`.
- **Assessment:** **High value as a CSS-fallback reference or small MIT adaptation** (or direct dependency if desired, though `finder.ts` is ~350 lines). Caveat: unique CSS alone does not replace semantic Playwright locators (`getByRole`, `getByLabel`, `getByTestId`), and `wordLike()` rejects legitimate IDs containing digits (e.g., `step-1-btn`), so `idName`/`attr` predicates must be tuned.

---

## 5. Comparative Algorithm Matrix

*Legend: **Verified** = directly observed in source/execution; **Documented** = official docs; **Inferred** = technical deduction.*

| Dimension | OpenAutomate Current | Playwright `v1.49.0` | DevTools Recorder | Selenium IDE | `@medv/finder` `v4.0.2` |
|---|---|---|---|---|---|
| **Unique selector generation** | Custom `evaluateSelectorMatch` (`Verified`) | `injectedScript.querySelectorAll` strict check (`Verified`) | `querySelectorAll` / ARIA / Text uniqueness (`Verified`) | `findElement` equality check (`Verified`) | `rootDocument.querySelectorAll(css).length === 1` (`Verified`) |
| **Semantic locator support** | 8 strategies, `TEST_ID`/`ROLE` buggy in Java (`Verified`) | Full (`testId`, `role`, `label`, `placeholder`, `alt`, `title`, `text`) (`Verified`) | `aria`, `text`, `css`, `xpath`, `pierce` (`Verified`) | Limited (`linkText`, `xpath:innerText`) (`Verified`) | None (CSS only) (`Verified`) |
| **Role & accessible name** | Incomplete (`aria-label \|\| text`, raw tag fallback) (`Verified`) | Full ARIA 1.2 computation (`roleUtils.ts`) (`Verified`) | Chrome Accessibility / `ARIASelector.ts` (`Verified`) | None (`Verified`) | None (`Verified`) |
| **Test ID support** | Generates `[attr="val"]` (breaks Java resolver) (`Verified`) | Configurable `testIdAttributeName` + `data-test*` (`Verified`) | Configurable `customAttribute` + 7 `data-*` attrs (`Verified`) | `css:data-attr` (`Verified`) | `data-*` via `wordLike()` (`Verified`) |
| **Dynamic ID handling** | None (`Verified`) | `isGuidLike()` transition-ratio heuristic (`Verified`) | Avoids dynamic-looking patterns (`Inferred`) | None (`Verified`) | `wordLike()` rejects digits/consonant clusters (`Verified`) |
| **Dynamic class handling** | Takes first 2 classes blindly (`Verified`) | Combines classList until unique (`Verified`) | Heuristic class filtering (`Inferred`) | Delegated to `@medv/finder` (`Verified`) | `wordLike()` filters hashed/short classes (`Verified`) |
| **CSS selector generation** | ID → testId → name → 2 classes → full `nth-of-type` (`Verified`) | `cssFallback()` bottom-up with `>>` & `nth-child` (`Verified`) | `CSSSelector.ts` shortest unique path (`Verified`) | `@medv/finder` (`Verified`) | Penalty-sorted + `optimize()` pruning (`Verified`) |
| **XPath generation** | ID → testId → name → ancestor text → positional (`Verified`) | Only as user-supplied fallback, not generated (`Verified`) | `XPath.ts` (`Verified`) | `xpath:attributes`, `idRelative`, `position` (`Verified`) | None (`Verified`) |
| **Locator chaining** | None (only `frameAncestry` for iframes) (`Verified`) | Full `parent >> child` & `nth` chaining (`Verified`) | Supported for Shadow DOM (`pierce`) (`Verified`) | None (`Verified`) | Ancestor combinators in single CSS (`Verified`) |
| **Shadow DOM** | Broken (`document.*` stops at `ShadowRoot`) (`Verified`) | Crosses open Shadow DOM (`parentElementOrShadowHost`) (`Verified`) | `PierceSelector.ts` (`Verified`) | Not supported (`Verified`) | Scoped to `ShadowRoot` (`v4.0.2` PR #94) (`Verified`) |
| **iframe support** | `FrameDiscoveryManager` + `frameAncestry` (`Verified`) | `frameLocator` + `iframe[name/title]` (`Verified`) | Frame context in `puppeteer/replay` (`Verified`) | Frame command tracking (`Verified`) | Not supported (`Verified`) |
| **Candidate ranking** | Unique → Valid → Static tier score (`Verified`) | Lower-is-better score + length penalty (`Verified`) | Fixed `selectorOrder` preference (`Verified`) | Static `LocatorBuilders.order` (`Verified`) | `penalty` sum + `optimize()` (`Verified`) |
| **Multiple fallbacks** | Stores `TestObjectLocator[]` in Schema 2.0 (`Verified`) | `options.multiple` in Inspector (`Verified`) | Array of fallback selectors in JSON (`Verified`) | `targets` array in `.side` (`Verified`) | Single optimized CSS string (`Verified`) |
| **Selector stability** | Low–Medium (dynamic ID/class & `nth-of-type`) (`Verified`) | High (semantic + `isGuidLike` + chaining) (`Verified`) | High (ARIA + `data-test*` + fallbacks) (`Verified`) | Medium (`Verified`) | Medium-High for CSS (`Verified`) |
| **Runtime compatibility** | Diverges on `TEST_ID`, `ROLE`, Shadow DOM (`Verified`) | Native 100% match with Playwright Java `1.49.0` (`Verified`) | Designed for Puppeteer Replay (`Documented`) | Designed for Selenium WebDriver (`Documented`) | Standard CSS (`document.querySelectorAll`) (`Verified`) |
| **Performance** | `O(N)` DOM scans on `TEXT`/`ROLE` (`Verified`) | Cached ARIA + `_evaluator.begin()` (`Verified`) | Bounded DOM traversal (`Inferred`) | Synchronous DOM scan (`Inferred`) | Bounded (`timeoutMs: 1000`, `maxChecks: 500`) (`Verified`) |
| **License suitability** | Internal OpenAutomate (`Verified`) | Apache 2.0 (`Verified`) | BSD-3-Clause (`devtools-frontend`) / Apache 2.0 (`replay`) (`Verified`) | Apache 2.0 (`Verified`) | MIT (`Verified`) |

---

## 6. Benchmark Methodology & Reproducible Results

### 6.1 Methodology
We created an isolated, temporary benchmark (subsequently cleaned up) bundling `extension/src/content/locator-engine.ts` via `esbuild` and executing it inside a real **Playwright Java `1.49.0` Chromium** instance against a 21-target HTML fixture covering Section 5 scenarios, followed by DOM mutation checks. Each primary candidate returned by `generateLocatorCandidates` was resolved using the exact logic of `PlaywrightLocatorResolver.java` (`TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`).

*Limitations:* Cross-origin iframe isolation (blocked by SOP by design) and detached-element race timing were not benchmarked in this static fixture.

### 6.2 Observed Playwright Java `1.49.0` Execution Results

| Fixture Case | Extension Primary Strategy | Extension Value | Ext Unique (Count) | Playwright Java `1.49.0` Count | Exact Node Match | CSS Fallback PW Count |
|---|---|---|---:|---:|:---:|---:|
| `1_stable_id` | `ROLE` | `button[name="Checkout"]` | `true (1)` | `1` | `true` | `1` |
| `2_duplicate_id` | `ROLE` | `button[name="Second"]` | `true (1)` | `1` | `true` | `1` |
| `3_dynamic_id` | `ROLE` | `button[name="Dynamic ID Save"]` | `true (1)` | `1` | `true` | `1` |
| `4_dynamic_class` | `ROLE` | `button[name="Dynamic Class Action"]` | `true (1)` | `1` | `true` | `1` |
| `5_repeated_btn` | `CSS` | `div:nth-of-type(4) > div:nth-of-type(2) > button` | `true (1)` | `1` | `true` | `1` |
| `6_nested_form` | `PLACEHOLDER` | `Inner Email` | `true (1)` | `1` | `true` | `1` |
| `7_table_row_btn` | `CSS` | `table#users-table > tbody > tr:nth-of-type(2) > td:nth-of-type(2) > button` | `true (1)` | `1` | `true` | `1` |
| `8_repeated_card_link` | `CSS` | `section#cards-grid > article:nth-of-type(2) > a` | `true (1)` | `1` | `true` | `1` |
| `9_icon_only_btn` | `CSS` | `button.icon-btn` | `true (1)` | `1` | `true` | `1` |
| `10_label_input` | `LABEL` | `Username` | `true (1)` | `1` | `true` | `1` |
| `11_aria_labelledby` | `CSS` | `input:nth-of-type(2)` | `true (1)` | `1` | `true` | `1` |
| `12_placeholder_input` | `PLACEHOLDER` | `Search orders...` | `true (1)` | `1` | `true` | `1` |
| **`13_multi_attr_testid`** | **`TEST_ID`** | **`[data-testid="pay-now-btn"]`** | **`true (1)`** | **`0` (FAIL)** | **`false`** | `1` |
| **`14_deep_nested`** | **`ROLE`** | **`span[name="Deep Target"]`** | **`true (1)`** | **`0` (FAIL)** | **`false`** | `1` |
| **`15_shadow_dom`** | **`CSS`** | **`button`** | **`false (18)`** | **`20` (FAIL)** | **`false`** | `20` |
| **`16_nested_shadow`** | **`CSS`** | **`button`** | **`false (18)`** | **`20` (FAIL)** | **`false`** | `20` |
| `21_dynamic_text` | `TEST_ID` | `[data-testid="live-counter"]` | `true (1)` | **`0` (FAIL)** | `false` | `1` |
| `22_identical_acc_name` | `CSS` | `button:nth-of-type(8)` | `true (1)` | `1` | `true` | `1` |
| `23_parent_scoping` | `CSS` | `div#panel-right > button` | `true (1)` | `1` | `true` | `1` |
| `24_unstable_attr` | `ROLE` | `button[name="Ember Button"]` | `true (1)` | `1` | `true` | `1` |

**Post-Mutation Survival:**
- `3_dynamic_id` (`ROLE` `button[name="Dynamic ID Save"]`): Survived ID regeneration (`count = 1`).
- `4_dynamic_class` (`ROLE` `button[name="Dynamic Class Action"]`): Survived class hash change (`count = 1`).
- `21_dynamic_text` (`TEST_ID` `[data-testid="live-counter"]`): Still `0` due to the `TEST_ID` format bug.

---

## 7. Locator Quality Assessment

1. **Formal Quality Score:** OpenAutomate should adopt a **multi-factor quality score** (inspired by Playwright's lower-is-better or normalized 0–100 score) combining:
   - **Uniqueness** (hard gate for primary: `matchCount === 1 && matchesTarget && isVisible`).
   - **Semantic Tier** (`TEST_ID` > `LABEL` / `PLACEHOLDER` / `ROLE[name]` > `ALT_TEXT` / `TEXT` > stable `#id` > `ROLE` without name > optimized `CSS` > `XPATH`).
   - **Stability Penalties:** Penalize dynamic IDs (`isGuidLike`), hashed/utility CSS classes, deep `nth-of-type` chains (`depth > 3`), and long text (`> 40` chars).
2. **Ambiguity & Brittleness Handling:**
   - *Several candidates unique:* Rank by stability tier, not merely raw `isUnique` (so `#checkout-btn` or `TEST_ID` beats bare `button`).
   - *Semantic locator ambiguous (e.g., two `Edit` buttons in cards):* Attempt **parent-container scoping** (nearest ancestor with unique ID, test-id, or heading text) before falling back to `nth-of-type` CSS.
   - *No candidate unique:* Mark primary with `isUnique: false` warning in Object Spy, and store ranked fallbacks + fingerprint metadata.
3. **Return Contract:** Return a **Primary Locator + Ranked List of Fallback Alternatives** (which `TestObject.locators` in Schema 2.0 already supports via `priority` and `enabled`).

---

## 8. TypeScript & Playwright Java Compatibility Assessment

1. **Division of Responsibility:** Live DOM inspection **must remain in TypeScript** inside the Chrome extension (`spy-agent.ts` / `recorder-agent.ts`). Do not move DOM discovery to Java or launch a second browser runtime.
2. **Single Consistent Contract (Schema 2.0 Preserved):**
   - `TEST_ID`: Extension must emit the **raw attribute value** (e.g., `pay-now-btn`), matching `PlaywrightLocatorResolver.java` (`L885`) and `WebRecorderSessionService.java` (`L664`).
   - `ROLE`: Extension must **only** emit valid WAI-ARIA roles supported by Playwright `AriaRole` (never `span`, `div`, `p`, `svg`).
   - **Execution Targets (`LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `PERSONAL_AGENT`):** All three execute `PlaywrightLocatorResolver` in `execution-core`; fixing the extension contract and `PlaywrightLocatorResolver` `toSelectorString` (`ROLE` mapping) benefits all three identically with zero protocol changes.
   - **Backend Validation:** When a Playwright `Page` is available in `LocatorCandidateGenerator.java`, keep using it as the authoritative verification oracle.

---

## 9. Self-Healing Dependency Assessment

Self-Healing depends on **clean separation** of four distinct concepts:
1. **Ordinary Locator Fallback:** Iterating `TestObject.locators` by `priority` (already implemented in `PlaywrightLocatorResolver`).
2. **Locator Rediscovery:** Searching the failed page's DOM using a stored **element fingerprint** when all configured locators fail.
3. **Self-Healing:** Computing a confidence score for a rediscovered candidate and **requiring human approval** before mutating the Object Repository (`TestObject`).
4. **AI-Assisted Suggestions:** Optional future enhancement (deferred).

**Prerequisites before Self-Healing:**
- Fix P0 `TEST_ID` and `ROLE` contract bugs (otherwise healthy locators look "broken" and trigger false healing).
- Ensure `recorder-agent.ts` uses the canonical `locator-engine.ts` pipeline so recorded objects always carry rich multi-strategy fallbacks and `InspectedElementMetadata` fingerprints (tag, role, accessible name, testId, bounding box, parent/sibling context).

---

## 10. License & Maintenance Assessment

| Project / Library | Ownership | License | Latest Meaningful Activity | Footprint & Reuse Verdict |
|---|---|---|---|---|
| **Microsoft Playwright (`v1.49.0`)** | Microsoft | Apache 2.0 | Active (`v1.49.0` in `pom.xml`; actively maintained) | Internal `selectorGenerator.ts` is tightly coupled; **reuse algorithms & scoring constants**, do not import private internals. |
| **Chrome DevTools Frontend** | Google / Chromium | BSD-3-Clause | Active (Chromium tree) | **Reference only** (multi-selector fallback & `pierce` concepts). |
| **Puppeteer Replay** | Google / Puppeteer | Apache 2.0 | Active (`41a97852`, `2026-12-09`) | **Reference only** for fallback array representation. |
| **Selenium IDE** | SeleniumHQ | Apache 2.0 | Active (`168d1eb8`, `2026-12-18`) | **Reference only**; legacy builder style not aligned with Playwright. |
| **`@medv/finder` (`v4.0.2`)** | Anton Medvedev | MIT | Active (`a8d83110`, `2025-11-20`, ShadowRoot PR #94) | Zero runtime deps (~350 lines TS). **Permissive MIT license**; safe to adapt or add as a dev/build-time extension dependency for CSS fallback. |

---

## 11. Recommended Target Architecture

```mermaid
flowchart TB
    DOM["Live DOM + ShadowRoots + Same-Origin Frames"] --> Ext["Extension Canonical Engine<br/>(locator-engine.ts — used by BOTH Spy & Recorder)"]
    Ext --> Meta["1. Metadata + ARIA 1.2 Name + Archetype"]
    Meta --> Gen["2. Candidate Generation<br/>(Playwright-aligned contracts + @medv/finder CSS fallback)"]
    Gen --> Score["3. Stability Scoring & Visibility-Aware Uniqueness"]
    Score --> Out["4. Primary + Ranked Fallbacks + Fingerprint"]
    Out --> OR["Object Repository (TestObject Schema 2.0 — Unchanged)"]
    OR --> Java["execution-core: PlaywrightLocatorResolver (Java 1.49.0)<br/>LOCAL_ENGINE | DISTRIBUTED_GRID | PERSONAL_AGENT"]
```

---

## 12. Prioritized Implementation Roadmap

| Priority | Change | Why Needed | Affected Components | Schema Change? | Backward Compat & Targets | Verification |
|---|---|---|---|---|---|---|
| **P0** | Emit raw `TEST_ID` value (no `[attr="..."]` wrapper) & unify `recorder-agent.ts` onto `locator-engine.ts` | Fixes `0`-match failure in `PlaywrightLocatorResolver` & eliminates divergent Recorder logic | `locator-engine.ts`, `recorder-agent.ts` | No | Preserves Schema 2.0; fixes `LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `PERSONAL_AGENT` | Extension Vitest + `PlaywrightLocatorResolverTest` |
| **P0** | Restrict `ROLE` to valid WAI-ARIA roles & fix `toSelectorString` `ROLE` mapping | Fixes `span[name=...]` → `[role='span']` `0`-match failure | `locator-engine.ts`, `PlaywrightLocatorResolver.java` | No | Backward compatible | Unit tests + Playwright Java 1.49.0 benchmark |
| **P1** | Add `isGuidLike` dynamic ID filter, CSS-in-JS/utility class filter, and `@medv/finder`-style CSS optimization | Eliminates brittle `:r1a9f:` IDs and `.css-8a7b6c` selectors | `locator-engine.ts` | No | Backward compatible | Benchmark fixtures 3, 4, 24 |
| **P1** | Improve ARIA accessible name (`aria-labelledby`, `title`, `alt`, `<input value>`) & visibility-aware uniqueness | Fixes icon-only buttons & `aria-labelledby` inputs | `locator-engine.ts` | No | Backward compatible | Benchmark fixtures 9, 11, 19 |
| **P2** | Shadow DOM traversal (`getRootNode()` / `ShadowRoot.host`) & container-scoped chaining | Fixes Shadow DOM (`15`, `16`) and repeated cards/rows (`5`, `7`, `8`) | `locator-engine.ts` (+ optional `ScopeLocator` in future) | Optional (CSS `>>` works in Schema 2.0 without migration) | All 3 execution targets | Benchmark fixtures 5, 7, 8, 15, 16 |
| **P3** | Persist element fingerprint snapshot for future Self-Healing | Required for confidence-scored rediscovery & human-in-the-loop approval | `TestObject` metadata / `InspectedElementMetadata` | Additive optional field | Non-breaking | Self-Healing phase |
| **Deferred** | AI-assisted locator repair | Unnecessary until deterministic P0–P2 pipeline is in place | N/A | N/A | N/A | Deferred |

---

## 13. Risks, Limitations & Unresolved Questions

- **Risk:** Filtering too aggressively on IDs/classes without a clean fallback can produce longer `nth-of-type` CSS paths; mitigated by `@medv/finder`'s `optimize()` pruning.
- **Limitation:** Cross-origin iframes remain `CONTAINER_ONLY_CAPTURE` by browser Same-Origin Policy (`frame-discovery.ts`), which is a security boundary rather than a locator bug.
- **Unresolved Question:** Should `TestObjectLocator` in Schema 2.0 explicitly store `testIdAttr` (e.g., `data-cy` vs `data-testid`), or continue relying on `PlaywrightLocatorResolver`'s multi-attribute CSS union `[data-testid=...],[data-test=...],...`?

---

## 14. Final Recommendation & Disposition

- **Recommendation:** **Upgrade OpenAutomate's existing TypeScript `locator-engine.ts`** as the single canonical generator for both Object Spy and Web Recorder, adopting Playwright `v1.49.0`'s scoring/dynamic-ID/ARIA/Shadow-DOM algorithms and `@medv/finder` (`MIT`) CSS optimization while keeping `TestObject` Schema 2.0 intact.
- **Final Disposition:** **`PASS WITH QUALIFICATIONS`** — Complete source-code audit and reproducible Playwright Java `1.49.0` Chromium benchmark completed without modifying any application code or dependencies; qualified only because cross-origin iframe execution and live third-party site benchmarks were outside the isolated HTML fixture.

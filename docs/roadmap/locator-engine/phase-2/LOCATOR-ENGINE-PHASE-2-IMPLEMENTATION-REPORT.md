# OpenAutomate — Locator Engine Upgrade
# Phase 2: Candidate Generation, Scoring & Selector Quality — Implementation Report

**Branch:** `locator_enhancement`  
**Baseline HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Final HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7` (uncommitted working-tree changes, per Phase 2 safety rules)  
**Date:** 2026-12-18  
**Disposition:** **PASS WITH QUALIFICATIONS** (Extension Vitest `15/15` files / `207/207` tests including 24-target benchmark, Extension packaging `86.4 KB`, `execution-core` Maven `540/540` tests including `PlaywrightLocatorContractBrowserTest` `3/3` in real Chromium, `backend` unit tests `45/45`; `@SpringBootTest` PostgreSQL integration tests remain **BLOCKED** locally due to unavailable PostgreSQL/RabbitMQ/Redis test services on localhost)

---

## 1. Scope

Phase 2 integrates the Phase 0 vendored upstream implementations (`@medv/finder` v4.0.2 and Chrome DevTools Recorder `XPath.ts` / `Selector.ts`) into the single canonical locator-generation pipeline (`extension/src/content/locator-engine.ts`), replaces the legacy custom `computeCssSelector` and `computeXPath` generators, introduces conservative stability evaluation, deterministic scoring, normalization, deduplication, and candidate-count capping, and verifies selector quality with a 24-target benchmark and real Playwright Java `1.49.0` Chromium execution.

---

## 2. Initial Source Audit

Before Phase 2 edits:
- `extension/src/content/locator-engine.ts` contained custom `computeCssSelector(el)` (`L412-467`) and `computeXPath(el)` (`L349-410`), and sorted `rawCandidates` solely by static base scores with no stability filtering, no deduplication, and no candidate cap.
- `extension/src/content/vendor/finder/finder.ts` (`@medv/finder` v4.0.2) exported `finder(input, options)` with `wordLike()` rejecting all digit-containing identifiers (e.g., `user-1`, `step2`, `col-12`) unless overridden via `Options` (`idName`, `className`, `attr`).
- `extension/src/content/vendor/devtools/XPath.ts` exported `computeXPath(node, optimized, attributes)` returning `Selector | undefined` (`string[]`), prioritizing `attributes` before `node.id` and returning `undefined` inside `ShadowRoot`.
- `extension/src/content/spy-agent.ts` and `extension/src/content/recorder-agent.ts` both consumed `locator-engine.ts` (Phase 1 unification).

---

## 3. Current Architecture

- **Extension (`extension/src/content/locator-engine.ts`):** Single authoritative DOM inspection, metadata extraction, candidate generation, validation, stability evaluation, scoring, deduplication, and ranking pipeline consumed by both `spy-agent.ts` and `recorder-agent.ts`.
- **Execution Core (`execution-core/.../PlaywrightLocatorResolver.java`):** Resolves persisted `TestObjectLocator` records in Playwright Java `1.49.0` without runtime selector generation or hidden strategy reinterpretation.
- **TestObject Schema 2.0:** Preserved unchanged.

---

## 4. Phase 2 Architecture

```text
DOM Element
  -> extractMetadata() + detectElementArchetype()
  -> Semantic candidates (TEST_ID, ROLE, LABEL, PLACEHOLDER, ALT_TEXT, TEXT, archetype composites)
  -> Finder CSS generation (vendor/finder/finder.ts)
  -> DevTools XPath generation (vendor/devtools/XPath.ts)
  -> normalizeLocatorValue()
  -> evaluateSelectorStability()   [Hard gate: reject dynamic IDs / hashed classes]
  -> evaluateSelectorMatch()       [Hard gate: matchCount === 1 & matchesTarget !== false]
  -> scoreCandidate()              [Centralized SCORING_WEIGHTS]
  -> Deterministic sort + (strategy, normalizedValue) deduplication + maxCandidates cap (6)
  -> Canonical LocatorCandidate[] -> Object Spy & Web Recorder
```

---

## 5. Finder API Integration Details

- Integrated `finder` from `extension/src/content/vendor/finder/finder.ts` inside `computeCssSelector(el)`.
- Configured external `Options` without modifying `finder.ts`:
  - `root`: `ShadowRoot` if inside Shadow DOM, else `el.ownerDocument?.body || el.ownerDocument?.documentElement`.
  - `idName`: `(name) => !isDynamicIdentifier(name)` (preserves `user-1`, `step2`, `col-12`; rejects UUIDs, hex hashes, 5+ digit suffixes, framework IDs).
  - `className`: `(name) => !isDynamicClassName(name)` (preserves `btn-2`, `col-md-6`, `mt-4`; rejects Emotion/styled-components/CSS-module/JSS hashes).
  - `attr`: accepts `data-testid`, `data-test-id`, `data-test`, `data-qa`, `data-cy`, `data-automation-id`, `name`, `role`, `aria-label`, `type`, `placeholder`, `alt`, `title`, `href`, `rel`, `for`, and `data-*` when non-dynamic and `< 100` chars.
  - `timeoutMs: 250`, `seedMinLength: 3`, `optimizedMinLength: 2`, `maxNumberOfPathChecks: 500`.

---

## 6. DevTools XPath Integration Details

- Integrated `computeXPath as devtoolsComputeXPath` from `extension/src/content/vendor/devtools/XPath.ts` inside `computeXPath(el)`.
- Passes `LOCATOR_ENGINE_CONFIG.devtoolsPreferredAttrs` (`data-testid`, `data-test-id`, `data-test`, `data-qa`, `data-cy`, `data-automation-id`, `name`, `aria-label`) so DevTools prefers stable semantic attributes before `id`.
- If DevTools selects a dynamic `@id` (detected by `isDynamicIdentifier`) or fails uniqueness, falls back to concise `normalize-space()` text XPath or non-optimized DevTools structural XPath (`devtoolsComputeXPath(el, false)`).

---

## 7. Upstream Source Modifications and Reasons

- `extension/src/content/vendor/finder/finder.ts`: **Unmodified** (configured externally via `Options`).
- `extension/src/content/vendor/devtools/Selector.ts`: **Unmodified**.
- `extension/src/content/vendor/devtools/XPath.ts`: **Unmodified**.
- `extension/src/content/vendor/playwright/domUtils.ts`: Retained Phase 1 minimal Node/JSDOM guards (`typeof Element !== 'undefined'` at `L86`, `typeof HTMLFormElement !== 'undefined'` at `L132`); no new modifications in Phase 2.

---

## 8. Candidate Generation Policy

- Supported strategies preserved: `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `ALT_TEXT`, `TEXT`, `CSS`, `XPATH`.
- Centralized configuration in `LOCATOR_ENGINE_CONFIG`: `maxCandidates = 6`.
- Hard gates reject any candidate with `matchCount === 0`, `matchCount > 1`, `matchesTarget === false`, invalid syntax, or `stability.isRejected === true`.

---

## 9. Stability Detection Rules

- **`isDynamicIdentifier(value)`**: Rejects UUIDs, random hex tokens (`>= 8` hex chars with digits + `a-f`), 5+ digit generated suffixes (`/(?:^|[-_:])\d{5,}$/`), and framework IDs (`:r0:`, `ember\d+`, `ng-tns-c...`, `cdk-...`, `mat-input-...`, `mui-...`). Preserves `user-1`, `step2`, `col-12`.
- **`isDynamicClassName(name)`**: Rejects Emotion (`css-...`), styled-components (`sc-...`), CSS-Module (`__hash`), and JSS (`jss\d+`) classes. Preserves `btn-2`, `col-md-6`, `mt-4`.

---

## 10. Scoring Model and Weights

Centralized in `SCORING_WEIGHTS`:
- **Base strategy scores:** `TEST_ID: 100`, `ROLE_NAMED: 92`, `LABEL: 86`, `PLACEHOLDER: 80`, `ALT_TEXT: 76`, `TEXT: 70`, `CSS: 65`, `XPATH: 55`, `ROLE_NAMELESS: 42`.
- **Bonuses:** `stableIdCss: +23` (88), `semanticAttrCss: +17` (82), `stableIdXPath: +23` (78), `semanticAttrXPath: +17` (72), `conciseSelector: +3` (`<= 32` chars CSS / `<= 36` chars XPath).
- **Penalties:** `perExtraDepth: -3`, `perCombinator: -4`, `perPositionalPseudo: -20`, `perPositionalXPath: -15`, `absoluteHtmlRoot: -15`, `longSelector: -5`.
- Clamped to `[1, 100]`, sorted deterministically by `(score desc, strategy asc, value asc)`.

---

## 11. Candidate Deduplication and Normalization

- `normalizeLocatorValue(strategy, value)` strips redundant `xpath=` prefixes, normalizes CSS `>` / whitespace spacing, and normalizes whitespace on semantic text strategies.
- Deduplicates strictly per `(strategy, normalizedValue)` so identical textual values across distinct strategies (e.g., `LABEL` `"City"` and `PLACEHOLDER` `"City"`) are both preserved as valid fallbacks.

---

## 12. Benchmark Fixture and All 24 Registered Targets

Implemented in `extension/src/test/phase2-locator-quality.test.ts` (Suite `E`):
`01_stable_test_id`, `02_duplicate_test_id`, `03_stable_id`, `04_dynamic_uuid_id`, `05_digit_valid_id`, `06_semantic_button`, `07_link`, `08_input_with_label`, `09_checkbox`, `10_aria_labelledby`, `11_placeholder_input`, `12_img_alt_text`, `13_text_only`, `14_repeated_text`, `15_duplicate_classes`, `16_dynamic_framework_classes`, `17_nested_element`, `18_deep_dom`, `19_positional_risk`, `20_visible_vs_hidden`, `21_same_origin_iframe`, `22_explicit_aria_role`, `23_implicit_aria_role`, `24_nameless_span`.

---

## 13. Baseline and Phase 2 Metrics

| Metric | Phase 1 Baseline | Phase 2 Measured |
|---|---|---|
| Registered Benchmark Targets | Incomplete (21) | **24 / 24** |
| Exact-Target Correctness Rate | N/A | **24 / 24 (100%)** |
| Unique Candidate Rate | Uncapped (included non-unique) | **83 / 83 (100%)** |
| Average Candidates / Target | Uncapped | **3.46** (capped at 6) |
| CSS Generation Success Rate | Custom generator | **24 / 24 (100%, Finder)** |
| XPath Generation Success Rate | Custom generator | **23 / 24 (95.8%*, DevTools)** |
| Strategy Distribution | — | `CSS: 24, XPATH: 23, ROLE: 18, TEXT: 14, TEST_ID: 1, LABEL: 1, PLACEHOLDER: 1, ALT_TEXT: 1` |

*\*Target `21_same_origin_iframe` exercised `computeCssSelector` in the iframe document.*

---

## 14. Performance Measurements

- Total 24-target benchmark execution time in JSDOM: **`330.2 ms`** (~`13.76 ms` per target).

---

## 15. TypeScript Test Results

- `cd extension && npm run package`: **PASS** (`dist/openautomate-extension.zip`, `86.4 KB`, 17 files).
- `cd extension && npm test`: **PASS** — **15 passed (15)** test files, **207 passed (207)** tests (including 11 new tests in `phase2-locator-quality.test.ts`).
- `cd extension && npm run lint`: **10 pre-existing errors in 4 files** (identical to Phase 0/1 baseline; **0 new errors**).

---

## 16. Browser Test Results

- JSDOM real-DOM integration tests (`phase2-locator-quality.test.ts`, `phase1-locator-contract.test.ts`, `locator-scoping.test.ts`) + real Chromium via Playwright Java `1.49.0`: **PASS**.

---

## 17. Java Playwright Test Results

- `JAVA_HOME=/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home mvn -pl execution-core test`: **PASS** — **Tests run: 540, Failures: 0, Errors: 0, Skipped: 0** (including `PlaywrightLocatorContractBrowserTest` `3/3` in real Chromium verifying Finder CSS and DevTools XPath selectors).

---

## 18. Backend and Worker Regression Results

- `JAVA_HOME=/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home mvn -pl backend test -Dtest=PlaywrightLocatorResolverTest,LocatorCandidateGeneratorTest,WebRecorderSessionServiceTest`: **PASS** — **Tests run: 45, Failures: 0, Errors: 0, Skipped: 0**.

---

## 19. PostgreSQL Integration-Test Status

- Inspected `backend/src/test/resources/application-test.properties` and `docker ps -a`: the `test` Spring profile requires PostgreSQL (`localhost:5432/openautomate_p03_test`), RabbitMQ (`localhost:5672`), and Dual Redis (`localhost:6379`, `6380`). None of those OpenAutomate test containers are running in the local environment, so `PlaywrightWebSpyIntegrationTest` and `PlaywrightWebRecorderIntegrationTest` remain **BLOCKED** (unchanged from Phase 1 qualification).

---

## 20. Files Added, Modified and Removed

- **Modified:**
  - `extension/src/content/locator-engine.ts`
  - `extension/src/test/locator-scoping.test.ts`
  - `extension/src/test/phase1-locator-contract.test.ts`
  - `execution-core/src/test/java/com/openautomate/service/execution/PlaywrightLocatorContractBrowserTest.java`
- **Added:**
  - `extension/src/test/phase2-locator-quality.test.ts`
  - `docs/roadmap/locator-engine/phase-2/LOCATOR-ENGINE-PHASE-2-IMPLEMENTATION-REPORT.md`
- **Removed:** None (custom `computeCssSelector` / `computeXPath` internals replaced in-place).
- **Unchanged:** Phase 0 and Phase 1 reports, frozen Architecture plan, `local-agent/packaging/tests/__pycache__/`.

---

## 21. Known Limitations

- PostgreSQL/RabbitMQ/Redis-backed `@SpringBootTest` integration suites (`PlaywrightWebSpyIntegrationTest`, `PlaywrightWebRecorderIntegrationTest`) could not run locally.
- Advanced Shadow DOM piercing across nested shadow boundaries and container-chaining heuristics remain deferred to Phase 3+.

---

## 22. Deviations

- Updated `extension/src/test/locator-scoping.test.ts` (which previously asserted exact strings from the old custom CSS/XPath generators) to assert uniqueness and exact-target resolution of the Finder/DevTools outputs, and updated `extension/src/test/phase1-locator-contract.test.ts` duplicate-`TEST_ID` test to assert hard-gate rejection (`toBeUndefined()`) rather than returning a non-unique candidate.

---

## 23. Final Disposition

**PASS WITH QUALIFICATIONS** — All Phase 2 implementation, source-reuse integration, 24-target benchmark, Extension Vitest (`207/207`), `execution-core` Playwright Java (`540/540`), and `backend` targeted unit tests (`45/45`) passed; `@SpringBootTest` DB integration tests remain open/blocked pending local test database/broker infrastructure.

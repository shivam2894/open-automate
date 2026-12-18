# OpenAutomate — Locator Engine Upgrade
# Phase 1: P0 Contract Corrections & Canonical Locator Pipeline — Implementation Report

**Branch:** `locator_enhancement`  
**Baseline HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Date:** 2026-12-18  
**Disposition:** **PASS** (Extension Vitest `14/14` files / `196/196` tests, Extension packaging `76.8 KB`, `execution-core` Maven `539/539` tests including `PlaywrightLocatorContractBrowserTest` `2/2` in real Chromium, `backend` unit tests `45/45`; `@SpringBootTest` DB integration tests `PlaywrightWebSpyIntegrationTest` & `PlaywrightWebRecorderIntegrationTest` failed locally due to no PostgreSQL on `localhost:5432`)

---

## 1. Executive Summary

Phase 1 eliminates the P0 locator-generation contract defects and unifies Object Spy and Web Recorder onto a single canonical locator-generation pipeline (`extension/src/content/locator-engine.ts`), aligned end-to-end with `execution-core` (`PlaywrightLocatorResolver.java`) under Playwright Java `1.49.0`:

1. **`TEST_ID` Canonical Raw-Value Contract:** `locator-engine.ts` and `LocatorCandidateGenerator.java` both emit raw attribute values (e.g., `pay-now-btn`) rather than CSS-wrapped `[data-testid="pay-now-btn"]` strings. Empty/whitespace-only test IDs are rejected in both the extension and `PlaywrightLocatorResolver.java`.
2. **Valid Computed WAI-ARIA `ROLE` Generation:** Replaced custom tag-fallback role guessing in `locator-engine.ts` with vendored Playwright `v1.49.0` `roleUtils.ts` (`getAriaRole`, `getElementAccessibleName`, `beginAriaCaches`, `endAriaCaches`). Raw HTML tags without an implicit/explicit ARIA role (e.g., `span`, `div`) never emit `ROLE` candidates; non-actionable roles (`generic`, `none`, `presentation`) are filtered out; nameless `ROLE` candidates are scored at `45` (below `LABEL` `85` and `CSS` `60`). `PlaywrightLocatorResolver.java` removes silent `[role='...']` fallback and formats `ROLE` via Playwright's `role=...` engine (`toSelectorString`), throwing `IllegalArgumentException` on invalid roles.
3. **Single Canonical Pipeline for Object Spy & Web Recorder:** Removed duplicate private locator-generation functions (`escapeXPathAttr`, `computeXPath`, `computeCssSelector`, `generateLocatorCandidates`) from `extension/src/content/recorder-agent.ts` (`+6/-195` lines) and routed all recorder paths (`destTarget`, `submitterEl`, and primary actions) through `locator-engine.ts`.
4. **Target Identity & Uniqueness Validation:** `generateLocatorCandidates` rejects any candidate where `matchResult.matchesTarget === false` or `matchCount !== 1`.
5. **Cross-Layer & Real Browser Verification:** Verified against Playwright Java `1.49.0` in real headless Chromium (`PlaywrightLocatorContractBrowserTest`, `2/2` passed).

---

## 2. Clean-Break Decisions Applied

- No legacy `[data-testid="..."]` CSS-wrapped compatibility or runtime guessing was retained.
- No Schema 2.0 or backward-compatibility migration layers were added.
- Invalid or tag-derived roles (`span`, `div`, `notarole`) are rejected cleanly with `IllegalArgumentException` in `PlaywrightLocatorResolver.java` instead of silently falling back to `[role='...']`.

---

## 3. Modified & Created Files

### Extension (`extension/`)
- **`extension/src/content/locator-engine.ts`** — Integrated vendored Playwright `roleUtils.ts` (`beginAriaCaches`, `endAriaCaches`, `getAriaRole`, `getElementAccessibleName`) and `stringUtils.ts` (`normalizeWhiteSpace`); enforced raw `TEST_ID` contract, valid computed ARIA `ROLE` filtering/scoring, and `matchesTarget === false` candidate rejection.
- **`extension/src/content/recorder-agent.ts`** — Removed duplicate private locator-generation helpers (`+6/-195` lines); unified `destTarget` and `submitterEl` onto `extractMetadata` + `generateCanonicalLocatorCandidates` + `suggestObjectName`.
- **`extension/src/content/vendor/playwright/domUtils.ts`** — Added minimal Node/JSDOM global guards (`typeof Element !== 'undefined'` at `L86` and `typeof HTMLFormElement !== 'undefined'` at `L132`) so `advanced-elements.test.ts` (which runs `new JSDOM()` in Node) executes without `ReferenceError` while preserving exact browser behavior and original copyright/license headers.
- **`extension/src/test/phase1-locator-contract.test.ts`** — Added 9 Phase 1 contract tests covering raw `TEST_ID`, special characters, blank/duplicate `TEST_ID`, valid implicit/explicit ARIA roles, rejection of `div`/`span`/`notarole`, `aria-labelledby`/`label` accessible name computation, nameless `ROLE` ranking below `#id`, and exact-target rejection.

### Execution Core & Backend (`execution-core/`, `backend/`)
- **`execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`** — Enforced non-blank `TEST_ID` in `toSelectorString`, `createLocator`, and `createFrameLocator`; updated `toSelectorString` for `ROLE` to return `"role=" + val`; removed silent `[role='...']` fallback in `createRoleLocator(Page, ...)` and `createRoleLocator(FrameLocator, ...)` so invalid roles throw `IllegalArgumentException`.
- **`execution-core/src/test/java/com/openautomate/service/execution/PlaywrightLocatorContractBrowserTest.java`** — Added real Chromium Playwright Java `1.49.0` contract test (`2/2` passed) verifying raw `TEST_ID`, special-character escaping, duplicate `TEST_ID` strict-mode rejection, implicit/explicit ARIA roles, and invalid `span` role rejection.
- **`backend/src/test/java/com/openautomate/service/execution/PlaywrightLocatorResolverTest.java`** — Added 4 unit tests: `rejectsEmptyTestId`, `escapesSpecialCharactersInRawTestId`, `rejectsInvalidHtmlTagUsedAsRoleWithoutSilentCssFallback`, `formatsRoleToSelectorStringWithPlaywrightRoleEngine`.

### Reports
- **`docs/roadmap/locator-engine/phase-1/LOCATOR-ENGINE-PHASE-1-IMPLEMENTATION-REPORT.md`** — This report.

---

## 4. Verification Results

### 4.1 Extension Build, Packaging & Unit Tests
- **`cd extension && npm run package`**: **PASS** — Produced `dist/openautomate-extension.zip` (`76.8 KB`, 17 files).
- **`cd extension && npm test`**: **PASS** — **14 passed (14)** test files, **196 passed (196)** tests:
  - `test/phase1-locator-contract.test.ts`: 9/9
  - `test/advanced-elements.test.ts`: 15/15
  - `test/recorder.test.ts`: 31/31
  - `test/spy.test.ts`: 37/37
  - `test/frame-discovery.test.ts`: 25/25
  - `test/security.test.ts`: 16/16
  - `test/protocol.test.ts`: 14/14
  - `test/pairing-ux.test.ts`: 12/12
  - `test/pairing.test.ts`: 10/10
  - `test/storage.test.ts`: 9/9
  - `test/build.test.ts`: 8/8
  - `test/manifest.test.ts`: 5/5
  - `test/dialog-and-tabs.test.ts`: 3/3
  - `test/locator-scoping.test.ts`: 2/2

### 4.2 Extension TypeScript Lint Baseline Comparison
- **`cd extension && npm run lint`** (`tsc --noEmit`): **10 errors in 4 files** (exit code 2) — identical to the **10-error Phase 0 baseline**:
  - `src/background/service-worker.ts:1607` (2 pre-existing errors)
  - `src/content/frame-discovery.ts:147` (2 pre-existing errors)
  - `src/content/recorder-agent.ts:164` (4 pre-existing errors)
  - `src/test/advanced-elements.test.ts:2` (2 pre-existing errors)
- **Zero new TypeScript errors** introduced in `locator-engine.ts`, `phase1-locator-contract.test.ts`, or `vendor/playwright/domUtils.ts`.

### 4.3 Execution Core Maven Suite (JDK 21)
- **`JAVA_HOME=/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home mvn -pl execution-core test`**: **PASS** — **Tests run: 539, Failures: 0, Errors: 0, Skipped: 0** (including `PlaywrightLocatorContractBrowserTest` `2/2` in real headless Chromium).

### 4.4 Backend Maven Tests (JDK 21)
- **`JAVA_HOME=/Users/shivam/Library/Java/JavaVirtualMachines/jdk-21.0.13.1+2/Contents/Home mvn -pl backend test -Dtest=PlaywrightLocatorResolverTest,LocatorCandidateGeneratorTest,WebRecorderSessionServiceTest`**: **PASS** — **Tests run: 45, Failures: 0, Errors: 0, Skipped: 0**:
  - `LocatorCandidateGeneratorTest`: 8/8
  - `PlaywrightLocatorResolverTest`: 13/13
  - `WebRecorderSessionServiceTest`: 24/24
- **Environment Limitation (DB-dependent `@SpringBootTest` suites):** Running `PlaywrightWebSpyIntegrationTest` (1 error) and `PlaywrightWebRecorderIntegrationTest` (15 errors) failed during `ApplicationContext` startup because PostgreSQL is not running on `localhost:5432` in this local environment (`java.net.ConnectException: Connection refused`).

---

## 5. Readiness for Phase 2

Phase 1 is complete and verified. Ready for user review before proceeding to Phase 2 (Candidate Generation, Scoring & Selector Quality).

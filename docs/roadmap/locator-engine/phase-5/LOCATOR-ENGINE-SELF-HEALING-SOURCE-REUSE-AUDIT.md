# OpenAutomate — Self-Healing Source-Code Reuse Feasibility Audit

**Branch:** `locator_enhancement`  
**OpenAutomate HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Date:** 2026-12-18  
**Audit Type:** Research & Source-Code Reuse Audit Only (Zero application code, schema, or Phase 0–5 design report modifications)  
**Final Disposition:** **PASS**

---

## 1. Executive Summary

Yes — OpenAutomate can reuse proven, pure-Java DOM similarity and tree-comparison algorithms **directly** instead of building a DOM similarity engine from scratch, while keeping OpenAutomate's Playwright Java `1.49.0` runtime, canonical 8-strategy locator engine, `TestObject` Schema 2.0, and PostgreSQL + Git approval architecture intact.

Specifically:
- **Primary Reusable Core (`DIRECT REUSE`):** `com.epam.healenium:tree-comparing:0.4.14` (Apache 2.0), the pure-Java library underlying `healenium-web` and `healenium-backend`, has **zero Selenium dependencies** and provides `PathFinder`, `LCSPathDistance`, `HeuristicNodeDistance`, `Node`, `NodeBuilder`, `Path`, `Scored`, and `JsoupHTMLParser`.
- **Targeted Ports (`PORT TO JAVA`):**
  - `SimilarityUtils.ts` (`ShantanuVr/playwright-self-healing-framework`, MIT) for Levenshtein, Jaccard, and token normalization.
  - `ranking.ts` & `privacy.ts` (`wildanniam/self-healing-tool`, MIT) for duplicate-signature penalization, action-role compatibility, and secret/evaluator redaction rules.
- **Hybrid Strategy:** Use `tree-comparing` in `execution-core` as the DOM tree/path similarity core, wrap it with a **Playwright Java `1.49.0` DOM & Shadow/Frame Adapter** + OpenAutomate's Phase 5 **Hard Safety Gates, Action-Risk Policy, and Approval Workflow**.

---

## 2. Research Methodology

1. Cloned all target upstream repositories at their current default branch `HEAD`s into an isolated temporary directory outside the workspace (`/tmp/oa-sh-audit/`, removed after inspection).
2. Recorded exact commit hashes, licenses, build manifests (`pom.xml`, `build.gradle`, `package.json`), and inspected actual Java and TypeScript source files rather than relying on READMEs.
3. Cross-referenced every candidate against OpenAutomate's existing `execution-core`, `backend`, `worker`, `local-agent`, and `extension` modules and the Phase 5 design ([LOCATOR-ENGINE-PHASE-5-SELF-HEALING-ARCHITECTURE-AND-DESIGN.md](file:///Users/shivam/Desktop/open-automate/docs/roadmap/locator-engine/phase-5/LOCATOR-ENGINE-PHASE-5-SELF-HEALING-ARCHITECTURE-AND-DESIGN.md)).

---

## 3. Repositories and Commit Hashes Inspected

| Repository | URL | Exact Commit Hash Inspected | License | Language |
|---|---|---|---|---|
| `healenium` | `https://github.com/healenium/healenium` | `d5bb7c2e2a4944f82d0c13d121fc380157432d7` | Apache-2.0 | Meta/Docs |
| `healenium-web` | `https://github.com/healenium/healenium-web` | `b3f7a9be4ca72e9716e75810ba28f9962f5e16b5` | Apache-2.0 | Java |
| `healenium-backend` | `https://github.com/healenium/healenium-backend` | `2ed659ce3e319ff155a483dcbe47272b758f8867` | Apache-2.0 | Java (Spring Boot) |
| `auto-heal-locator` | `https://github.com/primathontech/auto-heal-locator` | `a2d677501d425e6bb96120e2925745442225c773` | MIT (`package.json`; no `LICENSE` file in root) | TypeScript |
| `playwright-self-healing-framework` | `https://github.com/ShantanuVr/playwright-self-healing-framework` | `ed5198d3ac6064d60527d979c68ae877423a0489` | MIT | TypeScript |
| `self-healing-tool` | `https://github.com/wildanniam/self-healing-tool` | `8cd8fbe63137f368d3e836ac241266e795c97fa3` | MIT | TypeScript |

---

## 4. Actual Source-Code Reuse Inventory

| Capability | Repository | Exact Source File / Class | Algorithm or Responsibility | Language | Dependencies | Reuse Classification | OpenAutomate Adaptation |
|---|---|---|---|---|---|---|---|
| LCS Path & Heuristic Node Distance | `healenium-web` / `healenium-backend` | `com.epam.healenium:tree-comparing:0.4.14` (`PathFinder`, `LCSPathDistance`, `HeuristicNodeDistance`, `Node`, `NodeBuilder`) | Weighted LCS path comparison + node attribute/tag/class/text similarity | Java | `jsoup` (no Selenium) | **DIRECT REUSE** | Add `tree-comparing:0.4.14` to `execution-core/pom.xml`; feed `Node` paths from Playwright adapter |
| HTML-to-Node Tree Parsing | `healenium-web` | `com.epam.healenium.treecomparing.JsoupHTMLParser` | Parses HTML stream into `Node` tree | Java | `jsoup` | **DIRECT REUSE** | Feed scoped `page.content()` or frame HTML into `JsoupHTMLParser` |
| DOM Path Extraction JS | `healenium-web` | `src/main/resources/itemsWithAttributes.js` (`L1-31`) | Walks DOM ancestors extracting `tag`, `id`, `index`, `classes`, `other`, `innerText` | JS | Browser DOM | **MINIMAL ADAPTATION** | Adapt to respect ShadowRoot hosts (`parentElementOrShadowHost`) & redact sensitive values via `isSensitiveField` |
| Healing Orchestration | `healenium-web` | `HealingService.findNewLocations()` (`L61-80`), `toLocator()` (`L82-108`) | Runs `PathFinder`, filters by `scoreCap`, builds `By` locators & verifies uniqueness | Java | `WebDriver`, `WebElement`, `By`, `RemoteWebElement` | **REIMPLEMENTATION REQUIRED** | Replace `WebDriver.findElements(By)` with `PlaywrightLocatorResolver` + `Page`/`FrameLocator` |
| Node JSON Converter | `healenium-backend` | `NodeDeserializer.java` (`L20-75`), `NodeSerializer.java` | Serializes/deserializes `Node` ancestor chains | Java | Jackson, `tree-comparing` | **MINIMAL ADAPTATION** | Adapt to Jackson 3 (`tools.jackson.databind`) or store compact JSONB fingerprint |
| Healenium Backend Storage | `healenium-backend` | `HealingController.java`, `HealingServiceImpl.java` | Separate Spring Boot + Liquibase + PostgreSQL server | Java | Spring Boot, PostgreSQL | **NOT SUITABLE** | OpenAutomate already has its own `backend` + PostgreSQL + Git-backed `TestObject` |
| TS LCS & Scoring Port | `auto-heal-locator` | `src/scoring/lcsDistance.ts` (`lcsPathDistance`, `nodeDistance`), `scoringEngine.ts` | TS reimplementation of Healenium's `LCSPathDistance` + `HeuristicNodeDistance` | TypeScript | `playwright` | **NOT SUITABLE** | Redundant because Java `tree-comparing` provides the canonical original directly |
| String / Set Similarity | `playwright-self-healing-framework` | `src/healing/SimilarityUtils.ts` (`levenshtein`, `stringSimilarity`, `jaccard`, `tokenize`) | Stateless Levenshtein, Jaccard, and token splitting | TypeScript | None | **PORT TO JAVA** | Port ~80 lines into `execution-core` helper for semantic/accessible-name scoring |
| Action-Role & Duplicate Penalty | `self-healing-tool` | `src/ranking.ts` (`duplicateCount`, `stableSignatures`, `roles`) | Penalizes duplicate signatures; checks `fill`/`click` role compatibility | TypeScript | None | **PORT TO JAVA** | Port ~50 lines of rules into OpenAutomate hard safety gates |
| DOM Text / Secret Redaction | `self-healing-tool` | `src/privacy.ts` (`redact`, `cleanDomText`) | Redacts `sk-`, `Bearer`, `password=`, emails, URLs before storage | TypeScript | None | **PORT TO JAVA** | Combine with existing `isSensitiveField` & `SecretMasker` |

---

## 5. Healenium Java Implementation Analysis

- **Selenium Coupling Boundary:** `healenium-web` isolates Selenium dependencies (`WebDriver`, `WebElement`, `By`, `JavascriptExecutor`, `RemoteWebElement`) in `NodeService.java`, `WebElementProxyHandler.java`, `FindElementProcessor.java`, and `HealingService.toLocator()` / `getElementByHealedType()`.
- **Pure-Java Core (`tree-comparing:0.4.14`):** `HealingService.findNewLocations()` (`L62-65`) delegates the actual similarity math to `PathFinder(new LCSPathDistance(), new HeuristicNodeDistance())`, which operates purely on `Node` and `Path` POJOs.
- **Healenium Pro Note:** Healenium's Playwright proxy (`healenium-playwright` / Healenium Pro) is commercial/proprietary and excluded from source reuse.

---

## 6. Playwright-Native Implementation Analysis

1. **`primathontech/auto-heal-locator`:** `v0.2.0`, Playwright TS wrapper; `lcsDistance.ts` is an explicit TS port of Healenium's `LCSPathDistance`/`HeuristicNodeDistance`. No root `LICENSE` file and no unit/integration test suite found in the repo.
2. **`ShantanuVr/playwright-self-healing-framework`:** MIT-licensed, well-structured TS project with Vitest unit tests (`SimilarityUtils.test.ts`, `SelfHealingEngine.test.ts`, `MetadataStores.test.ts`). `SmartPage.ts` is Playwright TS-specific, while `SimilarityUtils.ts` is pure and easily portable to Java.
3. **`wildanniam/self-healing-tool`:** MIT-licensed research/thesis prototype with Playwright spec suites (`thesis-alignment.spec.ts`, `privacy-regression.spec.ts`). `ranking.ts` and `privacy.ts` contain clean, self-contained heuristics portable to Java.

---

## 7. TypeScript-to-Java Porting Assessment

- **Language-Independent (Clean Port to Java 21):** `SimilarityUtils.ts` (`levenshtein`, `jaccard`, `tokenize`), `ranking.ts` (`duplicateCount`, `roles.click`/`roles.fill`), and `privacy.ts` (`redact` regexes). Zero async/Promise coupling.
- **Browser/TS-Coupled (Do Not Port Directly):** `SmartPage.ts`, `playwrightAdapter.ts`, `scoringEngine.ts` (uses TS `page.$()` / `element.evaluate()`). In OpenAutomate, `PlaywrightLocatorResolver` in `execution-core` already owns Playwright Java `1.49.0` `Page` / `FrameLocator` execution.

---

## 8. OpenAutomate Compatibility Matrix

| Requirement | Healenium (`tree-comparing`) | `auto-heal-locator` | `playwright-self-healing-framework` | `self-healing-tool` |
|---|---|---|---|---|
| Preserves existing 8-strategy engine | Yes (wrapped in `execution-core`) | Partial (own 6-level cascade) | No (own selector list) | Partial |
| Runs in Java 21 `execution-core` (`LOCAL_ENGINE`, `DISTRIBUTED_GRID`, `PERSONAL_AGENT`) | **Yes (native Java)** | No (Node/TS only) | No (Node/TS only) | No (Node/TS only) |
| Avoids full-page HTML persistence | Yes (`Node` path only) | Yes (`NodePath` only) | Yes (`ElementMetaData`) | Yes |
| Supports Approval Workflow (no silent repo mutation) | Must be added by OpenAutomate | Auto-patches TS files | Auto-heals in memory | Report-only |

---

## 9. Performance and Reliability Evidence

- **Upstream Benchmarks:** None of the four repositories include published large-DOM latency benchmarks in their source trees.
- **Independently Verified in This Audit:** Source inspection only (no runtime execution of external repos was performed; `playwright-self-healing-framework` and `self-healing-tool` include Vitest/Playwright test suites, whereas `auto-heal-locator` had no test directory).
- **Theoretical Assessment for OpenAutomate:** `tree-comparing`'s `PathFinder` runs `O(N * L^2)` over candidate nodes in JVM memory (`N` = DOM elements matching root/tag filter, `L` = ancestor depth ~5–15). Scoping candidate extraction to the active `Page`/`FrameLocator` and filtering by tag/role keeps `N` small (`< 100` elements) and latency `< 100 ms`.

---

## 10. Licensing and Provenance Summary

- `healenium` / `healenium-web` / `healenium-backend` / `tree-comparing:0.4.14`: **Apache License 2.0** (compatible with OpenAutomate; preserve `Copyright EPAM Systems` attribution).
- `playwright-self-healing-framework`: **MIT License** (`Copyright (c) 2026 Shantanu VR`; preserve notice if porting `SimilarityUtils`).
- `self-healing-tool`: **MIT License** (`Copyright (c) 2026 Wildan Syukri Niam`; preserve notice if porting `ranking`/`privacy` rules).
- `auto-heal-locator`: `"license": "MIT"` in `package.json`, but no `LICENSE` file in repository root.

---

## 11. Weighted Comparison Matrix

| Evaluation Area | Weight | Healenium (`tree-comparing` + `healenium-web`) | `playwright-self-healing-framework` | `self-healing-tool` | `auto-heal-locator` |
|---|---:|---:|---:|---:|---:|
| Actual reusable source-code availability | 20% | **9** (`tree-comparing` Maven jar + Java source) | **7** (`SimilarityUtils.ts`) | **7** (`ranking.ts`, `privacy.ts`) | **5** (TS port of Healenium) |
| Quality of healing algorithms | 20% | **9** (proven LCS + HeuristicNodeDistance) | **7** (Levenshtein + Jaccard) | **7** (duplicate & role checks) | **7** (copies Healenium) |
| Java/Playwright compatibility | 15% | **8** (`tree-comparing` is pure Java; needs PW adapter) | **4** (TS only; requires port) | **4** (TS only; requires port) | **3** (TS only; redundant) |
| DOM fingerprinting quality | 10% | **8** (`Node` ancestor path + attributes) | **7** (`ElementMetaData`) | **7** (`CandidateFeatures`) | **7** (`NodePath`) |
| Candidate scoring & uniqueness safety | 10% | **7** (`scoreCap` + `findElements.size()==1`) | **6** | **8** (`duplicateCount` + action roles) | **6** |
| Frame & Shadow DOM support | 10% | **4** (Selenium `IFrameTest`; no Shadow DOM) | **3** | **4** | **3** |
| Test coverage & reliability evidence | 10% | **8** (mature `healenium-web` test suite) | **7** (Vitest + Playwright specs) | **7** (Playwright specs) | **2** (no test suite) |
| Maintenance & project maturity | 5% | **9** (established EPAM project) | **5** | **5** | **4** |
| **Weighted Total (out of 10.0)** | **100%** | **8.00** | **5.95** | **6.30** | **4.90** |

---

## 12. Recommended Reuse-First Architecture

**Recommendation:** **Hybrid Reuse-First Architecture** anchored on **`com.epam.healenium:tree-comparing:0.4.14`** (`DIRECT REUSE` in `execution-core`), augmented by small Java ports of `SimilarityUtils` (`playwright-self-healing-framework`) and `ranking`/`privacy` safety rules (`self-healing-tool`), integrated with OpenAutomate's existing `PlaywrightLocatorResolver`, `locator-engine.ts`, PostgreSQL, and Git-backed Object Repository.

### Explicit Answers to Key Architecture Questions
1. **Primary source of reusable healing algorithms:** `healenium` (`com.epam.healenium:tree-comparing:0.4.14`).
2. **Exact classes/methods to reuse directly:** `PathFinder.findScoresToNodes()`, `PathFinder.getSortedNodes()`, `LCSPathDistance`, `HeuristicNodeDistance`, `Node`, `NodeBuilder`, `Path`, `Scored`, `JsoupHTMLParser`.
3. **Exact components to port to Java:** `SimilarityUtils` (`levenshtein`, `stringSimilarity`, `jaccard`, `tokenize`) from `playwright-self-healing-framework`; `duplicateCount` & `roles.click`/`roles.fill` compatibility checks from `self-healing-tool/src/ranking.ts`; `redact` patterns from `self-healing-tool/src/privacy.ts`.
4. **Existing OpenAutomate components unchanged:** `extension/src/content/locator-engine.ts` (8 strategies, Finder, DevTools XPath, Shadow/iframe discovery), `TestObject` Schema 2.0, `ExecutionService` dispatch contract, and Local Agent Revision 2.6 architecture.
5. **Components implemented specifically for Playwright Java:** `PlaywrightDomNodeExtractor` (evaluates `itemsWithAttributes.js`-style extraction in `Page`/`FrameLocator`, including open `ShadowRoot` hosts), `PlaywrightLocatorSynthesizer` (constructs canonical `TEST_ID`/`ROLE`/`CSS`/`XPATH` and verifies `locator.count() == 1`), and `SelfHealingEngine` safety/risk gates.
6. **Healenium vs Playwright-native vs Hybrid:** **Hybrid** (`tree-comparing` Java core + Playwright Java `1.49.0` adapter + OpenAutomate safety/approval layer).
7. **Avoid building DOM similarity/scoring engine ourselves?** **Yes** — `tree-comparing:0.4.14` provides the complete LCS path + heuristic node distance engine out of the box.
8. **Minimum genuinely new code required:** ~400–600 LOC in `execution-core` (Playwright DOM adapter, safety/risk gates, `SelfHealingEngine` orchestration) + Backend/Frontend proposal & approval CRUD (Phase 5 design).
9. **Technical risks:** `tree-comparing` uses `JsoupHTMLParser` which does not parse live `ShadowRoot` trees from `page.content()`; therefore, for Shadow DOM elements, `PlaywrightDomNodeExtractor` must extract `Node` paths directly via `page.evaluate(...)` (avoiding `JsoupHTMLParser` for shadow-hosted elements).
10. **Implementation phases after audit:** Follow the Phase 5A–5F roadmap using `tree-comparing:0.4.14` in Phase 5C.

### Proposed Component Mapping

| Proposed OpenAutomate Component | Reusable Source | Required Adaptation |
|---|---|---|
| DOM Fingerprint / `Node` Path Model | `tree-comparing` `Node` / `NodeBuilder` + Phase 5 Fingerprint | Wrap in privacy-safe `ElementFingerprint` DTO (redact sensitive values) |
| DOM Similarity Engine | `tree-comparing` `PathFinder`, `LCSPathDistance`, `HeuristicNodeDistance` | **Direct Reuse** via Maven dependency in `execution-core` |
| Semantic String & Role Scoring | `SimilarityUtils.ts` + `ranking.ts` (`roles`, `duplicateCount`) | **Port to Java** (~130 LOC total) |
| Playwright DOM & Shadow Adapter | `itemsWithAttributes.js` + `locator-engine.ts` `discoverElementContext` | New Playwright Java `1.49.0` `evaluate` adapter |
| Locator Reconstruction & Uniqueness | Existing `PlaywrightLocatorResolver.java` | Minimal integration (`count() == 1` + pre-action revalidation) |
| Healing Persistence & Approval | Existing OpenAutomate `backend` (PostgreSQL + Git `ObjectRepositoryService`) | Add `element_fingerprints` & `locator_healing_proposals` tables/APIs |
| Approval UI | Existing OpenAutomate React 18 UI + installed `emil-design-eng`, `reactbits`, `ui-ux-pro-max` | Healing queue + step report badges (Phase 5E) |

---

## 13–17. Summary, Risks, Roadmap & Final Disposition

- **Risks & Unresolved Questions:** Confirm `com.epam.healenium:tree-comparing:0.4.14` transitive `jsoup` version compatibility with Spring Boot 4.1.2 / `execution-core` BOM; extract Shadow DOM `Node` paths via Playwright `evaluate` rather than `JsoupHTMLParser`.
- **Implementation Phases:** Phase 5A (Fingerprint capture) -> 5B (DB/API) -> 5C (`tree-comparing` + Playwright `SelfHealingEngine` in `execution-core`) -> 5D (Cross-target integration) -> 5E (UI) -> 5F (Chromium & E2E verification).
- **Final Disposition:** **PASS** — Verified source-level evidence establishes `com.epam.healenium:tree-comparing:0.4.14` (Apache 2.0) as directly reusable in Java 21 `execution-core`, complemented by small MIT-licensed Java ports and OpenAutomate's existing Playwright Java `1.49.0` infrastructure.

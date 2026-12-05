# Stage 14B.1 — Inventory Reconciliation Report

**Stage:** 14B.1 — Inventory Reconciliation  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch / HEAD:** `conditional_execution` (`f2065a6e2a4119fdc85e46c37deca0b03d5ef075`)

---

## 1. Executive Summary

Both inventory discrepancies identified between Stage 14A and Stage 14B were resolved deterministically from repository source inspection:

1. **`execution-core` (`21/28` vs `14/35`):** Both totals agree (`49` files, `512` JUnit `@Test`/`@ParameterizedTest`/`@RepeatedTest` annotations). Stage 14B's initial `35/14` split used a broad substring filter (`"playwright" in txt.lower()`), which swept in `6` Mockito-mocked unit suites (`86` annotations) and `1` comment-only reference (`2` annotations) alongside the `28` real browser-launching suites (`338` annotations). Stage 14B metadata has been corrected to the `28` browser-dependent / `21` browser-independent split (`28 + 21 = 49`, `338 + 174 = 512`).
2. **`frontend` (`615` vs `602`):** Across the 79 pre-Stage-14B frontend Vitest files, static regex matching finds `602` `it(` / `test(` declarations, whereas `vitest run` executes `615` tests (`13` additional dynamic test cases expanded via `it.each` / `for` loops). Both metrics are accurate when properly labeled (`vitest-test-calls` vs executed tests).

---

## 2. Discrepancy 1: `execution-core` (`21/28` vs `14/35`)

### Classification Rule (Reproducible)
Every `.java` file under `execution-core/src/test/java` (`49` files total) is classified by runtime browser requirement:
- **Browser-Dependent (`28` files, `338` annotations):** Calls `Playwright.create`, `BrowserType`, `chromium().launch`, or `launch(...)` (`18` Surefire `*Test.java` [`266` annotations] + `10` `*IntegrationTest.java` [`72` annotations] excluded from Surefire and lacking `maven-failsafe-plugin` in `execution-core/pom.xml`).
- **Browser-Independent (`21` files, `174` annotations):**
  - `14` files (`86` annotations) with zero Playwright imports or references.
  - `6` files (`86` annotations) that import `com.microsoft.playwright.*` solely for Mockito mocks (`@Mock` / `mock(...)`, zero browser launches):
    1. `BrowserFrameManagerTest.java` (`24` methods)
    2. `BrowserVideoManagerTest.java` (`6` methods)
    3. `ConsoleMessageCollectorTest.java` (`19` methods)
    4. `BrowserPermissionStrategyHandlerTest.java` (`17` methods)
    5. `NetworkRouteStrategyHandlerTest.java` (`13` methods)
    6. `WaitConditionEvaluatorTest.java` (`7` methods)
  - `1` file (`2` annotations) with a comment/string mention only (`Phase1To9EndToEndCompositionTest.java`, no `com.microsoft.playwright` import).

### Previous vs Corrected Values
- Previous Stage 14B (`testingOverviewCatalog.ts`): `35` Playwright browser / `14` non-Playwright.
- Corrected Stage 14B.1 (`testingOverviewCatalog.ts`): `28` Playwright browser-dependent (`338` annotations) / `21` browser-independent (`174` annotations), with secondary tags tracking `18` Surefire browser tests, `10` skipped `*IntegrationTest.java`, and `6` Mockito-mocked Playwright unit files.

---

## 3. Discrepancy 2: `frontend` (`615` vs `602`)

- **79 pre-Stage-14B `.test.ts`/`.test.tsx` files:**
  - Static `it(` / `test(` declaration count: `602` (`vitest-test-calls`).
  - Dynamic Vitest runtime count (`npm test -- --run`): `615` executed tests (`+13` from `it.each` / `for`-loop test generation).
- **80 files (including `Stage14TestingMetadata.test.tsx` with `19` `it()` calls):**
  - Static declarations: `621`; Vitest executed: `634`.
- **Action:** Retained `79` / `602` (`vitest-test-calls`) in `testingOverviewCatalog.ts` for the audited baseline surface and updated the metric note to explicitly document the `602` static declarations vs `615` Vitest-executed tests distinction.

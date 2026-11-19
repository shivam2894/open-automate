# OpenAutomate Phase 6 — Test Matrix
## Comprehensive Verification Matrix: Unit, Browser Integration, Cross-Browser, Distributed, and Frontend

**Document ID:** `OA-TEST-2026-PHASE-6-VERIFICATION-MATRIX`  
**Date:** November 19, 2026  
**Status:** Authoritative Test Plan & Verification Matrix  
**Policy:** STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Test Verification Strategy and Coverage Objectives

Phase 6 introduces explicit condition synchronization across the entire platform. To ensure complete reliability under real browser execution conditions, testing is divided into six distinct tiers:

1. **Unit Tests (`execution-core`)**: Fast, deterministic testing of condition evaluation logic, monotonic deadline calculations, parameter validation, and structured exception translation.
2. **Browser Integration Tests (`execution-core`)**: End-to-end browser execution against dynamic HTML fixtures covering delays, visibility transitions, DOM mutations, SPA routing, API responses, and frame operations.
3. **Cross-Browser Verification**: Multi-engine testing on Chromium, Firefox, and WebKit to verify event loop and condition consistency.
4. **Distributed Grid & Resilience Tests (`backend`, `worker`)**: Validating wait behavior under remote execution, cancellation, worker lease timeouts, worker fencing, and real-time telemetry streaming.
5. **Frontend UI Tests (`frontend`)**: React component testing for test step editor forms, dynamic parameter rendering, validation rules, and YAML serialization.
6. **Monorepo Regression Suite**: Complete validation against the 1,789 existing baseline tests across all 5 modules.

---

## 2. Comprehensive Test Matrix

### Tier 1: Unit Tests (`execution-core`)
**Target Test Class:** `com.openautomate.service.execution.wait.WaitConditionEvaluatorTest` & `WaitActionHandlerTest`

| Test ID | Test Case Name | Objective / Scenario | Expected Outcome |
|:---|:---|:---|:---|
| **UNIT-01** | `testEvaluateVisibility_immediateSatisfied` | Element is already visible when condition evaluates. | Returns `WaitResult.satisfied()` with duration < 50ms. |
| **UNIT-02** | `testEvaluateVisibility_timeoutExceeded` | Element remains hidden until deadline expires. | Throws `WaitExecutionException` with `WAIT_TIMEOUT`. |
| **UNIT-03** | `testEvaluateVisibility_ambiguousLocator` | Locator matches multiple elements (`count == 2`). | Throws `WaitExecutionException` with `WAIT_TARGET_AMBIGUOUS`. |
| **UNIT-04** | `testEvaluateText_containsMatch` | Text updates from "Loading" to "Order #1234 Complete". | Returns satisfied on matching substring. |
| **UNIT-05** | `testEvaluateText_equalsExact_caseInsensitive` | Verifies exact string matching with `caseSensitive: false`. | Returns satisfied when trimmed lowercase matches. |
| **UNIT-06** | `testEvaluateAttribute_presentAndMatches` | Evaluates `aria-expanded="true"`. | Returns satisfied when attribute reaches value. |
| **UNIT-07** | `testEvaluateAttribute_absentCondition` | Evaluates attribute removal (`matchType: "ABSENT"`). | Returns satisfied when `getAttribute()` returns null. |
| **UNIT-08** | `testEvaluateStability_movingElement` | Bounding box moves on every sample; times out. | Throws `WAIT_TIMEOUT` with coordinate delta diagnostic. |
| **UNIT-09** | `testEvaluateStability_stationaryElement` | Bounding box remains unchanged for `stabilityWindowMs`. | Returns satisfied after window completes. |
| **UNIT-10** | `testEvaluateUrl_regexMatch` | URL transitions to `/orders/[0-9]+/confirmation`. | Returns satisfied when regex pattern matches. |
| **UNIT-11** | `testEvaluatePageReadiness_domContentLoaded` | Page reaches `DOMContentLoaded`. | Returns satisfied via native Playwright load state. |
| **UNIT-12** | `testEvaluateFunction_customPredicate` | Evaluates `() => window.dataReady === true`. | Returns satisfied via `page.waitForFunction`. |
| **UNIT-13** | `testEvaluateNetworkResponse_matchingUrlAndStatus` | Captures response matching pattern and status 200. | Returns satisfied with matching response URL. |
| **UNIT-14** | `testMonotonicDeadline_clampsStepTimeout` | Remaining test budget (2s) is less than step timeout (10s). | Clamps effective timeout to 2s; fails within 2s. |
| **UNIT-15** | `testCancellation_abortsWaitImmediately` | Cancellation token set during condition evaluation. | Aborts within 100ms; throws `WAIT_EXECUTION_CANCELLED`. |

---

### Tier 2: Browser Integration Tests (`execution-core`)
**Target Test Class:** `com.openautomate.service.execution.wait.PlaywrightWaitIntegrationTest`

| Test ID | Test Case Name | Browser Scenario | Expected Outcome |
|:---|:---|:---|:---|
| **BROWSER-01** | `testWaitForElementVisible_delayedRender` | Element is inserted into DOM with `display: block` after 1,200ms. | Wait succeeds at ~1,250ms; subsequent click succeeds. |
| **BROWSER-02** | `testWaitForElementHidden_spinnerFadeOut` | Spinner has `opacity: 0` / `display: none` after 800ms. | Wait succeeds at ~850ms. |
| **BROWSER-03** | `testWaitForElementAbsent_domRemoval` | Element removed from DOM via `parent.removeChild()` after 600ms. | Wait succeeds when `count() == 0`. |
| **BROWSER-04** | `testWaitForElementEnabled_asyncValidation` | Input button has `disabled` removed after AJAX completes (1,500ms). | Wait succeeds; button becomes actionable. |
| **BROWSER-05** | `testWaitForText_dynamicCounter` | Badge text updates from "0" to "5 items" after 1,000ms. | Wait succeeds with exact substring match. |
| **BROWSER-06** | `testWaitForAttribute_accordionExpansion` | Collapsible section adds `class="open"` after CSS transition. | Wait succeeds; attribute condition verified. |
| **BROWSER-07** | `testWaitForElementStable_slideInPanel` | Panel translates `translateX(0)` over 500ms CSS animation. | Wait succeeds after panel stops moving. |
| **BROWSER-08** | `testWaitForUrl_spaHistoryPushState` | Client-side routing calls `history.pushState({}, '', '/catalog/item')`. | Wait succeeds without full page reload. |
| **BROWSER-09** | `testWaitForPageReadiness_loadState` | Navigates to heavy page with images and scripts. | Wait succeeds when full load state reached. |
| **BROWSER-10** | `testWaitForFunction_windowGlobalFlag` | Script sets `window.__APP_INIT_DONE__ = true` after 1,000ms. | Wait succeeds with JS evaluation. |
| **BROWSER-11** | `testWaitForNetworkResponse_ajaxFetch` | Page triggers `fetch('/api/v1/user')` returning 200 OK. | Wait captures response and completes. |
| **BROWSER-12** | `testWaitForElement_insideIframe_activeScope` | Element inside iframe appears after 800ms (session in iframe scope). | Resolves via active frame stack; wait succeeds. |
| **BROWSER-13** | `testWaitForElement_insideIframe_explicitAncestry` | Element inside nested iframe appears (explicit ancestry target). | Resolves via chained `FrameLocator`; wait succeeds. |
| **BROWSER-14** | `testWaitForElement_iframeDetachedDuringWait` | Target iframe removed from DOM while wait is in-flight. | Fails immediately with `WAIT_FRAME_DETACHED`. |
| **BROWSER-15** | `testWaitForElement_pageClosedDuringWait` | Page closed via `page.close()` while wait is in-flight. | Fails immediately with `WAIT_PAGE_CLOSED`. |

---

### Tier 3: Cross-Browser Tests
**Engines:** Chromium (Desktop), Firefox (Desktop), WebKit (Desktop/Safari engine)

| Test ID | Engine | Scenario | Expected Outcome |
|:---|:---|:---|:---|
| **XBROWSER-01** | Chromium | SPA route transition + `WAIT_FOR_URL` | Deterministic URL update event. |
| **XBROWSER-02** | Firefox | CSS transition animation + `WAIT_FOR_ELEMENT_STABLE` | Bounding box coordinates stabilize across frames. |
| **XBROWSER-03** | WebKit | Iframe DOM insertion + `WAIT_FOR_ELEMENT_VISIBLE` | WebKit frame event loop resolves element visibility. |
| **XBROWSER-04** | All 3 | Delayed `fetch` request + `WAIT_FOR_NETWORK_RESPONSE` | Uniform response interception across all three drivers. |

---

### Tier 4: Distributed Grid & Worker Resilience Tests (`backend`, `worker`)
**Target Test Class:** `com.openautomate.worker.execution.RemoteWaitExecutionTest` & `GridWaitExecutionIntegrationTest`

| Test ID | Test Case Name | Distributed Scenario | Expected Outcome |
|:---|:---|:---|:---|
| **DIST-01** | `testDistributedWaitStep_remoteWorkerExecution` | Control Plane dispatches test case with wait steps to remote Worker. | Worker executes `WaitActionHandler`; sends step progress telemetry. |
| **DIST-02** | `testDistributedWait_cancellationDuringWait` | User cancels execution while worker is in a 15s wait step. | Worker aborts wait within 100ms; returns `CANCELLED`. |
| **DIST-03** | `testDistributedWait_leaseRenewalContinues` | 20s wait step executes; worker background heartbeat keeps lease active. | Lease renewed successfully; assignment not marked expired. |
| **DIST-04** | `testDistributedWait_fencedWorkerRejection` | Worker loses lease during wait; Control Plane fences worker. | Worker fences out on next step; terminal status consistent. |
| **DIST-05** | `testDistributedWait_telemetryAccuracy` | Wait step completes after 2,450ms. | Database records `step_execution_results.duration_ms = 2450`. |

---

### Tier 5: Frontend UI Tests (`frontend`)
**Target Test File:** `frontend/src/components/tests/TestCaseEditor.test.tsx`

| Test ID | Test Case Name | UI Component / Interaction | Expected Outcome |
|:---|:---|:---|:---|
| **FE-01** | `testActionList_containsSynchronizationCategory` | Opens action selector dropdown in `TestCaseEditor`. | Displays `'Synchronization & Waits'` with all 13 actions. |
| **FE-02** | `testDynamicFields_waitForElementVisible` | Selects `WAIT_FOR_ELEMENT_VISIBLE`. | Renders Target Object selector and Timeout (ms) input. |
| **FE-03** | `testDynamicFields_waitForText` | Selects `WAIT_FOR_TEXT`. | Renders Object selector, Expected Text, Match Type, Case Sensitive toggle. |
| **FE-04** | `testDynamicFields_waitForUrl` | Selects `WAIT_FOR_URL`. | Hides Object selector; renders URL input and Match Type (Contains, Equals, Regex). |
| **FE-05** | `testDynamicFields_waitForNetworkResponse` | Selects `WAIT_FOR_NETWORK_RESPONSE`. | Renders URL Pattern, HTTP Method, Expected Status, Timeout. |
| **FE-06** | `testValidation_requiresObjectForElementWait` | Saves step with `WAIT_FOR_ELEMENT_VISIBLE` without selecting object. | Form validation error prevents submission. |
| **FE-07** | `testSerialization_yamlRoundTrip` | Saves test case with wait steps; reloads in editor. | All parameters deserialized and rendered accurately. |

---

### Tier 6: Monorepo Full Regression Baseline

| Module | Baseline Passing Tests | Target Passing Tests Post-Phase 6 | Expected Delta |
|:---|:---:|:---:|:---:|
| `execution-core` | 161 | 185+ | +24 tests (Unit + Browser Waits) |
| `worker` | 66 | 71+ | +5 tests (Remote Wait & Cancellation) |
| `backend` | 987 | 992+ | +5 tests (Grid & Telemetry Waits) |
| `extension` | 167 | 167 | 0 (No breaking extension changes) |
| `frontend` | 408 | 416+ | +8 tests (UI Forms & Validation) |
| **Total Monorepo** | **1,789** | **1,831+** | **+42 new comprehensive tests** |

---

## 3. Execution Command Baseline
All Phase 6 tests must be executed with standard OpenAutomate environment configurations:
- **Backend / Worker / Execution-Core**:
  ```bash
  JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home mvn clean test
  ```
- **Frontend**:
  ```bash
  npm test -- --run
  ```
- **Extension**:
  ```bash
  npm test
  ```

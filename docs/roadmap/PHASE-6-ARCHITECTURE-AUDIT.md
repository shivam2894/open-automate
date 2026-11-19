# OpenAutomate Phase 6 — Architecture Audit & Gap Analysis
## Subsystem Inspection, Synchronization Defects, and Canonical Baseline Audit

**Document ID:** `OA-AUDIT-2026-PHASE-6-STAGE-A-AUDIT`  
**Date:** November 19, 2026  
**Status:** Authoritative Stage A Engineering Audit  
**Policy:** STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Executive Summary

Phase 6 addresses **Waits and Synchronization** across the OpenAutomate platform. Browser automation platforms require robust, condition-based synchronization mechanisms to handle asynchronous DOM updates, single-page application (SPA) routing, dynamic data fetching, CSS animations, and frame transitions without resorting to fragile fixed delays or uncontrolled thread blocking.

This audit presents an exhaustive inspection of the actual repository source code across all five monorepo subsystems (`execution-core`, `worker`, `backend`, `extension`, and `frontend`). The audit inspects all 15 architectural areas mandated by the project engineering guidelines, identifies every defect, anti-pattern, and synchronization gap, and establishes the canonical design baseline for Stage B implementation.

---

## 2. Exhaustive Audit of the 15 Architectural Areas

### Area 1: `ActionType` and Action Registration
- **Files:**
  - `execution-core/src/main/java/com/openautomate/model/ActionType.java`
  - `frontend/src/types/index.ts`
  - `frontend/src/components/tests/TestCaseEditor.tsx`
- **Current Behavior:**
  - `ActionType.java` defines exactly 36 enum constants grouped into:
    - Navigation: `OPEN_URL`
    - Object Interactions: `CLICK`, `DOUBLE_CLICK`, `RIGHT_CLICK`, `HOVER`, `DRAG_TO`, `SCROLL_PAGE`, `SET_TEXT`, `CLEAR_TEXT`, `SELECT_OPTION`, `SELECT_CUSTOM_OPTION`, `PRESS_KEY`
    - Checkboxes & Toggles: `CHECK`, `UNCHECK`, `SET_CHECKED`
    - Radio Buttons: `SELECT_RADIO`
    - HTML5 Extended Form Controls: `SET_RANGE_VALUE`, `SET_COLOR`, `SET_DATE_TIME`
    - File Upload: `UPLOAD_FILE`, `SELECT_FILE_CHOOSER`
    - Browser Dialogs, Tabs & Downloads: `HANDLE_DIALOG`, `SWITCH_TAB`, `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`, `DOWNLOAD_FILE`
    - Frames & Iframes: `SWITCH_FRAME`, `SWITCH_TO_PARENT_FRAME`
    - Assertions: `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`, `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`
  - There are currently **zero explicit wait actions** registered in `ActionType.java`.
  - In `ActionType.requiresObject()`, boolean logic determines if a test step requires an Object Repository object.
- **Problem or Limitation:**
  - Test authors have no declarative mechanism to wait for dynamic application conditions (e.g. element visibility, disappearance of loading spinners, element enable state, text updates, URL updates, page readiness, JavaScript conditions, or network responses).
  - Users are forced to abuse assertions (`VERIFY_ELEMENT_VISIBLE`) as surrogate waits, which fail immediately if elements have not yet updated.
- **Proposed Canonical Design:**
  - Register a dedicated, orthogonal set of 13 canonical wait actions under `ActionType`:
    - Element state waits: `WAIT_FOR_ELEMENT_VISIBLE`, `WAIT_FOR_ELEMENT_HIDDEN`, `WAIT_FOR_ELEMENT_PRESENT`, `WAIT_FOR_ELEMENT_ABSENT`, `WAIT_FOR_ELEMENT_ENABLED`, `WAIT_FOR_ELEMENT_DISABLED`, `WAIT_FOR_ELEMENT_STABLE`.
    - Content/Attribute waits: `WAIT_FOR_TEXT`, `WAIT_FOR_ATTRIBUTE`.
    - Navigation/Readiness waits: `WAIT_FOR_URL`, `WAIT_FOR_PAGE_READINESS`.
    - Application state/Network waits: `WAIT_FOR_FUNCTION`, `WAIT_FOR_NETWORK_RESPONSE`.
  - Update `requiresObject()`: element, text, and attribute wait actions return `true`; URL, page readiness, function, and network waits return `false`.
- **Verdict:** **REPLACE / EXTEND** `ActionType.java` with the canonical wait action definitions.

---

### Area 2: `StepExecutor` and Execution Dispatch
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
- **Current Behavior:**
  - `executeStep(...)` contains a large `switch(action)` block dispatching to private methods.
  - Verification assertions (`executeVerifyElementVisible`, `executeVerifyText`, etc.) resolve objects with `requireUnique: false` and immediately evaluate instant checks:
    ```java
    ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs, objectResolver);
    boolean isVisible = resolved.getLocator().first().isVisible(new Locator.IsVisibleOptions().setTimeout(timeoutMs));
    if (!isVisible) { throw new AssertionFailureException(...); }
    ```
- **Problem or Limitation:**
  - In Playwright, `Locator.isVisible()` does not wait for visibility—it checks the current DOM state instantly. If an element attaches to the DOM before its CSS opacity or display transitions to visible, `isVisible()` returns `false` instantly, causing spurious test failures.
  - Similarly, in `executeVerifyText`, `resolved.getLocator().first().innerText(...)` retrieves the current text; if the element is currently displaying placeholder text ("Loading..."), it fails immediately without condition synchronization.
  - No modular handler architecture exists for waits. Embedding 13 wait implementations directly as private methods inside the already 2,334-line `StepExecutor` would degrade maintainability.
- **Proposed Canonical Design:**
  - Extract wait execution into a dedicated `WaitActionHandler` in `execution-core`.
  - In `StepExecutor`, route all wait `ActionType`s to `WaitActionHandler.executeWaitStep(...)`.
  - Retain assertion behavior as distinct terminal verification steps, but ensure test authors can insert proper condition synchronization steps before them.
- **Verdict:** **REPLACE / REFACTOR** execution dispatch by delegating wait actions to `WaitActionHandler`.

---

### Area 3: Shared `execution-core` Architecture
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/*`
- **Current Behavior:**
  - `execution-core` is the common dependency shared by `backend` (Control Plane) and `worker` (Worker node).
  - It houses `BrowserSessionContext`, `BrowserTabManager`, `BrowserDialogManager`, `BrowserFrameManager`, `PlaywrightLocatorResolver`, and `StepExecutor`.
- **Problem or Limitation:**
  - Synchronization logic is currently scattered across ad-hoc timeout options, while frame initialization and tab finding rely on primitive `Thread.sleep` loops.
  - There is no unified synchronization model or evaluation pipeline for browser conditions.
- **Proposed Canonical Design:**
  - Create a cohesive `wait` package in `execution-core`: `com.openautomate.service.execution.wait`.
  - Components include:
    - `WaitActionHandler`: Primary dispatch coordinator for wait steps.
    - `WaitCondition`: Interface defining condition evaluation contract.
    - `WaitConditionEvaluator`: Evaluates conditions using native Playwright predicates or bounded nano-timed polling.
    - `WaitExecutionContext`: Holds session, page, frame, timeout, and cancellation hooks.
    - `WaitResult`: Structured outcome capturing elapsed nano-time, final state, and diagnostics.
- **Verdict:** **REPLACE / INTRODUCE** canonical wait package in `execution-core`.

---

### Area 4: `PlaywrightLocatorResolver`
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`
- **Current Behavior:**
  - Resolves elements across 3 scopes: document root, active frame scope, and explicit frame ancestry.
  - In `resolveInDocumentRoot` and `resolveWithinFrameLocator`:
    ```java
    playwrightLocator.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED).setTimeout(perLocatorTimeoutMs));
    ```
  - In `pollForContentFrame` (lines 420–428):
    ```java
    long sleepMs = Math.min(25, remainingNano / 1_000_000L);
    if (sleepMs > 0) { Thread.sleep(sleepMs); }
    ```
- **Problem or Limitation:**
  - `PlaywrightLocatorResolver` always waits for `WaitForSelectorState.ATTACHED`. It does not support waiting for `VISIBLE`, `DETACHED`, or `HIDDEN` as part of locator resolution itself.
  - Calling `.first().waitFor(ATTACHED)` masks ambiguity during resolution until the subsequent `count()` check.
  - `pollForContentFrame` blocks the thread with `Thread.sleep(sleepMs)`.
- **Proposed Canonical Design:**
  - Reuse `PlaywrightLocatorResolver` for resolving target elements in element-based wait steps, preserving its multi-strategy fallback, priority sorting, and frame ancestry navigation.
  - For element wait actions, pass the target selector state (`ATTACHED`, `DETACHED`, `VISIBLE`, `HIDDEN`) or resolve the element locator and evaluate condition synchronization via `WaitConditionEvaluator`.
  - Replace the `Thread.sleep` in `pollForContentFrame` with event-driven frame attached listener or non-blocking bounded spin-wait with monotonic deadline checks.
- **Verdict:** **REPLACE / HARDEN** `PlaywrightLocatorResolver`.

---

### Area 5: Browser Session and Page Lifecycle Management
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/BrowserTabManager.java`
- **Current Behavior:**
  - `BrowserSessionContext` tracks `BrowserContext`, `Page`, `BrowserTabManager`, `BrowserDialogManager`, and `BrowserFrameManager`.
  - In `BrowserTabManager.java` (lines 256–267):
    ```java
    if (System.currentTimeMillis() >= deadline) { break; }
    try { Thread.sleep(50); } catch (InterruptedException ie) { ... }
    ```
- **Problem or Limitation:**
  - `BrowserTabManager` uses non-monotonic `System.currentTimeMillis()` for deadline calculation and hardcoded `Thread.sleep(50)` polling.
  - Page closure or navigation during in-flight operations can throw unhandled Playwright `PlaywrightException: Target page, context or browser has been closed`.
- **Proposed Canonical Design:**
  - Ensure `WaitExecutionContext` binds lifecycle listeners (`onClose`, `onCrash`) so that wait operations terminate immediately with structured `WAIT_PAGE_CLOSED` or `WAIT_BROWSER_DISCONNECTED` errors rather than hanging until full step timeout.
  - Use `System.nanoTime()` for all deadline calculations across `BrowserTabManager` and wait coordinators.
- **Verdict:** **REPLACE** wall-clock deadlines and eliminate raw `Thread.sleep` in lifecycle managers.

---

### Area 6: Phase 5 Frame and Iframe Architecture
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/BrowserFrameManager.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`
- **Current Behavior:**
  - Phase 5 established deterministic frame scoping via `BrowserFrameManager` (active frame stack per tab generation) and `resolveWithExplicitAncestry` (hierarchical `FrameLocator` chains).
  - Target elements declare `targetScope: ACTIVE_FRAME_SCOPE` or `EXPLICIT_FRAME_ANCESTRY`.
- **Problem or Limitation:**
  - If a wait action targets an element inside an iframe, and that iframe reloads or detaches while waiting, Playwright throws an unhandled frame detached error.
  - Frame-level URL or readiness changes must not corrupt the root page state.
- **Proposed Canonical Design:**
  - Wait execution must fully leverage the Phase 5 frame resolution pipeline without introducing parallel frame resolution code.
  - If the target frame detaches during condition polling, catch `PlaywrightException` mentioning frame detachment, verify frame lifecycle state, and produce `WAIT_FRAME_DETACHED` with the exact frame path.
- **Verdict:** **RETAIN** Phase 5 frame architecture; **INTEGRATE** wait condition evaluator with frame detachment guards.

---

### Area 7: Existing Timeout Handling & Timeout Multiplication
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
  - `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`
- **Current Behavior:**
  - In `ExecutionService.java:1324`: `int timeoutMs = request.getTimeoutMs();` passes the overall execution timeout (default 30,000ms) to every step.
  - In `RemoteExecutionRunner.java:267`: `int timeoutMs = pkg.getExecutionConfiguration().getTimeoutMs() > 0 ? ... : 30000;` passes the same test-case timeout into every step.
  - Only 6 actions (`HANDLE_DIALOG`, `SELECT_FILE_CHOOSER`, `SWITCH_TAB`, `DOWNLOAD_FILE`, `SWITCH_FRAME`, `SELECT_CUSTOM_OPTION`) check `params.get("timeoutMs")`. All other actions completely ignore step parameters.
  - Inside `StepExecutor`:
    - `resolveObject` uses up to `timeoutMs` to locate the element.
    - Subsequent Playwright action (e.g. `click(setTimeout(timeoutMs))`) uses up to `timeoutMs` again.
- **Problem or Limitation:**
  - **Timeout Multiplication**: A single step can run for `2 * timeoutMs` (e.g. 60 seconds when `timeoutMs = 30000`), doubling the expected wait time.
  - **Missing Step Timeout**: Test authors cannot customize timeouts on standard steps or assertions.
  - **No Monotonic Deadline**: No test-case-level monotonic deadline is enforced; a 10-step test case could theoretically run for 10 minutes even if the test-case timeout is set to 30 seconds.
- **Proposed Canonical Design:**
  - Implement a 4-tier monotonic timeout hierarchy:
    1. Overall Test Case Deadline (`nanoTime` based).
    2. Step-Level Timeout (`step.getParameters().get("timeoutMs")` -> default wait timeout -> execution default timeout).
    3. Action Execution Timeout: `effectiveActionTimeout = min(stepTimeout, remainingDeadline)`.
    4. Per-Locator Resolution Timeout: fraction of remaining step budget, preventing timeout multiplication.
- **Verdict:** **REPLACE** ad-hoc timeout passing with canonical monotonic deadline propagation.

---

### Area 8: Existing Playwright Auto-Wait Behavior
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
- **Current Behavior:**
  - Playwright automatically performs actionability checks for interaction methods (`click`, `dblclick`, `fill`, `check`, etc.):
    - Element attached to DOM.
    - Element visible (non-zero bounding box, not `display:none` or `visibility:hidden`).
    - Element stable (not animating or transitioning).
    - Element enabled (does not have `disabled` attribute).
    - Element editable (for text inputs).
- **Problem or Limitation:**
  - Because Playwright auto-waits on clicks and fills, test authors do not need explicit waits before ordinary clicks.
  - However, non-actionable checks (e.g. `isVisible()`, `innerText()`, asserting elements have vanished, waiting for URL changes, or waiting for API calls) do **NOT** auto-wait.
  - Without explicit wait actions, tests attempting to synchronize on asynchronous transitions fail intermittently.
- **Proposed Canonical Design:**
  - Rely on Playwright auto-wait for basic interactions (`CLICK`, `SET_TEXT`).
  - Provide canonical wait actions for condition synchronization where Playwright does not auto-wait (element disappearance, conditional appearance, text transitions, URL updates, page readiness, JavaScript predicates, and network responses).
- **Verdict:** **RETAIN** native auto-wait for interaction actions; **INTRODUCE** canonical wait actions for asynchronous condition synchronization.

---

### Area 9: Existing Assertion and Verification Mechanisms
- **Files:**
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
  - `execution-core/src/main/java/com/openautomate/exception/AssertionFailureException.java`
- **Current Behavior:**
  - Verification actions (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`, `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`) perform immediate state checks.
  - If the condition is false at the instant of evaluation, an `AssertionFailureException` is thrown immediately.
- **Problem or Limitation:**
  - When tests run against dynamic SPAs, elements or text values often transition over several hundred milliseconds. Immediate assertions fail if executed before the transition completes.
  - Users need condition-based wait actions to synchronize application state prior to asserting.
- **Proposed Canonical Design:**
  - Keep assertions strict and immediate (assertions should verify state, not wait indefinitely).
  - Provide explicit `WAIT_FOR_*` actions that precede assertions when synchronization is required.
- **Verdict:** **RETAIN** assertions; **PROVIDE** wait actions for synchronization prior to verification.

---

### Area 10: Test Execution Result and Error Propagation
- **Files:**
  - `execution-core/src/main/java/com/openautomate/model/execution/StepExecutionResult.java`
  - `execution-core/src/main/java/com/openautomate/model/execution/StepFailureDetails.java`
  - `execution-core/src/main/java/com/openautomate/model/execution/StepExecutionStatus.java`
- **Current Behavior:**
  - `StepExecutionResult` records `stepId`, `stepIndex`, `stepName`, `action`, `status`, `durationMs`, `errorMessage`, `diagnostic`, and `failureDetails`.
  - `StepFailureDetails` contains `errorCategory`, `message`, `expectedValue`, `actualValue`, `technicalDetails`, and `diagnosticCode`.
- **Problem or Limitation:**
  - Wait timeouts currently have no structured failure category or diagnostic model; they would either appear as generic `PlaywrightException` or `TIMEOUT`.
  - Test reports cannot distinguish whether a wait failed because the element never appeared, because an attribute had the wrong value, because a frame detached, or because execution was cancelled.
- **Proposed Canonical Design:**
  - Introduce a structured error taxonomy for wait failures: `WAIT_TIMEOUT`, `WAIT_CONDITION_FAILED`, `WAIT_TARGET_NOT_FOUND`, `WAIT_TARGET_AMBIGUOUS`, `WAIT_FRAME_DETACHED`, `WAIT_NAVIGATION_INTERRUPTED`, `WAIT_PAGE_CLOSED`, `WAIT_EXECUTION_CANCELLED`, `WAIT_BROWSER_DISCONNECTED`, `WAIT_INVALID_CONFIGURATION`.
  - Populate `StepFailureDetails` with diagnostic codes, target object identifiers, expected vs actual condition states, and elapsed duration.
- **Verdict:** **REPLACE / EXTEND** error categorization to include canonical wait failure reasons.

---

### Area 11: Worker Execution vs Control Plane Execution Paths
- **Files:**
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
  - `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`
- **Current Behavior:**
  - Control Plane executes test steps locally via `stepExecutor.executeStep(...)` inside `runExecutionOnPage`.
  - Worker executes test steps remotely via `stepExecutor.executeStep(...)` inside `RemoteExecutionRunner.runAssignmentExecution`.
  - Both paths invoke the exact same `StepExecutor` in `execution-core`.
- **Problem or Limitation:**
  - While both call `StepExecutor`, Worker sets `browserContext.setDefaultTimeout(timeoutMs)` whereas Control Plane does not configure context-level default timeouts uniformly.
  - Cancellation handling differs: Control Plane checks `activeContext.isCancellationRequested()`, while Worker checks `context.isCancellationRequested()` and registers a `cancelHook` closing the active page.
- **Proposed Canonical Design:**
  - Maintain absolute parity by encapsulating wait execution entirely within `execution-core`.
  - Ensure cancellation checks during long-running waits query `BrowserSessionContext.isCancelled()` uniformly across both environments.
- **Verdict:** **RETAIN** unified `execution-core` delegation; **HARMONIZE** timeout and cancellation propagation.

---

### Area 12: Recorder and Object Spy Integration
- **Files:**
  - `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionWorker.java`
  - `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionService.java`
  - `backend/src/main/java/com/openautomate/service/spy/WebSpySessionService.java`
- **Current Behavior:**
  - Recorder tracks user interactions (`click`, `input`, `change`, `navigation`) in real time.
  - Recorder allows adding assertions via `addAssertion` (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`).
  - Recorder does not record explicit sleep or wait steps.
- **Problem or Limitation:**
  - If a recorded scenario involves a slow-loading element or dynamic modal, the recorder does not provide a one-click mechanism to record a wait condition.
  - Users must manually edit the test case after recording to insert waits.
- **Proposed Canonical Design:**
  - Keep automatic recording clean: **DO NOT** automatically insert wait steps after every recorded click (Playwright already auto-waits on interaction).
  - Add an API and UI option in the Web Recorder and Object Spy to explicitly add a wait step (e.g. "Wait for Element Visible", "Wait for Text") targeting an inspected element, mirroring `addAssertion`.
- **Verdict:** **RETAIN** clean auto-recording policy; **EXTEND** recorder/spy API with explicit wait step creation.

---

### Area 13: Frontend Test-Step Editor and Action Configuration Forms
- **Files:**
  - `frontend/src/types/index.ts`
  - `frontend/src/components/tests/TestCaseEditor.tsx`
- **Current Behavior:**
  - `TestCaseEditor.tsx` categorizes actions into: `'Navigation'`, `'Interaction'`, `'Form Controls'`, `'Browser Lifecycle'`, `'Assertion'`.
  - It renders parameters based on `step.action`.
- **Problem or Limitation:**
  - There is no category for synchronization or waits.
  - Without dynamic form fields for wait parameters (e.g. `timeoutMs`, `state`, `expectedText`, `matchType`, `attributeName`, `expectedValue`, `predicate`, `urlPattern`, `status`), users cannot configure waits in the UI.
- **Proposed Canonical Design:**
  - Add `'Synchronization & Waits'` category to `ACTION_DEFINITIONS`.
  - Register all 13 wait actions with appropriate descriptions and `requiresObject` flags.
  - Add dedicated form sections in `TestCaseEditor.tsx` rendering only the relevant fields for the chosen wait action (e.g. URL pattern & status for network wait, predicate for function wait, attribute name/value for attribute wait).
- **Verdict:** **REPLACE / EXTEND** frontend editor with canonical wait action definitions and configuration forms.

---

### Area 14: Database Entities, Migrations and Persisted Test-Step Parameters
- **Files:**
  - `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql`
  - `backend/src/main/resources/db/migration/V13__add_frame_path_to_step_locator_attempts.sql`
  - `backend/src/main/java/com/openautomate/service/TestCaseFilesystemService.java`
- **Current Behavior:**
  - Test case definitions are stored as YAML documents in `projects/<projectId>/tests/<testCaseId>.yaml`.
  - In `step_execution_results`, action names are stored in `action VARCHAR(32) NOT NULL`.
  - Step parameters are stored in the test step's `parameters` map (serialized to JSON/YAML).
- **Problem or Limitation:**
  - Action column length is `VARCHAR(32)`.
  - All proposed wait action names are between 12 and 25 characters (e.g. `WAIT_FOR_NETWORK_RESPONSE` is 25 chars), which fits safely within `VARCHAR(32)`.
  - No database schema migration is strictly required for action names.
  - However, we must verify if additional telemetry columns (e.g. `wait_duration_ms`, `condition_state`) are needed.
- **Proposed Canonical Design:**
  - Store wait execution telemetry in `step_execution_results.duration_ms`, `diagnostic`, and `failureDetails` (stored as structured technical details).
  - Verify that no Flyway migration is required, or introduce a clean V14 migration if additional structured indexing is needed.
- **Verdict:** **RETAIN** existing schema; confirm `VARCHAR(32)` compatibility across all wait action names.

---

### Area 15: Distributed Assignment Serialization and Execution Contracts
- **Files:**
  - `execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java`
  - `backend/src/main/java/com/openautomate/controller/GridExecutionAssignmentController.java`
  - `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`
- **Current Behavior:**
  - `ExecutionAssignmentPackage.TestStepPayloadDto` contains:
    ```java
    private String id;
    private int stepIndex;
    private String name;
    private String action;
    private String targetUrl;
    private String targetObjectId;
    private String inputText;
    private Map<String, Object> parameters = new LinkedHashMap<>();
    ```
- **Problem or Limitation:**
  - In `RemoteExecutionRunner.java` lines 521–524:
    ```java
    Map<String, Object> params = new LinkedHashMap<>();
    if (stepDto.getParameters() != null && !stepDto.getParameters().isEmpty()) {
        params.putAll(stepDto.getParameters());
    }
    ```
  - Step parameters serialize and deserialize cleanly through Jackson.
  - However, if wait parameters use numeric types (e.g. `timeoutMs` parsed as `Integer` or `Long`), Jackson can deserialize them as `Integer` or `Double`.
- **Proposed Canonical Design:**
  - Ensure `WaitActionHandler` provides robust type-safe parameter extraction helpers (e.g. `parseTimeoutMs(params, defaultTimeout)`, `parseString(params, key)`, `parseBoolean(params, key)`).
  - Ensure wait actions serialize seamlessly over the distributed worker REST API.
- **Verdict:** **RETAIN** `TestStepPayloadDto`; **HARDEN** parameter extraction in `WaitActionHandler`.

---

## 3. Detailed Inspection of Problem Patterns Across the Monorepo

| Finding # | File & Class | Current Code Pattern | Problem / Anti-Pattern | Proposed Canonical Design | Verdict |
|:---|:---|:---|:---|:---|:---|
| **FIND-01** | `PlaywrightLocatorResolver.java` (L420-428) | `Thread.sleep(sleepMs)` inside `pollForContentFrame` | Blocks the execution thread during frame content loading; risks thread exhaustion under high concurrency. | Use non-blocking bounded loop with `System.nanoTime()` check and cooperative cancellation check, or native Playwright page frame attachment events. | **REPLACE** |
| **FIND-02** | `BrowserTabManager.java` (L256-267) | `Thread.sleep(50)` inside `findPageById` loop | Fixed delay polling for popup tabs; uses wall-clock `System.currentTimeMillis()`. | Use `System.nanoTime()` monotonic deadline and event-driven `BrowserContext.onPage()` listener with bounded await. | **REPLACE** |
| **FIND-03** | `StepExecutor.java` (L732-737) | `resolved.getLocator().first().isVisible(...)` | Playwright `isVisible()` does not wait for visibility; fails immediately on dynamic animations or transitions. | Provide `WAIT_FOR_ELEMENT_VISIBLE` action using `locator.waitFor(WaitForSelectorState.VISIBLE)`. | **REPLACE / EXTEND** |
| **FIND-04** | `StepExecutor.java` (L748-756) | `resolved.getLocator().first().innerText(...)` | `innerText()` waits for visibility but does NOT wait for text condition (contains/equals); fails immediately on placeholder text. | Provide `WAIT_FOR_TEXT` action with condition polling until expected text matches or timeout. | **REPLACE / EXTEND** |
| **FIND-05** | `StepExecutor.java` (Global) | Locator resolution takes up to `timeoutMs`; action dispatch takes up to `timeoutMs` | **Timeout Multiplication**: Total step duration can be `2x timeoutMs` (e.g. 60 seconds). | Allocate monotonic remaining step budget across resolution and action dispatch. | **REPLACE** |
| **FIND-06** | `StepExecutor.java` (L1135, L1974, etc.) | Only 6 actions read `params.get("timeoutMs")`; all others ignore it | Test authors cannot configure custom timeouts on individual steps or assertions. | Extract `effectiveTimeoutMs` uniformly for all actions from `step.getParameters()`. | **REPLACE** |
| **FIND-07** | `ExecutionService.java` & `RemoteExecutionRunner.java` | Passes test-case timeout into every single step | A test with 10 steps can execute for 10x the test-case timeout; no overall execution deadline is enforced. | Enforce test-case monotonic execution deadline (`System.nanoTime()`) across all step executions. | **REPLACE** |
| **FIND-08** | `TestCaseEditor.tsx` | Missing `'Synchronization & Waits'` category | UI does not support authoring, viewing, or editing wait steps. | Add category and tailored parameter configuration forms for each canonical wait action. | **REPLACE / EXTEND** |

---

## 4. Retain, Replace, Remove Matrix

| Subsystem Component | Current Status | Verdict | Canonical Design Justification |
|:---|:---|:---|:---|
| `ActionType.java` | 36 actions, 0 waits | **REPLACE / EXTEND** | Add 13 canonical wait actions with precise `requiresObject()` semantics. |
| `StepExecutor.java` | Monolithic dispatch, assertion immediate checks | **REPLACE / REFACTOR** | Delegate wait actions to `WaitActionHandler`; retain strict immediate verification for assertions. |
| `WaitActionHandler` | Does not exist | **INTRODUCE** | Centralized, modular wait execution coordinator in `execution-core`. |
| `PlaywrightLocatorResolver` | Attached-only resolution, `Thread.sleep` in content frame poll | **REPLACE / HARDEN** | Retain frame navigation & priority fallback; eliminate `Thread.sleep`; support target wait states. |
| Monotonic Timeout Deadline | Absent (wall-clock `System.currentTimeMillis()`) | **INTRODUCE** | Enforce monotonic `System.nanoTime()` deadline across test case, step, and sub-actions. |
| Parameter Extraction | Ad-hoc string parsing in 6 methods | **REPLACE** | Centralize type-safe parameter extraction in `WaitActionHandler`. |
| Database Schema | V1-V13 Flyway migrations, `action VARCHAR(32)` | **RETAIN** | All 13 canonical action names fit within `VARCHAR(32)`. No breaking DDL required. |
| `TestCaseEditor.tsx` | 5 categories, no wait actions | **REPLACE / EXTEND** | Add `'Synchronization & Waits'` category with customized parameter forms. |

---

## 5. Audit Conclusion

The OpenAutomate repository currently possesses a mature locator resolution engine (Phase 1–3), robust dialog/tab/download lifecycle management (Phase 4), and verified hierarchical frame scoping (Phase 5). However, it completely lacks explicit condition synchronization actions, suffers from timeout multiplication, and exhibits isolated `Thread.sleep` polling loops.

Stage A deliverables 2 through 6 establish the precise canonical contracts, subsystem architecture, timeout model, test matrix, and implementation roadmap to resolve these issues in Stage B.

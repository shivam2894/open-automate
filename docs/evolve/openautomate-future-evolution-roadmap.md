# OpenAutomate — Future Evolution Roadmap: Intelligent Test Execution & Advanced Automation

**Document Version**: 1.0.0-PROPOSAL  
**Author**: Principal Distributed Systems Architect & Lead Automation Engineer  
**Date**: November 4, 2026  
**Status**: Architecture Review & Strategic Planning Document  
**Target Repository**: `open-automate` (Spring Boot 3.3.5, Playwright 1.48.0, PostgreSQL 16/18, React 18)  

---

## Table of Contents
1. [Executive Summary](#1-executive-summary)
2. [Product Vision: From Linear Playback to Intelligent Orchestration](#2-product-vision-from-linear-playback-to-intelligent-orchestration)
3. [Current Architecture & Capability Assessment](#3-current-architecture--capability-assessment)
4. [Existing Capabilities vs. Proposed Capabilities](#4-existing-capabilities-vs-proposed-capabilities)
5. [Target Execution Architecture: Runtime Intelligence Layer](#5-target-execution-architecture-runtime-intelligence-layer)
6. [Detailed Engine Specifications](#6-detailed-engine-specifications)
   - 6.1 [Conditional Execution Engine](#61-conditional-execution-engine)
   - 6.2 [Global & Scoped Event Handler Engine](#62-global--scoped-event-handler-engine)
   - 6.3 [Browser Dialog & Multi-Tab/Popup Engine](#63-browser-dialog--multi-tabpopup-engine)
   - 6.4 [Intelligent Wait & Synchronization Engine](#64-intelligent-wait--synchronization-engine)
   - 6.5 [Recovery, Retry & Idempotency Engine](#65-recovery-retry--idempotency-engine)
   - 6.6 [Visual Workflow & AST Step Model](#66-visual-workflow--ast-step-model)
   - 6.7 [Reusable Test Components](#67-reusable-test-components)
   - 6.8 [Advanced Data-Driven Execution](#68-advanced-data-driven-execution)
7. [Architectural & Product Recommendations from Review](#7-architectural--product-recommendations-from-review)
8. [Complex Real-World Browser Automation Scenarios](#8-complex-real-world-browser-automation-scenarios)
9. [Revised Phased Roadmap (Evolution Phase-1 to Evolution Phase-5)](#9-revised-phased-roadmap-evolution-phase-1-to-evolution-phase-5)
10. [Dependencies, Cross-Cutting Impacts & Implementation Priorities](#10-dependencies-cross-cutting-impacts--implementation-priorities)
11. [Technical Risks, Failure Modes & Mitigation Strategies](#11-technical-risks-failure-modes--mitigation-strategies)
12. [Backward-Compatibility & Forward-Migration Strategy](#12-backward-compatibility--forward-migration-strategy)
13. [Future Architectural Scalability (Worker vs. Control Plane)](#13-future-architectural-scalability-worker-vs-control-plane)
14. [Open Architectural & Product Decisions](#14-open-architectural--product-decisions)
15. [Immediate Recommended Next Steps](#15-immediate-recommended-next-steps)

---

## 1. Executive Summary

OpenAutomate has successfully established its baseline foundational milestones:
- **Milestone 0–8**: Application foundation, multi-locator object repository, visual test case authoring, Git-backed declarative YAML definitions (Eclipse JGit), and centralized streaming artifact storage.
- **Milestone 9–10**: Multi-worker parallel test suite execution, lease recovery fencing, and clustered High-Availability Control Plane via PostgreSQL advisory locks.
- **Milestone 11 (Completed & Closed)**: Decentralized distributed execution grid (`openautomate-worker`), PostgreSQL `SKIP LOCKED` job claiming, headless cross-browser runners (Chromium, Firefox, WebKit), streaming trace/screenshot upload, and cluster recovery sweeper.

While the distributed infrastructure is now mature and highly resilient, **the test execution semantics remain fundamentally linear**. A test case currently executes as an unbranching sequence of discrete steps. If a cookie consent banner, authentication expiration, or transient network hiccup intervenes, the execution aborts immediately, resulting in false-positive test failures.

This document defines the architectural blueprint to evolve OpenAutomate from a deterministic record-and-playback runner into an **intelligent, state-aware automation platform**. It introduces a **Runtime Intelligence Layer** that runs within the standalone execution worker, adding conditional branching (`IF/ELSE`), non-invasive out-of-band event handlers (`page.addLocatorHandler`), native dialog listeners, state-driven intelligent waiting, action-idempotency recovery guards, and reusable parameterized components—all without compromising backward compatibility or turning the platform into an unmaintainable web of microservices.

---

## 2. Product Vision: From Linear Playback to Intelligent Orchestration

### 2.1 The Reality of Modern Web Applications
Modern Single Page Applications (React, Angular, Vue, Next.js) and enterprise software systems (Salesforce, SAP, custom internal portals) exhibit non-deterministic runtime behaviors:
1. **Asynchronous Interstitial Overlays**: Cookie-consent banners (OneTrust), promotional modals, NPS feedback prompts, and GDPR notices appear asynchronously based on IP, user agent, or dataset variations.
2. **Session & Security Challenges**: SSO/OAuth redirects, session timeout dialogs, and CSRF token re-auth prompts interrupt execution flows.
3. **Dynamic Render Latencies**: Asynchronous micro-frontends, skeleton loaders, and virtualized tables mean elements are attached to the DOM but not yet actionable.
4. **Conditional Business Flows**: Entering an enterprise dataset may trigger an extra verification screen, a secondary address field, or a multi-step approval dialog that does not exist in standard datasets.

### 2.2 The OpenAutomate Mental Model Shift

```
[ Traditional Runner (Current) ]
Step 1: Open URL  ──>  Step 2: Click Button  ──>  Step 3: Type Text  ──> [ INTERRUPTING MODAL ] ──> CRASH (Failed)

[ Intelligent Orchestration Engine (Target) ]
Step 1: Open URL  ──>  Step 2: Click Button  ──> [ INTERRUPTING MODAL DETECTED ]
                                                            │
                                               ┌────────────┴────────────┐
                                               ▼                         ▼
                                     [ Known Event Handler ]   [ Recovery Engine ]
                                     (Dismiss Cookie Banner)   (Check Idempotency)
                                               │                         │
                                               └────────────┬────────────┘
                                                            ▼
                                               Step 3: Type Text (Resumed without Flake!)
```

The engine must shift from **blind execution** to **context-aware execution**:
- Evaluating page state before mutating actions.
- Automatically intercepting known transient interruptions out-of-band.
- Distinguishing **genuine application regressions** from **automation environment artifacts**.
- Never silently masking genuine bugs under uncontrolled retry loops.

---

## 3. Current Architecture & Capability Assessment

To ensure recommendations are rooted in concrete facts rather than assumptions, a comprehensive audit of the active codebase was conducted:

### 3.1 Execution Core (`execution-core`)
- **`ActionType.java`**: Implements exactly 8 actions:
  - Navigation: `OPEN_URL`
  - Interaction: `CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `SELECT_OPTION`, `PRESS_KEY`
  - Assertion: `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`
- **`TestStep.java`**: Purely linear, flat entity:
  - Fields: `id`, `name`, `action`, `objectId`, `parameters` (`Map<String, Object>`).
  - Lacks hierarchical structure (no child steps, no branches, no error handlers).
- **`StepExecutor.java`**: Executes a single step against a Playwright `Page`.
  - Hardcoded timeout budget (`timeoutMs`).
  - Throws `AssertionFailureException`, `LocatorResolutionException`, or generic `Exception`.
  - Captures `StepFailureDetails` categorized into `ASSERTION_FAILED`, `LOCATOR_RESOLUTION_FAILED`, `SECURITY`, or `ERROR`.
- **`PlaywrightLocatorResolver.java`**: Resolves `TestObject` using 8 strategies in ascending priority order:
  - Strategies: `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`.
  - Checks element attachment (`WaitForSelectorState.ATTACHED`) and uniqueness (`count == 1`).
  - Divides overall timeout across enabled locators.
- **`VariableInterpolator.java`**: Single-pass regex substitution for `${variableName}` tokens from data rows, with password/token masking.

### 3.2 Standalone Worker Daemon (`worker`)
- **`RemoteExecutionRunner.java`**:
  - Launches Playwright instance (`Playwright.create()`), browser, single browser context (`browser.newContext()`), and single page (`context.newPage()`).
  - Iterates over `stepDtos` in a simple linear `for` loop:
    ```java
    for (int i = 0; i < stepDtos.size(); i++) { ... }
    ```
  - Halts immediately upon the first failure (`hadFailure = true; break;`), marking all subsequent steps as `SKIPPED`.
  - Collects console logs up to 1,000 lines via `page.onConsoleMessage()`.
  - Starts tracing (`trace.zip`) and captures a full-page screenshot on failure.
  - Streams progress telemetry (`reportAssignmentProgress`) per step over HTTP to the Control Plane.
- **`WorkerLifecycleManager.java`**:
  - Dynamically detects Chromium, Firefox, WebKit via `WorkerCapabilityDetector`.
  - Polls Control Plane for assignments, handles heartbeats and cancellation listeners.

### 3.3 Control Plane Backend (`backend`)
- **`TestCase.java`**: Represents YAML test file on disk (`schemaVersion: "1.0"`).
- **`DataProviderConfig.java`**: Stores dataset bindings (`datasetId`, `mappingId`, `mappingOverrides`).
- **`ExecutionDispatchService.java`**: Packages `ExecutionAssignmentPackage` and dispatches to workers via PostgreSQL `SKIP LOCKED`.
- **`GridExecutionRecoveryService.java`**: Leader-elected recovery sweeper that re-enqueues abandoned tasks when `claim_expires_at < clock_timestamp()`.

### 3.4 Frontend Editor (`frontend`)
- **`TestCaseEditor.tsx`**: Visual table for ordering flat steps (Drag-and-drop / Move Up / Move Down).
- Does not support nested tree rendering, branching containers, or conditional visualization.

---

## 4. Existing Capabilities vs. Proposed Capabilities

The table below provides a factual ledger of existing versus proposed capabilities, categorizing their current implementation status:

| Automation Capability | Current Codebase Status | Active Components / References | Gap / Proposed Enhancement |
| :--- | :---: | :--- | :--- |
| **Linear Step Execution** | **Implemented** | `StepExecutor.java`, `RemoteExecutionRunner.java` | Works reliably for basic linear sequences. |
| **Multi-Locator Cascade** | **Implemented** | `PlaywrightLocatorResolver.java` (8 strategies) | Priority-based heuristic cascade already operational. |
| **Basic Assertions** | **Implemented** | `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS` | Limited to 3 actions; no numeric, attribute, regex, or negative assertions. |
| **Token Variable Substitution** | **Implemented** | `VariableInterpolator.java` | Evaluates `${var}`; lacks expression evaluation or runtime variable assignment. |
| **Failure Screenshot & Trace** | **Implemented** | `RemoteExecutionRunner.java` | Playwright `trace.zip` and error screenshots captured and streamed. |
| **Conditional Branching (IF/ELSE)** | **Completely Missing** | None (`TestStep` is flat; runner uses linear loop) | Needs hierarchical AST step model, boolean expression engine, and UI tree blocks. |
| **Global / Scoped Event Handlers** | **Completely Missing** | None | Needs out-of-band `page.addLocatorHandler` integration and lifecycle scoping. |
| **Native Dialog Handling** | **Completely Missing** | Default Playwright behavior (auto-dismiss or hang) | Needs explicit `page.onDialog` handler with configurable accept/dismiss policies. |
| **Intelligent State Waits** | **Partially Implemented** | Built-in Playwright actionability wait | Lacks explicit wait actions (wait for URL, wait for detached, wait for network idle). |
| **Action-Aware Recovery & Retry** | **Completely Missing** | Immediate abort on step failure | Needs idempotency classification, retry budgets, and DOM re-evaluation. |
| **Multi-Tab / Popup Support** | **Completely Missing** | Runner binds strictly to initial `newPage()` | Needs page-switching actions, popup listeners, and tab registry. |
| **Reusable Test Components** | **Completely Missing** | Test cases are self-contained silos | Needs parameterized sub-routine calls with input/output variable mappings. |
| **Data-Driven Row Isolation** | **Partially Implemented** | Iteration variables substituted in linear steps | Missing row-level retry, continue-on-row-error, and row-level status rollup. |
| **API & Database Testing** | **Completely Missing** | None (pure UI Playwright runner) | Needs HTTP client keyword executor and JDBC query assertion steps. |
| **AI Locator Healing & Flake Detection**| **Completely Missing** | None | Needs confidence scoring, candidate healing suggestions, and audit approval workflow. |

---

## 5. Target Execution Architecture: Runtime Intelligence Layer

### 5.1 Architecture Decision: Worker-Local Orchestration
> [!IMPORTANT]
> **Key Architectural Decision**: The Execution Orchestrator and Runtime Intelligence Layer **MUST reside within `execution-core` and execute locally inside the worker JVM (`openautomate-worker.jar`)**, rather than being fragmented into Control Plane microservices.

**Architectural Justification**:
1. **Sub-Millisecond DOM Reactivity**: Playwright interacts with browser CDP (Chrome DevTools Protocol) websockets with sub-millisecond roundtrips. Evaluating conditions, handling popups, and monitoring state over network HTTP calls to the Control Plane would introduce 10ms–50ms of latency per check, rendering UI automation unbearably slow and causing race conditions with dynamic DOM elements.
2. **Offline Worker Autonomy**: Once the worker claims an `ExecutionAssignmentPackage`, it holds all test definitions, object locators, and dataset rows. It must execute independently without depending on real-time Control Plane RPC availability.
3. **Decoupled Roles**: The Control Plane remains responsible for durable state, Git versioning, scheduling, RBAC, and reporting. The worker owns browser lifecycle, execution intelligence, and evidence capture.

### 5.2 Layered Architecture Diagram

```
+----------------------------------------------------------------------------------------------------+
|                                    OPENAUTOMATE CONTROL PLANE                                      |
|  - Git Workspaces (JGit)      - Queue Dispatcher (SKIP LOCKED)   - Central Artifact Storage        |
|  - PostgreSQL Metadata Repo   - Cluster Scheduler Leader          - React Web Management Console   |
+----------------------------------------------------------------------------------------------------+
                                                  │
                                                  │ ExecutionAssignmentPackage (JSON)
                                                  │ Outbound HTTPS Telemetry & Streaming
                                                  ▼
+----------------------------------------------------------------------------------------------------+
|                          OPENAUTOMATE WORKER RUNTIME (Worker Daemon JVM)                           |
|                                                                                                    |
|  ┌──────────────────────────────────────────────────────────────────────────────────────────────┐  |
|  │                                  EXECUTION ORCHESTRATOR                                      │  |
|  │  - AST Step Tree Traversal         - Scope & Variable Stack        - Fencing & Cancellation  │  |
|  │  - Lifecycle Interceptor Pipeline  - Iteration Loop Controller     - Execution Outcome State │  |
|  └──────────────────────────────────────────────┬───────────────────────────────────────────────┘  |
|                                                 │                                                  |
|                  ┌──────────────────────────────┴──────────────────────────────┐                   |
|                  ▼                                                             ▼                   |
|  ┌──────────────────────────────────────────────┐    ┌──────────────────────────────────────────┐  |
|  │          RUNTIME INTELLIGENCE LAYER          │    │         BROWSER EXECUTION ADAPTER        │  |
|  │                                              │    │                                          │  |
|  │  ┌─────────────────┐  ┌───────────────────┐  │    │  Playwright Page / Context Manager       │  |
|  │  │ Condition Engine│  │Event Handler Engine│  │    │  ┌────────────────────────────────────┐  │  |
|  │  └─────────────────┘  └───────────────────┘  │    │  │ Native Dialog Listener (onDialog)   │  │  |
|  │  ┌─────────────────┐  ┌───────────────────┐  │    │  │ Popup / Tab Listener (onPage)       │  │  |
|  │  │   Wait Engine   │  │  Recovery Engine  │  │    │  │ Out-of-band Interceptors            │  │  |
|  │  └─────────────────┘  └───────────────────┘  │    │  │ (addLocatorHandler)                 │  │  |
|  │  ┌─────────────────┐  ┌───────────────────┐  │    │  └────────────────────────────────────┘  │  |
|  │  │Assertion Engine │  │ Failure Classifier│  │    │                                          │  |
|  │  └─────────────────┘  └───────────────────┘  │    │  Playwright Browser Engines:             │  |
|  │  ┌─────────────────┐  ┌───────────────────┐  │    │  [ Chromium ]  [ Firefox ]  [ WebKit ]   │  |
|  │  │ Component Engine│  │    Data Engine    │  │    │                                          │  |
|  │  └─────────────────┘  └───────────────────┘  │    └──────────────────────────────────────────┘  |
|  └──────────────────────────────────────────────┘                                                  |
|                                                 │                                                  |
|                                                 ▼                                                  |
|  ┌──────────────────────────────────────────────────────────────────────────────────────────────┐  |
|  │                              TELEMETRY & EVIDENCE STREAMER                                   │  |
|  │  - Hierarchical Progress Telemetry (1.2.1)    - Pre/Post Recovery Screenshots                │  |
|  │  - Sanitized Console Logs (1000 lines)        - Streaming Playwright trace.zip               │  |
|  └──────────────────────────────────────────────────────────────────────────────────────────────┘  |
+----------------------------------------------------------------------------------------------------+
```

---

## 6. Detailed Engine Specifications

### 6.1 Conditional Execution Engine

#### Purpose
Enables tests to evaluate runtime conditions dynamically and branch execution without marking the test as failed when an optional or alternate UI path is encountered.

#### Technical Design
1. **Condition Evaluator (`ConditionEvaluator.java`)**:
   Evaluates a declarative `ConditionExpression` against the live browser state or variable context.
2. **Supported Predicates**:
   - `ELEMENT_VISIBLE`: Checks if a target object is currently visible in the viewport (`locator.isVisible()`) within a bounded probe timeout (e.g., 1,500ms).
   - `ELEMENT_PRESENT`: Checks if an element exists in DOM (`locator.count() > 0`).
   - `ELEMENT_ENABLED`: Checks if an input/button is interactive (`locator.isEnabled()`).
   - `URL_MATCHES`: Evaluates regular expression against `page.url()`.
   - `TEXT_MATCHES`: Evaluates text on target element or page body against regex.
   - `VARIABLE_EXPRESSION`: Evaluates boolean logic on context variables (e.g., `${env} == 'staging' && ${role} != 'admin'`).
3. **AST Step Extension (`schemaVersion: "2.0"`)**:
   ```yaml
   schemaVersion: "2.0"
   id: "tc-conditional-checkout"
   name: "Conditional Checkout Workflow"
   steps:
     - id: "step-1"
       type: "ACTION"
       action: "CLICK"
       objectId: "btn-proceed-checkout"

     - id: "step-2"
       type: "CONDITION_BLOCK"
       condition:
         predicate: "ELEMENT_VISIBLE"
         objectId: "modal-loyalty-discount"
         probeTimeoutMs: 2000
       thenSteps:
         - id: "step-2a"
           type: "ACTION"
           action: "CLICK"
           objectId: "btn-apply-discount"
       elseSteps:
         - id: "step-2b"
           type: "ACTION"
           action: "CLICK"
           objectId: "btn-standard-checkout"
   ```

---

### 6.2 Global & Scoped Event Handler Engine

#### Purpose
Handles non-deterministic, asynchronous interruptions (cookie banners, feedback surveys, session expiration modals) cleanly without polluting main test logic or introducing polling latency.

#### Technical Architecture: Leveraging Playwright's Native `addLocatorHandler`
> [!TIP]
> Rather than naively polling for 10 popups before every single step (which destroys performance), OpenAutomate will leverage **Playwright 1.41+ native `page.addLocatorHandler()`**:

```java
// Playwright executes this callback out-of-band in the driver whenever the overlay blocks an action!
page.addLocatorHandler(
    page.locator("#onetrust-accept-btn-handler"),
    overlay -> {
        log.info("Automatic Event Handler triggered: Dismissing OneTrust Cookie Modal");
        overlay.click();
    },
    new Page.AddLocatorHandlerOptions().setTimes(3) // Bounded maximum executions
);
```

#### Scoping & Precedence Hierarchy
Event handlers can be defined across 4 distinct hierarchical scopes:
1. **Execution Scope**: Passed dynamically for a single test run.
2. **Test Case Scope**: Defined inside `<projectId>/tests/<id>.yaml` (highest test priority).
3. **Test Suite Scope**: Defined inside `<projectId>/suites/<id>.yaml`.
4. **Project Scope**: Defined globally in `<projectId>/automate.yaml` (e.g. standard enterprise cookie banners).

**Precedence Rule**: Child scopes override parent scopes with the same `handlerName`. Handlers evaluate in descending order of configured `priority` (1 to 100).

```
Project Scope (Low Priority: Fallback)
      │
      ▼
TestSuite Scope
      │
      ▼
TestCase Scope
      │
      ▼
Execution Scope (High Priority: Overrides)
```

#### Event Handler Audit Invariant
Every time an event handler fires, it MUST emit an `EVENT_HANDLER_TRIGGERED` audit event containing:
- Handler Name & ID
- Triggered Locator
- Action Taken (e.g. `CLICKED_DISMISS`)
- Execution Timestamp & Screenshot Before/After
- Duration in ms

---

### 6.3 Browser Dialog & Multi-Tab/Popup Engine

#### Purpose
Captures and responds to JavaScript native dialogs (`alert()`, `confirm()`, `prompt()`) and manages multi-tab navigation without freezing Playwright execution threads.

#### Technical Specifications
1. **Dialog Listener (`BrowserDialogManager.java`)**:
   Registered immediately upon context creation:
   ```java
   page.onDialog(dialog -> {
       DialogActionPolicy policy = resolveDialogPolicy(dialog.type(), dialog.message());
       if (policy.getAction() == DialogAction.ACCEPT) {
           dialog.accept(policy.getPromptText());
       } else {
           dialog.dismiss();
       }
       recordDialogEvent(dialog, policy);
   });
   ```
2. **Safety Invariant for Confirmation Dialogs**:
   - `alert`: Auto-accepted by default (informational).
   - `confirm`: **Dismissed by default** unless explicitly configured in step/handler policy, preventing accidental deletion of data in production/staging environments.
3. **Tab & Window Management Actions**:
   - `SWITCH_TO_TAB`: Switches active page by index, URL pattern, or title.
   - `CLOSE_TAB`: Closes current or specified tab.
   - `WAIT_FOR_POPUP`: Explicitly awaits `page.waitForPopup()` before an action that triggers `window.open()`.

---

### 6.4 Intelligent Wait & Synchronization Engine

#### Purpose
Eliminates brittle fixed sleeps (`Thread.sleep()`) by introducing declarative state-based synchronization.

#### New Action Types:
- `WAIT_FOR_ELEMENT_STATE`:
  - States: `VISIBLE`, `ATTACHED`, `DETACHED`, `HIDDEN`, `ENABLED`, `DISABLED`.
  - Configurable timeout with custom error description.
- `WAIT_FOR_URL`:
  - Matches exact, substring, or regex with navigation wait state (`DOMCONTENTLOADED`, `NETWORKIDLE`).
- `WAIT_FOR_NETWORK_IDLE`:
  - Waits until no active network requests remain for 500ms (vital for SPA dynamic table population).
- `WAIT_FOR_TEXT`:
  - Awaits specific text appearing inside a target element.

---

### 6.5 Recovery, Retry & Idempotency Engine

#### The Fundamental Challenge: Recovery Safety & Idempotency
Automatically retrying failed steps without knowing their side effects causes severe corruption:
- Retrying a "Submit Payment" click might charge a customer twice.
- Retrying an "Add to Cart" button may add duplicate items.
- Retrying "Create User" will fail with a duplicate unique constraint error.

#### Action Classification Taxonomy
Every action in OpenAutomate will be assigned a strict **Idempotency Class**:

```
                              ┌─────────────────────────────────────────┐
                              │          Action Idempotency             │
                              └────────────────────┬────────────────────┘
                                                   │
         ┌─────────────────────────────────────────┼─────────────────────────────────────────┐
         ▼                                         ▼                                         ▼
┌──────────────────┐                     ┌──────────────────┐                     ┌──────────────────┐
│ IDEMPOTENT_SAFE  │                     │ STATE_GUARDED    │                     │ NON_IDEMPOTENT   │
│ - OPEN_URL       │                     │ - CLICK          │                     │ - SUBMIT_FORM    │
│ - VERIFY_*       │                     │ - SELECT_OPTION  │                     │ - API_POST       │
│ - CLEAR_TEXT     │                     │ - PRESS_KEY      │                     │ - PAYMENT_CLICK  │
│ - WAIT_*         │                     │                  │                     │                  │
│ Action can be    │                     │ Action may retry │                     │ NEVER auto-retry │
│ retried freely   │                     │ ONLY IF browser  │                     │ without explicit │
│ without side     │                     │ state did not    │                     │ user override!   │
│ effects.         │                     │ change.          │                     │                  │
└──────────────────┘                     └──────────────────┘                     └──────────────────┘
```

#### State-Guarded Retry Protocol
Before retrying a `STATE_GUARDED` action:
1. Capture state signature: `(url, domHash, focusedElement)`.
2. Inspect if failure was due to transient interception (e.g., overlay).
3. Attempt recovery action (dismiss overlay).
4. Verify state signature is unchanged. If state changed (e.g. form already submitted), **abort retry immediately** to prevent double-submission.
5. Max retry budget: Configurable, strictly bounded (default: 2 retries).

---

### 6.6 Visual Workflow & AST Step Model

To evolve beyond flat linear lists into trees, the step model transitions to a **Composite Abstract Syntax Tree (AST)**:

```
[ Test Case AST Root ]
  ├── Step 1: OPEN_URL (Leaf Action)
  ├── Step 2: CONDITION_BLOCK (Branching Composite)
  │     ├── Condition: Is Logged In?
  │     ├── Then Branch:
  │     │     └── Step 2.1: CLICK Logout
  │     └── Else Branch:
  │           └── Step 2.2: CALL_COMPONENT "Standard Login"
  └── Step 3: LOOP_BLOCK (Iteration Composite)
        ├── Collection: Dataset Rows
        └── Body:
              ├── Step 3.1: SET_TEXT Item Name
              └── Step 3.2: CLICK Save
```

#### YAML Schema 2.0 Structure
```yaml
schemaVersion: "2.0"
id: "tc-workflow-demo"
name: "Order Processing Workflow"
variables:
  orderCount: 0
steps:
  - id: "s-1"
    type: "ACTION"
    action: "OPEN_URL"
    parameters:
      url: "https://store.example.com"

  - id: "s-2"
    type: "COMPONENT_CALL"
    componentId: "comp-auth-login"
    arguments:
      username: "${data.user}"
      password: "${data.secret}"

  - id: "s-3"
    type: "TRY_RECOVER_BLOCK"
    trySteps:
      - id: "s-3-1"
        type: "ACTION"
        action: "CLICK"
        objectId: "btn-place-order"
    recoverSteps:
      - id: "s-3-r"
        type: "ACTION"
        action: "CLICK"
        objectId: "btn-confirm-retry"
```

---

### 6.7 Reusable Test Components

#### Definition & Boundary
A **Reusable Test Component** is a self-contained automation sub-routine stored as `<projectId>/components/<id>.yaml` (or a test case flagged as `isComponent: true`):
- **Inputs**: Explicitly declared arguments with type validation and optional defaults.
- **Outputs**: Return values mapped into caller scope variables.
- **Encapsulated Scope**: Component variables are isolated in a local stack frame; caller variables are immutable unless explicitly passed as `inout`.

#### Execution Stack Trace
When a step fails inside a component, the execution timeline displays a nested stack frame:
```text
[FAILURE] in Test Case 'Checkout Flow' (tc-checkout)
  └── Line 4: Call Component 'Login Module' (comp-login)
        └── Line 2: Click Element 'Submit' (btn-submit) -> Timeout 5000ms exceeded.
```

---

### 6.8 Advanced Data-Driven Execution

#### Row-Level Failure Isolation
Currently, if row 3 of a 10-row dataset fails, the entire suite may abort or lose attribution.
The enhanced Data Engine introduces:
1. **Row-Level Lifecycle Policies**:
   - `ABORT_DATASET_ON_FAILURE`: Traditional behavior.
   - `CONTINUE_ON_ROW_FAILURE`: Marks current row failed, runs cleanup teardown, and starts next row.
   - `RETRY_FAILED_ROW`: Retries an individual row up to $N$ attempts before moving forward.
2. **Row-Bound Artifact Namespaces**:
   Artifacts are tagged with data iteration:
   - `artifacts/exec-101/iter_3_step_4_failure.png`
   - `artifacts/exec-101/iter_3_trace.zip`

---

## 7. Architectural & Product Recommendations from Review

Beyond the capabilities initially proposed, the following high-impact architectural and product features are recommended based on industry best practices (Playwright, Katalon, mabl, Testim):

### 7.1 Architecture Recommendation 1: Unified Execution Context Stack (`ExecutionContextStack`)
Instead of passing loose parameters (`page`, `projectId`, `rowVariables`) across hundreds of methods, introduce a thread-local, stack-based execution context:
```java
public class ExecutionContext {
    private final Page page;
    private final BrowserContext browserContext;
    private final Deque<StackFrame> callStack = new ArrayDeque<>();
    private final VariableScope variableScope;
    private final EventHandlerRegistry eventHandlers;
    private final TelemetryCollector telemetry;
    private final ExecutionConfiguration config;
    // ...
}
```
*Value*: Enables recursive component execution, clean variable scoping, and nested exception unwinding without method signature churn.

### 7.2 Architecture Recommendation 2: Playwright `Route` Mocking & Network Interception
Add declarative network mocking to `execution-core`:
- `MOCK_NETWORK_RESPONSE`: Intercepts API calls (e.g. `/api/v1/payment`) and returns stubbed JSON.
- *Value*: Allows automated UI testing of error scenarios (e.g. testing how the UI displays a "500 Internal Server Error" banner) without having to break the actual backend server!

### 7.3 Product Recommendation 3: Shadow DOM & Modern Frame Piercing
Playwright natively pierces open Shadow DOM roots with standard CSS locators (`div >> my-custom-element >> button`).
- Ensure OpenAutomate Object Repository and Spy agents explicitly expose and support the `>>` piercing syntax.
- Add `SWITCH_TO_FRAME` and automatic iframe cascade to resolve elements inside embedded iframes without manual script hacks.

### 7.4 Product Recommendation 4: Two-Phase Visual Regression Engine
Integrate Playwright’s built-in pixel comparison (`page.screenshot()`) with an approved-baseline workflow in the Control Plane:
- Step action: `VERIFY_VISUAL_BASELINE`.
- Control Plane stores golden screenshots under `/data/open-automate/baselines/<testCaseId>/<stepId>.png`.
- Automated diff calculation highlighting changed pixels in magenta.
- Admin dashboard for "Accept New Baseline" or "Reject Visual Regression".

---

## 8. Complex Real-World Browser Automation Scenarios

The following table illustrates how the evolved OpenAutomate architecture deterministically handles complex, non-linear real-world situations:

| Real-World Scenario | Why Traditional Runners Fail | Evolved OpenAutomate Resolution Architecture |
| :--- | :--- | :--- |
| **OneTrust / Cookie Consent Modal** | Appears randomly based on cache/IP. Click on page fails because modal intercepts pointer events. | **Global Event Handler** registers `page.addLocatorHandler("#onetrust-accept-btn")`. Playwright automatically intercepts and dismisses it out-of-band before any blocked step. |
| **New Tab / SSO OAuth Popup** | Link opens `target="_blank"`. Runner stays on parent tab and locator fails with element not found. | **Dialog & Tab Engine** tracks `context.onPage(...)`, auto-registers child tab in session registry, and executes `SWITCH_TO_TAB` or handles OAuth popup. |
| **Session Timeout During Long Suite** | Suite running for 40 minutes experiences cookie expiration. Next step fails with redirect to login. | **Event Handler** detects login URL redirect (`URL_MATCHES: /login`), executes recovery component `comp-auth-login`, and resumes workflow. |
| **Transient Cloud Microservice 503** | Save button returns 503 for 1.2 seconds while container scales. | **Recovery Engine** verifies action idempotency (`STATE_GUARDED`), re-evaluates locator, applies exponential backoff (1s, 2s), and succeeds. |
| **Dataset-Dependent Multi-Step Modal** | For international users, an extra "Customs Tax ID" modal appears; for domestic users, it never appears. | **Condition Engine** evaluates `IF (ELEMENT_VISIBLE: modal-tax-id) THEN (fill tax ID) ELSE (continue)`. Zero false-positive failures. |
| **Native JavaScript `window.confirm`** | Application prompts "Are you sure you want to delete?". Unhandled dialog causes browser thread to freeze. | **Dialog Listener** catches `confirm` event, logs the prompt text, applies configured policy (`DISMISS` or `ACCEPT`), and records screenshot. |
| **Infinite Scroll & Virtualized Lists** | DOM only contains 10 elements at a time. Searching for 50th item fails. | New Action: `SCROLL_TO_ELEMENT_SEARCH` repeatedly scrolls and checks DOM until target element attaches. |

---

## 9. Revised Phased Roadmap (Evolution Phase-1 to Evolution Phase-5)

To maximize business value while controlling architectural risk, the roadmap is organized into five dependency-ordered Evolution Phases.

```
+-------------------------------------------------------------------------------------------------------------+
|                                  OPENAUTOMATE EVOLUTION ROADMAP                                             |
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-1: Execution Reliability Foundation & State-Aware Synchronization                           |
| (Intelligent Waits, Native Dialogs, Out-of-band Locator Handlers, Idempotent Step Retries, Failure Taxonomy)|
+-------------------------------------------------------------------------------------------------------------+
                                                       |
                                                       v
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-2: Visual Workflow Authoring, AST Engine & Reusable Components                             |
| (Composite Step Tree, IF/ELSE Blocks, Stack-based Reusable Components, Row-Isolated Data-Driven Execution)  |
+-------------------------------------------------------------------------------------------------------------+
                                                       |
                                                       v
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-3: Advanced Browser Topology & Environment Interception                                     |
| (Multi-Tab / Window Management, Iframe / Shadow DOM Piercing, Network Mocking, File Upload / Download)      |
+-------------------------------------------------------------------------------------------------------------+
                                                       |
                                                       v
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-4: Multi-Tier Verification (API, Database & Visual Regression)                              |
| (Chained REST API Keywords, JDBC Database Assertions, Screenshot Pixel Diffing with Baseline Approval)      |
+-------------------------------------------------------------------------------------------------------------+
                                                       |
                                                       v
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-5: Autonomous Intelligence, AI Heuristic Healing & Predictive Analytics                     |
| (Audited AI Locator Healing, Machine-Learning Flake Detection, Natural-Language Intent Translation)         |
+-------------------------------------------------------------------------------------------------------------+
```

---

### Evolution Phase-1: Execution Reliability Foundation & State-Aware Synchronization
* **Objective**: Eliminate the top 80% of transient test flakes in existing recorded and authored test cases without requiring users to rewrite workflows.
* **Core Deliverables**:
  1. **Intelligent Wait Engine**: Add `WAIT_FOR_ELEMENT_STATE` (visible, attached, detached, hidden, enabled), `WAIT_FOR_URL`, `WAIT_FOR_NETWORK_IDLE`.
  2. **Native Dialog Interceptor**: `BrowserDialogManager` handling `alert`, `confirm`, and `prompt` via `page.onDialog`.
  3. **Playwright `addLocatorHandler` Integration**: Out-of-band DOM modal dismissal for cookie banners and notification popups.
  4. **State-Guarded Step Retry Engine**: Bounded retry mechanism ($N \le 2$) strictly restricted to `IDEMPOTENT_SAFE` and `STATE_GUARDED` actions.
  5. **Standardized Failure Classification Model**: Explicit taxonomy (`LOCATOR_NOT_FOUND`, `ACTION_TIMEOUT`, `ASSERTION_FAILED`, `SECURITY`, `INTERCEPTED`, `APPLICATION_ERROR`).
  6. **Evidence Capture Enhancements**: Pre- and post-recovery screenshots attached to execution progress events.
* **Estimated Complexity**: Medium.
* **Architectural Risk**: Low.

---

### Evolution Phase-2: Visual Workflow Authoring, AST Engine & Reusable Components
* **Objective**: Provide visual control flow and reusable test architectures without forcing users to write Java or Groovy code.
* **Core Deliverables**:
  1. **Composite Step Model (`schemaVersion: "2.0"`)**: Support `ACTION`, `CONDITION_BLOCK` (`thenSteps` / `elseSteps`), `TRY_RECOVER_BLOCK`, `COMPONENT_CALL`.
  2. **Expression & Condition Evaluator**: Runtime evaluation of DOM conditions, regex patterns, and variable booleans.
  3. **Reusable Test Components Engine**: `<projectId>/components/<id>.yaml` with typed inputs, outputs, and isolated stack frames.
  4. **Advanced Data-Driven Engine**: Row-level failure isolation (`CONTINUE_ON_ROW_FAILURE`), row retries, and data-bound artifact grouping.
  5. **React Visual Workflow Editor**: Tree-based step editor supporting nested indentation, collapse/expand blocks, and visual branching.
* **Estimated Complexity**: High.
* **Architectural Risk**: Medium (requires clean forward migration of Schema 1.0 test cases).

---

### Evolution Phase-3: Advanced Browser Topology & Environment Interception
* **Objective**: Enable automation of complex multi-window, cross-domain, and framed web applications.
* **Core Deliverables**:
  1. **Multi-Tab & Window Manager**: Automatic child page tracking, tab switching by title/URL regex, and popup isolation.
  2. **Iframe & Shadow DOM Piercing**: Recursive frame locator resolution and Shadow root piercing syntax (`>>`).
  3. **File Upload & Download Manager**: Streamed file uploads from central storage and Playwright `page.waitForDownload()` validation.
  4. **Declarative Network Interception**: `MOCK_NETWORK_RESPONSE` and network request assertion keywords.
  5. **Browser Permissions & Geolocation Configuration**: Emulate geolocation, notifications, camera/microphone permissions per context.
* **Estimated Complexity**: High.
* **Architectural Risk**: Low (well-supported natively by Playwright).

---

### Evolution Phase-4: Multi-Tier Verification (API, Database & Visual Regression)
* **Objective**: Expand OpenAutomate from a pure UI automation tool into an end-to-end integration and quality validation platform.
* **Core Deliverables**:
  1. **API Testing Keyword Engine**: HTTP requests (GET, POST, PUT, DELETE, PATCH), header management, JSONPath response extraction.
  2. **Unified API + UI Workflows**: Extract auth token via API call and inject into browser cookie/localStorage before UI steps.
  3. **Database Assertion Engine**: JDBC connectivity to PostgreSQL, MySQL, Oracle, SQL Server; execute query; assert row values; test data cleanup.
  4. **Visual Regression Engine**: Pixel-by-pixel screenshot comparison with configurable mismatch tolerance and Control Plane baseline approval UI.
  5. **Performance Testing Integration (k6)**: Export OpenAutomate workflow definitions into k6 execution scripts for load generation.
* **Estimated Complexity**: High.
* **Architectural Risk**: Medium.

---

### Evolution Phase-5: Autonomous Intelligence, AI Heuristic Healing & Predictive Analytics
* **Objective**: Leverage AI to dramatically reduce test maintenance overhead and diagnose failures automatically.
* **Core Deliverables**:
  1. **Self-Healing Locator Engine**: When all priority locators fail, AI analyzes DOM snapshot, ranks candidate elements by semantic similarity, and evaluates a confidence score ($0.0 - 1.0$).
  2. **Strict Approval & Audit Workflow**: Self-healed locators are flagged as `HEALED_UNVERIFIED` and require human approval in the Admin Console before updating repository YAML definitions.
  3. **AI Root-Cause Diagnostics**: Automated natural-language explanation of test failures based on Playwright trace, DOM diff, and console logs.
  4. **Flaky-Test Detection & Quarantine**: Statistical analysis across historical runs to identify flaky steps and quarantine tests from release gates.
* **Estimated Complexity**: Very High.
* **Architectural Risk**: High (strict safeguards required to prevent false-positive masking).

---

## 10. Dependencies, Cross-Cutting Impacts & Implementation Priorities

```
[ Phase-1: Reliability & Waits ]
       │
       ├────────────────────────────────────────┐
       ▼                                        ▼
[ Phase-2: AST Workflow & Components ]   [ Phase-3: Multi-Tab & Network ]
       │                                        │
       └──────────────────┬─────────────────────┘
                          ▼
             [ Phase-4: API, DB & Visual ]
                          │
                          ▼
             [ Phase-5: AI Healing & Flake ]
```

### Critical Dependency Rules:
1. **Phase-2 requires Phase-1**: You cannot build visual IF/ELSE blocks before the underlying `ConditionEvaluator` and `WaitEngine` exist.
2. **Phase-4 requires Phase-2**: Chaining API calls to UI steps requires the variable scoping and component architecture introduced in Phase-2.
3. **Phase-5 requires Phase-1 & Phase-2**: AI self-healing must operate within the failure classification and recovery boundaries established in Phases 1 and 2.

---

## 11. Technical Risks, Failure Modes & Mitigation Strategies

| Risk Category | Technical Failure Mode | Architectural Severity | Mitigation Strategy |
| :--- | :--- | :---: | :--- |
| **Recovery Loops** | Infinite recovery loops where a step repeatedly triggers a handler and retries indefinitely. | **High** | Hard cap on recovery depth (max 2 retries per step, max 3 executions per event handler). Total test timeout remains an unbreachable deadline. |
| **Side-Effect Duplication** | Retrying a payment submission or record creation action results in duplicate database entries. | **Critical** | Mandatory **Idempotency Classification**. Only `IDEMPOTENT_SAFE` and `STATE_GUARDED` actions can auto-retry. `NON_IDEMPOTENT` actions never retry without manual override. |
| **Performance Degradation** | Checking 20 popups before every step adds 30 seconds to test execution time. | **High** | Use Playwright's native out-of-band `addLocatorHandler()`. Zero DOM polling when no overlay is present. |
| **Masking Real Bugs** | Auto-dismissing error dialogs or self-healing locators hides a genuine application regression. | **Critical** | Every recovery or event handler execution is recorded as an audit event. The test outcome shows `PASSED_WITH_RECOVERY`. AI healing never replaces locators without human review. |
| **AST Complexity Overhead** | Deeply nested IF/ELSE and loop blocks create unmaintainable "spaghetti" tests. | **Medium** | Enforce a maximum nesting depth of 3 levels in the validation service (`TestCaseValidationService`). Promote modularization via Reusable Components. |

---

## 12. Backward-Compatibility & Forward-Migration Strategy

OpenAutomate currently stores test cases with `schemaVersion: "1.0"`. Preserving uninterrupted functionality for existing tests is an essential requirement.

### 12.1 Forward-Only Schema Migration
1. **Schema 1.0 Compatibility**:
   The engine will inspect `schemaVersion`:
   - If `1.0` (flat list of `TestStep`), the `ExecutionOrchestrator` wraps the steps in a root `SequentialBlock` and executes linearly. Existing test cases run without any modification!
2. **Schema 2.0 Polymorphic Deserialization**:
   Using Jackson polymorphic typing (`@JsonTypeInfo`), Jackson cleanly parses both legacy flat steps and modern composite block steps:
   ```java
   @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type", defaultImpl = ActionStep.class)
   @JsonSubTypes({
       @JsonSubTypes.Type(value = ActionStep.class, name = "ACTION"),
       @JsonSubTypes.Type(value = ConditionBlockStep.class, name = "CONDITION_BLOCK"),
       @JsonSubTypes.Type(value = TryRecoverBlockStep.class, name = "TRY_RECOVER_BLOCK"),
       @JsonSubTypes.Type(value = ComponentCallStep.class, name = "COMPONENT_CALL")
   })
   public abstract class AbstractTestStep { ... }
   ```

---

## 13. Future Architectural Scalability (Worker vs. Control Plane)

### 13.1 Telemetry Protocol Scalability
- **Current**: Workers report progress via HTTP JSON REST (`POST /api/v1/grid/workers/{id}/assignments/{id}/progress`).
- **Phase-3+ Scale Recommendation**: For high-frequency step events and nested loop iterations, evaluate upgrading the worker-to-control-plane telemetry channel to **HTTP/2 Streaming** or **gRPC / WebSocket**. This eliminates HTTP request-header overhead and allows bidirectional real-time control (e.g. instant pause/resume from the web UI).

### 13.2 Distributed Multi-Node Worker Fleets
The worker daemon architecture created in Milestone 11 is already container-native and stateless.
- As execution demand grows, worker containers can be deployed across a Kubernetes cluster or multiple VM hosts.
- The PostgreSQL `SKIP LOCKED` decentralized queue will naturally scale across 100+ concurrent worker nodes without code changes.

---

## 14. Open Architectural & Product Decisions

The following architectural decisions require review and stakeholder approval before implementation commences:

1. **Schema Versioning Strategy**:
   - *Option A (Recommended)*: Transition test cases to `schemaVersion: "2.0"` using Jackson polymorphic step blocks, while maintaining a non-destructive runtime adapter for `schemaVersion: "1.0"`.
   - *Option B*: Keep `TestStep` flat and represent IF/ELSE using virtual steps (e.g., `START_IF`, `END_IF`), similar to older testing tools. *(Rejected as brittle and prone to unbalanced blocks).*
2. **Reusable Component Storage Model**:
   - *Option A (Recommended)*: Store reusable components in a dedicated project directory (`<projectId>/components/<id>.yaml`) with strict input/output interface contracts.
   - *Option B*: Treat any existing test case as callable as a sub-routine (`CALL_TEST_CASE`).
3. **Event Handler Failure Policy**:
   - If an event handler fails to dismiss a modal within its timeout budget, should the entire test fail immediately, or should the engine attempt to continue with the next handler? *(Recommendation: Fail-fast if handler fails to prevent cascading timeouts).*
4. **Visual Regression Storage Tier**:
   - Should baseline images be stored inside the Git workspace alongside test definitions, or in the centralized persistent artifact directory (`/data/open-automate/artifacts/baselines`)? *(Recommendation: Persistent artifact directory to avoid bloating Git repos with large binary PNGs).*

---

## 15. Immediate Recommended Next Steps

1. **Formal Approval of Roadmap**: Review and align on the five Evolution Phases and architectural decisions.
2. **Authorize Evolution Phase-1 Specification**:
   - Produce detailed technical design for `WaitEngine`, `BrowserDialogManager`, and `page.addLocatorHandler` integration.
   - Design the `ActionIdempotency` enum and failure classification taxonomy in `execution-core`.
   - Create automated test harness validating modal dismissal and native dialog handling under simulated latency.


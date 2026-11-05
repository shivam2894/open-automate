# OpenAutomate — Future Evolution Roadmap: Intelligent Test Execution & Advanced Automation

**Document Version**: 1.1.0-PROPOSAL  
**Author**: Principal Distributed Systems Architect & Lead Automation Engineer  
**Date**: November 5, 2026 (Updated from November 4, 2026)  
**Status**: Architecture Review & Strategic Planning Document  
**Target Repository**: `open-automate` (Spring Boot 3.3.5, Playwright 1.48.0, PostgreSQL 16/18, React 18)  

---

## Revision History

| Version | Date | Author | Summary of Changes |
| :--- | :--- | :--- | :--- |
| **1.0.0-PROPOSAL** | November 4, 2026 | Principal Distributed Systems Architect | Initial strategic evolution blueprint proposing Runtime Intelligence Layer, composite AST, and five evolution phases. |
| **1.1.0-PROPOSAL** | November 5, 2026 | Principal Distributed Systems Architect | **Architectural Review Corrections**: Incorporated independent Event Handler Engine design, semantic action idempotency & side-effect classification, explicit passed `ExecutionContext` with Playwright Java thread-affinity guarantees, prioritized Intelligent Wait Engine, decoupled primary execution outcome from recovery metadata, realistic browser communication protocols, grounded worker scalability and flakiness reduction metrics, bounded execution lifecycle and cancellation propagation, and resolved architectural decisions 1–4. |

---

## Table of Contents
1. [Executive Summary](#1-executive-summary)
2. [Architecture Review Corrections](#2-architecture-review-corrections)
3. [Product Vision: From Linear Playback to Intelligent Orchestration](#3-product-vision-from-linear-playback-to-intelligent-orchestration)
4. [Current Architecture & Capability Assessment](#4-current-architecture--capability-assessment)
5. [Existing Capabilities vs. Proposed Capabilities](#5-existing-capabilities-vs-proposed-capabilities)
6. [Target Execution Architecture: Runtime Intelligence Layer & Worker Autonomy](#6-target-execution-architecture-runtime-intelligence-layer--worker-autonomy)
   - 6.1 [Worker-Local Orchestration Rationale](#61-worker-local-orchestration-rationale)
   - 6.2 [Layered Execution Architecture Diagram](#62-layered-execution-architecture-diagram)
   - 6.3 [Explicit Passed ExecutionContext Architecture](#63-explicit-passed-executioncontext-architecture)
   - 6.4 [Execution Context Isolation & Resource Scoping Matrix](#64-execution-context-isolation--resource-scoping-matrix)
   - 6.5 [Execution Lifecycle, Cancellation & Bounded Resource Limits](#65-execution-lifecycle-cancellation--bounded-resource-limits)
7. [Detailed Engine Specifications](#7-detailed-engine-specifications)
   - 7.1 [Independent OpenAutomate Event Handler Engine](#71-independent-openautomate-event-handler-engine)
   - 7.2 [Native Browser Dialog & Multi-Tab/Popup Engine](#72-native-browser-dialog--multi-tabpopup-engine)
   - 7.3 [Prioritized Intelligent Wait & Synchronization Engine](#73-prioritized-intelligent-wait--synchronization-engine)
   - 7.4 [Action Idempotency, Side-Effect Classification & Bounded Recovery Engine](#74-action-idempotency-side-effect-classification--bounded-recovery-engine)
   - 7.5 [Execution Outcome Model & Recovery Observability](#75-execution-outcome-model--recovery-observability)
   - 7.6 [Conditional Execution Engine](#76-conditional-execution-engine)
   - 7.7 [Visual Workflow & Composite AST Step Model](#77-visual-workflow--composite-ast-step-model)
   - 7.8 [Reusable Test Components & Scoped Execution Frames](#78-reusable-test-components--scoped-execution-frames)
   - 7.9 [Advanced Data-Driven Execution & Row-Level Isolation](#79-advanced-data-driven-execution--row-level-isolation)
8. [Complex Real-World Browser Automation Scenarios](#8-complex-real-world-browser-automation-scenarios)
9. [Revised Phased Roadmap (Evolution Phase-1 to Evolution Phase-5)](#9-revised-phased-roadmap-evolution-phase-1-to-evolution-phase-5)
10. [Dependencies, Cross-Cutting Impacts & Implementation Priorities](#10-dependencies-cross-cutting-impacts--implementation-priorities)
11. [Technical Risks, Failure Modes & Mitigation Strategies](#11-technical-risks-failure-modes--mitigation-strategies)
12. [Backward-Compatibility & Forward-Migration Strategy](#12-backward-compatibility--forward-migration-strategy)
13. [Future Architectural Scalability (Worker vs. Control Plane)](#13-future-architectural-scalability-worker-vs-control-plane)
14. [Resolved & Open Architectural Decisions](#14-resolved--open-architectural-decisions)
15. [Measurable Validation Objectives & Immediate Next Steps](#15-measurable-validation-objectives--immediate-next-steps)

---

## 1. Executive Summary

OpenAutomate has established its foundational core across Stages 0 through 11:
- **Milestones 0–8**: Application foundation, multi-locator priority cascade (8 strategies), visual step authoring, offline validation, JGit-backed declarative YAML definitions with concurrent branch locking, PostgreSQL 16+ operational persistence with zero dual-writes, centralized SHA-256 streaming artifact storage, and enterprise RBAC/CSRF security.
- **Milestones 9–10**: Multi-worker parallel test suite execution, monotonic lease recovery fencing, PostgreSQL advisory locks for clustered High-Availability Control Plane leader election, and time-triggered persistent suite scheduling.
- **Milestone 11 (Completed & Verified)**: Decentralized distributed execution grid (`openautomate-worker.jar`), PostgreSQL `SKIP LOCKED` worker job dispatch queue, headless cross-browser runners (Chromium, Firefox, WebKit), streaming trace/screenshot upload, and cluster recovery sweeper.

While the distributed execution infrastructure is mature, resilient, and horizontally scalable, **test execution semantics remain strictly linear**. A test case currently executes as an unbranching sequence of discrete steps. If a cookie consent banner, promotional modal, authentication redirect, or dynamic DOM hydration delay intervenes, execution fails immediately, resulting in false-positive test flakes.

This blueprint defines the architectural strategy to transition OpenAutomate from a deterministic linear runner into an **intelligent, state-aware automation orchestrator**. Operating locally within the standalone worker runtime, the **Runtime Intelligence Layer** introduces:
1. An independent **Event Handler Engine** that manages out-of-band overlay interception (`page.addLocatorHandler()`), lifecycle scoping, conflict resolution, and execution quotas.
2. A **Prioritized Intelligent Wait Engine** that complements Playwright auto-waiting with explicit element-state, navigation, and state-synchronization guards.
3. A **Semantic Action Idempotency & Bounded Recovery Engine** that evaluates step intent and potential backend side effects before authorizing retries.
4. An **Explicitly Passed ExecutionContext** with scoped stack frames respecting Playwright Java thread-affinity constraints.
5. A clean separation between **Primary Execution Outcome** (`PASSED`, `FAILED`, `ABORTED`) and **Recovery/Quality Metadata**.
6. A **Composite AST Step Model (`schemaVersion: "2.0"`)** for visual branching, loops, and reusable parameterized components (`<projectId>/components/<id>.yaml`).

Implementation is organized across **five dependency-ordered Evolution Phases**, with Phase-1 establishing the execution reliability foundation and minimal context plumbing before introducing complex visual AST authoring in Phase-2.

---

## 2. Architecture Review Corrections

Following formal architectural review of Version 1.0.0, this section summarizes the key design adjustments and technical corrections integrated into Version 1.1.0:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               ARCHITECTURAL REVIEW CORRECTION MATRIX                                  │
├───────────────────────────────┬───────────────────────────────────┬────────────────────────────────────┤
│ Topic                         │ Version 1.0.0 Limitation          │ Version 1.1.0 Corrected Design      │
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 1. Event Handler Engine       │ Equated addLocatorHandler() with   │ Independent engine for lifecycle,  │
│                               │ the entire event handling engine. │ scope, priority, quota & audits.   │
│                               │ Treated it as universal listener. │ addLocatorHandler is one driver API│
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 2. Action Idempotency         │ Categorization based solely on    │ Classification based on action type│
│    & Recovery Safety          │ action name; treated DOM/URL hash │ + configured behavior + effects.   │
│                               │ as proof of zero side-effects.    │ State hash is supporting only.     │
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 3. ExecutionContext Model     │ Recommended ThreadLocal-based     │ Explicitly passed ExecutionContext │
│                               │ ExecutionContextStack.            │ with scoped StackFrames; respects  │
│                               │                                   │ Playwright Java thread affinity.   │
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 4. Intelligent Wait Engine    │ Over-emphasized network idle as a │ Strict 5-tier priority: Element    │
│                               │ universal synchronization step.   │ state > URL > Text > Response >    │
│                               │                                   │ Network idle (with limitations).   │
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 5. Execution Outcome Model    │ Proposed PASSED_WITH_RECOVERY as  │ Decoupled primary outcome (PASSED) │
│                               │ a primary execution status.       │ from quality/recovery metadata     │
│                               │                                   │ (recoveryOccurred, retryCount).    │
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 6. Technical & Scale Claims   │ Claimed all browsers use CDP;     │ Accurately documented protocols    │
│                               │ unverified 80% flake reduction;   │ (CDP, Juggler, WebKit Inspector);  │
│                               │ guaranteed 100+ DB worker scale.  │ empirical load-test prerequisites. │
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 7. Lifecycle & Cancellation   │ Undefined cancellation within     │ Bounded execution limits & cancel- │
│                               │ recovery loops & handlers.        │ lation tokens wired to all engines.│
├───────────────────────────────┼───────────────────────────────────┼────────────────────────────────────┤
│ 8. Architectural Decisions    │ Four open decisions unresolved.   │ Recommended Options A, A, Config-  │
│                               │                                   │ urable, and Hybrid for 1 to 4.     │
└───────────────────────────────┴───────────────────────────────────┴────────────────────────────────────┘
```

---

## 3. Product Vision: From Linear Playback to Intelligent Orchestration

### 3.1 The Reality of Modern Web Applications
Modern Single Page Applications (React, Angular, Vue, Next.js) and enterprise software systems (Salesforce, SAP, ServiceNow) exhibit non-deterministic runtime behaviors:
1. **Asynchronous Interstitial Overlays**: Cookie-consent banners (OneTrust, Cookiebot), promotional modals, NPS feedback prompts, and GDPR notices appear asynchronously based on IP, user-agent heuristics, or dataset variations.
2. **Session & Security Challenges**: SSO/OAuth redirects, session timeout dialogs, and token re-auth prompts interrupt execution flows.
3. **Dynamic Render Latencies**: Asynchronous micro-frontends, skeleton loaders, and virtualized tables attach elements to the DOM before they become actionable.
4. **Conditional Business Flows**: Inputting enterprise or cross-border dataset rows frequently triggers secondary verification screens, tax ID modals, or multi-step approval dialogs absent in baseline happy-path flows.

### 3.2 The OpenAutomate Mental Model Shift

```
[ Traditional Linear Runner (Current OpenAutomate) ]
Step 1: OPEN_URL ──> Step 2: CLICK (Submit) ──> [ UNEXPECTED OVERLAY ] ──> Playwright Timeout ──> CRASH (Failed)

[ Intelligent Orchestration Engine (Target Evolution) ]
Step 1: OPEN_URL ──> Step 2: CLICK (Submit) ──> [ OVERLAY INTERCEPTS ACTION ]
                                                           │
                               ┌───────────────────────────┴───────────────────────────┐
                               ▼                                                       ▼
                [ Event Handler Engine ]                                    [ Wait / Recovery Engine ]
                - Evaluates Scoped Handlers (Project > Suite > Test)        - Evaluates Action Idempotency Class
                - Resolves Priority & Conflict Rules                       - Checks Semantic Preconditions
                - Executes Bounded Handler Callback                        - Inspects Cancellation & Deadline
                - Emits EVENT_HANDLER_TRIGGERED Audit                      - Executes Bounded Safe Retry
                               │                                                       │
                               └───────────────────────────┬───────────────────────────┘
                                                           ▼
                                            Step 2: CLICK (Completed Successfully!)
                                            Primary Status: PASSED (Metadata: recoveryOccurred=true)
```

The system transitions from **blind linear execution** to **context-aware execution**:
- Evaluating page and application state before mutating actions.
- Automatically intercepting known transient interruptions out-of-band via registered handlers.
- Distinguishing genuine application regressions from environmental automation artifacts.
- Never masking real software bugs beneath uncontrolled or non-idempotent retry loops.

---

## 4. Current Architecture & Capability Assessment

To ground architectural recommendations in concrete facts, the active OpenAutomate codebase was audited:

### 4.1 Execution Core (`execution-core`)
- **`ActionType.java`**: Implements exactly 8 action types:
  - Navigation: `OPEN_URL`
  - Interaction: `CLICK`, `SET_TEXT`, `CLEAR_TEXT`, `SELECT_OPTION`, `PRESS_KEY`
  - Assertion: `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`
- **`TestStep.java`**: Purely linear, flat entity:
  - Fields: `id`, `name`, `action`, `objectId`, `parameters` (`Map<String, Object>`).
  - Lacks hierarchical structure (no child steps, no branch containers, no recovery blocks).
- **`StepExecutor.java`**: Executes a single step against a Playwright `Page`.
  - Enforces hardcoded step timeout budget (`timeoutMs`).
  - Catches Playwright errors and throws `AssertionFailureException`, `LocatorResolutionException`, or generic `Exception`.
  - Captures `StepFailureDetails` categorized into `ASSERTION_FAILED`, `LOCATOR_RESOLUTION_FAILED`, `SECURITY`, or `ERROR`.
- **`PlaywrightLocatorResolver.java`**: Resolves `TestObject` using 8 strategies in ascending priority order:
  - Strategies: `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`.
  - Validates element attachment (`WaitForSelectorState.ATTACHED`) and uniqueness (`count == 1`).
  - Divides overall timeout budget across enabled candidate locators.
- **`VariableInterpolator.java`**: Single-pass regex substitution for `${variableName}` tokens from dataset rows, enforcing privacy masking for passwords and tokens.

### 4.2 Standalone Worker Daemon (`worker`)
- **`RemoteExecutionRunner.java`**:
  - Manages browser lifecycle: launches `Playwright.create()`, browser, single browser context (`browser.newContext()`), and single page (`context.newPage()`).
  - Iterates over `stepDtos` in a linear loop:
    ```java
    for (int i = 0; i < stepDtos.size(); i++) { ... }
    ```
  - Halts execution immediately upon first step failure (`hadFailure = true; break;`), marking all remaining steps as `SKIPPED`.
  - Captures console messages up to 1,000 lines via `page.onConsoleMessage()`.
  - Collects Playwright `trace.zip` and captures failure screenshots.
  - Streams HTTP progress telemetry (`reportAssignmentProgress`) to the Control Plane.
- **`WorkerLifecycleManager.java`**:
  - Scans and detects installed Playwright browser binaries (Chromium, Firefox, WebKit) via `WorkerCapabilityDetector`.
  - Polls Control Plane for assignments, handles heartbeats, and processes cancellation signals.

### 4.3 Control Plane Backend (`backend`)
- **`TestCase.java`**: Represents declarative YAML test definitions on disk (`schemaVersion: "1.0"`).
- **`DataProviderConfig.java`**: Manages dataset linkages (`datasetId`, `mappingId`, `mappingOverrides`).
- **`ExecutionDispatchService.java`**: Assembles `ExecutionAssignmentPackage` and dispatches execution tasks to workers via PostgreSQL `SKIP LOCKED`.
- **`GridExecutionRecoveryService.java`**: Leader-elected cluster recovery sweeper that re-enqueues abandoned tasks when `claim_expires_at < clock_timestamp()`.

### 4.4 Frontend Web Console (`frontend`)
- **`TestCaseEditor.tsx`**: Visual table for ordering flat steps (Move Up / Move Down / Reorder).
- Lacks hierarchical tree rendering, nested block indentation, or conditional visualization.

---

## 5. Existing Capabilities vs. Proposed Capabilities

The table below catalogs current implementation status against target capabilities, distinguishing existing foundations, proposed designs, and deferred features:

| Automation Capability | Current Status | Active Components / References | Gap / Proposed Enhancement |
| :--- | :---: | :--- | :--- |
| **Linear Step Execution** | **Implemented** | `StepExecutor.java`, `RemoteExecutionRunner.java` | Established baseline; strictly linear. |
| **Multi-Locator Cascade** | **Implemented** | `PlaywrightLocatorResolver.java` (8 strategies) | Operational heuristic cascade. |
| **Basic Assertions** | **Implemented** | `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS` | Limited to 3 actions; lacks numeric, attribute, regex, or negative assertions. |
| **Token Variable Substitution**| **Implemented** | `VariableInterpolator.java` | Flat `${var}` regex; lacks expression logic or runtime variable assignment. |
| **Failure Screenshot & Trace** | **Implemented** | `RemoteExecutionRunner.java` | Playwright `trace.zip` and failure screenshots captured and streamed. |
| **Event Handler Engine** | **Proposed (Phase 1)** | None | Dedicated engine for out-of-band overlay handling, scope resolution, quotas, and audits. |
| **Native Dialog Handling** | **Proposed (Phase 1)** | Playwright default auto-dismiss/hang | Explicit `page.onDialog` listener with configurable accept/dismiss policies. |
| **Prioritized Intelligent Waits** | **Proposed (Phase 1)** | Built-in actionability auto-wait | 5-tier synchronization (Element > URL > Text > Response > Network Idle). |
| **Semantic Action Recovery** | **Proposed (Phase 1)** | Immediate halt on first step failure | Idempotency classes (`SAFE`, `GUARDED`, `NON_IDEMPOTENT`) + per-step safety policies. |
| **Decoupled Outcome Metadata** | **Proposed (Phase 1)** | Single `status` enum (`ExecutionStatus`) | Primary status (`PASSED`) decoupled from recovery metadata (`recoveryOccurred`). |
| **Explicit ExecutionContext** | **Proposed (Phase 1)** | Parameter passing across methods | Explicitly passed context with scoped frames; respects Playwright thread affinity. |
| **Composite AST Step Model** | **Proposed (Phase 2)** | Flat `TestStep.java` (`schemaVersion: "1.0"`) | Hierarchical composite AST (`schemaVersion: "2.0"`): IF/ELSE, TRY/RECOVER, LOOPS. |
| **Reusable Test Components** | **Proposed (Phase 2)** | Siloed standalone test cases | Parameterized sub-routines (`<projectId>/components/<id>.yaml`) with scoped frames. |
| **Data-Driven Row Isolation** | **Proposed (Phase 2)** | Iteration loop aborts on row error | Row-level policies (`CONTINUE_ON_ROW_FAILURE`), row retries, iteration-bound artifacts. |
| **Multi-Tab / Popup Support** | **Proposed (Phase 3)** | Runner binds strictly to initial `newPage()` | Multi-page registry, popup listeners (`context.onPage`), tab switching keywords. |
| **Iframe & Shadow DOM** | **Proposed (Phase 3)** | Playwright native locator piercing only | Object Repository frame awareness, `SWITCH_TO_FRAME`, and `>>` piercing syntax. |
| **Network Mocking & Route** | **Proposed (Phase 3)** | None | Declarative Playwright `page.route()` interception for stubbed responses. |
| **API & Database Testing** | **Proposed (Phase 4)** | None (Pure UI runner) | Integrated HTTP client keyword engine and JDBC query assertion steps. |
| **Visual Regression Engine** | **Proposed (Phase 4)** | None | Hybrid storage: binary PNGs in artifact storage, baseline metadata in Git. |
| **AI Heuristic Healing** | **Proposed (Phase 5)** | Heuristic cascade only | AI semantic DOM ranking, `HEALED_UNVERIFIED` state, and human approval workflow. |

---

## 6. Target Execution Architecture: Runtime Intelligence Layer & Worker Autonomy

### 6.1 Worker-Local Orchestration Rationale
> [!IMPORTANT]
> **Core Architectural Principle**: The Runtime Intelligence Layer **MUST reside within `execution-core` and execute locally inside the worker JVM (`openautomate-worker.jar`)**, rather than being partitioned across remote Control Plane HTTP endpoints.

**Technical Justifications**:
1. **Low-Latency Driver Responsiveness**: Playwright communicates with browser processes via local sockets:
   - **Chromium**: Chrome DevTools Protocol (CDP) over local WebSocket.
   - **Firefox**: Mozilla internal driver protocol (Juggler / Firefox CDP implementation).
   - **WebKit**: WebKit Inspector Protocol over local pipe/socket.
   Evaluating dynamic DOM conditions, handling native dialogs, and reacting to overlays over remote network HTTP calls to the Control Plane would introduce non-deterministic network latency (illustratively 20ms–50ms+ per round-trip depending on infrastructure). This would cause race conditions with rapidly updating single-page applications.
2. **Worker Autonomy & Determinism**: When a worker claims an `ExecutionAssignmentPackage`, it holds all required test definitions, object locators, dataset rows, and configuration. It executes autonomously to completion without depending on synchronous Control Plane availability.
3. **Reduced System Coupling**: Control Plane crashes, database failovers, or network blips do not abort active test execution. The worker completes its run, buffers artifacts locally, and streams results once connectivity stabilizes.
4. **Clean Operational Separation**: The Control Plane owns durable persistence (PostgreSQL), Git versioning (JGit), scheduling, RBAC, and reporting. The worker owns the browser lifecycle, execution intelligence, and evidence generation.

### 6.2 Layered Execution Architecture Diagram

```
+----------------------------------------------------------------------------------------------------+
|                                    OPENAUTOMATE CONTROL PLANE                                      |
|  - Git Workspaces (JGit)      - Queue Dispatcher (SKIP LOCKED)   - Central Artifact Storage        |
|  - PostgreSQL Metadata Repo   - Cluster Scheduler Leader          - React Web Management Console   |
+----------------------------------------------------------------------------------------------------+
                                                  │
                                                  │ ExecutionAssignmentPackage (JSON)
                                                  │ Streaming Artifacts & Final Result
                                                  ▼
+----------------------------------------------------------------------------------------------------+
|                          OPENAUTOMATE WORKER RUNTIME (Worker Daemon JVM)                           |
|                                                                                                    |
|  ┌──────────────────────────────────────────────────────────────────────────────────────────────┐  |
|  │                                  EXECUTION ORCHESTRATOR                                      │  |
|  │  - AST Step Tree Traversal         - Scoped ExecutionFrames        - Deadline & Cancellation │  |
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
|  │  │   Wait Engine   │  │  Recovery Engine  │  │    │  │ Playwright addLocatorHandler        │  │  |
|  │  └─────────────────┘  └───────────────────┘  │    │  │ (Underlying Execution Mechanism)    │  │  |
|  │  ┌─────────────────┐  ┌───────────────────┐  │    │  └────────────────────────────────────┘  │  |
|  │  │Assertion Engine │  │ Failure Classifier│  │    │                                          │  |
|  │  └─────────────────┘  └───────────────────┘  │    │  Browser Protocol Drivers:               │  |
|  │  ┌─────────────────┐  ┌───────────────────┐  │    │  [ Chromium: CDP ]                       │  |
|  │  │ Component Engine│  │    Data Engine    │  │    │  [ Firefox: Juggler / CDP ]              │  |
|  │  └─────────────────┘  └───────────────────┘  │    │  [ WebKit: WebKit Inspector Protocol ]   │  |
|  └──────────────────────────────────────────────┘    └──────────────────────────────────────────┘  |
|                                                 │                                                  |
|                                                 ▼                                                  |
|  ┌──────────────────────────────────────────────────────────────────────────────────────────────┐  |
|  │                              TELEMETRY & EVIDENCE STREAMER                                   │  |
|  │  - Hierarchical Progress Telemetry (1.2.1)    - Pre/Post Recovery Screenshots                │  |
|  │  - Sanitized Console Logs (1000 lines)        - Streaming Playwright trace.zip               │  |
|  └──────────────────────────────────────────────────────────────────────────────────────────────┘  |
+----------------------------------------------------------------------------------------------------+
```

### 6.3 Explicit Passed ExecutionContext Architecture

#### Architectural Rejection of ThreadLocal as Primary Foundation
Version 1.0.0 suggested a ThreadLocal-based `ExecutionContextStack`. This architectural review formally revises that approach:
- **ThreadLocal Pitfalls**:
  - Asynchronous event callbacks (such as `page.onDialog`, `context.onPage`, or timeout watchdogs) may execute on worker pool threads distinct from the primary test thread, losing ThreadLocal context.
  - Passing execution state across execution boundaries, nested component calls, or future multi-page parallel tasks causes context leakages or silent `NullPointerExceptions`.
  - Managing cancellation tokens, deadline watchdogs, and cleanup across thread boundaries becomes fragile.
- **Playwright Java Thread-Affinity Rules**:
  - Playwright Java objects (`Playwright`, `Browser`, `BrowserContext`, `Page`, `Locator`) are **strictly thread-affine**. Playwright enforces that all method calls on these objects occur on the thread that created the `Playwright` instance. Calling Playwright methods concurrently from multiple threads produces `PlaywrightException: Object doesn't belong to the current thread` or causes deadlock.
  - The execution context must not encourage concurrent multi-threaded access to underlying Playwright instances.

#### Proposed Design: Explicit Parameterized ExecutionContext
An explicit `ExecutionContext` object is passed down through all orchestrator and engine method signatures:

```java
public class ExecutionContext {
    private final String executionId;
    private final String projectId;
    private final Playwright playwright;
    private final Browser browser;
    private final BrowserContext browserContext;
    private final PageRegistry pageRegistry;
    private final Deque<ExecutionFrame> frameStack = new ArrayDeque<>();
    private final EventHandlerRegistry eventHandlerRegistry;
    private final TelemetryCollector telemetryCollector;
    private final EvidenceCollector evidenceCollector;
    private final CancellationToken cancellationToken;
    private final Instant executionDeadline;
    private final Map<String, Object> globalVariables = new ConcurrentHashMap<>();
    private final ExecutionQualityMetadata qualityMetadata = new ExecutionQualityMetadata();

    // Active frame provides scope-local variables and retry budgets
    public ExecutionFrame currentFrame() {
        return frameStack.peek();
    }

    public Page activePage() {
        return pageRegistry.getActivePage();
    }
}
```

#### Execution Frames (`ExecutionFrame`)
Whenever a sub-routine or block executes (e.g., a Reusable Component or Data-Driven Row Iteration), a new `ExecutionFrame` is pushed onto `frameStack`:
- Local variable bindings.
- Local step index tracking.
- Local retry and recovery budget.
- Clean destruction and variable isolation upon frame pop.

### 6.4 Execution Context Isolation & Resource Scoping Matrix

To prevent cross-test contamination and state leaks, resources adhere to strict lifecycle scopes:

| Resource | Execution-Wide | Test-Case-Wide | Component-Local | Iteration-Local |
| :--- | :---: | :---: | :---: | :---: |
| **Browser Instance** | Owned & Isolated | Shared within run | Shared | Shared |
| **BrowserContext (Cookies, Storage)**| Isolated per run | Isolated (or Shared in Suite) | Inherited from active | Isolated or Preserved |
| **Active Page & Tabs** | Managed in Registry| Managed in Registry | Operates on active page | Cleaned or Reset |
| **Variables Scope** | `global.*` variables | `test.*` variables | `local.*` frame stack | `data.*` row variables |
| **Event Handlers** | System handlers | Test-scoped handlers | Component-scoped handlers| Inherited |
| **Retry & Recovery Budgets** | Global run ceiling | Test-case budget | Component-local budget | Row-level budget |
| **Cancellation Token** | Root token | Cascaded token | Cascaded token | Cascaded token |
| **Artifacts & Traces** | `reports/exec-{id}/` | Sub-directory | Nested stack traces | `iter_{n}_trace.zip` |

### 6.5 Execution Lifecycle, Cancellation & Bounded Resource Limits

#### Cancellation Propagation
Every runtime engine (`ExecutionOrchestrator`, `EventHandlerEngine`, `WaitEngine`, `RecoveryEngine`) must actively monitor the `CancellationToken`:
1. **Pre-Step Evaluation**: Before executing any step or recovery action, verify `cancellationToken.isCancelled()` and `Instant.now().isBefore(executionDeadline)`.
2. **In-Flight Interruption**: When cancellation is requested (via UI button, timeout, or Control Plane signal), the orchestrator triggers `page.close()` and terminates browser processes cleanly.
3. **Handler Termination**: If cancellation occurs while an Event Handler or Recovery Retry is executing, the handler is aborted immediately. It must never loop or retry after cancellation.

#### Worker-Enforced Runtime Limits
To prevent runaway executions, resource exhaustion, or hanging browser processes, the worker runtime enforces hard configurable limits regardless of frontend input:

| Limit Parameter | Default Value | Hard Maximum Ceiling | Enforcement Mechanism |
| :--- | :---: | :---: | :--- |
| **Action Timeout** | 15,000 ms | 60,000 ms | Playwright action options + worker watchdog. |
| **Wait Timeout** | 10,000 ms | 60,000 ms | WaitEngine timeout parameter. |
| **Event Handler Timeout** | 5,000 ms | 15,000 ms | Bounded handler callback timer. |
| **Max Handler Executions** | 3 per handler | 10 per execution | Atomic handler invocation counter. |
| **Max Step Retries** | 2 retries | 5 retries | Step retry budget in `ExecutionFrame`. |
| **Max Recovery Depth** | 1 level | 2 levels | Rejection of nested recovery operations. |
| **Overall Execution Deadline** | 15 minutes | 60 minutes | Wall-clock deadline checked per step. |
| **Console Log Cap** | 1,000 lines | 5,000 lines | `ConsoleLogSanitizer` circular buffer. |
| **Max Trace File Size** | 100 MB | 250 MB | Playwright trace chunking / zip cap. |

---

## 7. Detailed Engine Specifications

### 7.1 Independent OpenAutomate Event Handler Engine

#### Architecture & Distinction from Underlying APIs
Version 1.0.0 suggested using Playwright’s `page.addLocatorHandler()` directly as the event handling architecture. In Version 1.1.0, OpenAutomate defines an **independent Event Handler Engine**:
- **Engine Responsibilities**:
  - Handler registration, validation, and storage.
  - Multi-level scope resolution (`Project` $\rightarrow$ `Suite` $\rightarrow$ `TestCase` $\rightarrow$ `Execution`).
  - Priority ordering and mutual exclusion.
  - Execution quotas and infinite-loop prevention.
  - Structured audit trail and evidence collection (`EVENT_HANDLER_TRIGGERED`).
  - Configurable failure policies.
- **Playwright `page.addLocatorHandler()` Role**:
  Playwright's `page.addLocatorHandler()` is **one specific execution mechanism** leveraged by the engine to dismiss blocking DOM overlays during action auto-waiting. It is not the entire engine.

#### Mechanism vs. Scenario Taxonomy
Not all application interruptions can or should be handled by `addLocatorHandler()`. The Event Handler Engine delegates each scenario to its appropriate underlying mechanism:

| Interruption Scenario | Manifestation | Appropriate Handling Mechanism |
| :--- | :--- | :--- |
| **Cookie Banner Blocking Button** | DOM overlay intercepts pointer events during click auto-waiting. | **Locator Handler** (`page.addLocatorHandler()`) |
| **Promotional Modal Over Input** | Dialog intercepts focus/text entry. | **Locator Handler** (`page.addLocatorHandler()`) |
| **Non-Blocking Error Toast / Banner**| Informational or application error banner that does not block pointer events. | **Explicit Condition / State Detection** (`ConditionEvaluator` / `WAIT_FOR_ELEMENT_STATE`) |
| **Session-Expired Redirect** | Application navigates to `/login` or auth portal unexpectedly. | **Navigation / State Detection** (`page.onURL` or URL check in Recovery Engine) |
| **JavaScript Native Alert / Confirm** | Browser-native `window.alert()` / `confirm()` freezes page thread. | **Native Dialog Listener** (`page.onDialog()`) |
| **Unexpected New Browser Tab** | Link opens `target="_blank"` or popup window. | **Context Page Listener** (`context.onPage()`) |

#### Playwright Java 1.48.0 API Details
The engine leverages verified method signatures in Playwright Java 1.48.0:
- `page.addLocatorHandler(Locator locator, Consumer<Locator> handler)`
- `page.addLocatorHandler(Locator locator, Consumer<Locator> handler, Page.AddLocatorHandlerOptions options)`
  - `options.setTimes(int times)`: Restricts execution to a bounded count.
  - `options.setNoWaitAfter(boolean noWaitAfter)`: Controls whether Playwright auto-waits after the handler finishes.
- `page.removeLocatorHandler(Locator locator)`: Unregisters handlers when leaving scope.

#### Operational Behavior & Overhead
Locator handlers do not execute with "zero overhead." Playwright checks registered handler locators whenever an action is waiting for actionability and detects an obstruction. Registering dozens of complex locators increases probe overhead during timeouts. The engine mitigates this by:
- Enforcing tight handler budgets ($N \le 5$ active handlers per scope).
- Unregistering scoped handlers when exiting their defining test case or component.
- Setting explicit `setTimes(3)` limits to prevent runaway loops.

#### Multi-Scope Hierarchy & Conflict Resolution
Event handlers are resolved across 4 scopes:

```
Project Scope (Low Priority: Fallback defaults in automate.yaml)
      │
      ▼
TestSuite Scope (Suite-level overlays in suite.yaml)
      │
      ▼
TestCase Scope (Test-specific modals in test.yaml)
      │
      ▼
Execution Scope (Dynamic overrides passed in ExecutionRequest)
```

**Conflict Resolution Rules**:
1. **Precedence**: If a child scope defines a handler with the same `handlerId` as a parent scope, the child handler overrides the parent.
2. **Priority Ordering**: Handlers execute in descending order of configured `priority` (100 = highest, 1 = lowest).
3. **Mutual Exclusion**: If two handlers match simultaneously (e.g. nested modal containers), the higher-priority handler executes first. If the DOM condition is resolved, lower-priority handlers are bypassed.
4. **Quota Cap**: Each handler has a hard execution limit (default: 3 times). Once exhausted, the handler is deregistered and emits a warning audit event.

#### Configurable Failure Policies
If an event handler callback throws an exception or fails to dismiss the target overlay within its budget (e.g., 5,000ms), the engine evaluates its configured failure policy:
- `FAIL_EXECUTION`: Terminates the test immediately with an infrastructure error. (Recommended for critical security/auth handlers).
- `CONTINUE_TO_NEXT_HANDLER`: Logs handler failure, attempts the next matching handler, and lets the main step fail if still obstructed. (Default for optional marketing modals).
- `LOG_AND_CONTINUE`: Emits a warning audit event and allows the primary step to proceed.
- `ABORT_CURRENT_STEP`: Fails the current step but permits test-level recovery or teardown to run.

---

### 7.2 Native Browser Dialog & Multi-Tab/Popup Engine

#### Browser Dialog Management
JavaScript dialogs (`window.alert()`, `window.confirm()`, `window.prompt()`, `beforeunload`) freeze browser execution threads if unhandled.
1. **Listener Registration**: `BrowserDialogManager` registers `page.onDialog(dialog -> ...)` immediately upon page allocation.
2. **Configurable Dialog Policies**:
   - `alert`: Auto-accepted by default (informational message recorded in audit log).
   - `confirm`: **Dismissed by default** unless explicitly configured in step policy (`action: ACCEPT_CONFIRM`), protecting against accidental deletions in production/staging environments.
   - `prompt`: Injects configured response text (`policy.getPromptText()`) or dismisses.
3. **Audit Event**: Every dialog interaction records:
   `DIALOG_HANDLED`: `type` (ALERT/CONFIRM/PROMPT), `message`, `actionTaken` (ACCEPTED/DISMISSED), `timestamp`.

#### Multi-Tab & Window Registry
1. **Context Listener**: `context.onPage(childPage -> ...)` detects newly opened tabs and popup windows.
2. **Page Registry**: Maintains an ordered map of active pages with metadata (UUID, index, URL, title).
3. **Keywords**:
   - `SWITCH_TO_TAB`: Switches active context by index, title pattern, or URL regex.
   - `CLOSE_TAB`: Closes specified or current tab and returns focus to parent.
   - `WAIT_FOR_POPUP`: Wraps an action triggering `window.open()` in `page.waitForPopup()`.

---

### 7.3 Prioritized Intelligent Wait & Synchronization Engine

#### The Reality of Modern Network Traffic
Version 1.0.0 proposed `WAIT_FOR_NETWORK_IDLE` as a primary synchronization mechanism. In modern single-page applications, **continuous network activity** is standard:
- Persistent WebSockets and Server-Sent Events (SSE).
- Continuous polling endpoints (health checks, notifications).
- Background telemetry, analytics, and error tracking (Datadog, Sentry, Segment).
- Media and asset streaming.
Consequently, waiting for network idle frequently results in false-positive timeouts, even when the UI has fully updated.

#### Prioritized Synchronization Hierarchy
The OpenAutomate Wait Engine enforces a strict 5-tier synchronization hierarchy:

```
Priority 1: ELEMENT STATE (Visible, Attached, Detached, Enabled, Editable)
      │
      ▼
Priority 2: URL & NAVIGATION STATE (URL matches regex, navigation commit)
      │
      ▼
Priority 3: APPLICATION TEXT / DOM STATE (Text contains value, attribute equals)
      │
      ▼
Priority 4: SPECIFIC API REQUEST / RESPONSE (Wait for POST /api/order status 200)
      │
      ▼
Priority 5: NETWORK IDLE (Optional fallback with configurable tolerance)
```

1. **Tier 1 — Element State (`WAIT_FOR_ELEMENT_STATE`)**:
   - Checks target locator for `VISIBLE`, `ATTACHED`, `DETACHED`, `ENABLED`, `DISABLED`.
   - Highest reliability; directly aligns with what the user perceives.
2. **Tier 2 — URL & Navigation State (`WAIT_FOR_URL`)**:
   - Awaits URL transition matching exact string or regex.
   - Verifies navigation completion without guessing latencies.
3. **Tier 3 — Application Text / DOM State (`WAIT_FOR_TEXT`)**:
   - Awaits element text or attribute matching expected value.
4. **Tier 4 — Specific Response Completion (`WAIT_FOR_RESPONSE`)**:
   - Awaits specific network response matching URL pattern and status code (e.g. `POST /api/v1/checkout` returns `200`).
   - Vastly superior to generic network idle because background polling or analytics calls are ignored.
5. **Tier 5 — Network Idle (`WAIT_FOR_NETWORK_IDLE`)**:
   - Optional synchronization strategy.
   - Must be configured with `timeoutMs` (e.g., 5,000ms) and `ignoreTimeout: true/false`. If background requests prevent idle state, the engine logs a diagnostic warning and proceeds if UI elements are actionable.

#### Complementing Playwright Auto-Waiting
Playwright automatically waits for target elements to be visible, stable, enabled, and editable before executing actions like `click()` or `fill()`.
- **OpenAutomate Wait Engine Role**: OpenAutomate wait actions exist to synchronize states **before assertions**, await **element detachment** (e.g. waiting for a loading spinner to disappear), or coordinate multi-step state transitions where no subsequent action triggers auto-waiting.

---

### 7.4 Action Idempotency, Side-Effect Classification & Bounded Recovery Engine

#### Semantic Action Classification
Version 1.0.0 categorized idempotency based purely on action name (e.g., categorizing `CLICK` as `STATE_GUARDED` and `OPEN_URL` as `IDEMPOTENT_SAFE`).
However, **action semantics depend on target behavior and configured parameters**:
- `CLICK` on a tab header or accordion is safe; `CLICK` on "Place Order" or "Delete Account" is strictly non-idempotent.
- `PRESS_KEY` with `Tab` or `ArrowDown` is safe; `PRESS_KEY` with `Enter` inside a form triggers form submission.
- `OPEN_URL` to a dashboard is safe; `OPEN_URL` to `/logout` mutates application session state.
- `CLEAR_TEXT` may trigger debounced API calls or form validation side effects.

OpenAutomate classifies actions using **type semantics + target metadata + explicit per-step policy**:

```yaml
# Step-level override in test case YAML
- id: "step-submit"
  action: "CLICK"
  objectId: "btn-confirm-order"
  retrySafety: "NEVER" # Explicit policy: NEVER, SAFE, GUARDED, AUTO
```

#### The Three Idempotency Classes
1. **`IDEMPOTENT_SAFE`**:
   - Actions with zero business side effects (`VERIFY_*`, inspection, safe navigation, read-only waits).
   - May be safely retried up to the configured retry budget.
   - Always bounded by execution deadlines and cancellation state.
2. **`STATE_GUARDED`**:
   - Actions that mutate UI state (expanding dropdowns, focusing inputs, opening menus) but do not execute financial or permanent data transactions.
   - Retried **only after evaluating action-specific preconditions** and confirming that repeating the operation is safe.
3. **`NON_IDEMPOTENT`**:
   - Actions with business side effects (submitting payments, confirming deletions, triggering external notifications, modifying records).
   - **Never automatically retried** unless the user has explicitly configured an authorized retry policy (`retrySafety: SAFE_AUTHORIZED`).

#### State Signatures as Supporting Evidence Only
Version 1.0.0 suggested that a browser state signature `(url, domHash, focusedElement)` proves whether an action had side effects.
> [!CAUTION]
> **Technical Reality**: A DOM and URL hash cannot prove that an operation had no backend side effects! A backend transaction (such as a database insert or payment charge) may have completed successfully on the server before the browser renders the confirmation screen.
> Therefore, browser state signatures are treated strictly as **supporting evidence**, not conclusive proof of idempotency. Recovery decisions must prioritize action semantics and business impact.

#### Bounded Recovery Protocol
```
[ Step Failure Encountered ]
            │
            ▼
[ 1. Check Cancellation & Deadline ] ──> Cancelled/Expired? ──> Abort Immediately
            │
            ▼
[ 2. Classify Failure Cause ] (LOCATOR_NOT_FOUND, TIMEOUT, INTERCEPTED)
            │
            ▼
[ 3. Evaluate Idempotency Class & Policy ]
            │
            ├── NON_IDEMPOTENT ──> Abort Retry, Mark Step FAILED
            │
            ├── STATE_GUARDED / IDEMPOTENT_SAFE
            │       │
            │       ▼
            │   [ 4. Check Remaining Retry Budget ] (e.g. attempt < 2)
            │       │
            │       ▼
            │   [ 5. Attempt Recovery Action ] (Dismiss blocking overlay, re-focus)
            │       │
            │       ▼
            │   [ 6. Capture Audit Evidence & Retry Step ]
```

---

### 7.5 Execution Outcome Model & Recovery Observability

#### Decoupled Execution Status and Quality Metadata
Version 1.0.0 introduced `PASSED_WITH_RECOVERY` as an execution outcome enum. In Version 1.1.0, **primary execution outcome** is cleanly separated from **execution quality and recovery metadata**:

1. **Primary Execution Outcome (`ExecutionStatus`)**:
   - `PASSED`: All assertions and steps satisfied.
   - `FAILED`: An assertion failed or an unrecoverable error occurred.
   - `SKIPPED`: Step or test omitted due to conditional branch or prior failure.
   - `ABORTED`: Execution terminated by user cancellation or system watchdog.
   - `BLOCKED`: Preconditions not met (e.g. required dependency unavailable).
   - `EXPECTED_FAILURE`: Known bug tagged for tracking (test expected to fail).

2. **Execution Quality & Recovery Metadata (`ExecutionQualityMetadata`)**:
   - `recoveryOccurred`: `true` if any handler or retry was invoked.
   - `retryCount`: Total step retries executed across the run.
   - `handlerInvocations`: Total event handlers triggered.
   - `healingOccurred`: `true` if AI or heuristic locator fallback was utilized.
   - `recoveryDurationMs`: Total wall-clock time spent in recovery routines.
   - `recoveryEvents`: Detailed audit log of recovery occurrences.

#### Frontend Presentation
The UI displays the canonical status `PASSED`, accompanied by an informative recovery pill:
```
[ Status: PASSED ]  [ Badge: RECOVERED (2 events, +1.4s) ]
```
This ensures downstream test analytics, pass-rate calculations, and CI/CD quality gates remain consistent without breaking historical reporting schemas.

#### First-Class Timeline Observability
Recovery operations are emitted as discrete, first-class events in the execution timeline:

```text
10:00:01.100  [STEP_START]               Step 3: CLICK — Submit Order (btn-submit)
10:00:06.105  [ACTION_TIMEOUT]           Element not actionable: intercepted by #promo-modal
10:00:06.110  [EVENT_HANDLER_TRIGGERED]  Handler: 'dismiss-promo-modal' (Priority: 80, Scope: TestCase)
10:00:06.850  [HANDLER_ACTION]           CLICK — #promo-close-btn (Duration: 740ms)
10:00:06.860  [RECOVERY_COMPLETED]       Overlay dismissed successfully. State verified.
10:00:06.865  [STEP_RETRY]               Step 3 (Attempt 2/3): CLICK — Submit Order (btn-submit)
10:00:07.420  [STEP_PASSED]              Step 3 completed successfully (Duration: 555ms)
```

---

### 7.6 Conditional Execution Engine

#### Purpose
Enables tests to evaluate runtime conditions and branch execution dynamically without causing false-positive failures when alternate UI flows appear.

#### Condition Evaluator Predicates
- `ELEMENT_VISIBLE`: Target locator is visible (`locator.isVisible()`) within probe timeout (e.g., 1,500ms).
- `ELEMENT_PRESENT`: Target locator exists in DOM (`locator.count() > 0`).
- `ELEMENT_ENABLED`: Element is interactive (`locator.isEnabled()`).
- `URL_MATCHES`: Evaluates regex against `page.url()`.
- `TEXT_MATCHES`: Evaluates text on target element against regex pattern.
- `VARIABLE_EXPRESSION`: Evaluates boolean logic on context variables (e.g., `${env} == 'staging' && ${role} != 'admin'`).

---

### 7.7 Visual Workflow & Composite AST Step Model

To evolve beyond flat step lists, OpenAutomate adopts a **Composite Abstract Syntax Tree (AST)** for test definitions:

```
[ Test Case AST Root ]
  ├── Step 1: OPEN_URL (Leaf Action)
  ├── Step 2: CONDITION_BLOCK (Branching Composite)
  │     ├── Condition: ELEMENT_VISIBLE "modal-discount"
  │     ├── Then Branch:
  │     │     └── Step 2.1: CLICK "btn-apply-discount"
  │     └── Else Branch:
  │           └── Step 2.2: CALL_COMPONENT "Standard Checkout"
  └── Step 3: LOOP_BLOCK (Iteration Composite)
        ├── Collection: Dataset Rows
        └── Body:
              ├── Step 3.1: SET_TEXT "Item Name"
              └── Step 3.2: CLICK "btn-save"
```

#### YAML Schema 2.0 Specification
```yaml
schemaVersion: "2.0"
id: "tc-checkout-workflow"
name: "Intelligent Checkout Workflow"
variables:
  discountApplied: false
steps:
  - id: "s-1"
    type: "ACTION"
    action: "OPEN_URL"
    parameters:
      url: "https://store.example.com"

  - id: "s-2"
    type: "CONDITION_BLOCK"
    condition:
      predicate: "ELEMENT_VISIBLE"
      objectId: "modal-loyalty"
      probeTimeoutMs: 2000
    thenSteps:
      - id: "s-2a"
        type: "ACTION"
        action: "CLICK"
        objectId: "btn-accept-loyalty"
    elseSteps:
      - id: "s-2b"
        type: "ACTION"
        action: "CLICK"
        objectId: "btn-skip"

  - id: "s-3"
    type: "COMPONENT_CALL"
    componentId: "comp-payment-processing"
    arguments:
      paymentMethod: "CREDIT_CARD"
      amount: "${order.total}"
```

---

### 7.8 Reusable Test Components & Scoped Execution Frames

#### Architecture
A **Reusable Test Component** is a self-contained automation sub-routine stored under `<projectId>/components/<componentId>.yaml`:
- **Input Parameters**: Declared argument names, types (`STRING`, `NUMBER`, `BOOLEAN`), and optional default values.
- **Output Returns**: Mapped return values passed back to caller scope.
- **Isolated Stack Frames**: Variables inside components are encapsulated within an `ExecutionFrame`. Caller variables are immutable unless explicitly passed as `inout`.
- **Validation**: Components are validated independently by `TestCaseValidationService` for locator integrity and circular reference prevention.

---

### 7.9 Advanced Data-Driven Execution & Row-Level Isolation

#### Row-Level Lifecycle Policies
In baseline OpenAutomate, a dataset error aborts the test run. The enhanced Data Engine provides:
1. **`ABORT_DATASET_ON_FAILURE`**: Traditional behavior.
2. **`CONTINUE_ON_ROW_FAILURE`**: Marks current data row failed, executes teardown steps, and begins the next row with clean context.
3. **`RETRY_FAILED_ROW`**: Retries an individual row up to $N$ attempts before proceeding.
4. **Row-Bound Artifact Namespaces**:
   Artifacts are tagged by data iteration:
   - `artifacts/exec-101/iter_3_step_4_failure.png`
   - `artifacts/exec-101/iter_3_trace.zip`

---

## 8. Complex Real-World Browser Automation Scenarios

The following table illustrates how the evolved OpenAutomate architecture deterministically resolves complex, non-linear scenarios:

| Real-World Scenario | Why Traditional Runners Fail | Evolved OpenAutomate Resolution Architecture |
| :--- | :--- | :--- |
| **OneTrust Cookie Consent Modal** | Appears randomly based on geolocation/cache; click fails as modal intercepts pointer events. | **Event Handler Engine** registers `page.addLocatorHandler("#onetrust-accept")`. Playwright intercepts and dismisses out-of-band during auto-waiting. Emits audit event. |
| **New Tab / SSO OAuth Popup** | Link opens with `target="_blank"`. Runner remains on parent page; locator fails with timeout. | **Dialog & Tab Engine** tracks `context.onPage()`, registers new tab in `PageRegistry`, and performs `SWITCH_TO_TAB` or handles OAuth popup. |
| **Session Expiration During Long Suite**| Suite running for 45 minutes experiences session timeout; next action redirects to `/login`. | **Recovery Engine** detects navigation change (`URL_MATCHES: /login`), invokes recovery component `comp-auth-login`, and resumes workflow. |
| **Transient Cloud Service 503** | Save button returns 503 while backend container restarts. | **Recovery Engine** verifies step idempotency class (`STATE_GUARDED`), re-evaluates locator, applies exponential backoff, and succeeds. |
| **Dataset-Dependent Tax ID Screen** | International orders trigger a "Customs Tax ID" screen; domestic orders proceed directly. | **Conditional Engine** evaluates `IF (ELEMENT_VISIBLE: modal-tax) THEN (enter tax ID) ELSE (continue)`. Zero false-positive flakes. |
| **Native JavaScript `window.confirm`**| Dialog prompts "Confirm deletion?". Unhandled dialog causes browser thread to freeze. | **Native Dialog Listener** catches `confirm` event, applies configured policy (`DISMISS` default or `ACCEPT`), logs event and screenshot. |
| **Dynamic Table Data Hydration** | React virtualized table takes 1.8s to populate rows from GraphQL query. | **Intelligent Wait Engine** evaluates `WAIT_FOR_RESPONSE` matching `/graphql` status 200, followed by `WAIT_FOR_ELEMENT_STATE: VISIBLE`. |

---

## 9. Revised Phased Roadmap (Evolution Phase-1 to Evolution Phase-5)

To deliver continuous production value while controlling architectural risk, the roadmap is organized into five dependency-ordered phases.

```
+-------------------------------------------------------------------------------------------------------------+
|                                  OPENAUTOMATE EVOLUTION ROADMAP                                             |
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-1: Execution Reliability Foundation & Minimal ExecutionContext                              |
| (Intelligent Waits, Native Dialogs, Event Handler Engine, Idempotent Step Recovery, ExecutionContext Root)  |
+-------------------------------------------------------------------------------------------------------------+
                                                       │
                                                       ▼
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-2: Visual Workflow Authoring, AST Engine & Reusable Components                             |
| (Composite Step Tree, Schema 2.0, IF/ELSE Blocks, Scoped Component Frames, Row-Isolated Data Execution)     |
+-------------------------------------------------------------------------------------------------------------+
                                                       │
                                                       ▼
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-3: Advanced Browser Topology & Environment Interception                                     |
| (Multi-Tab / Window Manager, Iframe Piercing, Shadow DOM '>>', Network Mocking & Route Interception)        |
+-------------------------------------------------------------------------------------------------------------+
                                                       │
                                                       ▼
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-4: Multi-Tier Verification (API, Database & Visual Regression)                              |
| (Chained REST Keywords, JDBC Database Assertions, Hybrid Visual Regression Engine, k6 Load Integration)     |
+-------------------------------------------------------------------------------------------------------------+
                                                       │
                                                       ▼
+-------------------------------------------------------------------------------------------------------------+
| Evolution Phase-5: Autonomous Intelligence, AI Heuristic Healing & Predictive Analytics                     |
| (Audited AI Locator Healing, Machine-Learning Flake Detection, Natural-Language Intent Translation)         |
+-------------------------------------------------------------------------------------------------------------+
```

---

### Evolution Phase-1: Execution Reliability Foundation & Minimal ExecutionContext
* **Objective**: Establish the core runtime intelligence and reliability foundation, eliminating transient automation flakes in existing flat workflows while laying the context plumbing for Phase-2.
* **Core Deliverables**:
  1. **Minimal `ExecutionContext` Plumbing**: Introduce the explicitly passed `ExecutionContext` foundation and `CancellationToken` in `execution-core` so subsequent phases do not require major refactoring.
  2. **Prioritized Intelligent Wait Engine**: Implement 5-tier synchronization (`WAIT_FOR_ELEMENT_STATE`, `WAIT_FOR_URL`, `WAIT_FOR_TEXT`, `WAIT_FOR_RESPONSE`, bounded `WAIT_FOR_NETWORK_IDLE`).
  3. **Native Dialog Interceptor**: `BrowserDialogManager` handling `alert`, `confirm`, and `prompt` via `page.onDialog()`.
  4. **Independent Event Handler Engine**: Implement handler registration, multi-scope resolution, priority ordering, Playwright 1.48.0 `addLocatorHandler` integration, execution limits, and failure policies.
  5. **Semantic Action Idempotency & Bounded Recovery**: Classify actions (`IDEMPOTENT_SAFE`, `STATE_GUARDED`, `NON_IDEMPOTENT`), support per-step `retrySafety` policies, and enforce recovery budgets ($N \le 2$).
  6. **Decoupled Outcome & Recovery Observability**: Decouple primary `ExecutionStatus` (`PASSED`, `FAILED`, `ABORTED`) from `ExecutionQualityMetadata`, emitting `EVENT_HANDLER_TRIGGERED` and `STEP_RETRY` timeline events.
  7. **Standardized Failure Classification Model**: Explicit failure taxonomy (`LOCATOR_NOT_FOUND`, `ACTION_TIMEOUT`, `ASSERTION_FAILED`, `SECURITY`, `INTERCEPTED`, `APPLICATION_ERROR`).
* **Explicit Boundary**: Do **NOT** implement the composite AST, visual workflow editor, or reusable component engine in Phase-1.
* **Estimated Complexity**: Medium.
* **Architectural Risk**: Low.

---

### Evolution Phase-2: Visual Workflow Authoring, AST Engine & Reusable Components
* **Objective**: Provide visual control flow, branching logic, and modular sub-routines without requiring users to write code.
* **Core Deliverables**:
  1. **Composite Step Model (`schemaVersion: "2.0"`)**: Support `ACTION`, `CONDITION_BLOCK` (`thenSteps` / `elseSteps`), `TRY_RECOVER_BLOCK`, `COMPONENT_CALL`.
  2. **Expression & Condition Evaluator**: Runtime evaluation of DOM conditions, regex patterns, and variable boolean expressions.
  3. **Reusable Test Components Engine**: `<projectId>/components/<componentId>.yaml` with typed inputs, outputs, defaults, and isolated `ExecutionFrame` stacks.
  4. **Advanced Data-Driven Engine**: Row-level failure isolation (`CONTINUE_ON_ROW_FAILURE`), row retries, and iteration-bound artifact namespaces.
  5. **React Visual Workflow Editor**: Tree-based step editor supporting nested indentation, collapse/expand blocks, and visual branching.
* **Estimated Complexity**: High.
* **Architectural Risk**: Medium (requires robust schema validation and forward-only migration of Schema 1.0 tests).

---

### Evolution Phase-3: Advanced Browser Topology & Environment Interception
* **Objective**: Enable automation of complex multi-window, cross-domain, framed, and secured web applications.
* **Core Deliverables**:
  1. **Multi-Tab & Window Manager**: Automatic child page tracking (`context.onPage()`), tab switching by title/URL regex, and popup isolation.
  2. **Iframe & Shadow DOM Piercing**: Recursive frame locator resolution and Shadow root piercing syntax (`>>`).
  3. **File Upload & Download Manager**: Streamed file uploads from central storage and Playwright `page.waitForDownload()` validation.
  4. **Declarative Network Interception**: Playwright `page.route()` integration for stubbed responses (`MOCK_NETWORK_RESPONSE`) and API response assertions.
  5. **Browser Permissions & Geolocation Configuration**: Emulate geolocation, notifications, and camera/microphone permissions per context.
* **Estimated Complexity**: High.
* **Architectural Risk**: Low (natively supported by Playwright engine).

---

### Evolution Phase-4: Multi-Tier Verification (API, Database & Visual Regression)
* **Objective**: Expand OpenAutomate into an end-to-end integration and multi-tier quality engineering platform.
* **Core Deliverables**:
  1. **API Testing Keyword Engine**: HTTP requests (GET, POST, PUT, DELETE, PATCH), header management, JSONPath response extraction.
  2. **Unified API + UI Workflows**: Extract auth token via API call and inject into browser cookie/localStorage before UI steps.
  3. **Database Assertion Engine**: JDBC connectivity to PostgreSQL, MySQL, Oracle, SQL Server; query execution; row assertions; test data teardown.
  4. **Hybrid Visual Regression Engine**: Pixel comparison with configurable mismatch tolerance; baseline images stored in central artifact storage, metadata versioned in Git.
  5. **Performance Testing Integration (k6)**: Export OpenAutomate workflow definitions into k6 execution scripts for load generation.
  6. **Accessibility Testing (axe-core)**: Automated WCAG compliance audits integrated into Playwright page evaluation.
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
  5. **Natural-Language Test Authoring**: Generate declarative YAML test steps from natural-language prompts.
* **Estimated Complexity**: Very High.
* **Architectural Risk**: High (strict human-in-the-loop safeguards required to prevent false-positive masking).

---

## 10. Dependencies, Cross-Cutting Impacts & Implementation Priorities

```
[ Phase-1: Reliability & Minimal Context ]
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
1. **Phase-2 strictly requires Phase-1**: Visual IF/ELSE blocks and component calls depend on the `ConditionEvaluator`, `WaitEngine`, and minimal `ExecutionContext` established in Phase-1.
2. **Phase-4 requires Phase-2**: Chaining API or database queries to UI steps relies on the variable scoping, stack frames, and component architecture introduced in Phase-2.
3. **Phase-5 requires Phase-1 & Phase-2**: AI self-healing must operate within the failure classification taxonomy, recovery audit trail, and AST structure established in Phases 1 and 2.

---

## 11. Technical Risks, Failure Modes & Mitigation Strategies

| Risk Category | Technical Failure Mode | Architectural Severity | Mitigation Strategy |
| :--- | :--- | :---: | :--- |
| **Recovery Loops** | Infinite recovery loops where a step repeatedly triggers a handler and retries indefinitely. | **High** | Hard cap on recovery depth (max 2 retries per step, max 3 executions per event handler). Wall-clock deadline remains an unbreachable ceiling. |
| **Side-Effect Duplication** | Retrying a payment submission or record creation action results in duplicate database entries. | **Critical** | Mandatory **Semantic Action Idempotency**. Only `IDEMPOTENT_SAFE` and `STATE_GUARDED` actions can auto-retry. `NON_IDEMPOTENT` actions never retry without explicit user override. |
| **Playwright Thread Violations** | Accessing Playwright objects concurrently across threads causes driver deadlocks or exceptions. | **Critical** | Enforce Playwright Java thread affinity. All Playwright calls execute strictly on the single dedicated runner thread. `ExecutionContext` forbids multi-threaded access. |
| **Network Idle Hangs** | Continuous background analytics or WebSocket traffic prevents `networkidle` state from resolving. | **High** | Enforce prioritized wait hierarchy (Element > URL > Text > Response). Network idle is optional with hard timeouts and `ignoreTimeout: true` fallback. |
| **Masking Real Bugs** | Auto-dismissing error dialogs or self-healing locators hides a genuine application regression. | **Critical** | Every recovery or event handler execution records an audit event. Primary status reflects reality; AI healing never updates YAML without human review. |
| **AST Complexity Overhead** | Deeply nested IF/ELSE and loop blocks create unmaintainable "spaghetti" tests. | **Medium** | Enforce maximum nesting depth of 3 levels in `TestCaseValidationService`. Promote modularization via Reusable Components. |

---

## 12. Backward-Compatibility & Forward-Migration Strategy

OpenAutomate currently stores test cases with `schemaVersion: "1.0"`. Preserving uninterrupted functionality for existing tests is an essential requirement.

### 12.1 Forward-Only Schema Migration
1. **Schema 1.0 Runtime Compatibility Adapter**:
   The `ExecutionOrchestrator` will inspect `schemaVersion`:
   - If `1.0` (flat list of `TestStep`), the orchestrator wraps steps in a virtual root `SequentialBlock` and executes linearly. Existing test cases run without modification or database conversion.
2. **Schema 2.0 Polymorphic Deserialization & Robust Validation**:
   Using Jackson polymorphic typing (`@JsonTypeInfo`), Jackson parses both legacy flat steps and modern composite block steps:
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
   *Requirement*: Jackson annotations alone do not guarantee structural integrity. A dedicated `TestCaseValidationService` will enforce semantic rules: balanced branches, maximum nesting depth ($\le 3$), locator existence, and cycle detection.

---

## 13. Future Architectural Scalability (Worker vs. Control Plane)

### 13.1 Grounded Worker Scalability Characterization
Version 1.0.0 stated that PostgreSQL `SKIP LOCKED` "naturally scales to 100+ workers without code changes." This architectural review corrects that assertion:
- **Scalability Factors**:
  - PostgreSQL row-level locks on `execution_dispatch_queue` avoid lock table contention, but actual throughput depends on:
    1. Polling interval vs. long-polling wait latency.
    2. Database connection pool sizing (`HikariCP`) on the Control Plane.
    3. Transaction duration and lock-hold times during task claiming.
    4. Worker assignment heartbeat frequency (e.g. 3 workers heartbeating every 5s produces negligible load; 100 workers produce 20 write queries/second).
    5. Network bandwidth for streaming large `trace.zip` and video artifacts.
- **Scale Recommendation**: Conduct empirical load testing (simulating 20, 50, and 100 concurrent workers) to benchmark database connection utilization and queue claim latency before committing to specific worker limits.

### 13.2 Telemetry Protocol Scalability
- **Current Baseline**: Workers report progress via HTTP JSON REST (`POST /api/v1/grid/workers/{id}/assignments/{id}/progress`).
- **Phase-3+ Scale Recommendation**: For high-frequency step events and nested loop iterations, evaluate upgrading the worker-to-control-plane telemetry channel to **HTTP/2 Streaming** or **gRPC / WebSocket**. This reduces HTTP request-header overhead and enables bidirectional real-time control (e.g. instant pause/resume from the web console).

---

## 14. Resolved & Open Architectural Decisions

Following architectural review, the four previously open architectural decisions are formally resolved as follows:

### Decision 1: Schema Versioning Strategy
- **Decision**: **Option A (Adopted)**
- **Architecture**: Introduce `schemaVersion: "2.0"` with a composite AST step model. Maintain a backward-compatible runtime adapter for `schemaVersion: "1.0"` to execute legacy flat tests without requiring automated file rewriting. Enforce structural validation via `TestCaseValidationService` alongside Jackson polymorphic deserialization.

### Decision 2: Reusable Component Storage Model
- **Decision**: **Option A (Adopted)**
- **Architecture**: Store reusable components in dedicated project directories (`<projectId>/components/<componentId>.yaml`). Components must have typed input parameters, typed outputs, optional defaults, isolated stack frames, and circular dependency validation.

### Decision 3: Event Handler Failure Policy
- **Decision**: **Configurable Policy with Conservative Defaults (Adopted)**
- **Architecture**: Do not enforce universal fail-fast. Support configurable failure policies:
  - `FAIL_EXECUTION` (for critical authentication / security guards).
  - `CONTINUE_TO_NEXT_HANDLER` (default for non-critical promotional overlays).
  - `LOG_AND_CONTINUE` (for optional notifications).
  - `ABORT_CURRENT_STEP` (for step-scoped recovery).
  The system must never silently swallow an error that invalidates test integrity.

### Decision 4: Visual Regression Storage Tier
- **Decision**: **Hybrid Model (Adopted)**
- **Architecture**:
  - **Large Binary PNGs**: Centralized persistent artifact storage (`/data/open-automate/artifacts/baselines/<testId>/<stepId>.png`), preventing Git repository bloat.
  - **Metadata & Configuration**: Stored in Git-backed project definitions (`tolerance`, `diffThreshold`, baseline approval status, version references).

---

## 15. Measurable Validation Objectives & Immediate Next Steps

### 15.1 Measurable Quality Objectives (Replacing Arbitrary Targets)
Rather than asserting an unsubstantiated "80% flakiness reduction," Phase-1 implementation will be validated through empirical, measurable criteria:
1. **Baseline Failure Categorization**: Audit historical execution logs to establish baseline failure rates categorized by `LOCATOR_NOT_FOUND`, `ACTION_TIMEOUT`, `ASSERTION_FAILED`, and `INTERCEPTED`.
2. **Transient Flakiness Elimination**: Measure the reduction of timeout and overlay failures on known flaky test cases across a benchmark suite of 50 consecutive runs.
3. **Execution Overhead Benchmark**: Validate that registered locator handlers and wait mechanisms introduce $\le 5\%$ execution time overhead when no overlay or network obstruction is present.
4. **Zero Side-Effect Guarantee**: 100% of non-idempotent actions (`NON_IDEMPOTENT`) are shielded from automatic retry, verified through automated safety regression tests.

### 15.2 Immediate Next Steps
1. **Formally Approve Blueprint**: Finalize stakeholder alignment on the five-phase roadmap and resolved architectural decisions.
2. **Author Evolution Phase-1 Specification**:
   - Produce detailed class designs and OpenAPI schemas for the **Independent Event Handler Engine** and **Prioritized Wait Engine**.
   - Define the minimal `ExecutionContext` and `CancellationToken` interfaces in `execution-core`.
   - Specify the `ActionIdempotency` classification rules and `StepFailureDetails` enhancements.
   - Author comprehensive unit and integration test suites validating overlay dismissal, dialog handling, and bounded retries under simulated latency.

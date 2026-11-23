# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 3: Failure Classification, Diagnostic & State Transition Model (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-003-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Failure & Result Model Specification (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Tri-State Execution Outcome Hierarchy: FAILED vs ERROR vs CANCELLED

OpenAutomate enforces a strict, defensible distinction between **FAILED**, **ERROR**, and **CANCELLED** outcomes across all assertion actions:

```mermaid
stateDiagram-v2
    [*] --> EvaluationDispatch
    EvaluationDispatch --> PreCheckCancelled: Check Session Cancellation
    PreCheckCancelled --> StepCancelled: Cancellation Active
    PreCheckCancelled --> ValidateConfiguration: Not Cancelled
    ValidateConfiguration --> StepError: Invalid Param / Malformed Regex
    ValidateConfiguration --> ResolveTarget: Valid Parameters
    ResolveTarget --> StepError: Target Ambiguous / Detached / Disconnected
    ResolveTarget --> EvaluateCondition: Resolved Unambiguously
    EvaluateCondition --> StepPassed: Actual Matches Expected
    EvaluateCondition --> StepFailed: Actual Mismatches Expected
    EvaluateCondition --> StepError: Driver Crash / Page Closed Mid-Eval

    StepPassed --> [*]: PASSED
    StepFailed --> [*]: FAILED (Assertion Mismatch)
    StepError --> [*]: ERROR (Infrastructure / Driver / Config)
    StepCancelled --> [*]: CANCELLED
```

### 1.1 FAILED (Assertion Condition Mismatch)
- **Definition**: The assertion target was located unambiguously, the browser and DOM were in a valid operating state, and the condition was evaluated successfully, but the actual browser value or state did **not** satisfy the expected criteria.
- **Nature**: Legitimate test failure representing a defect in the application under test.
- **Status Assigned**: `StepExecutionStatus.FAILED`.
- **Failure Category**: `ASSERTION_FAILED`.
- **Aggregate Test Case Outcome**: Marks test case status as `ExecutionStatus.FAILED`.

### 1.2 ERROR (Execution & Infrastructure Failure)
- **Definition**: The assertion could not be evaluated because an execution, driver, browser, or configuration failure occurred prior to or during evaluation.
- **Nature**: Technical failure in the test automation infrastructure, locator definition, or browser environment.
- **Status Assigned**: `StepExecutionStatus.ERROR`.
- **Aggregate Test Case Outcome**: Marks test case status as `ExecutionStatus.ERROR`.

### 1.3 CANCELLED (Cooperative or Forced Abort)
- **Definition**: Execution was cancelled by user request, suite timeout, or worker fencing before or during step execution.
- **Status Assigned**: `StepExecutionStatus.CANCELLED`.
- **Failure Category**: `EXECUTION_CANCELLED`.
- **Precedence Rule**: `ERROR > FAILED > CANCELLED`.

---

## 2. Definitive Classification Matrix: Assertion Mismatch vs. Locator Defect

The table below provides the normative classification for all edge cases:

| Scenario | ActionType | Status | Error Category | Diagnostic Code | Classification Reason |
|---|---|:---:|---|---|---|
| Expected text "Welcome", actual text "Login" | `VERIFY_TEXT` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_TEXT_MISMATCH` | Condition evaluated; mismatch occurred. |
| Expected 5 elements, actual count 2 | `VERIFY_ELEMENT_COUNT` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_COUNT_MISMATCH` | Count evaluated; mismatch occurred. |
| Expected element present, 0 elements in DOM | `VERIFY_ELEMENT_PRESENT` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_PRESENCE_MISMATCH` | Element absence directly violates assertion. |
| Expected element not present, 2 elements in DOM | `VERIFY_ELEMENT_NOT_PRESENT` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_PRESENCE_MISMATCH` | Element presence directly violates assertion. |
| Expected element visible, element is `display:none` | `VERIFY_ELEMENT_VISIBLE` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_VISIBILITY_MISMATCH` | Element in DOM but hidden. |
| Expected element visible, 0 elements in DOM | `VERIFY_ELEMENT_VISIBLE` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_VISIBILITY_MISMATCH` | Element not in DOM. |
| Expected element not visible, element rendered visibly | `VERIFY_ELEMENT_NOT_VISIBLE` | **FAILED** | `ASSERTION_FAILED` | `ASSERTION_VISIBILITY_MISMATCH` | Element in DOM and visible. |
| Target element matches 3 elements for single-element check | `VERIFY_TEXT` / `VERIFY_ELEMENT_VISIBLE` / `VERIFY_ELEMENT_NOT_VISIBLE` | **ERROR** | `LOCATOR_RESOLUTION_FAILED` | `LOCATOR_AMBIGUOUS` | Ambiguous locator: target cannot be identified deterministically. |
| Target element does not exist for property check | `VERIFY_TEXT` / `VERIFY_ATTRIBUTE` / `VERIFY_INPUT_VALUE` | **ERROR** | `LOCATOR_RESOLUTION_FAILED` | `ASSERTION_TARGET_NOT_FOUND` | Cannot read text/attribute of non-existent element. |
| Target element is configured as container (`isIframeContainer`) | Any `VERIFY_*` | **ERROR** | `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT` | `CONTAINER_OBJECT_AS_TARGET` | Invalid target object type. |
| Browser process crashed or disconnected | Any | **ERROR** | `EXECUTION_ERROR` | `BROWSER_DISCONNECTED` | Driver/infrastructure failure. |
| Frame detached mid-assertion | Any | **ERROR** | `FRAME_LIFECYCLE_ERROR` | `FRAME_DETACHED` | Browsing context destroyed. |
| User or timeout requested cancellation | Any | **CANCELLED** | `EXECUTION_CANCELLED` | `USER_CANCELLED` | Cooperative abort. |

---

## 3. Typed Result Mapping & Exception Architecture

To eliminate ambiguity and prevent conflation between assertion mismatches and runtime errors:

1. **Assertion Condition Mismatches (`StepExecutionStatus.FAILED`)**:
   - Throws `AssertionFailureException` carrying typed fields: `expectedValue`, `actualValue`, `diagnosticCode`, `comparisonMode`, `durationMs`.
   - `StepExecutor` catches `AssertionFailureException` and constructs a structured `StepFailureDetails` entity with `errorCategory = "ASSERTION_FAILED"`.
2. **Evaluation & Infrastructure Failures (`StepExecutionStatus.ERROR`)**:
   - Throws specific typed exceptions:
     - `LocatorResolutionException` with category `Category.AMBIGUOUS` or `Category.LOCATOR_TIMEOUT`
     - `IllegalArgumentException` for malformed regex syntax or missing required parameters
     - `IllegalStateException` for frame detachment or closed browsing context
   - `StepExecutor` catches these and marks the step as `StepExecutionStatus.ERROR` with specific categories (`LOCATOR_RESOLUTION_FAILED`, `INVALID_ARGUMENT`, `FRAME_LIFECYCLE_ERROR`).
3. **Phase 1 Interaction Failures (OBS-03 Preservation)**:
   - Form-control and interaction actions (Clicks, Inputs, Selects) throw `ActionExecutionException` or specific domain exceptions (`ResourceSecurityException`, `DialogExecutionException`).
   - They are NOT routed through `AssertionFailureException`. Shared diagnostic codes are used strictly for telemetry taxonomy, never collapsing different operational semantics into one exception type.
4. **Bounded Diagnostic Value Serialization**:
   - `expectedValue` and `actualValue` in `AssertionFailureException` and `StepFailureDetails` are processed through `BoundedDiagnosticSerializer`:
     - Authoritative in-memory redaction to `"[REDACTED]"` if sensitive *before* serialization.
     - Strictly bounded to 4000 characters to match PostgreSQL `VARCHAR(4000)` column limits.
     - Preserves data types (numbers, booleans, strings) and valid JSON structure.
     - Element-boundary truncation for structured collections (`"... [N items omitted]"`), ensuring output remains 100% valid parseable JSON.
     - Unicode surrogate pairs are preserved without splitting.
     - Logs, traces, REST DTOs, reports, and database entities consume the identical safe, bounded strings.

---

## 4. In-Flight Cancellation, Worker Fencing & Authoritative Commitment Model

Resolving the race condition between step execution, cancellation, and distributed worker progress requires lifecycle-aware state transitions:

```mermaid
sequenceDiagram
    autonumber
    participant User as User / Timeout Sweeper
    participant CP as Control Plane (PostgreSQL)
    participant Worker as Distributed Worker
    participant Browser as Playwright Browser

    Note over Worker: 1. Step Entry: Checks sessionContext.isCancelled()
    Worker->>Browser: 2. Dispatches Point-in-Time Operation
    User->>CP: 3. POST /executions/{id}/cancel
    CP->>CP: Sets cancellation_requested_at = NOW()<br/>Increments claim_generation (fencing)
    Browser-->>Worker: 4. Evaluation Completes (FAILED: mismatch)
    Worker->>CP: 5. POST /progress (carries claim_generation=1, status=FAILED)
    Note over CP: 6. Evaluates Fencing & Terminal State<br/>- If generation is stale: REJECT (HTTP 409)<br/>- If already terminal: PRESERVE TERMINAL
    CP->>CP: 7. Authoritative Result Commitment:<br/>Committed FAILED or ERROR is IMMUTABLE.<br/>Subsequent cancellation cannot erase a terminal failure.
```

### Lifecycle Rules:
1. **Pre-Step Check**: At the entry of `StepExecutor.executeStep(...)`, `sessionContext.isCancelled()` is checked. If true, the step immediately returns `CANCELLED` without invoking Playwright.
2. **In-Flight Cancellation**: If cancellation arrives while a browser call is in progress, the session context aborts the Playwright operation and initiates resource cleanup.
   - If cleanup succeeds cleanly, status transitions to `CANCELLED` (unless a terminal failure was already recorded).
   - If cleanup fails or times out, status transitions to `ERROR` (`UNCONFIRMED_TIMEOUT`).
3. **Terminal Status Immutability**: Once an execution or step record is committed to PostgreSQL in a terminal failure state (`FAILED` or `ERROR`), subsequent user cancellation requests cannot overwrite the terminal outcome.
4. **Worker Generation Fencing**: Workers transmit `claim_generation` on all progress and completion payloads. If an execution was cancelled or reassigned on the Control Plane, the generation increments; any stale worker update with an older generation is fenced and rejected.

---

## 3. Canonical Diagnostic Codes Registry

| Diagnostic Code | Category | Outcome | Description |
|---|---|:---:|---|
| `ASSERTION_VISIBILITY_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Element expected visible but was hidden, or vice versa. |
| `ASSERTION_PRESENCE_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Element expected present in DOM but was absent, or vice versa. |
| `ASSERTION_STATE_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Element enabled/disabled or checked/unchecked state mismatch. |
| `ASSERTION_TEXT_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Element text did not satisfy comparison mode (`EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `MATCHES_REGEX`). |
| `ASSERTION_ATTRIBUTE_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Element attribute value or existence mismatch. |
| `ASSERTION_INPUT_VALUE_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Form input value did not match expected value. |
| `ASSERTION_COUNT_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Element collection count did not satisfy expected count criteria. |
| `ASSERTION_TITLE_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Page title did not match expected title. |
| `ASSERTION_URL_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Page URL did not match expected URL. |
| `ASSERTION_SELECT_OPTION_MISMATCH` | `ASSERTION_FAILED` | **FAILED** | Selected option value, label, or multi-select set mismatch. |
| `ASSERTION_INVALID_CONFIGURATION` | `INVALID_ARGUMENT` | **ERROR** | Missing required parameter (e.g. missing `attributeName`). |
| `ASSERTION_REGEX_SYNTAX_ERROR` | `INVALID_ARGUMENT` | **ERROR** | Pattern syntax error in regex comparison parameter. |
| `ASSERTION_TARGET_INVALID` | `INVALID_TARGET_ELEMENT` | **ERROR** | Target element is not suitable for action (e.g. non-`<select>` for `VERIFY_SELECTED_OPTION`). |
| `LOCATOR_AMBIGUOUS` | `LOCATOR_RESOLUTION_FAILED` | **ERROR** | Multiple DOM elements matched single-element assertion. |
| `LOCATOR_NOT_FOUND` | `LOCATOR_RESOLUTION_FAILED` | **ERROR** | Element not found in DOM for property extraction. |
| `FRAME_DETACHED` | `FRAME_LIFECYCLE_ERROR` | **ERROR** | Target frame detached during resolution or evaluation. |

---

## 4. End-to-End Observability Event Emission

When an assertion outcome is determined:
1. **Prometheus**: Increments `openautomate_assertion_evaluations_total` tagged with `action`, `outcome` (`PASSED`, `FAILED`, `ERROR`), and `diagnostic_code`.
2. **Tempo**: Ends child span `assertion.evaluate` with status `OK` (for passed) or `ERROR` (with exception attributes and diagnostic code).
3. **Loki**: Emits structured log line tagged with `execution_id`, `step_index`, `action_type`, `diagnostic_code`, and `worker_id`.
4. **PostgreSQL**: Stores structured columns in `step_execution_results` (`error_category`, `diagnostic_code`, `expected_value`, `actual_value`, `comparison_mode`).
5. **STOMP WebSocket**: Broadcasts live failure chip update to React frontend.

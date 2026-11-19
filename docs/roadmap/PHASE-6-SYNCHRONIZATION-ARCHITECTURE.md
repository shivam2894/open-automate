# OpenAutomate Phase 6 — Synchronization Architecture
## Execution Subsystem Design, Component Hierarchy, and Frame Integration (Reconciled Baseline)

**Document ID:** `OA-ARCH-2026-PHASE-6-SYNC-SUBSYSTEM-REV2`  
**Date:** November 19, 2026  
**Status:** Canonical Subsystem Architecture  
**Policy:** STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Architectural Overview

Phase 6 introduces a centralized, modular synchronization subsystem inside the shared `execution-core` module (`com.openautomate.service.execution.wait`). This architecture replaces ad-hoc waits, eliminates timeout multiplication, and guarantees identical wait behavior across direct Control Plane execution and distributed Worker execution.

### Architectural Principles:
1. **Single Engine:** One unified wait evaluation pipeline shared by Control Plane and Worker.
2. **Separation of Concerns:** 
   - *Locator Construction:* Builds Playwright locators using Object Repository priorities and Phase 5 frame scoping without requiring the target element to exist.
   - *Condition Evaluation:* Evaluates matching-set conditions against the constructed locator (distinguishing zero, one, and multiple matches).
3. **Playwright Native Primacy:** Leverage Playwright's native condition triggers (`locator.waitFor`, `page.waitForURL`, `page.waitForResponse`, `page.waitForFunction`), falling back to bounded polling (50ms interval) only when conditions cannot be represented natively.
4. **Coordinated Event Ordering:** For network responses, supports both standalone window waits and coordinated trigger-and-wait operations where the listener is armed before the triggering click.
5. **Unified Monotonic Budget:** A single `System.nanoTime()` monotonic deadline governs all sub-operations in a step.

---

## 2. Component Hierarchy and Class Responsibilities

```mermaid
classDiagram
    class StepExecutor {
        +executeStep(...)
    }

    class WaitActionHandler {
        -WaitConditionEvaluator evaluator
        -PlaywrightLocatorResolver locatorResolver
        +executeWaitStep(...)
    }

    class WaitConditionEvaluator {
        +evaluate(condition, context) WaitResult
    }

    class WaitExecutionContext {
        -BrowserSessionContext sessionContext
        -Page page
        -long deadlineNano
        -int timeoutMs
        +getRemainingNano() long
        +getRemainingTimeoutMs() int
        +checkCancelled() void
    }

    class WaitCondition {
        <<interface>>
        +evaluate(context) WaitResult
        +getDescription() String
    }

    class WaitResult {
        -boolean satisfied
        -long elapsedDurationMs
        -WaitFailureReason failureReason
        -String diagnostic
        -Object actualValue
        -Object expectedValue
    }

    StepExecutor --> WaitActionHandler : delegates wait actions
    WaitActionHandler --> WaitConditionEvaluator : evaluates
    WaitConditionEvaluator --> WaitCondition : checks
    WaitConditionEvaluator --> WaitExecutionContext : checks deadline & cancellation
    WaitConditionEvaluator --> WaitResult : produces
```

### Detailed Component Descriptions:

1. **`WaitActionHandler`**:
   - Primary coordinator for wait steps in `StepExecutor`.
   - Extracts and validates parameters (e.g. `timeoutMs`, `expectedText`, `matchType`, `attributeName`, `url`, `predicate`, `urlPattern`).
   - Obtains monotonic deadline: `deadlineNano = System.nanoTime() + (effectiveTimeoutMs * 1_000_000L)`.
   - For element waits: calls `locatorResolver.buildLocator(...)` or `resolve(...)` adhering to Phase 5 frame scoping.
   - For `WAIT_FOR_NETWORK_RESPONSE` with an `objectId`: coordinates arming the response listener before executing the trigger click.
   - Dispatches to `WaitConditionEvaluator`.
   - Maps results to `StepExecutionResult` and `StepFailureDetails`.

2. **`WaitExecutionContext`**:
   - Manages monotonic time budget: `remainingNano = deadlineNano - System.nanoTime()`.
   - Checks cancellation: queries `sessionContext.isCancelled()`. If true, raises `WaitExecutionException(WAIT_EXECUTION_CANCELLED)`.

3. **`WaitCondition` Implementations**:
   - `ElementVisibilityCondition`: Evaluates visibility according to native Playwright semantics.
   - `ElementHiddenCondition`: Evaluates hidden/absent state across the matching set.
   - `ElementPresenceCondition`: Evaluates attached DOM presence (`count == 1`).
   - `ElementAbsenceCondition`: Evaluates complete DOM detachment (`count == 0`).
   - `ElementEnablementCondition`: Evaluates enabled / disabled attributes and `aria-disabled`.
   - `ElementStabilityCondition`: Compares bounding box geometry across `stabilityWindowMs`.
   - `ElementTextCondition`: Compares `innerText()` against expected string.
   - `ElementAttributeCondition`: Inspects presence, equality, or absence of attributes.
   - `UrlCondition`: Evaluates URL match on `page.url()`.
   - `PageReadinessCondition`: Awaits `page.waitForLoadState(...)`.
   - `JavaScriptFunctionCondition`: Evaluates safe `page.waitForFunction(...)`.
   - `NetworkResponseCondition`: Evaluates HTTP response matching via `page.waitForResponse(...)`.

4. **`WaitConditionEvaluator`**:
   - Executes native Playwright condition futures with `remainingTimeoutMs`.
   - For custom condition polling: executes bounded loop with 50ms interval, verifying monotonic deadline and cooperative cancellation on each iteration. No busy spins.

---

## 3. Frame and Iframe Synchronization Integration

Phase 6 wait execution integrates with Phase 5 frame resolution without duplicating frame code:
- **Scoping Preservation:**
  - `ACTIVE_FRAME_SCOPE`: Resolves within the active frame stack from `BrowserFrameManager`.
  - `EXPLICIT_FRAME_ANCESTRY`: Builds hierarchical chained `FrameLocator`s from document root.
- **Frame Detachment Guard:**
  - If a frame detaches or is reloaded during an active wait, Playwright throws an exception indicating frame detachment.
  - `WaitConditionEvaluator` catches this and throws structured `WaitExecutionException(WAIT_FRAME_DETACHED)` with the full frame path.

---

## 4. Cancellation & Resource Management

1. **Cancellation Propagation:**
   - On custom polling: `context.checkCancelled()` halts evaluation within 50ms.
   - On native Playwright operations: worker `cancelHook` closes the page if cancellation is triggered, instantly terminating pending native Playwright futures.
2. **Resource Cleanup:**
   - Network response listeners are detached inside `finally` blocks upon completion, timeout, cancellation, or page closure.
   - Zero uncontrolled threads: all polling runs on the execution runner thread with controlled sleep intervals.

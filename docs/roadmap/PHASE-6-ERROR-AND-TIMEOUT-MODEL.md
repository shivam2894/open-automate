# OpenAutomate Phase 6 — Error and Timeout Model
## Monotonic Deadline Hierarchy, Structured Taxonomy, and Action Certainty (Reconciled Baseline)

**Document ID:** `OA-MODEL-2026-PHASE-6-TIMEOUT-TAXONOMY-REV2`  
**Date:** November 19, 2026  
**Status:** Authoritative Specification  
**Policy:** STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Unified Monotonic Timeout Budget

Historical implementations in browser automation platforms suffer from two defects:
1. **Clock Skew and Drift:** Relying on JVM wall-clock (`System.currentTimeMillis()`) is vulnerable to NTP adjustments and container clock drift.
2. **Timeout Multiplication & Rigid Splitting:** Fixed percentage splits (e.g. 50% for resolution, 50% for condition) either waste time or arbitrarily fail when an element takes longer to appear.

Phase 6 introduces a unified **monotonic deadline hierarchy** anchored to `System.nanoTime()`.

```mermaid
flowchart TD
    subgraph L1 ["Level 1: Overall Test-Case Monotonic Deadline"]
        D1["testCaseDeadlineNano = System.nanoTime() + (testCaseTimeoutMs * 1_000_000L)"]
    end

    subgraph L2 ["Level 2: Effective Step Timeout Budget"]
        D2["configuredStepTimeoutMs = step.params.timeoutMs ?: defaultTimeoutMs"]
        D3["stepDeadlineNano = System.nanoTime() + (configuredStepTimeoutMs * 1_000_000L)"]
        D4["effectiveDeadlineNano = min(stepDeadlineNano, testCaseDeadlineNano)"]
    end

    subgraph L3 ["Level 3: Shared Sub-Operation Consumption"]
        D5["remainingNano = effectiveDeadlineNano - System.nanoTime()"]
        D6["Locator Construction / Candidate Resolution (consumes delta1)"]
        D7["Condition Evaluation (receives full remainingNano - delta1)"]
    end

    L1 --> L2
    L2 --> L3
```

### Timeout Rules and Invariants:
1. **Monotonic Source of Truth:** All deadlines are measured via `System.nanoTime()`.
2. **Step Budget Clamping:** A step deadline can never exceed the remaining test-case deadline:
   $$\text{effectiveDeadlineNano} = \min(\text{stepDeadlineNano}, \text{testCaseDeadlineNano})$$
3. **No Arbitrary Allocation Splitting:** Locator construction and condition evaluation share one deadline. If locator construction takes 200ms, the condition evaluation receives the entire remaining budget.
4. **No Timeout Reset:** Transitioning between sub-operations or locator strategies never resets the clock.

---

## 2. Structured Wait Failure Taxonomy

OpenAutomate eliminates message-substring matching. Failures are classified into explicit, strongly typed reasons:

| Failure Code | Description | Origin / Trigger | Retryable? |
|:---|:---|:---|:---:|
| `WAIT_TIMEOUT` | The specified condition was not satisfied before the monotonic deadline. | Playwright `TimeoutError` or polling deadline reached. | No |
| `WAIT_CONDITION_FAILED` | Condition reached an explicit failure state. | Custom predicate failure. | No |
| `WAIT_TARGET_NOT_FOUND` | Target element does not exist in DOM or repository. | Locator resolution matches 0 elements for conditions requiring presence. | No |
| `WAIT_TARGET_AMBIGUOUS` | Multiple elements matched an action requiring uniqueness (`count > 1`). | Locator matched multiple elements without unique selector. | No |
| `WAIT_FRAME_DETACHED` | The target frame or iframe was detached or reloaded during wait evaluation. | Target `Frame.isDetached()` returns true. | No |
| `WAIT_NAVIGATION_INTERRUPTED` | Page navigated away during active wait evaluation. | Navigation occurred before condition was satisfied. | No |
| `WAIT_PAGE_CLOSED` | Browser page or tab was closed during wait. | Target `Page.isClosed()` returns true. | No |
| `WAIT_BROWSER_DISCONNECTED` | Browser engine crashed or DevTools disconnected. | `BrowserContext.onDisconnected()`. | No |
| `WAIT_EXECUTION_CANCELLED` | Execution was explicitly cancelled by user or scheduler. | Session cancellation token signalled. | No |
| `WAIT_INVALID_CONFIGURATION` | Step configuration or parameters were invalid (e.g. malformed regex, negative timeout). | Pre-execution parameter validation failure. | No |

---

## 3. Cancellation and Interruption Architecture

1. **Playwright Thread Model Safety:**
   - Playwright Java is single-threaded per connection. Arbitrary RPC calls are not issued from unrelated cancellation threads.
   - When cancellation is triggered:
     - Custom polling loops check `context.checkCancelled()` on every 50ms interval, terminating within 50ms.
     - For blocking native Playwright calls: Worker execution sets a `cancelHook` on `ActiveExecutionContext` that invokes `activePage.close()`. Closing the target page safely interrupts in-flight Playwright futures without corrupting the JVM driver connection.
2. **Immediate Halting:** Cancelled executions immediately record `[WAIT_EXECUTION_CANCELLED]`, duration reflecting elapsed nano-time, and skip all subsequent steps.
3. **Resource Cleanup:** Temporary response listeners and event handlers are unhooked in `finally` blocks under all exit conditions.

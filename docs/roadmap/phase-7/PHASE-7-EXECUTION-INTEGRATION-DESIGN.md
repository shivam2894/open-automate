# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 5: Subsystem Architecture & Execution Integration Design (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-005-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Subsystem & Integration Architecture Specification (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Subsystem Architecture in `execution-core`

To maintain modularity and avoid bloating [`StepExecutor.java`](file:///Users/shivam/Desktop/open-automate/execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java), all assertion logic is encapsulated within a dedicated package: `com.openautomate.service.execution.assertion`.

```mermaid
classDiagram
    class StepExecutor {
        -AssertionActionHandler assertionActionHandler
        +executeStep(...)
    }

    class AssertionActionHandler {
        -Map~ActionType, AssertionEvaluator~ evaluators
        +executeAssertionStep(context, step, targetObject) AssertionResult
    }

    class AssertionExecutionContext {
        -Page page
        -BrowserSessionContext sessionContext
        -TestObjectResolver objectResolver
        -int timeoutMs
        -boolean isCancelled
        +checkCancelled()
    }

    class AssertionEvaluator {
        <<interface>>
        +evaluate(context, step, targetObject) AssertionResult
    }

    class ElementExistenceAssertion {
        +evaluate(...)
    }
    class ElementVisibilityAssertion {
        +evaluate(...)
    }
    class ElementStateAssertion {
        +evaluate(...)
    }
    class ElementSelectAssertion {
        +evaluate(...)
    }
    class ElementTextAssertion {
        +evaluate(...)
    }
    class ElementAttributeAssertion {
        +evaluate(...)
    }
    class ElementInputValueAssertion {
        +evaluate(...)
    }
    class ElementCountAssertion {
        +evaluate(...)
    }
    class PageTitleAssertion {
        +evaluate(...)
    }
    class PageUrlAssertion {
        +evaluate(...)
    }

    StepExecutor --> AssertionActionHandler
    AssertionActionHandler --> AssertionExecutionContext
    AssertionActionHandler --> AssertionEvaluator
    AssertionEvaluator <|.. ElementExistenceAssertion
    AssertionEvaluator <|.. ElementVisibilityAssertion
    AssertionEvaluator <|.. ElementStateAssertion
    AssertionEvaluator <|.. ElementSelectAssertion
    AssertionEvaluator <|.. ElementTextAssertion
    AssertionEvaluator <|.. ElementAttributeAssertion
    AssertionEvaluator <|.. ElementInputValueAssertion
    AssertionEvaluator <|.. ElementCountAssertion
    AssertionEvaluator <|.. PageTitleAssertion
    AssertionEvaluator <|.. PageUrlAssertion
```

### 1.1 Components & Responsibilities
1. **`AssertionActionHandler`**:
   - Central dispatcher for all 17 canonical assertion actions.
   - Extracts and validates typed parameters before evaluation.
   - Resolves target scope using `PlaywrightLocatorResolver.buildScopedLocator(...)` to obtain the frame scope and candidate Playwright locators without triggering premature DOM wait timeouts or ambiguous locator crashes before evaluation.
   - Dispatches to the appropriate `AssertionEvaluator`.
   - Evaluates point-in-time state without auto-waiting.
   - Enforces context-aware in-memory redaction via `AssertionSensitivityClassifier` and type-aware JSON formatting via `BoundedDiagnosticSerializer` using the immutable `ResolvedStepContext` on failure.
   - Throws `AssertionFailureException` for condition mismatches (`StepExecutionStatus.FAILED`).
   - Throws typed evaluation exceptions (`LocatorResolutionException`, `IllegalArgumentException`, `IllegalStateException`) for ambiguity, missing property targets, frame detachment, or invalid parameters (`StepExecutionStatus.ERROR`).
2. **`AssertionExecutionContext`**:
   - Provides access to the active `Page`, `BrowserSessionContext`, and `TestObjectResolver`.
   - Checks cancellation state before any browser interaction.
3. **`AssertionEvaluator` Implementations**:
   - Pure, deterministic evaluators executing point-in-time checks on the resolved `ScopedLocator` or page.
4. **Execution-Core Domain Isolation**:
   - `execution-core` contains zero dependencies on Spring, PostgreSQL, Redis, RabbitMQ, or the OpenTelemetry SDK.
   - Tracing spans and step metrics are managed by caller-level orchestration in `backend` (`ExecutionService`) and `worker` (`RemoteExecutionRunner`).
5. **ElementStateAssertion (Native vs ARIA Disambiguation)**:
   - Evaluates checkbox and radio controls with strict separation (NO blind OR combination):
     - **Native Controls (`<input type="checkbox">`, `<input type="radio">`)**: Authoritative state is `HTMLInputElement.checked`.
     - **Custom ARIA Controls (`role="checkbox"`, `role="switch"`, `role="radio"`, etc.)**: Authoritative state is `aria-checked` (`"true"` vs `"false"`/`"mixed"`).
     - **Incompatible Targets (non-toggle elements)**: Throws `ASSERTION_TARGET_INVALID` resulting in `StepExecutionStatus.ERROR` (Category `INVALID_TARGET_ELEMENT`).
     - **Cardinality Enforcement**: Requires unique match (`count == 1`). If `count == 0` -> `ERROR` (`ASSERTION_TARGET_NOT_FOUND`). If `count > 1` -> `ERROR` (`LOCATOR_AMBIGUOUS`).

---

## 2. Phase 5 Frame & Object Repository Integration

Assertions evaluate elements across root documents, procedural frame stacks, and deeply nested explicit iframe ancestries without duplicate locator engines:

```mermaid
flowchart TD
    A["Assertion Step on TargetObject"] --> B["PlaywrightLocatorResolver.buildScopedLocator"]
    B --> C{"Target Scope"}
    C -->|"ROOT_DOCUMENT"| D["ScopedLocator (root)"]
    C -->|"EXPLICIT_FRAME_ANCESTRY"| E["ScopedLocator (Chained FrameLocators)"]
    C -->|"ACTIVE_FRAME_SCOPE"| F["ScopedLocator (FrameStackSnapshot)"]

    D --> G["Assertion Evaluator Dispatched"]
    E --> G
    F --> G

    G --> H{"Action-Specific Cardinality"}
    H -->|"VERIFY_ELEMENT_PRESENT"| I["count == 0 -> FAILED<br/>count == 1 -> PASS<br/>count > 1 -> ERROR"]
    H -->|"VERIFY_ELEMENT_NOT_PRESENT"| J["count == 0 -> PASS<br/>count >= 1 -> FAILED"]
    H -->|"VERIFY_ELEMENT_COUNT"| K["count evaluated against expectedCount >= 0"]
    H -->|"Property Check (Text/Attr/Val)"| L["count == 0 -> ERROR (NOT_FOUND)<br/>count > 1 -> ERROR (AMBIGUOUS)<br/>count == 1 -> Point-in-Time Eval"]
    H -->|"Visibility Check"| M["Visible: 0 -> FAILED, 1 -> isVisible(), >1 -> ERROR<br/>Not Visible: 0 -> PASS, 1 -> !isVisible(), >1 -> ERROR"]
```

---

## 3. Pre-Step Cancellation Check & Point-in-Time Timing

1. **Pre-Step Cancellation Enforcement**:
   At the beginning of `StepExecutor.executeStep(...)`:
   ```java
   if (sessionContext != null && sessionContext.isCancelled()) {
       result.setStatus(StepExecutionStatus.CANCELLED);
       result.setErrorMessage("Execution was cancelled before this step could execute");
       return result;
   }
   ```
2. **Zero-Timeout Evaluations**:
   Locator property evaluations are invoked with `setTimeout(0)` or against DOM snapshots immediately, guaranteeing instant evaluation without 30-second driver auto-waits.

---

## 4. Control Plane and Worker Parity with Full Observability

To close the metrics disparity identified in the retrospective audit:
- Both `ExecutionService` (direct Control Plane) and `ExecutionDispatchService` (worker grid) record step executions and durations via `PlaywrightStepMetricsService`.
- Both paths emit identical child spans into OpenTelemetry / Tempo (`test.step.execute -> assertion.evaluate`).
- Both paths enforce identical in-memory redaction before log or database emission.

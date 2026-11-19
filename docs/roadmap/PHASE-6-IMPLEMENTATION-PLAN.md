# OpenAutomate Phase 6 — Implementation Plan
## Stage B Engineering Roadmap, Subsystem Migration, and Verification Milestones

**Document ID:** `OA-PLAN-2026-PHASE-6-STAGE-B-ROADMAP`  
**Date:** November 19, 2026  
**Status:** Authoritative Stage B Implementation Blueprint  
**Policy:** STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Implementation Principles and Execution Phasing

Phase 6 Stage B implementation proceeds in seven strictly sequenced, verifiable engineering phases. Each phase establishes a verified, self-contained capability backed by automated tests before subsequent phases are executed.

```mermaid
flowchart LR
    B1["Phase B1: Action Types & Models"] --> B2["Phase B2: Wait Subsystem in execution-core"]
    B2 --> B3["Phase B3: StepExecutor Integration"]
    B3 --> B4["Phase B4: Backend & Worker Grid Parity"]
    B4 --> B5["Phase B5: Frontend Editor & Validation"]
    B5 --> B6["Phase B6: Recorder & Spy Wait Step Hooks"]
    B6 --> B7["Phase B7: Full Monorepo Regression"]
```

---

## 2. Detailed Stage B Implementation Phases

### Phase B1: Canonical Action Registration & Error Models
- **Objectives:**
  - Register the 13 canonical wait actions in `ActionType.java` with correct `requiresObject()` semantics.
  - Create the wait exception and taxonomy classes: `WaitFailureReason`, `WaitExecutionException`.
  - Create the outcome model: `WaitResult`.
- **Files to Modify / Create:**
  - `execution-core/src/main/java/com/openautomate/model/ActionType.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitFailureReason.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitExecutionException.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitResult.java`
- **Verification:** Unit tests verifying enum properties, serialization, and exception structure.

---

### Phase B2: Wait Subsystem Architecture in `execution-core`
- **Objectives:**
  - Implement `WaitExecutionContext` enforcing `System.nanoTime()` monotonic deadline calculation and cooperative cancellation checks.
  - Implement `WaitCondition` interface and 10 concrete condition evaluators:
    1. `ElementVisibilityCondition` (visible / hidden)
    2. `ElementPresenceCondition` (attached / detached)
    3. `ElementEnablementCondition` (enabled / disabled)
    4. `ElementStabilityCondition` (bounding box delta == 0 over animation window)
    5. `ElementTextCondition` (contains / equals, case sensitivity, whitespace trimming)
    6. `ElementAttributeCondition` (present / equals / contains / absent)
    7. `UrlCondition` (contains / equals / regex matching against `page.url()`)
    8. `PageReadinessCondition` (`DOMCONTENTLOADED` / `LOAD` / bounded `NETWORKIDLE`)
    9. `JavaScriptFunctionCondition` (safe `waitForFunction` evaluation)
    10. `NetworkResponseCondition` (event-driven `waitForResponse` with automatic unhooking)
  - Implement `WaitConditionEvaluator` coordinating Playwright native futures and bounded non-blocking condition loops.
  - Implement `WaitActionHandler` coordinating parameter extraction, object resolution via `PlaywrightLocatorResolver`, and condition dispatch.
- **Files to Create:**
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitCondition.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitExecutionContext.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitConditionEvaluator.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitActionHandler.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/*`
- **Verification:** Comprehensive unit test suite (`WaitConditionEvaluatorTest`).

---

### Phase B3: `StepExecutor` Integration & Refactoring
- **Objectives:**
  - Refactor `StepExecutor.executeStep` to delegate all 13 wait actions to `WaitActionHandler.executeWaitStep(...)`.
  - Translate `WaitExecutionException` into structured `StepExecutionResult` and `StepFailureDetails`.
  - Eliminate timeout multiplication: allocate remaining monotonic step budget across locator resolution and condition evaluation.
  - Harden `PlaywrightLocatorResolver.pollForContentFrame` by removing raw `Thread.sleep` and replacing with monotonic non-blocking spin-wait.
  - Harden `BrowserTabManager.findPageById` by replacing wall-clock deadline and `Thread.sleep(50)` with `System.nanoTime()` deadline.
- **Files to Modify:**
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/BrowserTabManager.java`
- **Verification:** `StepExecutorTest` and `PlaywrightWaitIntegrationTest` covering all wait actions against real browser fixtures.

---

### Phase B4: Backend Control Plane & Worker Grid Parity
- **Objectives:**
  - In `ExecutionService.java` (backend):
    - Enforce test-case monotonic deadline across step loop.
    - Pass remaining budget into each step execution.
  - In `RemoteExecutionRunner.java` (worker):
    - Enforce test-case monotonic deadline across step loop.
    - Ensure background lease renewal continues smoothly during long-running wait steps without starving.
    - Ensure cancellation during an active wait immediately halts execution and reports `CANCELLED` / `FAILED`.
  - In `TestCaseValidationService.java` (backend):
    - Add validation rules for the 13 wait actions (validating parameter types, bounds, and object presence).
- **Files to Modify:**
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
  - `backend/src/main/java/com/openautomate/service/TestCaseValidationService.java`
  - `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`
- **Verification:** `RemoteWaitExecutionTest`, `GridWaitExecutionIntegrationTest`, and `TestCaseValidationServiceTest`.

---

### Phase B5: Frontend UI & Authoring Integration
- **Objectives:**
  - Update `frontend/src/types/index.ts` to include the 13 canonical wait actions in `ActionType`.
  - In `frontend/src/components/tests/TestCaseEditor.tsx`:
    - Add category `'Synchronization & Waits'` to `ACTION_DEFINITIONS`.
    - Register all 13 actions with descriptions and `requiresObject` flags.
    - Implement dynamic form sections displaying tailored configuration fields per wait action.
    - Implement client-side validation mirroring `TestCaseValidationService`.
- **Files to Modify:**
  - `frontend/src/types/index.ts`
  - `frontend/src/components/tests/TestCaseEditor.tsx`
  - `frontend/src/components/tests/TestCaseEditor.test.tsx`
- **Verification:** Run Vitest frontend test suite (`npm test -- --run`).

---

### Phase B6: Recorder and Object Spy Wait Step Hooks
- **Objectives:**
  - Extend `WebRecorderSessionService.java` and `AddRecorderAssertionRequest.java` (or new `AddRecorderWaitRequest.java`) to permit adding explicit wait steps for inspected elements.
  - Extend `WebRecorderSection.tsx` in frontend to offer a "Wait For Element..." action in addition to "Verify Element Visible".
- **Files to Modify:**
  - `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionService.java`
  - `frontend/src/components/recorder/WebRecorderSection.tsx`
- **Verification:** Recorder unit and integration tests.

---

### Phase B7: Cross-Browser & Full Monorepo Regression Verification
- **Objectives:**
  - Run cross-browser suite on Chromium, Firefox, and WebKit.
  - Run full regression suite across all 5 monorepo projects to ensure 0 regressions.
  - Verify PostgreSQL schema consistency in `openautomate_p03_test`.
- **Verification:** All 1,830+ tests green across the entire monorepo.

---

## 3. Comprehensive File Change Manifest for Stage B

### A. New Files to Create:
1. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitActionHandler.java`
2. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitCondition.java`
3. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitConditionEvaluator.java`
4. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitExecutionContext.java`
5. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitExecutionException.java`
6. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitFailureReason.java`
7. `execution-core/src/main/java/com/openautomate/service/execution/wait/WaitResult.java`
8. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/ElementVisibilityCondition.java`
9. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/ElementPresenceCondition.java`
10. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/ElementEnablementCondition.java`
11. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/ElementStabilityCondition.java`
12. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/ElementTextCondition.java`
13. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/ElementAttributeCondition.java`
14. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/UrlCondition.java`
15. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/PageReadinessCondition.java`
16. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/JavaScriptFunctionCondition.java`
17. `execution-core/src/main/java/com/openautomate/service/execution/wait/condition/NetworkResponseCondition.java`
18. `execution-core/src/test/java/com/openautomate/service/execution/wait/WaitConditionEvaluatorTest.java`
19. `execution-core/src/test/java/com/openautomate/service/execution/wait/PlaywrightWaitIntegrationTest.java`
20. `worker/src/test/java/com/openautomate/worker/execution/RemoteWaitExecutionTest.java`
21. `backend/src/test/java/com/openautomate/integration/wait/GridWaitExecutionIntegrationTest.java`

### B. Existing Files to Modify:
1. `execution-core/src/main/java/com/openautomate/model/ActionType.java`
2. `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
3. `execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java`
4. `execution-core/src/main/java/com/openautomate/service/execution/BrowserTabManager.java`
5. `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
6. `backend/src/main/java/com/openautomate/service/TestCaseValidationService.java`
7. `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionService.java`
8. `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`
9. `frontend/src/types/index.ts`
10. `frontend/src/components/tests/TestCaseEditor.tsx`
11. `frontend/src/components/tests/TestCaseEditor.test.tsx`
12. `frontend/src/components/recorder/WebRecorderSection.tsx`

---

## 4. Database Schema Impact Assessment

- **Database Table:** `step_execution_results`
- **Relevant Column:** `action VARCHAR(32) NOT NULL`
- **Assessment:**
  All 13 canonical wait action names have character lengths $\le 25$:
  - `WAIT_FOR_ELEMENT_VISIBLE`: 24 chars
  - `WAIT_FOR_ELEMENT_HIDDEN`: 23 chars
  - `WAIT_FOR_ELEMENT_PRESENT`: 24 chars
  - `WAIT_FOR_ELEMENT_ABSENT`: 23 chars
  - `WAIT_FOR_ELEMENT_ENABLED`: 24 chars
  - `WAIT_FOR_ELEMENT_DISABLED`: 25 chars
  - `WAIT_FOR_ELEMENT_STABLE`: 23 chars
  - `WAIT_FOR_TEXT`: 13 chars
  - `WAIT_FOR_ATTRIBUTE`: 18 chars
  - `WAIT_FOR_URL`: 12 chars
  - `WAIT_FOR_PAGE_READINESS`: 23 chars
  - `WAIT_FOR_FUNCTION`: 17 chars
  - `WAIT_FOR_NETWORK_RESPONSE`: 25 chars
- **Conclusion:** The existing PostgreSQL schema (`VARCHAR(32)`) completely accommodates all Phase 6 actions. No breaking database migrations or schema alterations are necessary.

---

## 5. Rollback and Risk Mitigation Strategy

1. **Isolation in `execution-core`:** All wait evaluation logic is encapsulated within `com.openautomate.service.execution.wait`. Existing interaction actions (`CLICK`, `SET_TEXT`, etc.) and assertions (`VERIFY_TEXT`, etc.) remain functionally intact.
2. **Deterministic Timeouts:** Any failure in condition evaluation trips immediately at the monotonic deadline; no threads can hang or block indefinitely.
3. **Cooperative Cancellation:** All wait condition loops query `sessionContext.isCancelled()` on every cycle (25ms - 50ms), guaranteeing that cancelled jobs release browser resources and workers immediately.

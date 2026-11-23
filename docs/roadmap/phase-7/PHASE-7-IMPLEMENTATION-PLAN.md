# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 9: Stage B Implementation Plan & Dependency Graph (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-009-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Stage B Implementation Plan (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Stage B Implementation Sequence & Dependency Graph

The Stage B implementation is structured into **eight sequential tasks**, ordered strictly by architectural dependency:

```mermaid
flowchart TD
    T1["Task 1: Canonical ActionTypes (17 Actions) & Result Models"] --> T2["Task 2: execution-core Assertion Subsystem & Evaluators"]
    T2 --> T3["Task 3: StepExecutor Integration & Legacy Elimination"]
    T1 --> T4["Task 4: Flyway Migration V14 & Entity Mappings"]
    T3 --> T5["Task 5: Backend Validation, Local Metrics & Report Exporter"]
    T4 --> T5
    T3 --> T6["Task 6: Worker Grid Telemetry & Distributed Parity"]
    T5 --> T7["Task 7: Frontend Visual Editor & Types"]
    T6 --> T8["Task 8: End-to-End Observability & Monorepo Regression"]
    T7 --> T8
```

---

## 2. Detailed Task Work Breakdown

### Task 1: Canonical ActionTypes (17 Actions) & Result Models
- **Objective**: Register all 17 canonical assertion actions in `ActionType.java` and declare result models.
- **Affected Files**:
  - `execution-core/src/main/java/com/openautomate/model/ActionType.java`
  - `frontend/src/types/index.ts`
- **Architectural Changes**:
  - Add canonical actions: `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_NOT_PRESENT`, `VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_NOT_VISIBLE`, `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`, `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT`, `VERIFY_PAGE_TITLE`, `VERIFY_URL`.
  - Retain `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`, and `VERIFY_TEXT`.
  - Remove obsolete `VERIFY_TEXT_EQUALS`.
  - Configure `requiresObject()`: `false` for `VERIFY_PAGE_TITLE` and `VERIFY_URL`; `true` for all others.

---

### Task 2: Shared `execution-core` Assertion Subsystem & Evaluators
- **Objective**: Implement the dedicated assertion engine, immutable execution context, sensitivity classifier, and bounded diagnostic serializer in package `com.openautomate.service.execution.assertion`.
- **New Files**:
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/ResolvedStepContext.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/BoundedDiagnosticSerializer.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/AssertionExecutionContext.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/AssertionActionHandler.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/AssertionEvaluator.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/AssertionResult.java`
  - `execution-core/src/main/java/com/openautomate/service/execution/assertion/AssertionSensitivityClassifier.java`
  - Evaluators:
    - `ElementExistenceAssertion.java`
    - `ElementVisibilityAssertion.java`
    - `ElementStateAssertion.java`
    - `ElementSelectAssertion.java`
    - `ElementTextAssertion.java`
    - `ElementAttributeAssertion.java`
    - `ElementInputValueAssertion.java`
    - `ElementCountAssertion.java`
    - `PageTitleAssertion.java`
    - `PageUrlAssertion.java`
- **Architectural Changes**:
  - **Deeply Immutable Execution Context (`ResolvedStepContext`)**: Record containing resolved parameters, `sensitiveParameterKeys`, and iteration index. Uses recursive defensive copying for nested maps, lists, and arrays while preserving null values, ensuring zero cross-iteration contamination, accessor mutation, or thread race conditions in Data Provider runs.
  - **Type-Aware Bounded Serializer (`BoundedDiagnosticSerializer`)**: Uses Jackson `tools.jackson.databind.ObjectMapper` to produce unconditionally valid parseable JSON across all supported input types: `null` as `null`, strings quoted/escaped, numbers/booleans native, collections/maps truncated at element boundaries (`"... [N items omitted]"`), and Unicode surrogate pairs preserved under 4,000 characters. Authoritative pre-redaction to `"\"[REDACTED]\""`.
  - **Two-Tier Sensitivity Classification**: Tier 1 authoritative metadata (`sensitiveParameterKeys` mapping and live DOM password inspection `el.type === 'password'`) with strict precedence over Tier 2 naming heuristics.
  - **Point-in-Time Evaluation**: Enforce zero-timeout checks (no 30s auto-waiting) via `buildScopedLocator`.
  - **Cardinality Rules**: Full boundary support (0, 1, and >1 matches) and `expectedCount >= 0`.

---

### Task 3: `StepExecutor` Integration & Legacy Removal
- **Objective**: Wire `AssertionActionHandler` into `StepExecutor.java` and remove obsolete ad-hoc private methods.
- **Affected Files**:
  - `execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java`
- **Architectural Changes**:
  - Add session cancellation check at beginning of `StepExecutor.executeStep(...)`:
    ```java
    if (sessionContext != null && sessionContext.isCancelled()) {
        result.setStatus(StepExecutionStatus.CANCELLED);
        result.setErrorMessage("Execution was cancelled before this step could execute");
        return result;
    }
    ```
  - Dispatch all verification actions to `assertionActionHandler.executeAssertionStep(...)`.
  - Remove deprecated private methods: `executeVerifyElementVisible`, `executeVerifyText`, `executeVerifyTextEquals`, `executeVerifyChecked`, `executeVerifyNotChecked`, `executeVerifyRadioSelected`, `executeVerifyRadioNotSelected`, `executeVerifySelectedOption`.
  - Catch `AssertionFailureException` and map to `StepFailureDetails` with `status: FAILED`, `errorCategory: ASSERTION_FAILED`, diagnostic codes, and redacted values.
  - Map evaluation exceptions (`LocatorResolutionException`, `IllegalArgumentException`, `IllegalStateException`) to `status: ERROR`.

---

### Task 4: Database Persistence & Flyway Migration V14
- **Objective**: Add structured diagnostic columns to `step_execution_results` table.
- **New Files**:
  - `backend/src/main/resources/db/migration/V14__add_assertion_diagnostic_fields_to_step_results.sql`
- **Affected Files**:
  - `backend/src/main/java/com/openautomate/repository/entity/StepExecutionResultEntity.java`
- **Architectural Changes**:
  - Add deterministic columns: `error_category VARCHAR(64)`, `diagnostic_code VARCHAR(64)`, `expected_value VARCHAR(4000)`, `actual_value VARCHAR(4000)`, `comparison_mode VARCHAR(32)` (no `IF NOT EXISTS`).
  - Update `fromModel(...)` and `toModel(...)` in `StepExecutionResultEntity` to persist structured diagnostics.

---

### Task 5: Backend Validation, Local Metrics & Report Exporter
- **Objective**: Harden parameter validation, recorder assertion capture, local metrics, and report masking.
- **Affected Files**:
  - `backend/src/main/java/com/openautomate/service/TestCaseValidationService.java`
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
  - `backend/src/main/java/com/openautomate/service/recorder/WebRecorderSessionService.java`
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionReportExporter.java`
- **Architectural Changes**:
  - `TestCaseValidationService`: Validate required parameters, comparison modes, and non-negative integer counts (`expectedCount >= 0`) for all 17 actions.
  - `ExecutionService`: Wire `PlaywrightStepMetricsService` into direct Control Plane local execution, achieving 100% metrics parity with worker grid.
  - `WebRecorderSessionService`: Support canonical assertion actions in `addAssertion(...)` while flushing pending input debounces.
  - `ExecutionReportExporter`: Ensure bare expected/actual values are masked if step is sensitive.

---

### Task 6: Worker Grid Telemetry, Assignment Serialization & Distributed Parity
- **Objective**: Ensure assignment packages canonically carry sensitivity metadata to workers, and worker progress telemetry streams structured failure details without credential leakage.
- **Affected Files**:
  - `execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java`
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionService.java`
  - `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java`
  - `worker/src/test/java/com/openautomate/worker/execution/RemoteAssertionExecutionTest.java` (New)
  - `backend/src/test/java/com/openautomate/service/execution/ExecutionAssignmentRoundTripTest.java` (New)
- **Architectural Changes**:
  - Add canonical `sensitiveParameterKeys` set to `ExecutionAssignmentPackage.TestStepPayloadDto`, associating sensitive source Data Provider columns (e.g. `col_3`) with resolved action-parameter names (`expectedText`, `expectedValue`, `value`).
  - Wire Control Plane assignment builder to serialize `sensitiveParameterKeys` during HTTP `/poll` response generation.
  - Wire `RemoteExecutionRunner` to deserialize `sensitiveParameterKeys` and construct the worker's deeply immutable `ResolvedStepContext`.
  - Add explicit Stage B assignment-package round-trip tests (`PKG-01`, `PKG-02`, `PKG-03`) proving metadata survives CP → Worker dispatch.
  - Add Data Provider iteration isolation tests (`SEC-06`, `SEC-07`, `SEC-08`) and deep immutability tests (`IMM-01..08`) proving zero cross-iteration metadata leakage or mutable collection contamination.
  - Propagate structured failure details into `AssignmentProgressRequestDto` with pre-redacted values.
  - Verify worker execution parity across positive and negative assertion cases.

---

### Task 7: Frontend Visual Editor & Types
- **Objective**: Redesign `TestCaseEditor.tsx` action selector and parameter forms.
- **Affected Files**:
  - `frontend/src/types/index.ts`
  - `frontend/src/components/tests/TestCaseEditor.tsx`
  - `frontend/src/test/TestCaseEditor.test.tsx`
- **Architectural Changes**:
  - Add `<optgroup label="Assertion & Verification">` with all 17 actions.
  - Implement dynamic form panels for `VERIFY_TEXT`, `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT`, `VERIFY_PAGE_TITLE`, `VERIFY_URL`.
  - Enforce canonical `MATCHES_REGEX` comparison operator.
  - Add Vitest tests verifying form rendering, option switching, and validation.

---

### Task 8: End-to-End Observability Verification & Monorepo Regression
- **Objective**: Verify W3C traceparent propagation, step metrics, executor identity separation, lease-generation lifecycle, and maintain 100% green monorepo status.
- **New Test Files**:
  - `execution-core/src/test/java/com/openautomate/service/execution/assertion/AssertionEvaluatorTest.java`
  - `execution-core/src/test/java/com/openautomate/service/execution/assertion/BoundedDiagnosticSerializerTest.java`
  - `execution-core/src/test/java/com/openautomate/service/execution/assertion/PlaywrightAssertionTest.java`
  - `worker/src/test/java/com/openautomate/worker/execution/RemoteAssertionExecutionTest.java`
- **Architectural Changes**:
  - Update MDC and structured logging to populate `executor_type` (`CONTROL_PLANE` vs `WORKER`), populating `worker_id` only when `executor_type == WORKER` (omitted/null for CP) and `claim_generation` only when leased (`OBS-06`, `OBS-07`).
  - Verify asynchronous trace topology: worker starts `worker.execution` linked via Span Link to CP traceparent, with `test.step.execute` as child spans (`OBS-08`).
  - Exclude `client_ip` from universal correlation logs and traces.
  - Verify `BoundedDiagnosticSerializer` with real Jackson JSON parsing across quotes, escapes, backslashes, numbers, booleans, and surrogate pairs (`JSON-01` through `JSON-13`).
- **Acceptance Criteria**:
  - Full scenario coverage verified across all 17 canonical actions, comparison modes (`MATCHES_REGEX`), cardinality boundaries, frame scopes, native vs. ARIA toggles, and CP/Worker execution parity.
  - Stage B cross-browser execution verified against Chromium, Firefox, and WebKit Playwright browsers.
  - 100% green monorepo regression pass rate across all 5 projects with 0 failures, 0 errors, and 0 skipped.

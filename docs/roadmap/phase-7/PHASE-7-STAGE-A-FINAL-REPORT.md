# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 10: Stage A Final Report, Architectural Answers & Readiness Gate (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-010-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Final Closeout Report & Acceptance Gate (Reconciled)  
**Date**: November 19, 2026  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Executive Summary

Phase 7 Stage A has conducted an exhaustive, source-code-driven architecture audit and cross-phase observability reconciliation of the OpenAutomate monorepo (commit `ad5cec703ebc87b7ad692dd6dda7610060d072b6`, branch `java21migration`, 1,823 passing tests baseline).

The audit established that while Phase 1 introduced rudimentary form-control assertions, the existing verification code suffered from critical defects:
1. **Concealing locator ambiguity** with `.first()`.
2. **Conflating point-in-time assertions with auto-waiting** (causing 30-second delays on failure).
3. **Leaking bare credentials in plain text** through diagnostics, logs, database records, and reports.
4. **Misclassifying execution/target errors** as `AssertionFailureException` (`FAILED`).
5. **Missing cancellation checks** at step entry.
6. **Redundant ActionTypes** lacking generalized comparison parameters.
7. **Unstructured diagnostic persistence** in PostgreSQL.
8. **Metrics gap**: Direct Control Plane local execution omitted `PlaywrightStepMetricsService` recording.

Stage A has resolved every architectural defect and delivered a complete, unified blueprint across nine dedicated documents in `docs/roadmap/phase-7/` and four cross-phase observability specifications in `docs/roadmap/`.

---

## 2. Definitive Answers to the 22 Architectural Questions

### 1. What is the current canonical assertion implementation?
Currently, verification actions are implemented as eight ad-hoc private methods (`executeVerify*`) directly inside `StepExecutor.java` (`execution-core`). They catch general Playwright conditions, use `.first()`, and throw `AssertionFailureException`.

### 2. How many verification ActionTypes exist today?
Exactly **eight (8)** ActionTypes exist in `ActionType.java`: `VERIFY_ELEMENT_VISIBLE`, `VERIFY_TEXT`, `VERIFY_TEXT_EQUALS`, `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`.

### 3. Which ActionTypes are duplicates or overlapping?
- `VERIFY_CHECKED` and `VERIFY_RADIO_SELECTED` call identical `isElementChecked(locator)` code.
- `VERIFY_NOT_CHECKED` and `VERIFY_RADIO_NOT_SELECTED` call identical `!isElementChecked(locator)` code.
- `VERIFY_TEXT` (substring contains) and `VERIFY_TEXT_EQUALS` (exact match) operate on the same text property and are unified under `VERIFY_TEXT` with a `comparisonMode` parameter.

### 4. Which existing implementations should be retained?
`VERIFY_SELECTED_OPTION` is technically sound, handles single/multi-select, and has comprehensive test coverage; it is retained and refactored into `ElementSelectAssertion`. Checkbox and radio verifications are retained as semantic actions for user authoring clarity, backed by a unified internal evaluator.

### 5. Which should be replaced or removed?
`VERIFY_TEXT_EQUALS` is deprecated and removed from `ActionType.java`, replaced by `VERIFY_TEXT` with `comparisonMode: EQUALS`. The eight monolithic private methods in `StepExecutor.java` are removed and replaced by modular evaluators in package `com.openautomate.service.execution.assertion`.

### 6. What is the smallest coherent canonical assertion ActionType set?
**Seventeen (17) canonical ActionTypes**:
1. Existence & Visibility: `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_NOT_PRESENT`, `VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_NOT_VISIBLE`
2. Element State: `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`, `VERIFY_CHECKED`, `VERIFY_NOT_CHECKED`, `VERIFY_RADIO_SELECTED`, `VERIFY_RADIO_NOT_SELECTED`, `VERIFY_SELECTED_OPTION`
3. Content & Properties: `VERIFY_TEXT`, `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT`
4. Page & Navigation: `VERIFY_PAGE_TITLE`, `VERIFY_URL`

### 7. Should assertion mismatch use `AssertionFailureException`, or should the execution engine use a different typed result mechanism?
The execution engine uses `AssertionFailureException` carrying typed fields: `expectedValue`, `actualValue`, `diagnosticCode`, `comparisonMode`, and `durationMs` for condition mismatches. `StepExecutor` catches this exception and maps it directly into `StepExecutionStatus.FAILED` with `errorCategory: ASSERTION_FAILED`. Evaluation failures (ambiguous locators, non-existent property targets, frame detachment, invalid arguments) throw typed exceptions resulting in `StepExecutionStatus.ERROR`.

### 8. How should FAILED differ from ERROR?
- **FAILED**: Target was located unambiguously, browser was healthy, condition was evaluated, but actual state did not match expected criteria (e.g. text mismatch, checkbox unchecked, 0 elements found for `VERIFY_ELEMENT_PRESENT`, or elements present for `VERIFY_ELEMENT_NOT_PRESENT`).
- **ERROR**: Evaluation could not proceed due to infrastructure, locator ambiguity, missing target element for property inspection, browser crash, frame detachment, or invalid parameter configuration.

### 9. How should CANCELLED propagate?
Cancellation is checked cooperatively via `sessionContext.isCancelled()` at step entry and within browser operations. In-flight cancellation triggers Playwright abort and resource close. Committed terminal failure states (`FAILED` or `ERROR`) in PostgreSQL are immutable and cannot be overwritten by later cancellations. Distributed worker generation fencing ensures stale workers cannot overwrite newer generation states.

### 10. How should invalid assertion configuration be handled?
Malformed configurations (missing required parameters, invalid comparison modes, malformed regex) are rejected at authoring time by `TestCaseValidationService` before execution. If encountered during execution, they throw `IllegalArgumentException` and result in `StepExecutionStatus.ERROR` with code `ASSERTION_INVALID_CONFIGURATION`.

### 11. What diagnostic information should be stored?
`errorCategory`, `diagnosticCode`, `expectedValue`, `actualValue`, `comparisonMode`, `targetObjectId`, `targetObjectName`, `frameLevel`, `framePath`, and `durationMs`.

### 12. How should expected and actual values be represented?
As typed `String` representations formatted deterministically by `BoundedDiagnosticSerializer` in `execution-core`. Using `tools.jackson.databind.ObjectMapper`, it guarantees that every successful serialization result is an unconditionally valid JSON document bounded to 4000 characters: `null` serializes as JSON `null`, ordinary strings are properly quoted and escaped, numbers and booleans retain native JSON types, and structured collections/maps are truncated strictly at element/entry boundaries (`"... [N items omitted]"`), preserving Unicode surrogate pairs and JSON parseability.

### 13. How should sensitive values be redacted?
Canonical authoring `TestStep` remains strictly immutable. Variable interpolation and Data Provider evaluations produce an execution-scoped, deeply immutable snapshot `ResolvedStepContext` via recursive defensive copying, safely preserving nulls and eliminating cross-iteration or thread contamination. Sensitivity metadata is canonically associated with resolved action-parameter names (`sensitiveParameterKeys`). `AssertionSensitivityClassifier` enforces two-tier classification: Tier 1 authoritative metadata (`sensitiveParameterKeys` mapping, explicit `isSensitive = true`, and live DOM password inspection `el.type === 'password'`) has strict precedence over Tier 2 naming heuristics. Content and property assertions on sensitive inputs are pre-redacted to `"\"[REDACTED]\""` in memory before logging, telemetry, or persistence. Non-sensitive state descriptions (e.g. `"visible"` vs `"hidden"`) are preserved to prevent indiscriminate masking. Exceptions are pre-redacted upon construction.

### 14. How should assertions integrate with Phase 5 frame resolution?
Assertions resolve target elements using `PlaywrightLocatorResolver.buildScopedLocator(...)`, supporting `ROOT_DOCUMENT`, `ACTIVE_FRAME_SCOPE`, and chained `EXPLICIT_FRAME_ANCESTRY` without triggering premature wait timeouts. Frame level and frame path are recorded in diagnostics. Frame detachment mid-evaluation produces `FRAME_DETACHED` (`ERROR`).

### 15. How should assertions integrate with Phase 6 waits without duplicating wait behavior?
Waits establish when a condition becomes true using monotonic deadline polling. Assertions verify whether a condition is true right now using point-in-time evaluation (`timeout = 0`). Assertions do NOT poll or auto-wait.

### 16. How should Control Plane and Worker guarantee identical outcomes?
Both execution paths share the identical `StepExecutor`, `PlaywrightLocatorResolver`, and `AssertionActionHandler` from `execution-core`. Progress telemetry streams identical structured failure details. Direct Control Plane execution invokes `PlaywrightStepMetricsService`, closing the local/worker metrics gap. Executor identity is cleanly separated: `executor_type` records `CONTROL_PLANE` vs `WORKER`, `worker_id` is populated only for worker nodes (omitted/null for CP), and `claim_generation` is established strictly upon worker lease claim via PostgreSQL `SKIP LOCKED`. Trace correlation employs asynchronous Span Links: `worker.execution` starts an operational root span linking back to the Control Plane trace context, preventing artificial synchronous parent-child hierarchies. `client_ip` is excluded from universal correlation requirements.

### 17. What changes are required in the frontend?
In `TestCaseEditor.tsx`: update `<optgroup label="Assertion & Verification">` with all 17 actions, provide dynamic parameter forms for `VERIFY_TEXT`, `VERIFY_ATTRIBUTE`, `VERIFY_INPUT_VALUE`, `VERIFY_ELEMENT_COUNT` (min 0), `VERIFY_PAGE_TITLE`, and `VERIFY_URL`, enforce the canonical `MATCHES_REGEX` comparison operator, and render structured expected vs actual failure modals with Grafana Tempo trace links (with graceful fallback if Grafana is offline).

### 18. What changes are required in the recorder?
`WebRecorderSessionService.addAssertion(...)` is updated to accept all canonical assertion actions while flushing pending text debounces to maintain strict event sequence. Passive recording of assertions is prohibited.

### 19. Are database changes necessary?
Yes. Flyway migration `V14__add_assertion_diagnostic_fields_to_step_results.sql` adds `error_category VARCHAR(64)`, `diagnostic_code VARCHAR(64)`, `expected_value VARCHAR(4000)`, `actual_value VARCHAR(4000)`, and `comparison_mode VARCHAR(32)` to `step_execution_results` table using deterministic DDL without `IF NOT EXISTS`.

### 20. Are YAML or assignment package contract changes necessary?
YAML test step format requires no structural change (`parameters: Map<String, Object>` accommodates typed assertion parameters). For `ExecutionAssignmentPackage`, `TestStepPayloadDto` is canonically extended with `Set<String> sensitiveParameterKeys = new LinkedHashSet<>()` associating sensitive source Data Provider columns (e.g. `col_3`) with resolved action parameters (`expectedText`, `expectedValue`), transporting authoritative metadata across the network from Control Plane to remote Workers so workers reconstruct the deeply immutable `ResolvedStepContext` without database queries.

### 21. What tests prove the architecture is correct?
Testing Matrix Categories A through N: 37 canonical semantic tests, 14 locator ambiguity and boundary tests, 4 frame tests, 5 lifecycle tests, 6 worker parity target tests, required Stage B cross-browser verification across Chromium/Firefox/WebKit (pending Stage B execution), 17 security and iteration-isolation tests, 8 observability tests with executor identity separation and asynchronous Span Links, 5 frontend tests, 13 type-aware bounded JSON parsing tests, 3 assignment package round-trip tests, and 8 deep immutability tests, verified against the 1,823-test monorepo baseline.

### 22. What are the principal implementation risks?
- Existing test cases that relied on `.first()` to bypass ambiguity must be updated to use unique selectors.
- Tests expecting auto-wait latency must explicitly prepend `WAIT_FOR_ELEMENT_VISIBLE`.
- Contextual redaction must be tested to ensure non-sensitive test values are not accidentally masked.

---

## 3. Forward Integration: Phases 8–11 Requirements

1. **Phase 8 (Data Provider Full Integration)**:
   - Variable interpolation must evaluate `${param}` independently per iteration.
   - Observability requirement: Traces must tag `data_iteration_index` to trace data-driven variations across Tempo.
2. **Phase 9 (Shadow DOM, SVG & Advanced Elements)**:
   - Piercing open Shadow roots must emit `shadow_root_level` in locator attempts diagnostics.
3. **Phase 10 (Advanced Browser Capabilities & Telemetry)**:
   - Console logs, uncaught exceptions, and route mocking diagnostics must correlate directly with step execution traces.
   - Binary artifacts (videos, traces) must be indexed in PostgreSQL and never streamed into Loki/Tempo.
4. **Phase 11 (Full Multi-Browser Regression)**:
   - Full end-to-end regression across Chromium, Firefox, and WebKit verifying 100% observability and test pass rate.

---

## 4. Final Stage A Acceptance Verdict

```
┌────────────────────────────────────────────────────────────────────────┐
│                   STAGE A ARCHITECTURAL AUDIT VERDICT                  │
├────────────────────────────────────────────────────────────────────────┤
│                                                                        │
│                      ✅ READY FOR IMPLEMENTATION                        │
│                                                                        │
│  All 22 architectural questions answered with repository evidence.     │
│  Cross-phase observability and infrastructure contracts established.   │
│  Contradictions resolved; all 17 canonical actions specified cleanly.  │
│  Zero architectural blockers remain. Ready for Stage B authorization.   │
└────────────────────────────────────────────────────────────────────────┘
```

# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 8: Comprehensive Verification & Test Strategy Matrix (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-008-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Test Strategy Matrix (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Test Architecture & Evidence Framework

The Phase 7 verification framework requires rigorous, multi-layered evidence across nine normative testing categories:

```mermaid
flowchart TD
    subgraph Engine["1. Shared Engine Tests (execution-core)"]
        TA["Category A: Assertion Semantics (17 Actions Unit)"]
        TB["Category B: Locator & Ambiguity Resolution"]
        TC["Category C: Phase 5 Frame Contexts"]
        TD["Category D: Lifecycle (FAILED vs ERROR vs CANCELLED)"]
        TA --> TB --> TC --> TD
    end

    subgraph Integration["2. Subsystem & Grid Parity (worker & backend)"]
        TE["Category E: Direct Control Plane vs Worker Parity"]
        TF["Category F: Required Stage B Cross-Browser Verification"]
        TG["Category G: Security & Credential Redaction"]
        TH["Category H: Observability & Trace Correlation"]
        TE --> TF --> TG --> TH
    end

    subgraph UI["3. Frontend & Regression"]
        TI["Category I: React Editor & Form Validation"]
        TJ["Category J: Monorepo Full Regression (1,823 Baseline)"]
        TI --> TJ
    end

    Engine --> Integration --> UI
```

---

## 2. Test Matrix Specifications

### Category A: Canonical Assertion Semantics (All 17 Actions)
*Target Module: `execution-core` (Unit tests against DOM fixtures)*

| Test ID | ActionType | Scenario / Input | Expected Status | Diagnostic Code |
|---|---|---|:---:|---|
| `SEM-01` | `VERIFY_ELEMENT_PRESENT` | Element exists in DOM | `PASSED` | None |
| `SEM-02` | `VERIFY_ELEMENT_PRESENT` | Element does not exist in DOM | `FAILED` | `ASSERTION_PRESENCE_MISMATCH` |
| `SEM-03` | `VERIFY_ELEMENT_NOT_PRESENT` | Element does not exist in DOM | `PASSED` | None |
| `SEM-04` | `VERIFY_ELEMENT_NOT_PRESENT` | Element exists in DOM | `FAILED` | `ASSERTION_PRESENCE_MISMATCH` |
| `SEM-05` | `VERIFY_ELEMENT_VISIBLE` | Element rendered with visible bounding box | `PASSED` | None |
| `SEM-06` | `VERIFY_ELEMENT_VISIBLE` | Element has `display: none` or `visibility: hidden` | `FAILED` | `ASSERTION_VISIBILITY_MISMATCH` |
| `SEM-07` | `VERIFY_ELEMENT_NOT_VISIBLE` | Element has `display: none` or absent from DOM | `PASSED` | None |
| `SEM-08` | `VERIFY_ELEMENT_NOT_VISIBLE` | Element rendered visibly | `FAILED` | `ASSERTION_VISIBILITY_MISMATCH` |
| `SEM-09` | `VERIFY_ELEMENT_ENABLED` | Element enabled button | `PASSED` | None |
| `SEM-10` | `VERIFY_ELEMENT_ENABLED` | Element `<button disabled>` | `FAILED` | `ASSERTION_STATE_MISMATCH` |
| `SEM-11` | `VERIFY_ELEMENT_DISABLED` | Element `<input disabled>` | `PASSED` | None |
| `SEM-12` | `VERIFY_ELEMENT_DISABLED` | Element `<input>` enabled | `FAILED` | `ASSERTION_STATE_MISMATCH` |
| `SEM-13` | `VERIFY_CHECKED` | Checkbox checked (`input.checked = true`) | `PASSED` | None |
| `SEM-14` | `VERIFY_CHECKED` | Checkbox unchecked | `FAILED` | `ASSERTION_STATE_MISMATCH` |
| `SEM-15` | `VERIFY_NOT_CHECKED` | Checkbox unchecked | `PASSED` | None |
| `SEM-16` | `VERIFY_RADIO_SELECTED` | Radio button selected | `PASSED` | None |
| `SEM-17` | `VERIFY_RADIO_NOT_SELECTED`| Radio button unselected | `PASSED` | None |
| `SEM-18` | `VERIFY_SELECTED_OPTION` | Single select matches `expectedValue` | `PASSED` | None |
| `SEM-19` | `VERIFY_SELECTED_OPTION` | Multi-select matches `expectedValues` set | `PASSED` | None |
| `SEM-20` | `VERIFY_SELECTED_OPTION` | Multi-select order mismatch with `matchExactOrder=true` | `FAILED` | `ASSERTION_SELECT_OPTION_MISMATCH` |
| `SEM-21` | `VERIFY_TEXT` | Substring match (`CONTAINS`) | `PASSED` | None |
| `SEM-22` | `VERIFY_TEXT` | Exact text match (`EQUALS`) | `PASSED` | None |
| `SEM-23` | `VERIFY_TEXT` | Text does not contain substring (`NOT_CONTAINS`) | `PASSED` | None |
| `SEM-24` | `VERIFY_TEXT` | Regex pattern match (`MATCHES_REGEX`) | `PASSED` | None |
| `SEM-25` | `VERIFY_TEXT` | Whitespace normalization & trimming | `PASSED` | None |
| `SEM-26` | `VERIFY_TEXT` | Case-insensitive matching (`ignoreCase=true`) | `PASSED` | None |
| `SEM-27` | `VERIFY_ATTRIBUTE` | Attribute equals value (`href="/home"`) | `PASSED` | None |
| `SEM-28` | `VERIFY_ATTRIBUTE` | Attribute existence check (`comparisonMode=EXISTS`) | `PASSED` | None |
| `SEM-29` | `VERIFY_ATTRIBUTE` | Attribute absence check (`comparisonMode=ABSENT`) | `PASSED` | None |
| `SEM-30` | `VERIFY_INPUT_VALUE` | Input `.value` equals `"Jane Doe"` | `PASSED` | None |
| `SEM-31` | `VERIFY_INPUT_VALUE` | Input `.value` mismatch | `FAILED` | `ASSERTION_INPUT_VALUE_MISMATCH` |
| `SEM-32` | `VERIFY_ELEMENT_COUNT` | Count matches exact (`expectedCount=5, EQUALS`) | `PASSED` | None |
| `SEM-33` | `VERIFY_ELEMENT_COUNT` | Count zero check (`expectedCount=0, EQUALS`) | `PASSED` | None |
| `SEM-34` | `VERIFY_ELEMENT_COUNT` | Count inequality (`expectedCount=3`, actual was 2) | `FAILED` | `ASSERTION_COUNT_MISMATCH` |
| `SEM-35` | `VERIFY_PAGE_TITLE` | Page title exact match | `PASSED` | None |
| `SEM-36` | `VERIFY_URL` | Normalized URL match (ignoring default port `:80`) | `PASSED` | None |
| `SEM-37` | `VERIFY_URL` | URL query parameter ordering & fragment check | `PASSED` | None |

---

### Category B: Locator Behavior & Ambiguity Protection

| Test ID | Description | Condition | Expected Outcome |
|---|---|---|---|
| `LOC-01` | Ambiguous Locator in Single-Element Assertion | 3 buttons match locator for `VERIFY_ELEMENT_VISIBLE` | Throws `LocatorResolutionException` (`LOCATOR_AMBIGUOUS`), marks `ERROR`, prohibits `.first()` bypass |
| `LOC-02` | Ambiguous Locator in Collection Assertion | 3 buttons match locator for `VERIFY_ELEMENT_COUNT` | Allowed (`requireUnique = false`), counts 3 matching elements |
| `LOC-03` | Non-Existent Target in Non-Presence Assertion | Element does not exist for `VERIFY_TEXT` | Throws `LocatorResolutionException` (`LOCATOR_NOT_FOUND`), marks `ERROR` |
| `LOC-04` | Non-Existent Target in `VERIFY_ELEMENT_PRESENT` | Element does not exist in DOM | `FAILED` (`ASSERTION_PRESENCE_MISMATCH`) |
| `LOC-05` | Non-Existent Target in `VERIFY_ELEMENT_NOT_PRESENT` | Element does not exist in DOM | `PASSED` (absence verified cleanly) |
| `LOC-06` | Multiple Matches in `VERIFY_ELEMENT_NOT_PRESENT` | 3 elements match selector | `FAILED` (`ASSERTION_PRESENCE_MISMATCH`) *(Multiple matches prove presence; not ambiguity)* |
| `LOC-07` | Missing Target in Property Assertions | Element does not exist for `VERIFY_ATTRIBUTE` or `VERIFY_INPUT_VALUE` | `ERROR` (`ASSERTION_TARGET_NOT_FOUND`) |
| `LOC-08` | Native Checkbox Checked Evaluation | Native `<input type="checkbox">` checked | Evaluates `HTMLInputElement.checked` -> `PASSED` |
| `LOC-09` | Custom ARIA Toggle Evaluation | Custom toggle `<div role="switch" aria-checked="true">` | Evaluates `aria-checked` -> `PASSED` |
| `LOC-10` | Incompatible Target for Checked Assertion | Non-toggle element `<div>` without checkbox/switch role | `ERROR` (`ASSERTION_TARGET_INVALID`) |
| `LOC-11` | Visibility Zero Matches | Element absent from DOM for `VERIFY_ELEMENT_VISIBLE` | `FAILED` (`ASSERTION_VISIBILITY_MISMATCH`, actual: not in DOM) |
| `LOC-12` | Not-Visible Zero Matches | Element absent from DOM for `VERIFY_ELEMENT_NOT_VISIBLE` | `PASSED` (absent from DOM, therefore hidden) |
| `LOC-13` | Not-Visible Ambiguous Target | Multiple elements match selector for `VERIFY_ELEMENT_NOT_VISIBLE` | `ERROR` (`LOCATOR_AMBIGUOUS`) |
| `LOC-14` | Container Target Protection | Target object has `isIframeContainer = true` | Rejects with `UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT` (`ERROR`) |

---

### Category C: Phase 5 Frame Contexts

| Test ID | Description | Frame Scope Configuration | Expected Outcome |
|---|---|---|---|
| `FRM-01` | Assertion in Top-Level Document | `ROOT_DOCUMENT` | Evaluates element in root window |
| `FRM-02` | Assertion in Active Frame Scope | `ACTIVE_FRAME_SCOPE` | Evaluates element in active procedural frame stack |
| `FRM-03` | Assertion with Explicit Frame Ancestry | `EXPLICIT_FRAME_ANCESTRY` (2 nested iframes) | Resolves chained `FrameLocator`, evaluates target |
| `FRM-04` | Frame Detached Mid-Assertion | Iframe removed from DOM while evaluating assertion | Classifies as `FRAME_DETACHED` (`ERROR`) |

---

### Category D: Execution Lifecycle & Status Precedence

| Test ID | Description | Scenario | Expected Outcome |
|---|---|---|---|
| `LIF-01` | Assertion Value Mismatch | Actual text does not match expected | Marks step `FAILED`, test case aggregate `FAILED` |
| `LIF-02` | Driver Disconnection | Browser crashed or killed | Marks step `ERROR`, test case aggregate `ERROR` |
| `LIF-03` | Pre-Step Cancellation | Cancellation token active before step executes | Marks step `CANCELLED` immediately without calling Playwright |
| `LIF-04` | Invalid Regex Syntax | Malformed regex passed to `VERIFY_TEXT` | Rejects with `ASSERTION_REGEX_SYNTAX_ERROR` (`ERROR`) |
| `LIF-05` | Missing Required Parameter | `VERIFY_ATTRIBUTE` without `attributeName` | Fails pre-validation in `TestCaseValidationService` |

---

### Category E: Direct Control Plane vs. Distributed Worker Parity (Stage B Target Contract)

*Defines the mandatory parity contract between direct local execution and distributed worker grid execution:*

| Test ID | Description | Direct Execution Target | Distributed Worker Target | Required Parity |
|---|---|---|---|:---:|
| `PAR-01` | Positive Text Assertion | `PASSED` | `PASSED` | **MATCH** |
| `PAR-02` | Mismatch Assertion Failure | `FAILED` (`ASSERTION_TEXT_MISMATCH`) | `FAILED` (`ASSERTION_TEXT_MISMATCH`) | **MATCH** |
| `PAR-03` | Frame-Scoped Assertion | `PASSED` | `PASSED` | **MATCH** |
| `PAR-04` | Sensitive Value Redaction | Expected & actual masked | Expected & actual masked | **MATCH** |
| `PAR-05` | Worker Cancellation Signal | `CANCELLED` | `CANCELLED` | **MATCH** |
| `PAR-06` | Metrics Parity | Timers and counters updated | Timers and counters updated | **MATCH** |

---

### Category F: Required Stage B Cross-Browser Verification

> [!IMPORTANT]
> **Stage A Baseline vs. Stage B Requirement**:
> - **Existing Verified Monorepo Baseline**: 1,823 passing tests covering Phases 1–6 across Chromium, Firefox, and WebKit Playwright browsers.
> - **Phase 7 Implementation Status**: Phase 7 is currently at Stage A (Architecture & Canonical Contract Definition). Zero Phase 7 assertion code or tests have been executed yet.
> - **Stage B Cross-Browser Mandate**: Stage B implementation requires executing and passing the complete Phase 7 assertion test suite across all three Playwright browser engines.

| Test ID | Browser Engine | Stage B Verification Scope | Target Outcome | Current Status |
|---|---|---|:---:|:---:|
| `XB-01` | Chromium | Full Category A–E assertion scenarios | 100% Pass | Pending Stage B Execution |
| `XB-02` | Firefox | Full Category A–E assertion scenarios | 100% Pass | Pending Stage B Execution |
| `XB-03` | WebKit | Full Category A–E assertion scenarios | 100% Pass | Pending Stage B Execution |

---

### Category G: Security & Credential Redaction

| Test ID | Description | Verification Check |
|---|---|---|
| `SEC-01` | Log Redaction Check | Plaintext password does not appear in Log4j / SLF4J / Loki logs |
| `SEC-02` | Telemetry Redaction Check | In-flight HTTP worker progress payload does not contain secret |
| `SEC-03` | Database Redaction Check | `expected_value` and `actual_value` in `step_execution_results` store `"\"[REDACTED]\""` |
| `SEC-04` | JSON Export Redaction Check | Standalone JSON report masks secret |
| `SEC-05` | HTML Report Redaction Check | Standalone HTML report displays `[REDACTED]` badge |
| `SEC-06` | Iteration Isolation: Sensitive First | Sensitive value in Iteration 1 and non-sensitive in Iteration 2 (proves zero residual masking in Iteration 2) |
| `SEC-07` | Iteration Isolation: Non-Sensitive First | Non-sensitive value in Iteration 1 and sensitive in Iteration 2 (proves clean masking in Iteration 2) |
| `SEC-08` | Concurrent Iteration Isolation | Concurrent Data Provider iterations with mixed sensitivities (thread-safety verification) |
| `SEC-09` | Native Password DOM Inspection | Native `<input type="password">` evaluated via DOM tag and type property inspection |
| `SEC-10` | Password Selector Variations | Password input with single and double quote selectors (`input[type="password"]`, `input[type='password']`) |
| `SEC-11` | Non-Type Locator Password Inspection | Password field reached via ID, name, or XPath; DOM inspection identifies `type === 'password'` |
| `SEC-12` | Custom Credential Widget | Custom widget with explicit metadata (`sensitive=true` on target object) |
| `SEC-13` | Secret-Like Parameter Name Heuristic | Secret-like parameter name without authoritative metadata (Tier 2 heuristic fallback verification) |
| `SEC-14` | Column `col_3` to Parameter Mapping | Source column `col_3` marked sensitive maps to `expectedText` in `sensitiveParameterKeys` (Tier 1 authoritative) |
| `SEC-15` | Missing Metadata Default | Missing column metadata defaults safely to non-sensitive unless Tier 2 naming heuristics match |
| `SEC-16` | Authoritative Non-Sensitive Override | Explicit authoritative non-sensitive metadata overrides Tier 2 naming heuristics |
| `SEC-17` | Exception Masking Protection | `AssertionFailureException` message and properties carry pre-redacted values, preventing leak on throw |

---

### Category H: Observability & Trace Correlation

| Test ID | Description | Verification Check |
|---|---|---|
| `OBS-01` | W3C Traceparent Header Ingestion | `traceparent` passed in execution request is preserved in spans |
| `OBS-02` | Child Span Creation | Step execution creates `test.step.execute` child span under `worker.execution` in Tempo |
| `OBS-03` | Metric Counter Increment | `openautomate_assertion_evaluations_total` increments on step completion |
| `OBS-04` | Direct Local Execution Metrics | Local Control Plane execution updates `PlaywrightStepMetricsService` |
| `OBS-05` | Low-Cardinality Metric Labels | Proves zero `execution_id` or `trace_id` labels in Prometheus |
| `OBS-06` | Executor Identity Separation | Proves `executor_type` emitted correctly, `worker_id` present only for worker, omitted for CP |
| `OBS-07` | Lease-Generation Lifecycle | Proves `claim_generation` is null at queue creation and established only upon worker lease claim |
| `OBS-08` | Asynchronous Span Link | Proves `worker.execution` links to Control Plane execution trace via Span Link rather than artificial parent-child hierarchy |

---

### Category I: Frontend Editor & Validation

| Test ID | Description | Test Check |
|---|---|---|
| `FE-01` | Action Dropdown Coverage | Verify all 17 canonical assertion actions render in `<optgroup label="Assertion & Verification">` |
| `FE-02` | Dynamic Form Switching | Selecting `VERIFY_TEXT` displays `expectedText`, `comparisonMode`, `ignoreCase` |
| `FE-03` | Dynamic Form Switching | Selecting `VERIFY_ELEMENT_COUNT` displays `expectedCount`, `comparisonMode` |
| `FE-04` | Parameter Form Validation | Disallow saving test step when required parameters are missing |
| `FE-05` | Diagnostic Display | Execution report view renders expected vs actual chip modal |

---

### Category J: Monorepo Full Regression & Scenario-Based Acceptance

Acceptance in OpenAutomate is strictly determined by **scenario coverage and rigorous behavioral verification**, NOT by arbitrary target test counts. A test count is evidence of test execution, not a measure of architectural completeness.

Stage B acceptance requires verified passing evidence for:
1. **All 17 Canonical Actions**: Point-in-time evaluation across existence, state, properties, and page context.
2. **All Supported Comparison Modes**: `CONTAINS`, `EQUALS`, `NOT_CONTAINS`, `MATCHES_REGEX`, `GREATER_THAN`, `LESS_THAN`, `AT_LEAST`, `AT_MOST`.
3. **Cardinality & Ambiguity Boundaries**: 0, 1, and >1 matches for single-element, presence, absence, and collection assertions.
4. **Native vs. ARIA Controls**: Explicit verification of native `<input>` DOM properties and ARIA roles (`role="switch"`, `role="checkbox"`).
5. **Frame Integration**: `ROOT_DOCUMENT`, `ACTIVE_FRAME_SCOPE`, and nested `EXPLICIT_FRAME_ANCESTRY`.
6. **Execution Outcomes**: Correct taxonomy of `FAILED` (condition mismatch), `ERROR` (evaluator/driver defect), and `CANCELLED`.
7. **Control Plane / Worker Parity**: Identical execution results and progress telemetry across direct local and distributed worker runs.
8. **Multi-Browser Verification**: Verified execution against Chromium, Firefox, and WebKit engines.
9. **Cancellation & Worker Fencing**: Race condition safety, in-flight abort, and generation rejection.
10. **Authoritative Sensitivity Survival**: Tier 1 metadata survival through interpolation, serialization, and bounded in-memory redaction.
11. **Frontend Authoring & Reporting**: Dynamic forms, client-side validation (`expectedCount >= 0`), report views, and optional Tempo drill-down.
12. **Monorepo Regression Protection**: 100% green pass rate across all existing tests in all 5 projects (`execution-core`, `worker`, `backend`, `extension`, `frontend`) with 0 failures, 0 errors, and 0 skipped.

---

### Category K: Type-Aware Bounded JSON Diagnostic Serialization (`BoundedDiagnosticSerializer`)

| Test ID | Description | Verification Check |
|---|---|---|
| `JSON-01` | Null Representation | Null input serializes as strictly valid JSON `null` (never `<none>`) |
| `JSON-02` | Quoted Escaped Strings | Ordinary strings parse as valid quoted JSON strings |
| `JSON-03` | Special Characters Escaping | Quotes, escaped quotes, backslashes, newlines, carriage returns, and tabs correctly escaped in JSON |
| `JSON-04` | Native Type Retention | Numbers (integers, longs, decimals) and booleans retain native JSON types (not stringified) |
| `JSON-05` | Recursive Collections & Maps | Nested maps and collections parse recursively as valid structured JSON |
| `JSON-06` | Supported POJO Serialization | Supported POJOs serialize via Jackson tree representation into valid JSON objects |
| `JSON-07` | Unsupported Object Safe Fallback | Unsupported objects serialize safely as a valid JSON string containing the type descriptor |
| `JSON-08` | Element-Boundary Truncation | Structured collections truncated at element boundaries (`"... [N items omitted]"`) and parsed by `ObjectMapper` |
| `JSON-09` | Single Oversized String | Single oversized string truncated with ` [TRUNCATED]` inside quotes, remaining valid JSON |
| `JSON-10` | 4,000-Character Bound | Serialized output is guaranteed to be <= 4,000 characters across all input types |
| `JSON-11` | Unicode Surrogate Pair Safety | Preserves supplementary characters and surrogate pairs without splitting under 4000 char boundary |
| `JSON-12` | Authoritative Pre-Redaction | Sensitive values pre-redacted to `"\"[REDACTED]\""` before serialization or length bounding |
| `JSON-13` | Shared Implementation Parity | Proves identical JSON serialization behavior in Control Plane and Worker execution paths |

---

### Category L: Assignment Package Serialization Round-Trip

| Test ID | Description | Verification Check |
|---|---|---|
| `PKG-01` | Control Plane Serialization | Control Plane serializes `sensitiveParameterKeys` into `TestStepPayloadDto` |
| `PKG-02` | Worker Deserialization | Remote Worker deserializes `sensitiveParameterKeys` and reconstructs immutable `ResolvedStepContext` |
| `PKG-03` | Network Round-Trip Verification | End-to-end integration test proving sensitivity metadata survives CP → HTTP → Worker dispatch |

---

### Category M: Deep Immutability of ResolvedStepContext

| Test ID | Description | Verification Check |
|---|---|---|
| `IMM-01` | Outer Map Post-Construction Mutation | Mutating the original input map after context construction has zero effect on `ResolvedStepContext` |
| `IMM-02` | Nested List Post-Construction Mutation | Mutating an original nested list after context construction has zero effect |
| `IMM-03` | Nested Map Post-Construction Mutation | Mutating an original nested map after context construction has zero effect |
| `IMM-04` | Accessor Immutability Enforcement | Mutation attempts through accessors (e.g. `resolvedParameters().get("key")`) throw `UnsupportedOperationException` |
| `IMM-05` | Null Parameter Value Support | Null parameter values are safely preserved as `null` without throwing `NullPointerException` |
| `IMM-06` | Nested Null Value Preservation | Null values inside nested maps and lists are preserved without error |
| `IMM-07` | Distinct Iteration Contexts | Distinct Data Provider iterations instantiate independent, isolated contexts with zero cross-talk |
| `IMM-08` | Concurrent Thread Safety | Parallel execution threads and concurrent workers safely access context without race conditions |
